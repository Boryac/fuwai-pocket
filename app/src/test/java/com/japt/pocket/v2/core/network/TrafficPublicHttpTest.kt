package com.japt.pocket.v2.core.network

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class TrafficPublicHttpTest {
    private fun response(request: Request, location: String? = null): Response {
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(if (location == null) 200 else 302).message("Test")
            .body("**YGKJ{}YGKJ##".toResponseBody("text/html".toMediaType()))
        if (location != null) builder.header("Location", location)
        return builder.build()
    }

    @Test
    fun followsRelativeSameOriginAndBlocksUntrustedBeforeAnyFollowup() {
        val host = "web.chelaile.net.cn"
        for (location in listOf("/next", "https://evil.example/next", "http://$host/next",
            "https://$host:444/next", "https://user@$host/next", "https://$host.evil.example/next")) {
            val visits = mutableListOf<String>()
            val client = OkHttpClient().publicTrafficClient(host).newBuilder().addInterceptor { chain ->
                val req = chain.request()
                visits += req.url.toString()
                response(req, location.takeIf { visits.size == 1 })
            }.build()
            val req = Request.Builder().url("https://$host/start").build()
            val result = runCatching { client.newCall(req).execute().use { readBoundedPublicTrafficText(it.body) } }
            if (location == "/next") {
                assertEquals("**YGKJ{}YGKJ##", result.getOrThrow())
                assertEquals(listOf("https://$host/start", "https://$host/next"), visits)
            } else {
                assertTrue(result.exceptionOrNull() is IOException)
                assertEquals(listOf("https://$host/start"), visits)
            }
        }
    }

    @Test
    fun boundedReadRejectsDeclaredAndUnknownLengthButAllowsWrapperExactlyAtLimit() {
        val type = "text/html; charset=utf-8".toMediaType()
        val body = "123456789".toResponseBody(type)
        assertTrue(runCatching { body.use { readBoundedPublicTrafficText(it, 8) } }.exceptionOrNull() is IOException)
        val unknown = object : ResponseBody() {
            private val backing = "123456789".toResponseBody(type)
            override fun contentType(): MediaType = type
            override fun contentLength(): Long = -1L
            override fun source(): BufferedSource = backing.source()
        }
        assertTrue(runCatching { unknown.use { readBoundedPublicTrafficText(it, 8) } }.exceptionOrNull() is IOException)
        assertEquals("**YGKJ{}YGKJ##", readBoundedPublicTrafficText("**YGKJ{}YGKJ##".toResponseBody(type), 14))
    }
}
