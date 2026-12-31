package com.japt.pocket.v2.data.qiekj

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class QiekjCredentialTransportTest {
    @Test
    fun credentialTransportRejectsUntrustedOriginsAndNeverFollowsRedirects() {
        var requests = 0
        var code = 307
        val base = OkHttpClient.Builder().followRedirects(true).addInterceptor { chain ->
            requests++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("redirect").header("Location", "https://untrusted.example/")
                .body("".toResponseBody()).build()
        }.build()
        val http = QiekjRepository.credentialApiClient(base)
        assertFalse(http.followRedirects)
        assertFalse(http.followSslRedirects)
        assertFalse(http.retryOnConnectionFailure)

        fun request(url: String) = Request.Builder().url(url).header("token", "synthetic-only")
            .post(FormBody.Builder().add("field", "synthetic").build()).build()
        for (target in listOf("http://userapi.qiekj.com/path", "https://userapi.qiekj.com:8443/path",
            "https://userapi.qiekj.com.untrusted.example/path", "https://user:pw@userapi.qiekj.com/path")) {
            assertTrue(runCatching { http.newCall(request(target)).execute().close() }.exceptionOrNull() is IOException)
        }
        assertEquals(0, requests)
        for (status in listOf(302, 307, 308)) {
            code = status
            http.newCall(request("https://userapi.qiekj.com/path")).execute().use { assertEquals(status, it.code) }
        }
        assertEquals(3, requests)
    }
}
