package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.network.MemoryCookieJar
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Full fresh-login exchange, entirely synthetic; the interceptor never opens a socket. */
class FuistCasLoginExchangeTest {
    @Test
    fun validPortalCookieWithoutTgcCommitsPortalOnlySession() {
        val result = exchange()
        assertTrue("Expected portal-only success, got $result", result is FuistCasLoginResult.Success)
        result as FuistCasLoginResult.Success
        assertEquals(FuistCasClient.PORTAL_ONLY_MARKER, result.sessionMarker)
        assertEquals(TICKET, result.ticket)
        assertEquals(SchoolConfig.CAS_PORTAL_SERVICE, result.finalUrl)
        assertEquals(ACCOUNT, result.accountHint)
        assertEquals("synthetic-rotated", result.cookies.loadForRequest(PROFILE_URL).single { it.name == "customsid" }.value)
        assertTrue(result.cookies.loadForRequest(CAS_LOGIN_URL).none { it.name == "customsid" })
    }

    @Test
    fun unknownPortalCookieNameAuthenticatesSecondProfileWithoutTgc() {
        val result = exchange(
            landingCookie = "syntheticOpaqueSession=synthetic-initial; Path=/api; Secure; HttpOnly",
            profileCookie = "syntheticOpaqueSession=synthetic-rotated; Path=/api; Secure; HttpOnly",
            secondProfileCookie = "syntheticOpaqueSession=synthetic-second; Path=/api; Secure; HttpOnly",
        )
        assertTrue("Expected portal-only success, got $result", result is FuistCasLoginResult.Success)
        result as FuistCasLoginResult.Success
        assertEquals(FuistCasClient.PORTAL_ONLY_MARKER, result.sessionMarker)
        assertEquals("synthetic-second", result.cookies.loadForRequest(PROFILE_URL).single { it.name == "syntheticOpaqueSession" }.value)
        assertTrue(result.cookies.loadForRequest(CAS_LOGIN_URL).none { it.name == "syntheticOpaqueSession" })
    }

    @Test
    fun missingPortalSessionCookieDoesNotCommit() {
        assertTrue(exchange(landingCookie = null, profileCookie = null, expectSecondProfile = false) is FuistCasLoginResult.Failure)
    }

    @Test
    fun routeCookieAloneCannotPassRepeatedAuthenticatedProfileCheck() {
        assertTrue(exchange(
            routeCookie = "syntheticroute=1; Path=/api; Secure",
            landingCookie = null,
            profileCookie = null,
            secondProfileCode = 203,
        ) is FuistCasLoginResult.Failure)
    }

    @Test
    fun portalCookieScopedToUnrelatedPathDoesNotCommit() {
        assertTrue(exchange(
            landingCookie = "customsid=synthetic-wrong-path; Path=/unrelated; Secure; HttpOnly",
            profileCookie = null,
            expectSecondProfile = false,
        ) is FuistCasLoginResult.Failure)
    }

    @Test
    fun portalCookieExpiredByProfileResponseDoesNotCommit() {
        assertTrue(exchange(
            profileCookie = "customsid=; Max-Age=0; Path=/api; Secure; HttpOnly",
            expectSecondProfile = false,
        ) is FuistCasLoginResult.Failure)
    }

    @Test
    fun cookieExpiredBySecondProfileResponseDoesNotCommit() {
        assertTrue(exchange(
            secondProfileCookie = "customsid=; Max-Age=0; Path=/api; Secure; HttpOnly",
        ) is FuistCasLoginResult.Failure)
    }

    @Test
    fun mismatchedExplicitIdentityDoesNotCommit() {
        assertTrue(exchange(profileAccount = "syntheticOtherStudent", expectSecondProfile = false) is FuistCasLoginResult.Failure)
    }

    @Test
    fun identityChangesBetweenProfileChecksDoNotCommit() {
        assertTrue(exchange(secondProfileAccount = "syntheticOtherStudent") is FuistCasLoginResult.Failure)
    }

    @Test
    fun nonSuccessfulProfileDoesNotCommitEvenWithPortalCookie() {
        assertTrue(exchange(profileCode = 401, expectSecondProfile = false) is FuistCasLoginResult.Failure)
    }

    @Test
    fun callbackOutsideExactExpectedServiceDoesNotCommit() {
        assertTrue(exchange(location = "${SchoolConfig.PORTAL_ORIGIN}/different?ticket=$TICKET", expectSecondProfile = false) is FuistCasLoginResult.Failure)
    }

    @Test
    fun realTgcModeRetainsExistingSessionMarker() {
        val result = exchange(casCookie = "TGC=synthetic-tgc; Path=/cas; Secure; HttpOnly", expectSecondProfile = false)
        assertTrue("Expected TGC success, got $result", result is FuistCasLoginResult.Success)
        result as FuistCasLoginResult.Success
        assertEquals(FuistCasClient.COOKIE_PREFIX + "synthetic-tgc", result.sessionMarker)
        assertEquals("synthetic-tgc", result.cookies.loadForRequest(CAS_LOGIN_URL).single { it.name == "TGC" }.value)
    }

    private fun exchange(
        casCookie: String? = null,
        routeCookie: String = "syntheticroute=1; Path=/personal-center; Secure",
        landingCookie: String? = "customsid=synthetic-initial; Path=/api; Secure; HttpOnly",
        profileCookie: String? = "customsid=synthetic-rotated; Path=/api; Secure; HttpOnly",
        profileAccount: String = ACCOUNT,
        profileCode: Int = 200,
        secondProfileCookie: String? = null,
        secondProfileAccount: String = ACCOUNT,
        secondProfileCode: Int = 200,
        expectSecondProfile: Boolean = true,
        location: String = "${SchoolConfig.CAS_PORTAL_SERVICE}?ticket=$TICKET",
    ): FuistCasLoginResult {
        val requests = mutableListOf<String>()
        val jar = MemoryCookieJar()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            requests += "${request.method} ${url.encodedPath}"

            // An application interceptor short-circuits before OkHttp's BridgeInterceptor. Use the
            // same injected cookie jar to emulate
            // only normal Set-Cookie parsing/dispatch. Domain, path and expiry remain real Cookie rules.
            assertTrue(jar.loadForRequest(url).none { !it.matches(url) })

            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            fun respond(code: Int, body: String, cookie: String? = null): Response {
                response.code(code).message("Synthetic")
                    .body(body.toResponseBody("application/json".toMediaType()))
                if (cookie != null) response.addHeader("Set-Cookie", cookie)
                return response.build().also { jar.saveFromResponse(url, Cookie.parseAll(url, it.headers)) }
            }

            when {
                url.host == SchoolConfig.CAS_HOST && url.encodedPath == "/cas/login" && request.method == "GET" -> {
                    assertEquals(SchoolConfig.CAS_PORTAL_SERVICE, url.queryParameter("service"))
                    respond(200, "<input name=\"execution\" value=\"synthetic-execution\">")
                }
                url.host == SchoolConfig.CAS_HOST && url.encodedPath == "/cas/v2/getPubKey" ->
                    respond(200, """{"modulus":"00c3","exponent":"03"}""")
                url.host == SchoolConfig.CAS_HOST && url.encodedPath == "/cas/login" && request.method == "POST" -> {
                    assertEquals(SchoolConfig.CAS_PORTAL_SERVICE, url.queryParameter("service"))
                    response.addHeader("Location", location)
                    respond(302, "", casCookie)
                }
                url.host == SchoolConfig.PORTAL_HOST && url.encodedPath == "/personal-center" -> {
                    assertEquals(TICKET, url.queryParameter("ticket"))
                    // Non-session cookie means `hasCookiesFor(host)` alone cannot prove authentication.
                    response.addHeader("Set-Cookie", routeCookie)
                    respond(302, "", landingCookie)
                }
                url == PROFILE_URL -> {
                    val isSecond = requests.count { it == "GET /api/basic/info" } == 2
                    if (isSecond) {
                        assertTrue("Second profile check needs an applicable cookie", jar.loadForRequest(url).any { it.value.isNotBlank() })
                        val body = if (secondProfileCode == 200) {
                            """{"data":{"xh":"$secondProfileAccount","xm":"Synthetic Student"}}"""
                        } else """{"message":"Synthetic unauthenticated session"}"""
                        respond(secondProfileCode, body, secondProfileCookie)
                    } else {
                        val body = """{"data":{"xh":"$profileAccount","xm":"Synthetic Student"}}"""
                        respond(profileCode, body, profileCookie)
                    }
                }
                else -> error("Unexpected synthetic request: ${request.method} ${url.host}${url.encodedPath}")
            }
        }.build()
        val result = FuistCasClient(http, SchoolConfig.CAS_BASE, loginJar = jar).loginWithPassword(ACCOUNT, "synthetic-placeholder")
        val expectedRequests = buildList {
            addAll(listOf("GET /cas/login", "GET /cas/v2/getPubKey", "POST /cas/login"))
            if (location == "${SchoolConfig.CAS_PORTAL_SERVICE}?ticket=$TICKET") {
                addAll(listOf("GET /personal-center", "GET /api/basic/info"))
                if (expectSecondProfile) add("GET /api/basic/info")
            }
        }
        assertEquals(expectedRequests, requests)
        return result
    }

    companion object {
        private const val ACCOUNT = "syntheticStudent"
        private const val TICKET = "ST-synthetic-fixture"
        private val PROFILE_URL = "${SchoolConfig.PORTAL_ORIGIN}/api/basic/info".toHttpUrl()
        private val CAS_LOGIN_URL = SchoolConfig.CAS_LOGIN_URL.toHttpUrl()
    }
}
