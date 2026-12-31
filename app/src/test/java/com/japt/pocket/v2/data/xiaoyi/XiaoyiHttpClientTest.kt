package com.japt.pocket.v2.data.xiaoyi

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal

class XiaoyiHttpClientTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun missingAndMalformedDeviceValuesStayUnknown() {
        val device = XiaoyiHttpClient.parseDevice(obj("""{"name":"XY1","online":7,"leftMinutes":-3,"status":true}"""))
        assertNull(device.online)
        assertNull(device.leftMinutes)
        assertNull(device.statusText)
        assertNull(device.remainDays)
        assertNull(device.standTime)
        val explicit = XiaoyiHttpClient.parseDevice(obj("""{"name":"XY1","online":"0","status":"02","leftMinutes":0}"""))
        assertEquals(false, explicit.online)
        assertEquals(2, explicit.statusCode)
        assertEquals(0, explicit.leftMinutes)
    }

    @Test fun zeroPriceIsAnExplicitValueAndMalformedOrMultipleRowsAreUnknown() {
        val table = XiaoyiHttpClient.parsePriceTable(obj("""{"numStrategy":[{"priceStrong":"4.25","priceStandard":0,"priceFast":"NaN","priceDrain":-1}]}"""))!!
        assertEquals(BigDecimal("4.25"), table.strong)
        assertEquals(BigDecimal.ZERO, table.standard)
        assertNull(table.fast)
        assertNull(table.drain)
        assertNull(table.clean)
        assertNull(XiaoyiHttpClient.parsePriceTable(obj("""{"numStrategy":[{"priceStandard":3},{"priceStandard":5}]}""")))
    }

    @Test fun onlyRecognizedSuccessEnvelopesAndMatchingLoginAreAccepted() {
        for (envelope in listOf("""{"success":false}""", """{"success":601}""", """{"success":401}""", "{}")) {
            assertThrows(IOException::class.java) { XiaoyiHttpClient.unwrapElement(obj(envelope)) }
        }
        assertThrows(IOException::class.java) {
            XiaoyiHttpClient.parseLoginResult("13800000000", obj("""{"phone":"13900000000","token":"fake"}"""), "")
        }
    }

    @Test fun strategyUsesDocumentedHostPathAndEncodedForm() = runBlocking {
        val client = fixture(200, """{"success":1,"rsObj":{"numStrategy":[{"priceStandard":"2.50"}]}}""") { request ->
            assertEquals("https://qtx2015.com/api/strategyInfo/getStrategy", request.url.toString())
            assertEquals("POST", request.method)
            assertEquals("13800000000", request.header("phone"))
            assertEquals("fake", request.header("token"))
            assertEquals("deviceName=XY%26%3D1", Buffer().also { request.body!!.writeTo(it) }.readUtf8())
        }
        assertEquals(BigDecimal("2.50"), client.getStrategy("13800000000", "fake", "XY&=1")!!.standard)
    }

    @Test fun unauthorizedAuthenticatedReadIsNotAnEmptyDevice() {
        assertThrows(XiaoyiSessionExpiredException::class.java) {
            runBlocking { fixture(401, "{}").getDevice("13800000000", "fake", "XY1") }
        }
    }

    @Test fun untrustedOriginRejectedBeforeSendingAnything() {
        val http = OkHttpClient.Builder().addInterceptor { error("unexpected request") }.build()
        assertThrows(IllegalArgumentException::class.java) { XiaoyiHttpClient(http, "https://qtx2015.com.evil.example") }
    }

    private fun fixture(code: Int, body: String, verify: (okhttp3.Request) -> Unit = {}): XiaoyiHttpClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            verify(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").body(body.toResponseBody()).build()
        }.build()
        return XiaoyiHttpClient(http)
    }
}
