package com.japt.pocket.v2.data.fuist

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.network.AppUserAgent
import com.japt.pocket.v2.core.network.MemoryCookieJar
import com.japt.pocket.v2.data.auth.ZfAuthClient
import com.japt.pocket.v2.data.auth.ZfLoginOutcome
import com.japt.pocket.v2.data.zf.ZfClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class HttpCleartextSecurityTest {

    @Test
    fun teachingLoginRedirectRejectsEmbeddedCredentialsEvenOnSameOrigin() {
        val initial = SchoolConfig.ZF_LOGIN_URL.toHttpUrl()
        val allowed = "https://jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html".toHttpUrl()
        assertTrue(ZfAuthClient.canFollowLoginRedirect(initial, initial, allowed))
        for (blocked in listOf(
            "https://user:pass@jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html",
            "https://user@jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html",
            "http://jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html",
            "https://jw.fzfu.edu.cn:8443/jwglxt/xtgl/index_initMenu.html",
        )) {
            assertFalse(ZfAuthClient.canFollowLoginRedirect(initial, initial, blocked.toHttpUrl()))
        }
        // An already authorised debug HTTP hop remains same-origin, never permits userinfo.
        val debugCurrent = initial.newBuilder().scheme("http").port(80).build()
        assertTrue(ZfAuthClient.canFollowLoginRedirect(initial, debugCurrent, allowed.newBuilder().scheme("http").port(80).build()))
        assertFalse(ZfAuthClient.canFollowLoginRedirect(initial, debugCurrent,
            "http://user:pass@jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html".toHttpUrl()))
    }

    @Test
    fun captchaNavigationRequiresExactHttpsCasOrigin() {
        assertTrue(com.japt.pocket.v2.feature.auth.isTrustedFuistTacUrl("https://portal.fzfu.edu.cn/cas/login"))
        for (url in listOf("http://portal.fzfu.edu.cn/cas/login", "https://portal.fzfu.edu.cn:8443/cas/login",
            "https://portal.fzfu.edu.cn.untrusted.example/cas/login", "https://test:pw@portal.fzfu.edu.cn/cas/login")) {
            assertFalse(com.japt.pocket.v2.feature.auth.isTrustedFuistTacUrl(url))
        }
    }

    @Test
    fun libraryTransportUsesPlatformTrustAndOnlyTheOfficialHttpsOrigin() {
        val factory = com.japt.pocket.v2.core.network.NetworkClientFactory
        val client = factory.libraryClient(MemoryCookieJar())
        val defaultClient = OkHttpClient()
        assertEquals(defaultClient.hostnameVerifier, client.hostnameVerifier)
        assertEquals(defaultClient.certificatePinner, client.certificatePinner)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertTrue(factory.isLibraryHttpsOrigin(SchoolConfig.LIBRARY_URL.toHttpUrl()))
        for (url in listOf(
            "http://netlib.fzfu.com/opac/search.php",
            "https://netlib.fzfu.com:8443/opac/search.php",
            "https://portal.fzfu.edu.cn/cas/login",
            "https://netlib.fzfu.com.example.invalid/opac/search.php",
            "https://user:pass@netlib.fzfu.com/opac/search.php",
        )) {
            assertFalse(factory.isLibraryHttpsOrigin(url.toHttpUrl()))
        }
    }

    @Test
    fun portalClientRejectsHttpAlternateOriginsAndEmbeddedCredentialsBeforeUse() {
        val factory = com.japt.pocket.v2.core.network.NetworkClientFactory
        assertTrue(factory.isPortalHttpsOrigin("https://cas.fzfu.edu.cn/api/basic/info".toHttpUrl()))
        for (url in listOf(
            "http://cas.fzfu.edu.cn/api/basic/info",
            "https://portal.fzfu.edu.cn/api/basic/info",
            "https://cas.fzfu.edu.cn:8443/api/basic/info",
            "https://cas.fzfu.edu.cn.example.invalid/api/basic/info",
            "https://user:pass@cas.fzfu.edu.cn/api/basic/info",
        )) {
            assertFalse(factory.isPortalHttpsOrigin(url.toHttpUrl()))
        }
        assertFalse(factory.portalClient(MemoryCookieJar()).followSslRedirects)
    }

    @Test
    fun onlyDebugNetworkConfigAllowsCleartextTeachingHost() {
        val root = listOf(java.io.File("src"), java.io.File("app/src"))
            .first { java.io.File(it, "main/res/xml/network_security_config.xml").isFile }
        fun allowedDomains(path: String): Set<String> {
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(java.io.File(root, path))
            val domains = doc.getElementsByTagName("domain")
            return (0 until domains.length).map { domains.item(it).textContent.trim() }.toSet()
        }
        assertEquals(emptySet<String>(), allowedDomains("main/res/xml/network_security_config.xml"))
        assertEquals(setOf("jw.fzfu.edu.cn"), allowedDomains("debug/res/xml/network_security_config.xml"))
    }

    @Test
    fun secureTeachingClientDoesNotFollowHttpsToHttpRedirects() {
        val factory = com.japt.pocket.v2.core.network.NetworkClientFactory
        val client = factory.zfClient(MemoryCookieJar())
        assertTrue(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertTrue(client.interceptors.any { it is com.japt.pocket.v2.core.network.NetworkClientFactory.ZfSecureOriginInterceptor })
        assertTrue(client.networkInterceptors.any { it is com.japt.pocket.v2.core.network.NetworkClientFactory.ZfSecureOriginInterceptor })
    }

    @Test
    fun teachingRedirectGuardAllowsSameOriginAndRejectsOtherTargetsBeforeFollowUp() {
        var requests = 0
        var target = "/jwglxt/xtgl/index_initMenu.html"
        var code = 302
        val client = OkHttpClient.Builder()
            .addInterceptor(com.japt.pocket.v2.core.network.NetworkClientFactory.ZfSecureOriginInterceptor())
            .addInterceptor { chain ->
                requests++
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code)
                    .message("redirect").header("Location", target).body("".toResponseBody()).build()
            }.build()
        val initial = Request.Builder().url(SchoolConfig.ZF_SCHEDULE_URL).build()
        for (allowed in listOf("/jwglxt/xtgl/index_initMenu.html", "https://jw.fzfu.edu.cn:443/jwglxt/xtgl/index_initMenu.html")) {
            target = allowed
            client.newCall(initial).execute().use { assertEquals(302, it.code) }
        }
        for (status in listOf(301, 302, 303, 307, 308)) {
            code = status
            for (blocked in listOf("http://jw.fzfu.edu.cn/jwglxt/", "https://portal.fzfu.edu.cn/cas/login",
                "https://jw.fzfu.edu.cn:8443/jwglxt/", "https://jw.fzfu.edu.cn.example.invalid/jwglxt/",
                "https://user:pass@jw.fzfu.edu.cn/jwglxt/")) {
                target = blocked
                assertTrue(runCatching { client.newCall(initial).execute().close() }.exceptionOrNull() is java.io.IOException)
            }
        }
        assertEquals(27, requests)
        val alternateInitial = Request.Builder().url("https://portal.fzfu.edu.cn/cas/login").build()
        assertTrue(runCatching { client.newCall(alternateInitial).execute().close() }.exceptionOrNull() is java.io.IOException)
        assertEquals(27, requests)
    }

    @Test
    fun loginPageIn200BodyIsRecognizedButRegularAcademicFormsRemainValid() {
        val parser = com.japt.pocket.v2.data.auth.ZfAuthParser
        assertTrue(parser.containsLoginForm("<form><input name='yhm'><input name='mm' type='password'></form>"))
        assertFalse(parser.containsLoginForm("<form><input name='yhm'><input name='xnm'></form>"))
        assertFalse(parser.containsLoginForm("""<script>let markup = "<input name='yhm'><input name='mm'>";</script>"""))
    }

    private fun countingNoNetworkClient(counter: AtomicInteger): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                counter.incrementAndGet()
                throw AssertionError("Unexpected network call to ${chain.request().url}")
            }
            .build()

    @Test
    fun fuistConfigRemainsHttpOnlyForZfAndDisablesWanxiao() {
        assertFalse(
            "Expected FUIST ZF_ORIGIN to remain HTTP-only until TLS is supported",
            SchoolConfig.ZF_ORIGIN.startsWith("https://", ignoreCase = true),
        )
        assertTrue(
            "WANXIAO_SCHOOL_CODE must stay blank in FUIST mode",
            SchoolConfig.WANXIAO_SCHOOL_CODE.isBlank(),
        )
        assertTrue(
            "CAS_LOGIN_URL must use HTTPS",
            SchoolConfig.CAS_LOGIN_URL.startsWith("https://", ignoreCase = true),
        )
    }

    @Test
    fun zfAuthClientLoginNativeFailsClosedWithoutNetworkWhenHttp() = runBlocking {
        val requests = AtomicInteger(0)
        val client = ZfAuthClient(
            probeHttp = countingNoNetworkClient(requests),
            cookieJar = MemoryCookieJar(),
            uaHolder = AppUserAgent(),
        )

        val outcome = client.loginNative("test_user", "test_pass_placeholder")

        assertTrue(outcome is ZfLoginOutcome.Error)
        val msg = (outcome as ZfLoginOutcome.Error).message
        assertTrue("Error should explain HTTP block: $msg", msg.contains("HTTP"))
        assertFalse("Teaching login must not redirect to CAS", msg.contains("portal.fzfu.edu.cn/cas"))
        assertEquals("Zero network requests must be sent", 0, requests.get())
    }

    @Test
    fun zfAuthClientFetchCaptchaReturnsNullWithoutNetworkWhenHttp() = runBlocking {
        val requests = AtomicInteger(0)
        val client = ZfAuthClient(
            probeHttp = countingNoNetworkClient(requests),
            cookieJar = MemoryCookieJar(),
            uaHolder = AppUserAgent(),
        )

        val bytes = client.fetchCaptchaImage()

        assertNull("Captcha fetch must fail closed on HTTP", bytes)
        assertEquals("Zero network requests must be sent", 0, requests.get())
    }

    @Test
    fun teachingLoginHasNoTicketAlternative() {
        assertFalse(ZfAuthClient::class.java.declaredMethods.any { it.name.startsWith("loginWithServiceTicket") })
    }

    @Test
    fun zfClientRequireHttpsRejectsCleartextEndpoints() {
        val secureUrls = listOf(
            SchoolConfig.ZF_BASE + SchoolConfig.ZF_KB_PATH,
            SchoolConfig.ZF_SCHEDULE_URL,
            SchoolConfig.ZF_GRADE_URL,
            SchoolConfig.ZF_PROFILE_URL,
            SchoolConfig.ZF_EXAM_URL,
        )
        secureUrls.forEach { ZfClient.requireHttpsZfUrl(it) }
        val blockedUrls = secureUrls.map { it.replaceFirst("https:", "http:") } + listOf(
            "http://jw.fzfu.edu.cn/jwglxt/cjcx/cjcx_cxDgXscj.html",
        )
        for (url in blockedUrls) {
            try {
                ZfClient.requireHttpsZfUrl(url)
                fail("Expected AppError.NotConfigured for cleartext URL: $url")
            } catch (e: AppError.NotConfigured) {
                assertTrue(
                    "Error message should mention HTTP restriction: ${e.message}",
                    e.message.orEmpty().contains("HTTP"),
                )
            }
        }
    }

    @Test
    fun zfClientRequireHttpsAllowsHttpsEndpoints() {
        ZfClient.requireHttpsZfUrl("https://portal.fzfu.edu.cn/cas/login")
        ZfClient.requireHttpsZfUrl("https://jw.fzfu.edu.cn/jwglxt/kbcx/xskbcx_cxXsKb.html")
    }
}
