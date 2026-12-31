package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.network.MemoryCookieJar
import okhttp3.Cookie
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketException

/** Every response is produced in-process. The interceptor never calls chain.proceed. */
class FuistCasSmsTransportTest {
    private enum class Stage(val label: String) {
        LOGIN_PAGE("获取登录页"),
        PUBLIC_KEY("获取公钥"),
        SUBMIT("提交认证"),
        CALLBACK("建立门户会话"),
        PROFILE("核验门户会话"),
    }

    @Test
    fun connectionAbortIdentifiesEachStageWithoutLeakingRawExceptionOrReplayingSubmission() {
        for (stage in Stage.values()) {
            val fixture = Fixture(failedStage = stage)
            val result = fixture.client.loginWithSms(MOBILE, CODE)
            assertTrue("$stage must not publish a session", result is FuistCasLoginResult.Failure)
            val message = (result as FuistCasLoginResult.Failure).message
            assertTrue("$stage: $message", message.contains(stage.label))
            assertTrue("$stage: $message", message.contains("连接被中断"))
            for (privateMarker in listOf("Software caused connection abort", PRIVATE_MARKER, MOBILE, CODE, TICKET, TGC)) {
                assertFalse("$stage leaked a transport detail", message.contains(privateMarker))
            }
            assertTrue("$stage must have been reached", stage in fixture.requests)
            assertTrue("$stage must stop before later stages", fixture.requests.all { it.ordinal <= stage.ordinal })
            assertEquals("$stage: authentication submission count",
                if (stage.ordinal >= Stage.SUBMIT.ordinal) 1 else 0,
                fixture.requests.count { it == Stage.SUBMIT })
            assertEquals("$stage: one-time ticket callback count",
                if (stage.ordinal >= Stage.CALLBACK.ordinal) 1 else 0,
                fixture.requests.count { it == Stage.CALLBACK })
            assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.CAS_HOST))
            assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.PORTAL_HOST))
        }
    }

    @Test
    fun aTicketAndPortalCookieDoNotProveIdentityWithoutMatchingProfile() {
        val fixture = Fixture(profileMobile = "10000000001")
        val result = fixture.client.loginWithSms(MOBILE, CODE)
        assertTrue(result is FuistCasLoginResult.Failure)
        assertEquals(Stage.values().toList(), fixture.requests)
        assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.CAS_HOST))
        assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.PORTAL_HOST))
    }

    @Test
    fun successfulSyntheticProfileProducesAnIsolatedSessionOnlyAfterAllFiveStages() {
        val fixture = Fixture()
        val result = fixture.client.loginWithSms(MOBILE, CODE)
        assertTrue(result is FuistCasLoginResult.Success)
        val session = result as FuistCasLoginResult.Success
        assertEquals(Stage.values().toList(), fixture.requests)
        assertEquals(TICKET, session.ticket)
        assertEquals(MOBILE, session.accountHint)
        assertEquals(FuistCasClient.COOKIE_PREFIX + TGC, session.sessionMarker)
        assertTrue(session.cookies.hasCookiesFor(SchoolConfig.CAS_HOST))
        assertTrue(session.cookies.hasCookiesFor(SchoolConfig.PORTAL_HOST))
        assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.CAS_HOST))
        assertFalse(fixture.jar.hasCookiesFor(SchoolConfig.PORTAL_HOST))
    }

    private class Fixture(
        private val failedStage: Stage? = null,
        private val profileMobile: String = MOBILE,
    ) {
        val jar = MemoryCookieJar()
        val requests = mutableListOf<Stage>()
        private val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val stage = when {
                request.url.host == SchoolConfig.CAS_HOST && request.url.encodedPath == "/cas/login" &&
                    request.method == "GET" -> Stage.LOGIN_PAGE
                request.url.host == SchoolConfig.CAS_HOST && request.url.encodedPath == "/cas/v2/getPubKey" &&
                    request.method == "GET" -> Stage.PUBLIC_KEY
                request.url.host == SchoolConfig.CAS_HOST && request.url.encodedPath == "/cas/login" &&
                    request.method == "POST" -> Stage.SUBMIT
                request.url.host == SchoolConfig.PORTAL_HOST && request.url.encodedPath == "/personal-center" &&
                    request.method == "GET" -> Stage.CALLBACK
                request.url.host == SchoolConfig.PORTAL_HOST && request.url.encodedPath == "/api/basic/info" &&
                    request.method == "GET" -> Stage.PROFILE
                else -> error("Unexpected synthetic request")
            }
            requests += stage
            if (stage == failedStage) {
                throw SocketException("Software caused connection abort ($PRIVATE_MARKER)")
            }
            when (stage) {
                Stage.LOGIN_PAGE -> response(request,
                    body = """<input type="hidden" name="execution" value="test-execution"/>""")
                Stage.PUBLIC_KEY -> response(request, body = """{"modulus":"00c3","exponent":"03"}""")
                Stage.SUBMIT -> {
                    saveSyntheticCookie(request, "TGC", TGC, "/cas")
                    response(request, code = 302, location = SchoolConfig.PORTAL_HOME + "?ticket=" + TICKET)
                }
                Stage.CALLBACK -> {
                    assertEquals(TICKET, request.url.queryParameter("ticket"))
                    saveSyntheticCookie(request, "PORTAL_SESSION", "synthetic-cookie", "/")
                    response(request)
                }
                Stage.PROFILE -> response(request, body = """{"data":{"xm":"synthetic user","mobile":"$profileMobile"}}""")
            }
        }.build()
        val client = FuistCasClient(http, SchoolConfig.CAS_BASE, loginJar = jar)

        private fun saveSyntheticCookie(request: Request, name: String, value: String, path: String) {
            // An application interceptor's synthetic response bypasses OkHttp's cookie bridge.
            jar.saveFromResponse(request.url, listOf(Cookie.Builder()
                .hostOnlyDomain(request.url.host).name(name).value(value).path(path)
                .secure().httpOnly().build()))
        }

        private fun response(request: Request, code: Int = 200, body: String = "", location: String? = null): Response =
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
                .message("synthetic").body(body.toResponseBody()).apply {
                    location?.let { header("Location", it) }
                }.build()
    }

    private companion object {
        const val MOBILE = "10000000000"
        const val CODE = "123456"
        const val TICKET = "ST-synthetic-ticket"
        const val TGC = "synthetic-tgc"
        const val PRIVATE_MARKER = "private.example.invalid:1234"
    }
}
