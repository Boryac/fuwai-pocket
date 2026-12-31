package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.crypto.Crypto
import com.japt.pocket.v2.core.network.AppUserAgent
import com.japt.pocket.v2.core.network.MemoryCookieJar
import com.japt.pocket.v2.core.network.TransportFailure
import com.japt.pocket.v2.core.network.ZfCookies
import com.japt.pocket.v2.core.network.ZfProbeHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ZfLoginOutcome {
    data object Success : ZfLoginOutcome
    data class BadCredentials(val message: String) : ZfLoginOutcome
    data class CaptchaRequired(val message: String, val captchaBytes: ByteArray) : ZfLoginOutcome
    data class Error(val message: String) : ZfLoginOutcome
}

/**
 * 正方教务纯原生客户端（零 WebView / CookieManager 依赖），支持两条登录路径：
 *
 * 正方学号密码登录。HTTP 兼容模式仅在用户授权的调试版启用。
 */
@Singleton
class ZfAuthClient @Inject constructor(
    @ZfProbeHttp private val probeHttp: OkHttpClient,
    @ZfCookies private val cookieJar: MemoryCookieJar,
    private val uaHolder: AppUserAgent,
) {
    private data class PendingLogin(
        val csrf: String,
        val modulus: String,
        val exponent: String,
        val jar: MemoryCookieJar,
        val generation: Long,
        val compatibility: Boolean,
    )

    private val opMutex = Mutex()
    private val stateLock = Any()
    internal val temporaryCookies = MemoryCookieJar()
    internal val supportsSecureLogin: Boolean
        get() = SchoolConfig.ZF_ORIGIN.startsWith("https://", ignoreCase = true)

    @Volatile
    private var generation: Long = 0L

    @Volatile
    private var pendingLogin: PendingLogin? = null

    /** 退出登录/显式新登录前调用：使所有在途操作失效，并清空当前持久化教务会话。 */
    fun invalidateSession() = beginLogin(keepChallenge = false)

    fun beginLogin(keepChallenge: Boolean) {
        synchronized(stateLock) {
            val challenge = pendingLogin?.takeIf { keepChallenge && it.generation == generation }
            generation += 1L
            pendingLogin = challenge?.copy(generation = generation)
            cookieJar.clear()
            temporaryCookies.clear()
        }
    }

    /** 仅取消在途的验证码/登录操作，不影响已经提交的有效会话。 */
    fun cancelPending() {
        synchronized(stateLock) {
            generation += 1L
            pendingLogin = null
        }
    }

    private fun clientFor(jar: MemoryCookieJar, compatibility: Boolean = false): OkHttpClient {
        val client = probeHttp.newBuilder().cookieJar(jar).followRedirects(false)
        if (compatibility) {
            check(com.japt.pocket.v2.BuildConfig.DEBUG)
            client.retryOnConnectionFailure(false)
            client.interceptors().clear()
            client.addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.host != "jw.fzfu.edu.cn" || url.port != (if (url.isHttps) 443 else 80) ||
                    url.username.isNotEmpty() || url.password.isNotEmpty() ||
                    !url.encodedPath.startsWith("/jwglxt/") || url.queryParameter("ticket") != null) {
                    throw IOException("教务地址不匹配")
                }
                val outgoing = request.newBuilder().url(url.newBuilder().scheme("http").port(80).build())
                request.header("Referer")?.let { outgoing.header("Referer", it.replaceFirst("https:", "http:")) }
                chain.proceed(outgoing.build())
            }
        }
        return client.build()
    }

    private fun commitIfCurrent(jar: MemoryCookieJar, opGen: Long, compatibility: Boolean): Boolean = synchronized(stateLock) {
        if (generation != opGen) {
            jar.clear()
            false
        } else {
            if (compatibility) temporaryCookies.replaceAllFrom(jar) else cookieJar.replaceAllFrom(jar)
            pendingLogin = null
            true
        }
    }

    private fun setPendingIfCurrent(pending: PendingLogin, opGen: Long): Boolean = synchronized(stateLock) {
        if (generation != opGen) {
            pending.jar.clear()
            false
        } else {
            pendingLogin = pending
            true
        }
    }

    /** 在当前正方登录会话上刷新原生图形验证码（`/jwglxt/kaptcha`）。 */
    suspend fun fetchCaptchaImage(compatibility: Boolean = false): ByteArray? = withContext(Dispatchers.IO) {
        if (!(compatibility && com.japt.pocket.v2.BuildConfig.DEBUG) && !supportsSecureLogin) {
            return@withContext null
        }
        opMutex.withLock {
            val opGen = generation
            val ua = uaHolder.resolveOrFallback()
            val cached = pendingLogin?.takeIf { it.generation == opGen && it.compatibility == compatibility }
            if (cached != null) {
                val bytes = downloadKaptcha(ua, clientFor(cached.jar, compatibility))
                return@withLock bytes.takeIf { generation == opGen }
            }
            val jar = MemoryCookieJar()
            when (val prep = prepareSession(ua, jar, compatibility)) {
                is PrepOutcome.NeedsCaptcha -> {
                    if (setPendingIfCurrent(prep.pending, opGen)) prep.captchaBytes else null
                }
                is PrepOutcome.Ready -> {
                    if (setPendingIfCurrent(prep.pending, opGen)) {
                        downloadKaptcha(ua, clientFor(jar, compatibility))
                    } else {
                        null
                    }
                }
                is PrepOutcome.AlreadySignedIn -> {
                    if (commitIfCurrent(jar, opGen, compatibility)) null else null
                }
                is PrepOutcome.Failed -> {
                    jar.clear()
                    null
                }
            }
        }
    }

    suspend fun loginNative(
        account: String,
        password: String,
        captchaCode: String? = null,
        compatibility: Boolean = false,
    ): ZfLoginOutcome = withContext(Dispatchers.IO) {
        if (!(compatibility && com.japt.pocket.v2.BuildConfig.DEBUG) && !supportsSecureLogin) {
            return@withContext ZfLoginOutcome.Error(
                "出于账号安全考虑，已禁止通过明文 HTTP 提交教务密码。",
            )
        }
        opMutex.withLock {
            val opGen = generation
            val ua = uaHolder.resolveOrFallback()
            val trimmedCode = captchaCode?.trim().orEmpty()
            try {
                val cachedPending = pendingLogin?.takeIf { it.generation == opGen && it.compatibility == compatibility }
                val session = if (trimmedCode.isNotEmpty() && cachedPending != null) {
                    cachedPending
                } else {
                    pendingLogin = null
                    val freshJar = MemoryCookieJar()
                    val client = clientFor(freshJar, compatibility)
                    when (val prep = prepareSession(ua, freshJar, compatibility)) {
                        is PrepOutcome.AlreadySignedIn -> {
                            return@withLock if (commitIfCurrent(freshJar, opGen, compatibility)) {
                                ZfLoginOutcome.Success
                            } else {
                                ZfLoginOutcome.Error("登录会话已被新的操作取代，请重试。")
                            }
                        }
                        is PrepOutcome.NeedsCaptcha -> {
                            return@withLock if (setPendingIfCurrent(prep.pending, opGen)) {
                                ZfLoginOutcome.CaptchaRequired(
                                    message = "教务系统当前要求输入图形验证码",
                                    captchaBytes = prep.captchaBytes,
                                )
                            } else {
                                ZfLoginOutcome.Error("登录会话已被新的操作取代，请重试。")
                            }
                        }
                        is PrepOutcome.Failed -> {
                            freshJar.clear()
                            return@withLock ZfLoginOutcome.Error(prep.reason)
                        }
                        is PrepOutcome.Ready -> prep.pending
                    }
                }
                val jar = session.jar
                val client = clientFor(jar, compatibility)

                val encryptedPassword = runCatching {
                    Crypto.encryptZfPassword(password, session.modulus, session.exponent)
                }.getOrElse {
                    clearPendingIfSame(opGen)
                    jar.clear()
                    return@withLock ZfLoginOutcome.Error("密码加密异常，请重试。")
                }

                // 复刻线上 login.js yhdl() 登录前清理旧会话（仅作用于本次隔离会话，非阻塞容错）
                runCatching {
                    client.newCall(
                        Request.Builder()
                            .url("${SchoolConfig.ZF_BASE}/xtgl/login_logoutAccount.html")
                            .header("User-Agent", ua)
                            .header("Referer", SchoolConfig.ZF_LOGIN_URL)
                            .header("Origin", SchoolConfig.ZF_ORIGIN)
                            .header("X-Requested-With", "XMLHttpRequest")
                            .post(FormBody.Builder().add("csrfTokenLogout", "").build())
                            .build(),
                    ).execute().close()
                }

                val formBuilder = FormBody.Builder()
                    .add("csrftoken", session.csrf)
                    .add("language", "zh_CN")
                    .add("ydType", "")
                    .add("yhm", account)
                    .add("mm", encryptedPassword)
                    .add("mm", encryptedPassword)
                if (trimmedCode.isNotEmpty()) {
                    formBuilder.add("yzm", trimmedCode)
                }

                val postReq = Request.Builder()
                    .url("${SchoolConfig.ZF_LOGIN_URL}?time=${System.currentTimeMillis()}")
                    .header("User-Agent", ua)
                    .header("Referer", SchoolConfig.ZF_LOGIN_URL)
                    .header("Origin", SchoolConfig.ZF_ORIGIN)
                    .header("Accept", ACCEPT_HTML)
                    .post(formBuilder.build())
                    .build()

                val landed = executeAndFollow(client, postReq, ua = ua)
                if (landed.code == 200 && jar.hasCookiesFor("jw.fzfu.edu.cn") &&
                    landed.finalUrl.toHttpUrl().encodedPath.endsWith("/" + SchoolConfig.ZF_HOME_MARK) &&
                    !landed.body.contains("name=\"yhm\"") && ZfAuthParser.isAuthenticatedLanding(landed.finalUrl, landed.body)) {
                    return@withLock if (commitIfCurrent(jar, opGen, compatibility)) {
                        ZfLoginOutcome.Success
                    } else {
                        ZfLoginOutcome.Error("登录会话已被新的操作取代，请重试。")
                    }
                }

                val hint = ZfAuthParser.extractErrorHint(landed.body)
                val pageNeedsCaptcha = ZfAuthParser.requiresCaptchaOnPage(landed.body) ||
                    ZfAuthParser.looksLikeCaptchaError(hint)

                if (pageNeedsCaptcha) {
                    val freshCsrf = ZfAuthParser.extractCsrfToken(landed.body) ?: session.csrf
                    val freshKey = fetchPublicKey(ua, client)
                        ?: ZfAuthParser.PublicKeyPayload(session.modulus, session.exponent)
                    val refreshed = PendingLogin(freshCsrf, freshKey.modulus, freshKey.exponent, jar, opGen, compatibility)
                    if (!setPendingIfCurrent(refreshed, opGen)) {
                        return@withLock ZfLoginOutcome.Error("登录会话已被新的操作取代，请重试。")
                    }
                    val img = downloadKaptcha(ua, client)
                    if (img != null && img.isNotEmpty() && generation == opGen) {
                        return@withLock ZfLoginOutcome.CaptchaRequired(
                            message = hint?.takeIf { it.isNotBlank() } ?: "请输入正方教务图形验证码",
                            captchaBytes = img,
                        )
                    }
                }

                clearPendingIfSame(opGen)
                jar.clear()
                when {
                    ZfAuthParser.looksLikeCredentialError(hint) ->
                        ZfLoginOutcome.BadCredentials(hint ?: "教务学号或密码错误，请核对后再试")

                    !hint.isNullOrBlank() ->
                        ZfLoginOutcome.Error("教务提示：$hint")

                    else ->
                        ZfLoginOutcome.Error("正方教务直登未完成（HTTP ${landed.code}），请稍后重试。")
                }
            } catch (e: IOException) {
                clearPendingIfSame(opGen)
                ZfLoginOutcome.Error("连接正方教务失败：${TransportFailure.userReason(e)}")
            }
        }
    }

    private fun clearPendingIfSame(opGen: Long) {
        synchronized(stateLock) {
            if (generation == opGen) pendingLogin = null
        }
    }

    private sealed interface PrepOutcome {
        data object AlreadySignedIn : PrepOutcome
        data class Ready(val pending: PendingLogin) : PrepOutcome
        data class NeedsCaptcha(val pending: PendingLogin, val captchaBytes: ByteArray) : PrepOutcome
        data class Failed(val reason: String) : PrepOutcome
    }

    private fun prepareSession(ua: String, jar: MemoryCookieJar, compatibility: Boolean): PrepOutcome {
        val client = clientFor(jar, compatibility)
        val opGen = generation
        val step1 = executeAndFollow(
            client,
            Request.Builder()
                .url(SchoolConfig.ZF_LOGIN_URL)
                .header("User-Agent", ua)
                .header("Accept", ACCEPT_HTML)
                .get()
                .build(),
            ua = ua,
        )
        if (step1.code in 200..299 && ZfAuthParser.isAuthenticatedLanding(step1.finalUrl, step1.body)) {
            return PrepOutcome.AlreadySignedIn
        }
        val csrf = ZfAuthParser.extractCsrfToken(step1.body)
            ?: return PrepOutcome.Failed("未能在教务登录页读取安全令牌，请稍后重试。")
        val key = fetchPublicKey(ua, client)
            ?: return PrepOutcome.Failed("未能读取教务加密公钥，请稍后重试。")
        val pending = PendingLogin(csrf, key.modulus, key.exponent, jar, opGen, compatibility)
        if (ZfAuthParser.requiresCaptchaOnPage(step1.body)) {
            val img = downloadKaptcha(ua, client)
            if (img != null && img.isNotEmpty()) {
                return PrepOutcome.NeedsCaptcha(pending, img)
            }
        }
        return PrepOutcome.Ready(pending)
    }

    private fun fetchPublicKey(ua: String, client: OkHttpClient): ZfAuthParser.PublicKeyPayload? {
        val pkUrl = "${SchoolConfig.ZF_BASE}${SchoolConfig.ZF_PUBLIC_KEY_PATH}?time=${System.currentTimeMillis()}"
        val pkJson = client.newCall(
            Request.Builder()
                .url(pkUrl)
                .header("User-Agent", ua)
                .header("Referer", SchoolConfig.ZF_LOGIN_URL)
                .header("X-Requested-With", "XMLHttpRequest")
                .get()
                .build(),
        ).execute().use { it.body?.string().orEmpty() }
        return ZfAuthParser.parsePublicKey(pkJson)
    }

    private fun downloadKaptcha(ua: String, client: OkHttpClient): ByteArray? = runCatching {
        client.newCall(
            Request.Builder()
                .url("${SchoolConfig.ZF_BASE}/kaptcha?time=${System.currentTimeMillis()}")
                .header("User-Agent", ua)
                .header("Referer", SchoolConfig.ZF_LOGIN_URL)
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .get()
                .build(),
        ).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.bytes()?.takeIf { it.isNotEmpty() } else null
        }
    }.getOrNull()

    private data class FollowResult(
        val code: Int,
        val finalUrl: String,
        val body: String,
    )

    /**
     * 逐跳跟随 3xx 重定向，完整兼容正方 V9 `POST login -> 302 login_slogin(发新JSESSIONID) -> 302 index_initMenu -> 200` 两阶段跳转。
     */
    private fun executeAndFollow(client: OkHttpClient, initial: Request, ua: String, maxHops: Int = 6): FollowResult {
        var req = initial
        var code = 0
        var finalUrl = initial.url.toString()
        var body = ""
        for (hop in 0..maxHops) {
            var nextLocation: String? = null
            client.newCall(req).execute().use { resp ->
                code = resp.code
                finalUrl = resp.request.url.toString()
                nextLocation = resp.header("Location")
                body = if (code in 300..399 && !nextLocation.isNullOrBlank()) "" else resp.body?.string().orEmpty()
            }
            if (code !in 300..399 || nextLocation.isNullOrBlank() || hop == maxHops) {
                break
            }
            val nextUrl = finalUrl.toHttpUrl().resolve(nextLocation.orEmpty()) ?: throw IOException("无效教务跳转")
            if (!canFollowLoginRedirect(initial.url, finalUrl.toHttpUrl(), nextUrl)) {
                throw IOException("教务跳转不在安全域名内")
            }
            req = Request.Builder()
                .url(nextUrl)
                .header("User-Agent", ua)
                .header("Referer", SchoolConfig.ZF_SECURE_ORIGIN)
                .header("Accept", ACCEPT_HTML)
                .get()
                .build()
        }
        return FollowResult(code = code, finalUrl = finalUrl, body = body)
    }

    companion object {
        internal fun canFollowLoginRedirect(initial: okhttp3.HttpUrl, current: okhttp3.HttpUrl, next: okhttp3.HttpUrl): Boolean =
            current.host == initial.host && next.host == initial.host && next.scheme == current.scheme &&
                next.port == current.port && next.username.isEmpty() && next.password.isEmpty()

        private const val ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    }
}
