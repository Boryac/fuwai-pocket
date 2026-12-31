package com.japt.pocket.v2.data.portal

import android.util.Log
import com.japt.pocket.v2.BuildConfig
import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.network.MemoryCookieJar
import com.japt.pocket.v2.core.network.NetworkClientFactory
import com.japt.pocket.v2.core.network.PortalCookies
import com.japt.pocket.v2.core.network.PortalHttp
import com.japt.pocket.v2.core.network.PortalProbeHttp
import com.japt.pocket.v2.core.network.PortalWire
import com.japt.pocket.v2.core.network.TransportFailure
import com.japt.pocket.v2.core.network.AppUserAgent
import com.japt.pocket.v2.core.network.awaitPortalResult
import com.japt.pocket.v2.core.network.networkErrorOf
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.domain.auth.appendCasTicket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PortalClient @Inject constructor(
    @PortalHttp private val http: OkHttpClient,
    @PortalProbeHttp private val probeHttp: OkHttpClient,
    private val auth: AuthSessionController,
    @PortalCookies private val cookieJar: MemoryCookieJar,
    private val uaHolder: AppUserAgent,
    private val json: Json,
) {
    data class Envelope(
        val success: Boolean,
        val message: String,
        val statusCode: Int?,
        val data: JsonElement?,
        val httpCode: Int = 200,
    )

    private val boundedHttp by lazy { http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build() }
    private val boundedProbeHttp by lazy { probeHttp.newBuilder().callTimeout(12, TimeUnit.SECONDS).build() }
    private val bootstrapMutex = Mutex()
    // 门户使用服务端轮换的 customsid：每个响应都会下发新值并使旧值失效。
    // 并发请求会用同一个旧 Cookie 发出，先返回者轮换后其余请求便随机 401/500，因此同一门户会话串行执行。
    private val requestMutex = Mutex()

    @Volatile private var bootstrapped = false
    @Volatile private var syncedCasVersion = -1L
    @Volatile private var tokenId: String? = null
    @Volatile private var userId: String? = null
    @Volatile private var orgId: String? = null

    fun resetSession() {
        runCatching { cookieJar.clear() }
        bootstrapped = false
        syncedCasVersion = -1L
        tokenId = null
        userId = null
        orgId = null
    }

    suspend fun get(path: String, params: Map<String, String> = emptyMap()): Envelope =
        requestMutex.withLock {
            // Deadline starts only after acquiring the serial portal session; queued sources do not consume it.
            withTimeoutOrNull(12_000L) {
                guarded(path, PortalRequestKind.Read) {
                    ensureBootstrap(force = false)
                    val first = getOnce(path, params)
                    if (first.statusCode != RELOGIN_CODE) return@guarded first
                    ensureBootstrap(force = true)
                    getOnce(path, params)
                }
            } ?: throw AppError.Network("门户请求超时，请稍后重试")
        }

    /**
     * JSON POST 默认按“可能产生副作用的写”处理：传输异常不重发，收到重登码也不自动重建会话重放请求体。
     * 仅当接口语义确为只读查询（如 query 或 get 前缀）时，调用方才能显式改用 [postQuery]。
     */
    suspend fun post(path: String, bodyJson: String = "{}"): Envelope =
        executePost(path, bodyJson, PortalRequestKind.WritePost)

    /** 以 POST 发送但服务端语义为幂等只读查询；允许在传输失败或重登后自动重放。 */
    suspend fun postQuery(path: String, bodyJson: String = "{}"): Envelope =
        executePost(path, bodyJson, PortalRequestKind.IdempotentQueryPost)

    private suspend fun executePost(path: String, bodyJson: String, kind: PortalRequestKind): Envelope =
        requestMutex.withLock { guarded(path, kind) {
            ensureBootstrap(force = false)
            val first = postJsonOnce(path, bodyJson)
            if (first.statusCode != RELOGIN_CODE) return@guarded first
            if (!PortalReplayPolicy.canReplayAfterRelogin(kind)) return@guarded first
            ensureBootstrap(force = true)
            postJsonOnce(path, bodyJson)
        } }

    private suspend fun <T> guarded(path: String, kind: PortalRequestKind, block: suspend () -> T): T {
        // 记录发起请求时的 CAS 账号代次：退出/换号后在途请求不得把旧账号结果交给调用方，
        // 也不得在重试时清掉新账号刚建立的 Cookie 会话。
        val startEpoch = auth.currentCasAccountEpoch()
        fun ensureSameEpoch() {
            if (!PortalOverviewPolicy.isSameAccountEpoch(startEpoch, auth.currentCasAccountEpoch())) {
                portalAccountChanged()
            }
        }
        try {
            val result = block()
            ensureSameEpoch()
            return result
        } catch (e: AppError) {
            ensureSameEpoch()
            throw e
        } catch (e: IOException) {
            ensureSameEpoch()
            if (!PortalReplayPolicy.canReplayAfterTransportFailure(kind) || !TransportFailure.isTransient(e)) {
                throw networkErrorOf("智慧门户 $path", e)
            }
            ensureSameEpoch()
            resetSession()
            ensureSameEpoch()
            return try {
                val retried = block()
                ensureSameEpoch()
                retried
            } catch (e2: AppError) {
                ensureSameEpoch()
                throw e2
            } catch (e2: IOException) {
                ensureSameEpoch()
                throw networkErrorOf("智慧门户 $path", e2, "自动重建门户会话重试仍失败")
            }
        }
    }

    private suspend fun ensureBootstrap(force: Boolean) {
        val currentVersion = auth.casSessionVersion.value
        if (bootstrapped && !force && syncedCasVersion == currentVersion) return
        bootstrapMutex.withLock {
            val latestVersion = auth.casSessionVersion.value
            if (bootstrapped && !force && syncedCasVersion == latestVersion) return
            withContext(Dispatchers.IO) {
                if (auth.hasFuistSession()) {
                    tokenId = null
                    fun hasPortalSessionCookie(): Boolean = if (auth.hasPortalOnlySession()) {
                        com.japt.pocket.v2.data.auth.FuistCasClient.hasVerifiedPortalCookie(cookieJar)
                    } else cookieJar.hasCookiesFor(SchoolConfig.PORTAL_HOST)
                    if (force || !hasPortalSessionCookie()) {
                        if (auth.trySilentReloginCas() && hasPortalSessionCookie()) {
                            syncedCasVersion = auth.casSessionVersion.value
                            bootstrapped = true
                            return@withContext
                        }
                        if (auth.hasPortalOnlySession()) {
                            throw AppError.ReLoginRequired("门户会话已失效，请重新登录统一认证")
                        }
                        val service = SchoolConfig.CAS_PORTAL_SERVICE
                        val ticket = auth.requireServiceTicket(service)
                        val response = probeOnce(appendCasTicket(service, ticket))
                        if (response.code !in 200..303 || !cookieJar.hasCookiesFor(SchoolConfig.PORTAL_HOST)) {
                            throw AppError.ReLoginRequired("门户会话未建立，请重新登录")
                        }
                    }
                    syncedCasVersion = latestVersion
                    bootstrapped = true
                    return@withContext
                }
                if (SchoolConfig.PORTAL_HOST == "cas.fzfu.edu.cn") {
                    throw AppError.ReLoginRequired("请重新登录福外统一身份认证")
                }
                if (force || syncedCasVersion != latestVersion) resetSession()
                val probe = probeOnce(SchoolConfig.PORTAL_SSO_URL)
                if (PortalWire.looksLikeCasLogin(probe.location)) {
                    val service = PortalWire.casServiceFrom(probe.location) ?: SchoolConfig.CAS_PORTAL_SERVICE
                    val st = auth.requireServiceTicket(service)
                    val landed = navigate(appendCasTicket(service, st))
                    if (PortalWire.looksLikeCasLogin(landed.finalUrl)) {
                        throw AppError.ReLoginRequired("门户未接受统一认证票据，请重新登录统一身份认证")
                    }
                }

                val userInfo = fetchUserInfo(authorization = null)
                if (userInfo != null) {
                    applyUserInfo(userInfo, fallbackToken = null, version = latestVersion)
                    return@withContext
                }

                val gatewayToken = tryGatewayToken()
                if (gatewayToken != null) {
                    val retry = fetchUserInfo(authorization = gatewayToken)
                    if (retry != null) {
                        applyUserInfo(retry, fallbackToken = gatewayToken, version = latestVersion)
                        return@withContext
                    }
                }
                throw AppError.ReLoginRequired("门户会话已失效，请重新登录统一身份认证")
            }
        }
    }

    private suspend fun fetchUserInfo(authorization: String?): JsonElement? {
        val headers = buildMap {
            put("gatewayAppId", GATEWAY_APP_ID)
            if (!authorization.isNullOrBlank()) put("Authorization", authorization)
        }
        val env = postFormOnce("tryLoginUserInfo", headers = headers)
        return if (env.statusCode == RELOGIN_CODE) null else env.data
    }

    private fun applyUserInfo(login: JsonElement, fallbackToken: String?, version: Long) {
        tokenId = login.childString("tokenId") ?: fallbackToken ?: return
        userId = login.childString("userId").orEmpty()
        orgId = login.childString("orgId").orEmpty()
        syncedCasVersion = version
        bootstrapped = true
    }

    private suspend fun tryGatewayToken(): String? {
        val url = "${SchoolConfig.PORTAL_ORIGIN}/en-processing/login?gatewayAppId=$GATEWAY_APP_ID"
        val probe = runCatching {
            probeOnce(
                url = url,
                navigation = false,
                accept = ACCEPT_XHR,
                extraHeaders = mapOf("gatewayAppId" to GATEWAY_APP_ID),
            )
        }.getOrNull() ?: return null
        if (PortalWire.isGatewayRejection(probe.location)) return null
        return runCatching { parseEnvelope(probe.body).data?.childString("data") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private data class Probe(val code: Int, val location: String?, val body: String)
    private data class Nav(val code: Int, val finalUrl: String)

    private suspend fun probeOnce(
        url: String,
        navigation: Boolean = true,
        accept: String = ACCEPT_HTML,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Probe = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(requirePortalOrigin(url))
            .headers(browserHeaders(navigation, accept))
            .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
            .get()
            .build()
        boundedProbeHttp.newCall(request).awaitPortalResult { resp ->
            Probe(resp.code, resp.header("Location"), resp.body?.string().orEmpty())
        }
    }

    private suspend fun navigate(url: String): Nav = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(requirePortalOrigin(url))
            .headers(browserHeaders(navigation = true, accept = ACCEPT_HTML))
            .build()
        boundedHttp.newCall(request).awaitPortalResult { resp ->
            resp.body?.close()
            Nav(resp.code, resp.request.url.toString())
        }
    }

    private suspend fun getOnce(path: String, params: Map<String, String>): Envelope = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path, params))
            .headers(browserHeaders(navigation = false, accept = ACCEPT_XHR))
            .get()
            .build()
        boundedHttp.newCall(request).awaitPortalResult { resp ->
            val body = resp.body
            // Catalog payloads can contain icons and other large metadata we do not render.
            if (path.trimStart('/') in setOf("api/service/all", "api/application/applicationListByRoleAndMc", "api/service/getFwjsdx", "api/service/target", "api/commonInfo/menuByRole") &&
                body != null && (body.contentLength() > 4L * 1024 * 1024 || body.source().request(4L * 1024 * 1024 + 1))) {
                return@awaitPortalResult Envelope(false, "官方目录数据过大，请前往官网查看", null, null, resp.code)
            }
            val raw = body?.string().orEmpty()
            if (BuildConfig.DEBUG) {
                val endpoint = path.trimStart('/')
                val tag = when (endpoint) {
                    "api/tsg/library/details", "api/tsg/library/info" -> "FuistLibSchema"
                    "api/basic/info", "api/education/week", "api/yikat/info" -> "FuistPortalSchema"
                    else -> null
                }
                if (tag != null) {
                    val structure = runCatching { portalResponseShape(json.parseToJsonElement(raw)) }.getOrDefault("non-json")
                    Log.d(tag, "$endpoint http=${resp.code} $structure")
                }
            }
            if (resp.code == 203 || resp.code == 401 || resp.request.url.host == SchoolConfig.CAS_HOST) {
                return@awaitPortalResult Envelope(false, "门户会话过期", RELOGIN_CODE, null, resp.code)
            }
            if (!resp.isSuccessful) return@awaitPortalResult Envelope(false, "门户请求失败", resp.code, null, resp.code)
            parseEnvelope(raw).copy(httpCode = resp.code)
        }
    }

    private suspend fun postJsonOnce(path: String, bodyJson: String): Envelope = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path, emptyMap()))
            .headers(browserHeaders(navigation = false, accept = ACCEPT_XHR))
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .build()
        boundedHttp.newCall(request).awaitPortalResult { resp ->
            parseEnvelope(resp.body?.string().orEmpty()).copy(httpCode = resp.code)
        }
    }

    private suspend fun postFormOnce(
        path: String,
        headers: Map<String, String> = emptyMap(),
    ): Envelope = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path, emptyMap()))
            .headers(browserHeaders(navigation = false, accept = ACCEPT_XHR))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(FormBody.Builder().build())
            .build()
        boundedHttp.newCall(request).awaitPortalResult { resp ->
            parseEnvelope(resp.body?.string().orEmpty()).copy(httpCode = resp.code)
        }
    }

    private fun browserHeaders(navigation: Boolean, accept: String): Headers {
        val now = System.currentTimeMillis()
        return Headers.Builder()
            .add("User-Agent", uaHolder.resolveOrFallback())
            .add("Accept", accept)
            .add("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .add("Referer", SchoolConfig.PORTAL_HOME)
            .add("Upgrade-Insecure-Requests", "1")
            .add("Sec-Fetch-Dest", if (navigation) "document" else "empty")
            .add("Sec-Fetch-Mode", if (navigation) "navigate" else "cors")
            .add("Sec-Fetch-Site", if (navigation) "none" else "same-origin")
            .apply {
                if (!navigation) {
                    add("X-Requested-With", "XMLHttpRequest")
                    add("csrfTimestamp", now.toString())
                    add("csrfToken", csrfToken(now))
                }
                tokenId?.let {
                    add("Authorization", it)
                    add("loginUserId", userId.orEmpty())
                    add("loginUserName", userId.orEmpty())
                    add("loginUserOrgId", orgId.orEmpty())
                }
            }
            .build()
    }

    private fun requirePortalOrigin(raw: String): HttpUrl =
        raw.toHttpUrlOrNull()?.takeIf(NetworkClientFactory::isPortalHttpsOrigin)
            ?: throw AppError.NotConfigured("Untrusted portal destination")

    private fun buildUrl(path: String, params: Map<String, String>): HttpUrl {
        val origin = SchoolConfig.PORTAL_ORIGIN.trim()
        if (origin.isBlank()) {
            throw AppError.Server(503, "智慧门户地址尚未配置")
        }
        val base = requirePortalOrigin(origin)
        val builder = base.newBuilder()
            .addPathSegments(path.trimStart('/'))
        params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        builder.addQueryParameter("_t", (System.currentTimeMillis() / 1000).toString())
        return builder.build()
    }

    private fun parseEnvelope(body: String): Envelope = parsePortalEnvelope(json, body)

    companion object {
        const val RELOGIN_CODE = 302
        const val GATEWAY_APP_ID = "ly-upp"
        private const val GATEWAY_KEY = "lianyi2019"
        private const val ACCEPT_XHR = "application/json, text/plain, */*"
        private const val ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun csrfToken(nowMs: Long = System.currentTimeMillis()): String {
            val digest = MessageDigest.getInstance("MD5")
                .digest("timestamp=$nowMs,key=$GATEWAY_KEY".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

private fun JsonElement.childString(key: String): String? = when (this) {
    is JsonPrimitive -> contentOrNull
    is JsonObject -> {
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (this[key] as? JsonObject)?.childString(key)
            ?: (this[key] as? JsonArray)?.firstNotNullOfOrNull { it.childString(key) }
    }
    is JsonArray -> firstNotNullOfOrNull { it.childString(key) }
}

internal fun parsePortalEnvelope(json: Json, body: String): PortalClient.Envelope {
    if (body.trimStart().startsWith("<")) {
        throw AppError.Server(200, "门户返回网页而非接口数据，请检查登录状态")
    }
    val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        ?: return PortalClient.Envelope(false, "门户返回无法识别的数据", null, null)
    val data = root["data"]?.takeUnless { it is JsonNull }
    if ("error_code" in root) {
        val code = (root["error_code"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        return when (code) {
            0 -> PortalClient.Envelope(data != null, "", 0, data)
            -4 -> PortalClient.Envelope(false, "门户会话已失效", PortalClient.RELOGIN_CODE, null)
            else -> PortalClient.Envelope(false, "门户接口返回错误", code, null)
        }
    }
    val meta = root["meta"] as? JsonObject
    val success = (meta?.get("success") as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() == true
    val message = (meta?.get("message") as? JsonPrimitive)?.contentOrNull.orEmpty()
    val statusCode = (meta?.get("statusCode") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    return PortalClient.Envelope(success && data != null, message, statusCode, data)
}

/** Bounded debug-only schema representation; never renders scalar values or raw response text. */
internal fun portalResponseShape(value: JsonElement): String {
    val knownKeys = setOf(
        "meta", "success", "message", "statusCode", "error_code", "code", "data", "rows", "list", "items", "records",
        "count", "total", "num", "week", "currentWeek", "zc", "dqzc", "name", "xm", "realName", "userName", "nickName",
        "dwmc", "deptName", "department", "bmmc", "jsmc", "roleName", "sf", "userType", "xh", "studentNo", "studentNumber",
        "userId", "loginUserId", "gh", "zjh",
        "weekNum", "lb", "nc", "xymc", "jsdm", "username", "yhm", "main", "cdfgdz", "cdid", "sfsy", "sfdlxs", "mc", "id", "zt", "totalCount", "taskid",
        "historyBooksNumber", "extendedNumber", "borrowBooksNumber", "expiredNumber", "borrowCount", "zh",
        "title", "bookName", "bookTitle", "author", "isbn", "sm", "tsmc", "borrowDate", "returnDate", "dueDate",
        "balance", "ye", "kye", "JYYE", "amount", "cardNo", "cardNumber", "transactionTime", "transactionType",
    )
    return com.japt.pocket.v2.core.diagnostics.redactedJsonShape(value, knownKeys)
}
