package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.diagnostics.AppDiagnosticLog
import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.json.AppJson
import com.japt.pocket.v2.core.network.AppUserAgent
import com.japt.pocket.v2.core.network.NetworkClientFactory
import com.japt.pocket.v2.core.network.ZfHttp
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.auth.ZfAuthParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import okhttp3.FormBody
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZfClient @Inject constructor(
    @ZfHttp private val http: OkHttpClient,
    private val authSession: AuthSessionController,
    private val uaHolder: AppUserAgent,
) {
    /** 已完成探活/请求验证的会话版本；-1 表示尚未确认。 */
    @Volatile
    private var syncedZfVersion = -1L

    private fun sessionClient(): OkHttpClient {
        val jar = authSession.authorizedZfCookies() ?: return http
        check(com.japt.pocket.v2.BuildConfig.DEBUG)
        val builder = http.newBuilder().cookieJar(jar).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        builder.interceptors().clear()
        // The explicitly authorised debug transport has its own exact-origin/path guard and no redirects.
        builder.networkInterceptors().removeAll { it is NetworkClientFactory.ZfSecureOriginInterceptor }
        builder.addInterceptor { chain -> jar.bindRequestGeneration { chain.proceed(chain.request()) } }
        return builder.addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (authSession.authorizedZfCookies() !== jar || !url.isHttps || url.host != "jw.fzfu.edu.cn" ||
                url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                !url.encodedPath.startsWith("/jwglxt/") || url.queryParameter("ticket") != null) {
                throw IOException("教务会话或请求地址已变化")
            }
            val outgoing = request.newBuilder().url(url.newBuilder().scheme("http").port(80).build())
            request.header("Referer")?.let { outgoing.header("Referer", it.replaceFirst("https:", "http:")) }
            if (request.header("Origin") != null) outgoing.header("Origin", SchoolConfig.ZF_ORIGIN)
            chain.proceed(outgoing.build())
        }.build()
    }

    fun resetSessionFlag() {
        syncedZfVersion = -1L
    }

    suspend fun fetchKb(xnm: String, xqm: String): String =
        postWithSessionRetry(
            endpoint = SchoolConfig.ZF_KB_PATH,
            gnmkdm = SchoolConfig.ZF_KB_GNMKDM,
            referer = SchoolConfig.ZF_SCHEDULE_URL,
            fields = linkedMapOf(
                "xnm" to xnm,
                "xqm" to xqm,
                "gnmkdm" to SchoolConfig.ZF_KB_GNMKDM,
            ),
        )

    suspend fun fetchFreeRooms(
        xnm: String,
        xqm: String,
        zc: String,
        xqj: String,
        jcdm: String,
        jxl: String = "",
        xqhId: String = "",
    ): String {
        if (!xnm.matches(Regex("[0-9]{4}")) || xqm !in setOf("3", "12", "16")) {
            throw AppError.Parse("学校当前学期尚未确认")
        }
        val weekInt = zc.toIntOrNull()?.takeIf { it in 1..30 }
            ?: throw AppError.Parse("查询周次无效")
        if (xqj.toIntOrNull()?.let { it in 1..7 } != true) throw AppError.Parse("查询星期无效")
        val sectionInts = jcdm.split(',').map {
            it.trim().toIntOrNull()?.takeIf { section -> section in 1..20 }
                ?: throw AppError.Parse("查询节次无效")
        }
        val zcdMask = (1L shl (weekInt - 1)).toString()
        val jcdMask = sectionInts.distinct().sumOf { 1L shl (it - 1) }.toString()

        val modernFields = linkedMapOf(
            "fwzt" to "cx",
            "xqh_id" to xqhId,
            "xnm" to xnm,
            "xqm" to xqm,
            "cdlb_id" to "",
            "cdejlb_id" to "",
            "qszws" to "",
            "jszws" to "",
            "cdmc" to "",
            "lh" to jxl,
            "jyfs" to "0",
            "cdjylx" to "",
            "sfbhkc" to "",
            "zcd" to zcdMask,
            "xqj" to xqj,
            "jcd" to jcdMask,
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to "300",
            "queryModel.currentPage" to "1",
            "queryModel.sortName" to "cdbh",
            "queryModel.sortOrder" to "asc",
            "time" to "0",
            "gnmkdm" to SchoolConfig.ZF_FREE_ROOM_GNMKDM,
        )
        val epoch = authSession.zfAccountEpoch.value
        return collectRoomPages { page ->
            if (authSession.zfAccountEpoch.value != epoch) throw AppError.ReLoginRequired("教务账号已切换")
            val raw = postWithSessionRetry(
                endpoint = SchoolConfig.ZF_FREE_ROOM_PATH,
                gnmkdm = SchoolConfig.ZF_FREE_ROOM_GNMKDM,
                referer = SchoolConfig.ZF_FREE_ROOM_URL,
                fields = modernFields + ("queryModel.currentPage" to page.toString()),
                extraQuery = "doType=query",
            )
            if (authSession.zfAccountEpoch.value != epoch) throw AppError.ReLoginRequired("教务账号已切换")
            validateRowsJson(raw, "空闲教室")
        }
    }

    suspend fun fetchGrades(xnm: String, xqm: String): String {
        val showCount = if (xnm.isBlank() && xqm.isBlank()) "500" else "100"
        val fields = linkedMapOf(
            "xnm" to xnm,
            "xqm" to xqm,
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to showCount,
            "queryModel.currentPage" to "1",
            "queryModel.sortName" to "",
            "queryModel.sortOrder" to "asc",
            "time" to "0",
            "gnmkdm" to SchoolConfig.ZF_GRADE_GNMKDM,
        )
        val raw = postWithSessionRetry(
            endpoint = SchoolConfig.ZF_GRADE_PATH,
            gnmkdm = SchoolConfig.ZF_GRADE_GNMKDM,
            referer = SchoolConfig.ZF_GRADE_URL,
            fields = fields,
            extraQuery = "doType=query",
        )
        return validateRowsJson(raw, "成绩")
    }

    suspend fun fetchExams(xnm: String, xqm: String): String {
        val fields = linkedMapOf(
            "xnm" to xnm,
            "xqm" to xqm,
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to "100",
            "queryModel.currentPage" to "1",
            "queryModel.sortName" to "",
            "queryModel.sortOrder" to "asc",
            "time" to "0",
            "gnmkdm" to SchoolConfig.ZF_EXAM_GNMKDM,
        )
        val raw = postWithSessionRetry(
            endpoint = SchoolConfig.ZF_EXAM_PATH,
            gnmkdm = SchoolConfig.ZF_EXAM_GNMKDM,
            referer = SchoolConfig.ZF_EXAM_URL,
            fields = fields,
            extraQuery = "doType=query",
        )
        return validateRowsJson(raw, "考试")
    }

    /** Read the authenticated exam page itself; do not use a ticket-bearing link or infer term from local state. */
    suspend fun fetchExamActiveTerm(): Pair<String, String>? {
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_EXAM_URL, probeUrl = SchoolConfig.ZF_HOME_URL)
        html?.let(ZfExamParser::parseSelectedExamTerm)?.let { return it }
        // 部分考试页面不指定默认学期，只采用同一教务会话中课表页明确选中的学期。
        val schedule = fetchAuthorizedPageHtml(SchoolConfig.ZF_SCHEDULE_URL) ?: return null
        return ZfExamParser.parseSelectedExamTerm(schedule)
    }

    suspend fun fetchGradePageHtml(): String? = fetchAuthorizedPageHtml(SchoolConfig.ZF_GRADE_URL)

    /** 从正方课表入口页解析学校当前默认选中的学年/学期（如 2026 / 3）。 */
    suspend fun fetchActiveTerm(): Pair<String, String>? {
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_SCHEDULE_URL) ?: return null
        return ZfAcademicParser.parseSelectedTermFromHtml(html)
    }

    /** 直连正方 `Y210501` 校历查询页，获取真实开学日期、结课日期、总周数与上课日清单。 */
    suspend fun fetchOfficialCalendar(xnm: String = "", xqm: String = ""): ZfCalendarInfo? {
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_CALENDAR_URL) ?: return null
        return ZfAcademicParser.parseCalendarHtml(html, xnm, xqm)
    }

    /** 直连正方 `N100801` 个人信息页，仅提取公开学业档案（学院/专业/班级/年级/学籍状态）。 */
    suspend fun fetchStudentProfile(): ZfStudentProfile? {
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_PROFILE_URL) ?: return null
        return ZfAcademicParser.parseStudentProfileHtml(html)
    }

    /** 从正方 `N2155` 空闲教室页解析学校真实校区与 25 栋楼宇代码清单。 */
    suspend fun fetchRoomFilterOptions(): ZfRoomFilterOptions {
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_FREE_ROOM_URL)
            ?: throw AppError.Parse("学校教室筛选页暂不可用")
        return ZfAcademicParser.parseRoomOptionsHtml(html)
    }

    /** 读取官方教室预约申请表（N211205）中的当前学期、校区、申请人及表单默认值；结果仅驻留内存。 */
    suspend fun fetchClassroomBookingContext(): ZfClassroomBookingContext {
        if (!FreeRoomRepository.BOOKING_VERIFIED_FOR_SCHOOL) throw AppError.Business("学校学生教室预约权限尚未确认")
        val html = fetchAuthorizedPageHtml(SchoolConfig.ZF_CLASSROOM_BOOKING_URL)
            ?: throw AppError.Parse("无法读取教室预约页，请重新连接教务系统后再试")
        return ZfClassroomBookingParser.parseContext(html)
            ?: throw AppError.Parse("教室预约页格式异常，无法确认预约所需的账号信息")
    }

    /**
     * 在用户核对并点击确认后提交一次场地预约申请。
     * 与官方 `yyCd(1)` 相同走 `/cdjy/cdjy_tjKxcd.html`，不做自动重放，避免重复提交申请。
     */
    suspend fun submitClassroomBooking(
        context: ZfClassroomBookingContext,
        request: ZfClassroomBookingRequest,
    ): String {
        if (!FreeRoomRepository.BOOKING_VERIFIED_FOR_SCHOOL) throw AppError.Business("学校学生教室预约权限尚未确认")
        val fields = try {
            ZfClassroomBookingParser.buildSubmitFields(context, request)
        } catch (e: IllegalArgumentException) {
            throw AppError.Parse(e.message ?: "预约信息不完整")
        }
        // 先确保会话可用（只探活，不发预约表单），再只发送一次非幂等 POST。
        val requestVersion = ensureSession(force = false, probeUrl = SchoolConfig.ZF_CLASSROOM_BOOKING_URL)
        val (code, raw) = try {
            postForm(
                endpoint = SchoolConfig.ZF_CLASSROOM_BOOKING_SUBMIT_PATH,
                gnmkdm = SchoolConfig.ZF_CLASSROOM_BOOKING_GNMKDM,
                referer = SchoolConfig.ZF_CLASSROOM_BOOKING_URL,
                fields = fields,
                asMultipart = true,
            )
        } catch (e: AppError.Network) {
            // 连接中断时请求可能已经被学校受理；不得自动重放，也不能把超时/断线说成预约失败。
            throw AppError.OutcomeUnknown(
                "预约请求可能已送达学校，但尚未收到确认结果。请先到教务系统“场地预约”记录中核实是否已受理，切勿重复提交。",
                e,
            )
        }
        if (code == 910) {
            throw AppError.Business("学校教务系统未开放教室预约权限")
        }
        if (isSessionReject(code, raw)) {
            // 明确的登录拒绝没有形成预约，但也不能用旧表单静默续签后重放；让用户重新登录并确认后手动再发。
            authSession.markZfSessionLost(requestVersion)
            throw AppError.ReLoginRequired("教务登录状态已失效，本次预约未提交；请重新连接后核对信息再提交")
        }
        if (code !in 200..299) {
            if (ZfClassroomBookingParser.classifyResponse(raw) == ZfBookingOutcome.REJECTED) {
                throw AppError.Business(ZfClassroomBookingParser.responseMessage(raw))
            }
            throw AppError.OutcomeUnknown(
                "学校服务尚未给出明确的预约结果（HTTP $code）。请先到教务系统预约记录中核实，切勿重复提交。",
            )
        }
        authSession.markZfSessionAlive(requestVersion)
        return when (ZfClassroomBookingParser.classifyResponse(raw)) {
            ZfBookingOutcome.ACCEPTED -> ZfClassroomBookingParser.responseMessage(raw)
            ZfBookingOutcome.REJECTED -> throw AppError.Business(ZfClassroomBookingParser.responseMessage(raw))
            ZfBookingOutcome.UNKNOWN -> throw AppError.OutcomeUnknown(
                "学校尚未返回可确认的预约回执，申请可能已被受理。请先到教务系统预约记录中核实，切勿重复提交。",
            )
        }
    }

    /** 直连正方 `N255010` 选课名单 JSON 接口，返回本学期全部已选课程、学分、教师与教学班。 */
    suspend fun fetchEnrolledCourses(xnm: String, xqm: String): List<ZfEnrolledCourse> {
        val fields = linkedMapOf(
            "xnm" to xnm,
            "xqm" to xqm,
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to "100",
            "queryModel.currentPage" to "1",
            "queryModel.sortName" to "",
            "queryModel.sortOrder" to "asc",
            "time" to "0",
            "gnmkdm" to SchoolConfig.ZF_ENROLLED_GNMKDM,
        )
        val raw = postWithSessionRetry(
            endpoint = SchoolConfig.ZF_ENROLLED_PATH,
            gnmkdm = SchoolConfig.ZF_ENROLLED_GNMKDM,
            referer = SchoolConfig.ZF_ENROLLED_URL,
            fields = fields,
            extraQuery = "doType=query",
        )
        return ZfAcademicParser.parseEnrolledCoursesJson(validateRowsJson(raw, "选课名单"))
    }

    /** 直连正方 `N401605` 学生评教 JSON 接口，检查待评教任务数。 */
    suspend fun fetchEvalPendingCount(): Int {
        val fields = linkedMapOf(
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to "50",
            "queryModel.currentPage" to "1",
            "gnmkdm" to SchoolConfig.ZF_EVAL_GNMKDM,
        )
        val raw = postWithSessionRetry(
            endpoint = SchoolConfig.ZF_EVAL_PATH,
            gnmkdm = SchoolConfig.ZF_EVAL_GNMKDM,
            referer = SchoolConfig.ZF_EVAL_URL,
            fields = fields,
            extraQuery = "doType=query",
        )
        return ZfAcademicParser.parseEvalPendingCount(validateRowsJson(raw, "评教任务"))
    }

    /** 直连正方 `N105505` 学业预警 JSON 接口。 */
    suspend fun fetchAcademicWarnings(): List<String> {
        val fields = linkedMapOf(
            "xnm" to "",
            "xqm" to "",
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to "50",
            "queryModel.currentPage" to "1",
            "gnmkdm" to SchoolConfig.ZF_WARNING_GNMKDM,
        )
        val raw = postWithSessionRetry(
            endpoint = SchoolConfig.ZF_WARNING_PATH,
            gnmkdm = SchoolConfig.ZF_WARNING_GNMKDM,
            referer = SchoolConfig.ZF_WARNING_URL,
            fields = fields,
            extraQuery = "doType=query",
        )
        validateRowsJson(raw, "学业预警")
        return ZfAcademicParser.parseAcademicWarnings(raw)
    }

    /**
     * 校验正方 JSON 信封与行容器，避免把登录页/网关错误页/业务失败的空响应误当成“无数据”。
     * 放行三类合法正方响应：含已知行容器数组、含已识别正方业务行对象、或显式 `total=0` 的分页空结果。
     */
    internal fun validateRowsJson(raw: String, label: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw AppError.Parse("$label 接口返回空响应")
        val root = runCatching { AppJson.Lenient.parseToJsonElement(trimmed) }.getOrElse {
            throw AppError.Parse("$label 接口返回了无法解析的数据", it)
        }
        if (root is JsonNull) throw AppError.Parse("$label 接口返回空数据")
        val hasRows = ZfResponseChecks.hasAnyArray(root) || ZfResponseChecks.hasRecognizedDomainRow(root)
        ZfResponseChecks.businessFailure(root, hasRows)?.let { msg ->
            if (ZfResponseChecks.isPermissionDeniedMessage(msg)) {
                throw AppError.Business("学校教务系统当前未开放${label}查询权限（$msg）")
            }
            throw AppError.Business(msg)
        }
        if (!hasRows && !ZfResponseChecks.totalIsZero(root)) {
            val detail = zfResponseDiagnosticShape(root)
            AppDiagnosticLog.warn("ZfClient", "$label 响应缺少数据行容器 $detail")
            throw AppError.Parse("$label 接口响应缺少数据行容器")
        }
        return raw
    }

    /** 直连正方 `N305005` 成绩明细接口（查询单科平时/期中/期末/实验占比明细）。 */
    suspend fun fetchGradeComponentDetail(xnm: String, xqm: String, jxbId: String): String? {
        if (jxbId.isBlank()) return null
        return runCatching {
            postWithSessionRetry(
                endpoint = "/cjcx/cjcx_cxCjxqGjh.html",
                gnmkdm = SchoolConfig.ZF_GRADE_GNMKDM,
                referer = SchoolConfig.ZF_GRADE_URL,
                fields = linkedMapOf(
                    "xnm" to xnm,
                    "xqm" to xqm,
                    "jxb_id" to jxbId,
                    "gnmkdm" to SchoolConfig.ZF_GRADE_GNMKDM,
                ),
            )
        }.getOrNull()
    }

    private suspend fun fetchAuthorizedPageHtml(
        url: String,
        probeUrl: String = SchoolConfig.ZF_SCHEDULE_URL,
    ): String? {
        requireHttpsZfUrl(url)
        // Probe a known authenticated page first, not an optional module that may deny access.
        val version = ensureSession(force = false, probeUrl = probeUrl)
        return withContext(Dispatchers.IO) {
            try {
                sessionClient().newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", uaHolder.resolveOrFallback())
                        .header("Referer", SchoolConfig.ZF_HOME_URL)
                        .get()
                        .build(),
                ).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    requireVersion(version)
                    val login = resp.requiresLogin(body)
                    if (login) {
                        authSession.markZfSessionLost(version)
                        throw AppError.ReLoginRequired("教务会话已失效，请重新连接")
                    }
                    if (resp.code == 403 || resp.code == 910) {
                        throw AppError.Business("学校暂未确认该教务功能的查询权限")
                    }
                    if (!resp.isSuccessful) throw AppError.Server(resp.code, "教务页面暂不可用")
                    if (body.isBlank()) throw AppError.Parse("教务页面返回空内容")
                    body
                }
            } catch (e: IOException) {
                throw AppError.Network("无法连接教务系统，请检查网络", e)
            }
        }
    }

    private suspend fun postWithSessionRetry(
        endpoint: String,
        gnmkdm: String,
        referer: String,
        fields: Map<String, String>,
        extraQuery: String = "",
        asMultipart: Boolean = false,
    ): String {
        val owner = authSession.currentZfAccountEpoch()
        suspend fun query(version: Long): Pair<Int, String> {
            requireOwner(owner)
            requireVersion(version)
            val response = postForm(endpoint, gnmkdm, referer, fields, extraQuery, asMultipart)
            requireOwner(owner)
            requireVersion(version)
            return response
        }
        val requestVersion = ensureSession(force = false, probeUrl = referer)
        val (code1, body1) = query(requestVersion)
        if (acceptQuery(code1, body1, requestVersion)) return body1

        // 只有明确登录拒绝才续签。权限不足和上游故障不得清除有效会话。
        authSession.trySilentReloginZf()
        requireOwner(owner)
        val retryVersion = ensureSession(force = true, probeUrl = referer, allowSilentRelogin = false)
        val (code2, body2) = query(retryVersion)
        if (acceptQuery(code2, body2, retryVersion)) return body2
        // 只清理本次请求观察到的那一代会话；若期间用户已重新登录，旧请求的 401 不得打断新会话。
        authSession.markZfSessionLost(retryVersion)
        throw AppError.ReLoginRequired("教务会话已失效（HTTP $code2），请重新连接教务系统")
    }

    private fun requireOwner(expected: Long) {
        if (authSession.currentZfAccountEpoch() != expected) throw AppError.Business("教务账号已切换，请重新查询")
    }

    private fun requireVersion(expected: Long) {
        if (authSession.zfSessionVersion.value != expected) throw AppError.Business("教务会话已变化，请重新查询")
    }

    private fun Response.requiresLogin(body: String): Boolean =
        loginRedirect() || code == 401 || code == 901 ||
            ((isSuccessful || code == 403) && ZfAuthParser.containsLoginForm(body))

    private fun Response.loginRedirect(): Boolean {
        val target = if (isRedirect) {
            val location = header("Location") ?: return false
            request.url.resolve(location) ?: return false
        } else request.url
        return (target.host == "jw.fzfu.edu.cn" && target.encodedPath.endsWith("/" + SchoolConfig.ZF_LOCAL_LOGIN_MARK)) ||
            (target.host == SchoolConfig.CAS_HOST && target.encodedPath == "/cas/login")
    }

    private fun acceptQuery(code: Int, body: String, version: Long): Boolean {
        if (isSessionReject(code, body)) return false
        if (code == 403 || code == 910) throw AppError.Server(code, "正方拒绝了本次查询，请在教务网页核对该功能")
        if (code !in 200..299) throw AppError.Server(code, "教务查询暂不可用")
        authSession.markZfSessionAlive(version)
        return true
    }

    internal fun isSessionReject(code: Int, body: String): Boolean {
        if (code == 901 || code == 401) return true
        if (code !in 200..299 && code != 403) return false
        val t = body.trimStart()
        if (t.isEmpty()) return false
        if (body.contains("lyuapServer/login", ignoreCase = true)) return true
        if (t.startsWith("<")) {
            val lower = t.take(1500).lowercase()
            return lower.contains("login_slogin") ||
                lower.contains("lyuapserver") ||
                lower.contains("用户登录") ||
                lower.contains("会话超时") ||
                lower.contains("登录超时") ||
                lower.contains("请重新登录") ||
                ZfAuthParser.containsLoginForm(t)
        }
        if (t.startsWith("{") && t.length <= 600) {
            val parsed = runCatching { AppJson.Lenient.parseToJsonElement(t) }.getOrNull()
            if (parsed != null && !ZfResponseChecks.hasRecognizedDomainRow(parsed)) {
                val lower = t.lowercase()
                if (lower.contains("会话超时") ||
                    lower.contains("登录超时") ||
                    lower.contains("会话已失效") ||
                    lower.contains("请重新登录") ||
                    lower.contains("login_slogin") ||
                    lower.contains("未登录")
                ) {
                    return true
                }
            }
        }
        return false
    }

    private suspend fun postForm(
        endpoint: String,
        gnmkdm: String,
        referer: String,
        fields: Map<String, String>,
        extraQuery: String = "",
        asMultipart: Boolean = false,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val prefix = if (extraQuery.isBlank()) "" else "$extraQuery&"
        val url = "${SchoolConfig.ZF_BASE}$endpoint?$prefix" + "gnmkdm=$gnmkdm"
        requireHttpsZfUrl(url)
        val form: RequestBody = if (asMultipart) {
            MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                fields.forEach { (k, v) -> addFormDataPart(k, v) }
            }.build()
        } else {
            FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        }
        try {
            sessionClient().newCall(
                Request.Builder()
                    .url(url)
                    .header("User-Agent", uaHolder.resolveOrFallback())
                    .header("Referer", referer)
                    .header("Origin", ZF_ORIGIN)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(form)
                    .build(),
            ).execute().use {
                val code = if (it.loginRedirect()) 401 else it.code
                code to it.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw AppError.Network("无法连接正方教务系统，请检查网络", e)
        }
    }

    private suspend fun ensureSession(
        force: Boolean,
        probeUrl: String = SchoolConfig.ZF_SCHEDULE_URL,
        allowSilentRelogin: Boolean = true,
    ): Long {
        val currentVersion = authSession.zfSessionVersion.value
        if (!force && syncedZfVersion == currentVersion) return currentVersion
        val owner = authSession.currentZfAccountEpoch()
        suspend fun probe(version: Long): Long? {
            requireOwner(owner)
            val authenticated = probeSession(probeUrl)
            requireOwner(owner)
            requireVersion(version)
            if (!authenticated) return null
            val transitioned = authSession.markZfSessionAlive(version)
            val verified = if (transitioned) version + 1L else version
            requireVersion(verified)
            syncedZfVersion = verified
            return verified
        }
        probe(currentVersion)?.let { return it }
        var failedVersion = currentVersion
        if (allowSilentRelogin && authSession.trySilentReloginZf()) {
            failedVersion = authSession.zfSessionVersion.value
            probe(failedVersion)?.let { return it }
        }
        syncedZfVersion = -1L
        authSession.markZfSessionLost(failedVersion)
        throw AppError.ReLoginRequired("教务会话已过期，请重新连接正方教务系统")
    }

    private suspend fun probeSession(probeUrl: String): Boolean = withContext(Dispatchers.IO) {
        requireHttpsZfUrl(probeUrl)
        try {
            sessionClient().newCall(
                Request.Builder()
                    .url(probeUrl)
                    .header("User-Agent", uaHolder.resolveOrFallback())
                    .header("Referer", SchoolConfig.ZF_HOME_URL)
                    .build(),
            ).execute().use {
                val body = it.body?.string().orEmpty()
                when {
                    it.requiresLogin(body) -> false
                    !it.isSuccessful -> throw AppError.Server(it.code, "教务探测失败")
                    body.isBlank() -> throw AppError.Parse("教务验证页面返回空内容")
                    else -> true
                }
            }
        } catch (e: IOException) {
            throw AppError.Network("无法连接正方教务系统，请检查网络", e)
        }
    }

    companion object {
        private val ZF_ORIGIN: String get() = SchoolConfig.ZF_SECURE_ORIGIN

        internal fun requireHttpsZfUrl(url: String) {
            if (!url.startsWith("https://", ignoreCase = true)) {
                throw AppError.NotConfigured(
                    "出于账号与学籍数据安全考虑，已禁止通过明文 HTTP 访问正方教务接口；请使用官方 HTTPS 门户（portal.fzfu.edu.cn/cas）或 WebVPN 访问。",
                )
            }
        }
    }
}

/** Fixed schema keys only; malformed responses may contain arbitrary personal data. */
internal fun zfResponseDiagnosticShape(root: JsonElement): String =
    com.japt.pocket.v2.core.diagnostics.redactedJsonShape(root, ZfResponseChecks.ROW_CONTAINER_KEYS + setOf(
        "totalResult", "totalCount", "total", "recordsTotal", "totalNum", "totalRows", "count", "totalPage", "totalPages", "currentResult",
        "message", "msg", "error", "errmsg", "errMsg", "errorMessage", "error_message", "errorMsg",
        "success", "flag", "status", "result", "code", "status_code", "statusCode", "errcode", "errorCode", "error_code",
        "page", "queryModel", "kcmc", "cdmc", "cd_id", "kssj", "ksmc", "bfzcj", "zpcj", "jxb_id",
    ))
