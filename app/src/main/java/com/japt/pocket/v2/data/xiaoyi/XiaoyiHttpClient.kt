package com.japt.pocket.v2.data.xiaoyi

import android.os.Build
import com.japt.pocket.v2.core.network.awaitPortalResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

class XiaoyiCaptcha(val uuid: String, val imageBytes: ByteArray)

class XiaoyiLoginResult(
    val phone: String,
    val token: String,
    val nickname: String = "",
    val areaCode: String = "",
    val areaName: String = "",
)

data class XiaoyiDevice(
    val deviceName: String,
    val address: String? = null,
    val statusText: String? = null,
    val statusCode: Int? = null,
    val online: Boolean? = null,
    val leftMinutes: Int? = null,
    val remainDays: Int? = null,
    val borrowMoney: BigDecimal? = null,
    val strongTime: Int? = null,
    val standTime: Int? = null,
    val fastTime: Int? = null,
    val dryerTime: Int? = null,
)

data class XiaoyiPriceTable(
    val strong: BigDecimal? = null,
    val standard: BigDecimal? = null,
    val fast: BigDecimal? = null,
    val drain: BigDecimal? = null,
    val clean: BigDecimal? = null,
)

class XiaoyiSessionExpiredException : IOException("小依会话已失效，请重新登录")

/**
 * Vendor HTTPS only. Request fields cross-checked with Yun1uo-07/Mju-tool (MIT),
 * revision fedc0ba54ad1ced36b878a6e94a405f376f621de. No order or device-control calls.
 */
internal class XiaoyiHttpClient(
    http: OkHttpClient = OkHttpClient(),
    baseUrl: String = BASE,
) : XiaoyiVendorApi {
    private val root = baseUrl.toHttpUrl().also {
        require(it == BASE.toHttpUrl()) { "Untrusted Xiaoyi API destination" }
    }
    private val credentialHttp = http.newBuilder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE)
        .cache(null).cookieJar(CookieJar.NO_COOKIES)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun deviceModelLabel(): String =
        Build.MODEL?.takeIf { it.isNotBlank() && it.all { char -> char in ' '..'~' } } ?: "Android"

    override suspend fun fetchCaptcha(): XiaoyiCaptcha {
        val uuid = UUID.randomUUID().toString()
        val url = root.newBuilder().encodedPath("/api/ImageServlet/getImg").addQueryParameter("uuid", uuid).build()
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        val bytes = credentialHttp.newCall(request.post(ByteArray(0).toRequestBody(null)).build())
            .awaitPortalResult { response -> if (response.code == 405) null else readImage(response) }
            ?: credentialHttp.newCall(request.get().build()).awaitPortalResult(::readImage)
        return XiaoyiCaptcha(uuid, bytes)
    }

    override suspend fun sendSmsCode(phone: String, uuid: String, imageCode: String): String {
        val cleanPhone = phone.trim()
        val resp = postForm("/api/validCode/getValidCode", cleanPhone, "", mapOf(
            "phone" to cleanPhone, "uuid" to uuid.trim(), "validCode" to imageCode.trim(),
        ))
        unwrapElement(resp)
        return "验证码请求已受理"
    }

    override suspend fun loginWithPassword(
        phone: String, passwordPlain: String, uuid: String, validCode: String,
    ): XiaoyiLoginResult {
        val cleanPhone = phone.trim()
        val resp = postForm("/api/account/pwdLogin", cleanPhone, "", mapOf(
            "phone" to cleanPhone,
            "password" to md5Hex(passwordPlain),
            "uuid" to uuid.trim(),
            "validCode" to validCode.trim(),
            "phoneModel" to deviceModelLabel(),
            "phoneSystemVersion" to Build.VERSION.RELEASE.orEmpty(),
        ))
        return parseLoginResult(cleanPhone, requireObject(unwrapElement(resp)), "")
    }

    override suspend fun loginWithSms(phone: String, uuid: String, smsCode: String): XiaoyiLoginResult {
        val cleanPhone = phone.trim()
        val resp = postForm("/api/account/codeLogin", cleanPhone, "", mapOf(
            "areaCode" to "",
            "phone" to cleanPhone,
            "uuid" to uuid.trim(),
            "validCode" to smsCode.trim(),
            "phoneModel" to deviceModelLabel(),
            "phoneSystemVersion" to Build.VERSION.RELEASE.orEmpty(),
        ))
        return parseLoginResult(cleanPhone, requireObject(unwrapElement(resp)), "")
    }

    override suspend fun getDevice(phone: String, token: String, deviceName: String): XiaoyiDevice {
        val name = deviceName.trim()
        val payload = readDevicePayload("/api/device/getDevice", phone, token, name)
        val device = parseDevice(payload)
        if (device.deviceName != name) throw IOException("返回的设备与请求不匹配")
        return device
    }

    override suspend fun getStrategy(phone: String, token: String, deviceName: String): XiaoyiPriceTable? =
        parsePriceTable(readDevicePayload("/api/strategyInfo/getStrategy", phone, token, deviceName.trim()))

    private suspend fun readDevicePayload(path: String, phone: String, token: String, name: String): JsonObject {
        require(token.isNotBlank() && name.isNotBlank())
        val response = postForm(path, phone.trim(), token, mapOf("deviceName" to name))
        val obj = response["rsObj"] as? JsonObject
        android.util.Log.d("LaundryShape", "code=" + scalar(response,"success")?.toIntOrNull() +
            " keys=" + obj?.keys?.filter { it.matches(Regex("[a-zA-Z_]{1,40}")) } +
            " match=" + (scalar(obj ?: JsonObject(emptyMap()),"name") == name) +
            " alias=" + (scalar(obj ?: JsonObject(emptyMap()),"deviceName") == name))
        return requireObject(unwrapElement(response))
    }

    private suspend fun postForm(
        path: String, phone: String, token: String, fields: Map<String, String>,
    ): JsonObject {
        require(validPhone.matches(phone) && (token.isEmpty() || validToken(token)))
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(root.newBuilder().encodedPath(path).build()).post(object : RequestBody() {
            override fun contentType() = form.contentType()
            override fun contentLength() = form.contentLength()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) = form.writeTo(sink)
        })
            .header("User-Agent", USER_AGENT)
            .header("phone", phone)
            .header("token", token)
            .header("phoneModel", deviceModelLabel())
            .build()
        return credentialHttp.newCall(request).awaitPortalResult { response ->
            if (response.code == 401 && token.isNotEmpty()) throw XiaoyiSessionExpiredException()
            if (!response.isSuccessful) throw IOException("小依服务返回 HTTP ${response.code}")
            val text = readBounded(response, MAX_JSON_BYTES).toString(Charsets.UTF_8)
            try {
                Json.parseToJsonElement(text) as? JsonObject ?: throw IOException("小依服务响应格式无效")
            } catch (_: IllegalArgumentException) {
                throw IOException("小依服务响应格式无效")
            }
        }
    }

    private fun readImage(response: Response): ByteArray {
        if (!response.isSuccessful) throw IOException("加载图形验证码失败（HTTP ${response.code}）")
        val bytes = readBounded(response, MAX_IMAGE_BYTES)
        fun at(offset: Int, value: String): Boolean =
            bytes.size >= offset + value.length && value.indices.all { bytes[offset + it] == value[it].code.toByte() }
        val png = bytes.size >= 8 && (bytes[0].toInt() and 0xff) == 0x89 && at(1, "PNG\r\n\u001a\n")
        val jpeg = bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
        if (!png && !jpeg && !at(0, "GIF87a") && !at(0, "GIF89a") && !(at(0, "RIFF") && at(8, "WEBP"))) {
            throw IOException("小依服务未返回受支持的验证码图片")
        }
        return bytes
    }

    private fun readBounded(response: Response, limit: Long): ByteArray {
        val body = response.body ?: throw IOException("小依服务未返回内容")
        val source = body.source()
        if (body.contentLength() > limit || source.request(limit + 1)) {
            throw IOException("小依服务响应超过大小限制")
        }
        return source.readByteArray()
    }

    companion object {
        const val BASE = "https://qtx2015.com"
        private const val USER_AGENT = "okhttp/4.9.1"
        private const val MAX_JSON_BYTES = 256L * 1024
        private const val MAX_IMAGE_BYTES = 512L * 1024
        private val validPhone = Regex("[0-9]{11}")

        private fun validToken(value: String): Boolean = value.length in 1..4096 && value.all { it in '!'..'~' }

        // Vendor password protocol requires its existing MD5 wire format; it is not used for local storage.
        internal fun md5Hex(input: String): String =
            MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        internal fun unwrapElement(resp: JsonObject): JsonElement? {
            val code = scalar(resp, "success")?.toIntOrNull()
                ?: throw IOException("小依服务响应缺少有效的结果代码")
            // The pinned reference explicitly accepts 0 and 1; a boolean false is not a result code.
            if (code != 1 && code != 0) throw IOException("小依服务拒绝请求（代码 $code）")
            return resp["rsObj"]?.takeUnless { it is JsonNull }
        }

        private fun requireObject(payload: JsonElement?): JsonObject =
            payload as? JsonObject ?: throw IOException("小依服务未返回有效数据")

        internal fun parseLoginResult(phone: String, obj: JsonObject, fallbackToken: String): XiaoyiLoginResult {
            val remotePhone = scalar(obj, "phone")
            if (obj["phone"] != null && obj["phone"] !is JsonNull && remotePhone != phone) {
                throw IOException("小依服务返回的账号与输入手机号不匹配")
            }
            val token = nonblankString(obj, "token") ?: nonblankString(obj, "accessToken") ?: fallbackToken
            if (!validToken(token)) throw IOException("小依服务未返回有效会话")
            return XiaoyiLoginResult(
                phone, token, nonblankString(obj, "nickname").orEmpty(),
                scalar(obj, "areaCode").orEmpty(), nonblankString(obj, "areaName").orEmpty(),
            )
        }

        internal fun parseDevice(obj: JsonObject): XiaoyiDevice {
            val code = (obj["status"] as? JsonPrimitive)?.let {
                val raw = it.content.trim()
                if (!it.isString) raw.toIntOrNull()
                else if (raw.length == 2 && raw.startsWith("0")) raw.toIntOrNull(16)
                else raw.toIntOrNull() ?: raw.toIntOrNull(16)
            }?.takeIf { it >= 0 }
            val preferred = nonblankString(obj, "name")
            val alias = nonblankString(obj, "deviceName")
            if (preferred != null && alias != null && preferred != alias) {
                throw IOException("小依服务返回了不一致的设备编号")
            }
            val name = preferred ?: alias
                ?: throw IOException("小依服务响应缺少设备编号")
            return XiaoyiDevice(
                deviceName = name,
                address = nonblankString(obj, "address") ?: nonblankString(obj, "position"),
                statusText = nonblankString(obj, "statusMsg") ?: code?.let(statusLabels::getOrNull),
                statusCode = code,
                online = when (scalar(obj, "online")?.lowercase()) {
                    "1", "true" -> true
                    "0", "false" -> false
                    else -> null
                },
                leftMinutes = number(obj, "leftMinutes"),
                remainDays = number(obj, "remainDays"),
                borrowMoney = money(obj, "borrowMoney"),
                strongTime = duration(obj, "strongTime"),
                standTime = duration(obj, "standTime"),
                fastTime = duration(obj, "fastTime"),
                dryerTime = duration(obj, "dryerTime"),
            )
        }

        internal fun parsePriceTable(obj: JsonObject): XiaoyiPriceTable? {
            if (com.japt.pocket.v2.BuildConfig.DEBUG) {
                fun keys(o: JsonObject) = o.keys.filter { it.matches(Regex("[a-zA-Z_]{1,40}")) }
                val shape = keys(obj).associateWith { k ->
                    val v = obj[k]
                    when (v) {
                        is JsonArray -> "array(${v.size}) " + (v.firstOrNull() as? JsonObject)?.let(::keys)
                        is JsonObject -> keys(v).toString()
                        else -> "scalar"
                    }
                }
                android.util.Log.d("LaundryShape", shape.toString())
            }
            val row = (obj["numStrategy"] as? JsonArray)?.singleOrNull() as? JsonObject ?: return null
            val table = XiaoyiPriceTable(
                money(row, "priceStrong"), money(row, "priceStandard"), money(row, "priceFast"),
                money(row, "priceDrain"), money(row, "priceClean"),
            )
            return table.takeIf { it.strong != null || it.standard != null || it.fast != null || it.drain != null || it.clean != null }
        }

        private val statusLabels = listOf("待机空闲", "已开机", "运行中", "洗衣完成", "进水超时", "排水超时",
            "脱水异常", "门盖未关", "水位异常", "已暂停")

        private fun scalar(obj: JsonObject, key: String): String? =
            (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

        private fun nonblankString(obj: JsonObject, key: String): String? =
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf(String::isNotEmpty)

        private fun number(obj: JsonObject, key: String): Int? = scalar(obj, key)?.toIntOrNull()?.takeIf { it >= 0 }
        private fun duration(obj: JsonObject, key: String): Int? = number(obj, key)?.takeIf { it > 0 }

        private val decimalPattern = Regex("[0-9]{1,12}(?:\\.[0-9]{1,4})?")
        private fun money(obj: JsonObject, key: String): BigDecimal? =
            scalar(obj, key)?.takeIf(decimalPattern::matches)?.toBigDecimalOrNull()
    }
}
