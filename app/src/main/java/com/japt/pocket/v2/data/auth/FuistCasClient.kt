package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.json.AppJson
import com.japt.pocket.v2.core.network.CasHttp
import com.japt.pocket.v2.core.network.MemoryCookieJar
import com.japt.pocket.v2.core.network.TransportFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.math.BigInteger
import java.net.URLEncoder
import javax.inject.Inject

/**
 * 福州外语外贸学院统一身份认证（正方 CAS）客户端：https://portal.fzfu.edu.cn/cas
 *
 * 依据实测公开页面（login.js + /v2/getPubKey + /v2/getKaptchaStatus）实现：
 * 1. 账号密码登录：GET /cas/v2/getPubKey -> GET /cas/login?service=... 提取 execution
 *    -> 密码反转后 RSA hex 加密 -> POST username, password, execution, _eventId=submit
 * 2. 手机验证码登录：GET /cas/v2/services/sedsms?mobile=... 发送短信验证码
 *    -> 验证码反转后 RSA hex 加密 -> POST username, mobileCode, password, execution, _eventId=submit
 *    （若服务端开启滑块验证则返回 SliderRequired，提示用户切换登录方式，不做任何绕过）
 */
@Serializable
data class FuistCasPublicKey(
    val modulusHex: String,
    val exponentHex: String,
)

sealed interface FuistCasLoginResult {
    data class Success(
        val ticket: String,
        val finalUrl: String,
        val accountHint: String,
        val sessionMarker: String,
        val cookies: MemoryCookieJar,
    ) : FuistCasLoginResult

    data class Failure(
        val message: String,
        val needsCaptcha: Boolean = false,
    ) : FuistCasLoginResult
}

sealed interface FuistSmsResult {
    data object Sent : FuistSmsResult
    data class SliderRequired(val message: String) : FuistSmsResult
    data class Failure(val message: String) : FuistSmsResult
}

class FuistCasClient(
    private val http: OkHttpClient,
    private val baseUrl: String,
    private val deadlineNanos: Long? = null,
    private val onCall: ((okhttp3.Call) -> Unit)? = null,
    private val loginJar: MemoryCookieJar = MemoryCookieJar(),
) {
    @Inject constructor(@CasHttp http: OkHttpClient) : this(http, SchoolConfig.CAS_BASE)

    private val root: String get() = baseUrl.trimEnd('/')
    private val loginHttp: OkHttpClient by lazy {
        http.newBuilder()
            .cookieJar(loginJar)
            .followRedirects(false)
            .followSslRedirects(false)
            // Match the verified school portal transport; never replay login POST or one-time tickets.
            .protocols(listOf(Protocol.HTTP_1_1))
            .retryOnConnectionFailure(false)
            .build()
    }

    private fun newCall(request: Request): okhttp3.Call = loginHttp.newCall(request).also { call ->
        // Silent renewal shares one absolute deadline across all CAS hops. Interactive login has no such deadline.
        deadlineNanos?.let {
            if (System.nanoTime() >= it) throw IOException("CAS renewal deadline elapsed")
            call.timeout().deadlineNanoTime(it)
        }
        onCall?.invoke(call)
    }

    private class StageFailure(val stage: String, cause: IOException) : IOException(cause)

    private inline fun <T> atStage(stage: String, block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            throw StageFailure(stage, e)
        }

    private fun loginFailure(e: IOException): FuistCasLoginResult.Failure {
        val stage = (e as? StageFailure)?.stage ?: "连接认证"
        return FuistCasLoginResult.Failure("$stage：${TransportFailure.userReason(e)}")
    }

    fun fetchPublicKey(): FuistCasPublicKey {
        val req = Request.Builder().url("$root/v2/getPubKey").get().build()
        val body = newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("获取统一认证公钥失败（HTTP ${r.code}）")
            r.body?.string().orEmpty()
        }
        return parsePublicKey(body) ?: throw IOException("无法解析统一认证公钥")
    }

    @Synchronized
    fun isCaptchaRequired(): Boolean {
        val req = Request.Builder().url("$root/v2/getKaptchaStatus").get().build()
        val body = newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Captcha status unavailable (HTTP ${r.code})")
            r.body?.string().orEmpty().trim()
        }
        return when {
            body.equals("true", ignoreCase = true) -> true
            body.equals("false", ignoreCase = true) -> false
            else -> throw IOException("Captcha status unavailable")
        }
    }

    @Synchronized
    fun fetchCaptchaImage(): ByteArray {
        val req = Request.Builder().url("$root/kaptcha?time=${System.currentTimeMillis()}").get().build()
        return newCall(req).execute().use { r ->
            val bytes = r.body?.bytes() ?: ByteArray(0)
            if (!r.isSuccessful || bytes.isEmpty()) throw IOException("获取验证码失败（HTTP ${r.code}）")
            bytes
        }
    }

    fun fetchExecution(service: String = SchoolConfig.CAS_DEFAULT_SERVICE): String {
        val req = Request.Builder().url(buildLoginUrl(service)).get().build()
        val html = newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("获取登录页失败（HTTP ${r.code}）")
            r.body?.string().orEmpty()
        }
        return extractExecution(html) ?: throw IOException("登录页未包含 execution 字段")
    }

    fun buildSmsSendUrl(mobile: String, randCode: String = ""): String {
        val base = "$root/v2/services/sedsms?mobile=${URLEncoder.encode(mobile.trim(), "UTF-8")}"
        return if (randCode.isNotBlank()) {
            "$base&randCode=${URLEncoder.encode(randCode.trim(), "UTF-8")}"
        } else {
            base
        }
    }

    @Synchronized
    fun sendSmsCode(mobile: String, randCode: String = ""): FuistSmsResult {
        val clean = mobile.trim()
        if (!MOBILE_RE.matches(clean)) {
            return FuistSmsResult.Failure("请输入正确的 11 位手机号")
        }
        val url = buildSmsSendUrl(clean, randCode)
        val req = Request.Builder()
            .url(url)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", buildLoginUrl())
            .get()
            .build()
        val body = try {
            newCall(req).execute().use { r ->
                if (!r.isSuccessful) return FuistSmsResult.Failure("发送短信失败（HTTP ${r.code}）")
                r.body?.string().orEmpty().trim()
            }
        } catch (e: IOException) {
            return FuistSmsResult.Failure("发送短信：${TransportFailure.userReason(e)}")
        }
        return parseSmsSendResponse(body)
    }

    @Synchronized
    fun loginWithPassword(
        username: String,
        passwordPlain: String,
        authCode: String = "",
        service: String = SchoolConfig.CAS_DEFAULT_SERVICE,
    ): FuistCasLoginResult {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || passwordPlain.isBlank()) {
            return FuistCasLoginResult.Failure("请输入学号和密码")
        }
        return try {
            val execution = atStage("获取登录页") { fetchExecution(service) }
            val pubKey = atStage("获取公钥") { fetchPublicKey() }
            val form = buildLoginForm(cleanUser, passwordPlain, execution, pubKey, authCode)
            submitLoginForm(cleanUser, form, service)
        } catch (e: IOException) {
            loginFailure(e)
        } finally {
            loginJar.clear()
        }
    }

    @Synchronized
    fun loginWithSms(
        mobile: String,
        smsCode: String,
        service: String = SchoolConfig.CAS_DEFAULT_SERVICE,
    ): FuistCasLoginResult {
        val cleanMobile = mobile.trim()
        val cleanCode = smsCode.trim()
        if (!MOBILE_RE.matches(cleanMobile)) {
            return FuistCasLoginResult.Failure("请输入正确的 11 位手机号")
        }
        if (cleanCode.isBlank()) {
            return FuistCasLoginResult.Failure("请输入短信验证码")
        }
        return try {
            val execution = atStage("获取登录页") { fetchExecution(service) }
            val pubKey = atStage("获取公钥") { fetchPublicKey() }
            val form = buildSmsLoginForm(cleanMobile, cleanCode, execution, pubKey)
            submitLoginForm(cleanMobile, form, service)
        } catch (e: IOException) {
            loginFailure(e)
        } finally {
            loginJar.clear()
        }
    }

    private fun submitLoginForm(
        accountHint: String,
        form: FormBody,
        service: String,
    ): FuistCasLoginResult {
        if (service != SchoolConfig.CAS_PORTAL_SERVICE) return FuistCasLoginResult.Failure("登录回调地址不匹配")
        val loginUrl = buildLoginUrl(service)
        val req = Request.Builder()
            .url(loginUrl)
            .header("Referer", loginUrl)
            .header("Origin", java.net.URI(root).let { "${it.scheme}://${it.authority}" })
            .post(form)
            .build()
        atStage("提交认证") { newCall(req).execute() }.use { resp ->
            val location = resp.header("Location").orEmpty()
            val isRedirect = resp.code in 301..303 || resp.code == 307 || resp.code == 308
            if (isRedirect && location.isNotBlank()) {
                val ticket = serviceTicket(location, service)
                    ?: return FuistCasLoginResult.Failure("认证未返回有效门户票据，请在学校门户确认是否需要二次验证")
                val callback = service.toHttpUrlOrNull()!!.newBuilder().addQueryParameter("ticket", ticket).build()
                val landing = Request.Builder().url(callback).build()
                atStage("建立门户会话") { newCall(landing).execute() }.use { page ->
                    if (page.code !in 200..303 || !loginJar.hasCookiesFor(callback.host)) {
                        return FuistCasLoginResult.Failure("门户未建立会话（HTTP ${page.code}），请重试")
                    }
                }
                val check = Request.Builder().url(SchoolConfig.PORTAL_ORIGIN + "/api/basic/info").build()
                fun validateProfile(): FuistCasLoginResult.Failure? =
                    atStage("核验门户会话") { newCall(check).execute() }.use { profile ->
                        val body = atStage("核验门户会话") { profile.body?.string().orEmpty() }
                        if (profile.code != 200 || com.japt.pocket.v2.data.portal.FuistPortalParser
                                .parseBasicInfo(body) == null || !matchesExplicitIdentity(body, accountHint)) {
                            FuistCasLoginResult.Failure("认证已返回票据，但门户身份校验失败（HTTP ${profile.code}）")
                        } else null
                    }
                validateProfile()?.let { return it }
                val tgc = loginJar.loadForRequest(req.url).firstOrNull { it.name.equals("TGC", true) }
                // Exact ST consumption and authenticated profile are stronger evidence than a guessed
                // cookie name. For portal-only login, prove that the resulting cookie jar can actually
                // authenticate a second standalone API request without replaying the one-time ticket.
                val marker = if (!tgc?.value.isNullOrBlank()) COOKIE_PREFIX + tgc.value
                    else {
                        if (!hasVerifiedPortalCookie(loginJar)) {
                            return FuistCasLoginResult.Failure("门户已验证身份，但没有可复用的会话，请重新登录")
                        }
                        validateProfile()?.let { return it }
                        if (!hasVerifiedPortalCookie(loginJar)) {
                            return FuistCasLoginResult.Failure("门户会话已失效，请重新登录")
                        }
                        PORTAL_ONLY_MARKER
                    }
                val committedCookies = MemoryCookieJar().apply { replaceAllFrom(loginJar) }
                return FuistCasLoginResult.Success(ticket, service, accountHint, marker, committedCookies)
            }
            val html = atStage("提交认证") { resp.body?.string().orEmpty() }
            val errorText = extractErrorMessage(html)
            val needsCap = errorText.contains("验证码") || runCatching { isCaptchaRequired() }.getOrDefault(false)
            return FuistCasLoginResult.Failure(
                message = errorText.ifBlank { "学号、手机号或密码/验证码不正确（HTTP ${resp.code}）" },
                needsCaptcha = needsCap,
            )
        }
    }

    fun buildLoginForm(
        username: String,
        passwordPlain: String,
        execution: String,
        pubKey: FuistCasPublicKey,
        authCode: String = "",
    ): FormBody {
        val encrypted = encryptZhengfangRsa(passwordPlain, pubKey)
        val b = FormBody.Builder()
            .add("username", username.trim())
            .add("password", encrypted)
            .add("execution", execution)
            .add("_eventId", "submit")
        if (authCode.isNotBlank()) b.add("authcode", authCode.trim())
        return b.build()
    }

    fun buildSmsLoginForm(
        mobile: String,
        smsCode: String,
        execution: String,
        pubKey: FuistCasPublicKey,
    ): FormBody {
        val encrypted = encryptZhengfangRsa(smsCode.trim(), pubKey)
        return FormBody.Builder()
            .add("username", mobile.trim())
            .add("mobileCode", smsCode.trim())
            .add("password", encrypted)
            .add("execution", execution)
            .add("_eventId", "submit")
            .build()
    }

    fun buildLoginUrl(service: String = SchoolConfig.CAS_DEFAULT_SERVICE): String {
        val encoded = URLEncoder.encode(service, "UTF-8")
        return "$root/login?service=$encoded"
    }

    companion object {
        const val COOKIE_PREFIX = "FUIST_COOKIE:"
        const val PORTAL_ONLY_MARKER = "FUIST_PORTAL_ONLY"

        internal fun isFuistMarker(marker: String?): Boolean =
            marker == PORTAL_ONLY_MARKER || marker?.startsWith(COOKIE_PREFIX) == true

        internal fun hasVerifiedPortalCookie(jar: MemoryCookieJar): Boolean =
            (SchoolConfig.PORTAL_ORIGIN + "/api/basic/info").toHttpUrlOrNull()?.let { url ->
                jar.loadForRequest(url).any {
                    // Names vary across deployments. This check is only used once an authenticated
                    // HTTP 200 profile has proven the cookie jar, and never sends cookies to CAS.
                    it.value.isNotBlank()
                }
            } == true

        internal fun matchesExplicitIdentity(raw: String, submitted: String): Boolean {
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return false
            val data = (root["data"] as? JsonObject) ?: root
            // Compare only explicit identifiers of the submitted kind, not display names or database IDs.
            val mobile = MOBILE_RE.matches(submitted)
            val keys = if (mobile) listOf("mobile", "phone", "mobilePhone")
                else listOf("xh", "studentNo", "studentNumber", "yhm")
            return keys.mapNotNull { key -> (data[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
                .filter { if (mobile) MOBILE_RE.matches(it) else Regex("[A-Za-z0-9]{3,32}").matches(it) }
                .all { it == submitted }
        }

        internal fun serviceTicket(location: String, service: String): String? {
            val expected = service.toHttpUrlOrNull() ?: return null
            val actual = location.toHttpUrlOrNull() ?: return null
            if (!expected.isHttps || actual.queryParameterValues("ticket").size != 1 ||
                actual.newBuilder().removeAllQueryParameters("ticket").build() != expected) return null
            return actual.queryParameter("ticket")?.takeIf { it.startsWith("ST-") && it.length > 3 }
        }

        private val json = AppJson.Lenient
        private val MOBILE_RE = Regex("""^1\d{10}$""")
        private val EXECUTION_RE = Regex(
            """<input\b[^>]*name\s*=\s*["']execution["'][^>]*value\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        private val EXECUTION_REV_RE = Regex(
            """<input\b[^>]*value\s*=\s*["']([^"']+)["'][^>]*name\s*=\s*["']execution["']""",
            RegexOption.IGNORE_CASE,
        )
        private val ERROR_SPAN_RE = Regex(
            """id\s*=\s*["'](?:errormsg|smsErrorMsg|msg)["'][^>]*>(.*?)</(?:span|div|p)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val HTML_TAG_RE = Regex("""<[^>]+>""")

        fun parsePublicKey(raw: String): FuistCasPublicKey? {
            val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
            val modulus = (obj["modulus"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val exponent = (obj["exponent"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (modulus.isBlank() || exponent.isBlank()) return null
            return FuistCasPublicKey(modulusHex = modulus, exponentHex = exponent)
        }

        fun extractExecution(html: String): String? =
            EXECUTION_RE.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
                ?: EXECUTION_REV_RE.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

        fun extractErrorMessage(html: String): String =
            ERROR_SPAN_RE.findAll(html).map { it.groupValues[1] }.firstOrNull { HTML_TAG_RE.replace(it, "").replace("&nbsp;", "").isNotBlank() }
                ?.replace(HTML_TAG_RE, " ")
                ?.replace("&nbsp;", " ")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                .orEmpty()

        fun parseSmsSendResponse(raw: String): FuistSmsResult = when (raw.trim()) {
            "success", "valid" -> FuistSmsResult.Sent
            "codeEmpty", "codeError" -> FuistSmsResult.SliderRequired(
                "学校服务端已开启滑块安全验证，请使用「学号密码登录」或在浏览器端完成验证。",
            )
            "mobileError" -> FuistSmsResult.Failure("手机号格式不正确或未绑定学校账号")
            "httpError" -> FuistSmsResult.Failure("学校短信服务暂不可用，请稍后重试")
            else -> FuistSmsResult.Failure(if (raw.isBlank()) "发送短信失败" else "发送短信失败：$raw")
        }

        /**
         * 复刻正方 `js/login/security.js` + `login.js`：
         * 先将密码/验证码反转，再以 `(modulus, exponent)` 执行 raw BigInteger RSA 模幂并返回等长十六进制字符串。
         */
        fun encryptZhengfangRsa(passwordPlain: String, pubKey: FuistCasPublicKey): String {
            val reversed = passwordPlain.reversed().toByteArray(Charsets.UTF_8)
            val m = BigInteger(reversed.reversedArray().let { byteArrayOf(0) + it })
            val mod = BigInteger(pubKey.modulusHex, 16)
            val exp = BigInteger(pubKey.exponentHex, 16)
            val cipher = m.modPow(exp, mod)
            val expectedLen = ((pubKey.modulusHex.length + 1) / 2) * 2
            return cipher.toString(16).padStart(expectedLen, '0')
        }
    }
}
