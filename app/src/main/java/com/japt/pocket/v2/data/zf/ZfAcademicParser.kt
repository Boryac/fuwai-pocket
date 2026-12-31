package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.json.JsonTree
import com.japt.pocket.v2.core.json.JsonTree.hasAny
import com.japt.pocket.v2.core.json.JsonTree.textOf
import com.japt.pocket.v2.domain.schedule.WeekCalculator
import com.japt.pocket.v2.core.time.CampusTime
import kotlinx.serialization.Serializable
import com.japt.pocket.v2.core.json.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Serializable
data class ZfCalendarInfo(
    val xnm: String = "",
    val xqm: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val totalWeeks: Int = 18,
    val classDates: List<String> = emptyList(),
    val sourceUrl: String = "",
) {
    val weekStartDay: Int get() = if (startLocalDate()?.dayOfWeek == java.time.DayOfWeek.SUNDAY) 7 else 1
    val termLabel: String
        get() {
            val year = xnm.toIntOrNull()
            val yearText = if (year != null) "$year-${year + 1}" else xnm
            val qText = when (ZfGradeParser.normalizeXqm(xqm)) {
                "3" -> "第1学期"
                "12" -> "第2学期"
                "16" -> "第3学期"
                else -> ""
            }
            return listOf(yearText, qText).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "当前学期" }
        }

    fun startLocalDate(): LocalDate? = runCatching { LocalDate.parse(startDate) }.getOrNull()
    fun endLocalDate(): LocalDate? = runCatching { LocalDate.parse(endDate) }.getOrNull()

    fun currentWeek(today: LocalDate = CampusTime.today()): Int {
        val start = startLocalDate() ?: return 1
        val offset = (ChronoUnit.WEEKS.between(calendarWeekStart(start), today) + 1).toInt()
        return offset.coerceIn(1, totalWeeks.coerceAtLeast(1))
    }

    private fun calendarWeekStart(start: LocalDate): LocalDate =
        if (start.dayOfWeek == java.time.DayOfWeek.SUNDAY) start else WeekCalculator.mondayOf(start)

    fun daysUntilEnd(today: LocalDate = CampusTime.today()): Long? {
        val end = endLocalDate() ?: return null
        return ChronoUnit.DAYS.between(today, end)
    }

    fun weekDateRange(week: Int): Pair<LocalDate, LocalDate>? {
        val start = startLocalDate() ?: return null
        val first = calendarWeekStart(start).plusWeeks((week - 1).toLong())
        return first to first.plusDays(6)
    }
}

/**
 * 仅保留公开学籍/院系/专业/班级元数据，绝不采集身份证号、手机号、家庭住址等敏感个人隐私。
 */
@Serializable
data class ZfStudentProfile(
    val name: String = "",
    val studentId: String = "",
    val college: String = "",
    val major: String = "",
    val className: String = "",
    val grade: String = "",
    val enrollmentDate: String = "",
    val studyYears: String = "",
    val educationLevel: String = "",
    val status: String = "",
) {
    val hasAcademicInfo: Boolean
        get() = name.isNotBlank() || college.isNotBlank() || major.isNotBlank() || className.isNotBlank()

    fun mergeWith(other: ZfStudentProfile): ZfStudentProfile = ZfStudentProfile(
        name = name.ifBlank { other.name },
        studentId = studentId.ifBlank { other.studentId },
        college = college.ifBlank { other.college },
        major = major.ifBlank { other.major },
        className = className.ifBlank { other.className },
        grade = grade.ifBlank { other.grade },
        enrollmentDate = enrollmentDate.ifBlank { other.enrollmentDate },
        studyYears = studyYears.ifBlank { other.studyYears },
        educationLevel = educationLevel.ifBlank { other.educationLevel },
        status = status.ifBlank { other.status },
    )
}

@Serializable
data class ZfRoomOption(
    val code: String,
    val label: String,
)

@Serializable
data class ZfEnrolledCourse(
    val courseName: String,
    val courseCode: String = "",
    val credit: String = "",
    val category: String = "",
    val teacher: String = "",
    val college: String = "",
    val className: String = "",
    val scheduleText: String = "",
    val locationText: String = "",
    val isRetake: Boolean = false,
) {
    val creditValue: Double get() = credit.toDoubleOrNull() ?: 0.0
}

@Serializable
data class ZfEnrolledCoursesSnapshot(
    val xnm: String = "",
    val xqm: String = "",
    val courses: List<ZfEnrolledCourse> = emptyList(),
)

@Serializable
data class ZfAcademicStatusSnapshot(
    val evalPendingCount: Int = 0,
    val evalChecked: Boolean = false,
    val warningCount: Int = 0,
    val warnings: List<String> = emptyList(),
    val warningChecked: Boolean = false,
)

@Serializable
data class ZfRoomFilterOptions(
    val campuses: List<ZfRoomOption> = DEFAULT_CAMPUSES,
    val buildings: List<ZfRoomOption> = DEFAULT_BUILDINGS,
) {
    companion object {
        val DEFAULT_CAMPUSES: List<ZfRoomOption> = listOf(ZfRoomOption("", "全部校区"))
        val DEFAULT_BUILDINGS: List<ZfRoomOption> = listOf(ZfRoomOption("", "全部楼栋"))
    }
}

/**
 * 解析吉职正方 V9 实测已授权的学生端功能：
 * - `N2151` 课表页当前默认学年/学期与 `xsxx` 学生元数据
 * - `Y210501` 官方校历 (`ksrq` / `jsrq` / `skrq`)
 * - `N100801` 个人学籍档案（仅提取公开学业元数据）
 * - `N2155` 空闲教室真实校区与 25 栋教学楼清单
 */
object ZfAcademicParser {

    private val json = AppJson.Lenient

    // School-published 2026–2027 calendar (two official images, verified week grid).
    // This is baseline week metadata only, not live teaching exceptions or personal timetable.
    const val FUIST_PUBLIC_CALENDAR_URL = "https://www.fzfu.com/jwc/info/1084/5556.htm"

    fun publicFuistCalendar(xnm: String, xqm: String): ZfCalendarInfo? {
        if (xnm.trim().substringBefore('-') != "2026") return null
        return when (ZfGradeParser.normalizeXqm(xqm)) {
            "3" -> ZfCalendarInfo("2026", "3", "2026-08-30", "2027-01-16", 20, sourceUrl = FUIST_PUBLIC_CALENDAR_URL)
            "12" -> ZfCalendarInfo("2026", "12", "2027-02-21", "2027-07-03", 19, sourceUrl = FUIST_PUBLIC_CALENDAR_URL)
            else -> null
        }
    }

    /** Only an interval published and checked against the school calendar is displayed offline. */
    fun publicFuistCalendarForDate(today: LocalDate = CampusTime.today()): ZfCalendarInfo? =
        listOfNotNull(publicFuistCalendar("2026", "3"), publicFuistCalendar("2026", "12"))
            .firstOrNull { cal ->
                val start = cal.startLocalDate()
                val end = cal.endLocalDate()
                start != null && end != null && today in start..end
            }

    internal fun resolveFuistCalendar(xnm: String, xqm: String, live: ZfCalendarInfo?): ZfCalendarInfo? {
        val baseline = publicFuistCalendar(xnm, xqm) ?: return live
        // Protected response may add precise teaching days only if its calendar bounds agree.
        val acceptedDates = live?.takeIf {
            it.xnm.trim().substringBefore('-') == baseline.xnm &&
                ZfGradeParser.normalizeXqm(it.xqm) == baseline.xqm &&
                it.startDate == baseline.startDate && it.endDate == baseline.endDate
        }?.classDates.orEmpty()
        return baseline.copy(classDates = acceptedDates)
    }

    fun parseSelectedTermFromHtml(html: String): Pair<String, String>? {
        val xnm = extractSelectedOption(html, "xnm")
            ?.trim()?.substringBefore('-')
            ?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        val xqm = extractSelectedOption(html, "xqm")?.let(ZfGradeParser::normalizeXqm)
        return if (xnm != null && xqm != null) xnm to xqm else null
    }

    fun parseCalendarHtml(
        html: String,
        xnm: String = "",
        xqm: String = "",
    ): ZfCalendarInfo? {
        val start = extractHiddenInput(html, "ksrq") ?: return null
        val end = extractHiddenInput(html, "jsrq").orEmpty()
        val startDate = runCatching { LocalDate.parse(start) }.getOrNull() ?: return null
        val endDate = runCatching { LocalDate.parse(end) }.getOrNull() ?: return null
        if (endDate.isBefore(startDate)) return null
        val sundayStart = startDate.dayOfWeek == java.time.DayOfWeek.SUNDAY
        val anchor = if (sundayStart) startDate else WeekCalculator.mondayOf(startDate)
        val weeks = ChronoUnit.WEEKS.between(anchor, endDate).toInt() + 1
        if (weeks !in 1..30) return null
        val classDates = Regex("""skrq\.push\(\s*['"](\d{4}-\d{2}-\d{2})['"]\s*\)""")
            .findAll(html)
            .map { it.groupValues[1] }
            .filter { raw -> runCatching { LocalDate.parse(raw) }.getOrNull()?.let { it in startDate..endDate } == true }
            .distinct()
            .sorted()
            .toList()

        // The requested term is a constraint, never evidence about the returned calendar.
        val selected = parseSelectedTermFromHtml(html)
        val inferred = when (startDate.monthValue) {
            in 8..12 -> startDate.year.toString() to "3"
            in 1..6 -> (startDate.year - 1).toString() to "12"
            else -> null // Summer term cannot be inferred without an explicit selected semester.
        }
        val actual = selected ?: inferred ?: return null
        val actualYear = actual.first
        val actualTerm = actual.second
        if (actualTerm != "16" && inferred != actual) return null
        if (xnm.isNotBlank() && xnm.trim().substringBefore('-') != actualYear) return null
        if (xqm.isNotBlank() && ZfGradeParser.normalizeXqm(xqm) != actualTerm) return null
        return ZfCalendarInfo(
            xnm = actualYear,
            xqm = actualTerm,
            startDate = start,
            endDate = end,
            totalWeeks = weeks,
            classDates = classDates,
        )
    }

    fun parseStudentProfileHtml(html: String): ZfStudentProfile? {
        val pairRe = Regex(
            """(?is)class\s*=\s*["'][^"']*control-label[^"']*["'][^>]*>(.*?)</label>.*?class\s*=\s*["'][^"']*form-control-static[^"']*["'][^>]*>(.*?)</p>""",
        )
        val map = LinkedHashMap<String, String>()
        pairRe.findAll(html).forEach { m ->
            val key = stripTags(m.groupValues[1]).replace("：", "").replace(":", "").replace(" ", "").trim()
            val value = stripTags(m.groupValues[2]).trim()
            if (key.isNotBlank() && value.isNotBlank() && key !in map) {
                map[key] = value
            }
        }
        if (map.isEmpty()) return null
        val profile = ZfStudentProfile(
            name = map["姓名"].orEmpty(),
            studentId = map["学号"].orEmpty(),
            college = map["学院名称"] ?: map["所属学院"].orEmpty(),
            major = map["专业名称"] ?: map["招生专业"].orEmpty(),
            className = map["班级名称"] ?: map["行政班"].orEmpty(),
            grade = map["年级"].orEmpty(),
            enrollmentDate = map["入学日期"].orEmpty(),
            studyYears = map["学制"].orEmpty(),
            educationLevel = map["学历层次"] ?: map["培养层次"].orEmpty(),
            status = map["学籍状态"].orEmpty(),
        )
        return profile.takeIf { it.hasAcademicInfo }
    }

    fun parseStudentProfileFromKbJson(raw: String): ZfStudentProfile? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        val xsxx = root["xsxx"] as? JsonObject ?: return null
        fun str(vararg keys: String): String =
            keys.firstNotNullOfOrNull { (xsxx[it] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }.orEmpty()
        val profile = ZfStudentProfile(
            name = str("XM", "xm"),
            studentId = str("XH", "xh"),
            college = str("JGMC", "jgmc"),
            major = str("ZYMC", "zymc"),
            className = str("BJMC", "bjmc"),
            grade = str("NJDM_ID", "njdm_id"),
        )
        return profile.takeIf { it.hasAcademicInfo }
    }

    fun parseRoomOptionsHtml(html: String): ZfRoomFilterOptions {
        val campuses = parseSelectOptions(html, "xqh_id")
            .filter { it.code.isNotBlank() && it.label.isNotBlank() }.distinctBy { it.code }
        val buildings = parseSelectOptions(html, "lh")
            .filter { it.code.isNotBlank() && it.code != "wlh" && it.label.isNotBlank() }.distinctBy { it.code }
        return ZfRoomFilterOptions(
            campuses = ZfRoomFilterOptions.DEFAULT_CAMPUSES + campuses,
            buildings = ZfRoomFilterOptions.DEFAULT_BUILDINGS + buildings,
        )
    }

    private val ENROLLED_KEYS = arrayOf("kcmc", "KCMC")
    private val EVAL_KEYS = arrayOf("kcmc", "jxb_id", "pjzt", "kcmc_name")
    private val WARNING_KEYS = arrayOf("yjlxmc", "yjyy", "yjnr", "tjsj", "xnm", "yjyy")

    /** 严格解析选课名单：空体/非 JSON/业务失败/缺行容器/行字段异常 → Failure；显式空数组才是真实空课表。 */
    fun parseEnrolledCoursesChecked(raw: String): ZfRowsResult<List<ZfEnrolledCourse>> {
        val rows = when (val checked = ZfResponseChecks.completeObjectRows(raw, "选课结果")) {
            is ZfRowsResult.Failure -> return checked
            is ZfRowsResult.Data -> checked.value
        }
        if (rows.any { !it.hasAny(*ENROLLED_KEYS) }) {
            return ZfRowsResult.Failure("选课结果包含无法识别的记录")
        }
        if (rows.any { it.textOf(*ENROLLED_KEYS).isNullOrBlank() }) {
            return ZfRowsResult.Failure("选课结果包含缺少课程名称的记录")
        }
        val parsed = rows.mapNotNull { obj ->
            val name = obj.textOf("kcmc", "KCMC")?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val teacherRaw = obj.textOf("jsxx", "jsxm", "JSXM").orEmpty()
            val teacher = parseTeacherFromJsxx(teacherRaw)
            val category = obj.textOf("kcxzmc", "kclbmc", "kklxmc").orEmpty()
                .takeIf { it != "无" }.orEmpty()
            val location = obj.textOf("jxdd", "cdmc").orEmpty()
                .split(';').map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" / ")
            ZfEnrolledCourse(
                courseName = name,
                courseCode = obj.textOf("kch", "KCH").orEmpty(),
                credit = obj.textOf("xf", "XF").orEmpty(),
                category = category,
                teacher = teacher,
                college = obj.textOf("kkxymc", "jgmc", "kkbmmc").orEmpty(),
                className = obj.textOf("jxbmc", "JXBMC").orEmpty(),
                scheduleText = obj.textOf("sksj", "qsjsz").orEmpty().replace(";", " · "),
                locationText = location,
                isRetake = obj.textOf("cxbj").orEmpty().let { it == "是" || it == "1" },
            )
        }.distinctBy { "${it.courseCode}|${it.courseName}|${it.className}" }
        if (rows.isNotEmpty() && parsed.isEmpty()) {
            return ZfRowsResult.Failure("选课名单数据格式异常（课程名称为空），已保留原有数据，请稍后重试。")
        }
        return ZfRowsResult.Data(parsed, explicitRows = true)
    }

    /** 保持 ZfClient 调用签名；解析失败抛 AppError.Parse，绝不把失败响应当作“无选课/空课表”。 */
    fun parseEnrolledCoursesJson(raw: String): List<ZfEnrolledCourse> =
        when (val result = parseEnrolledCoursesChecked(raw)) {
            is ZfRowsResult.Data -> result.value
            is ZfRowsResult.Failure -> throw com.japt.pocket.v2.core.error.AppError.Parse(result.message)
        }

    /** 严格解析评教任务：显式 rows=[] → Data(0)；空体/非 JSON/业务失败/字段异常 → Failure。 */
    fun parseEvalPendingChecked(raw: String): ZfRowsResult<Int> {
        val rows = when (val checked = ZfResponseChecks.completeObjectRows(raw, "评教任务")) {
            is ZfRowsResult.Failure -> return checked
            is ZfRowsResult.Data -> checked.value
        }
        if (rows.any { !it.hasAny(*EVAL_KEYS) }) {
            return ZfRowsResult.Failure("评教任务包含无法识别的记录")
        }
        if (rows.any { it.textOf("tjzt", "pjzt", "zt").isNullOrBlank() }) {
            return ZfRowsResult.Failure("评教任务包含缺少状态的记录")
        }
        val count = rows.count { row ->
            val st = row.textOf("tjzt", "pjzt", "zt").orEmpty()
            !st.contains("已评") && !st.contains("已提交") && st != "1"
        }
        return ZfRowsResult.Data(count, explicitRows = true)
    }

    /** 保持 ZfClient 调用签名；解析失败抛 AppError.Parse，避免把失败响应当作“无待评教”。 */
    fun parseEvalPendingCount(raw: String): Int =
        when (val result = parseEvalPendingChecked(raw)) {
            is ZfRowsResult.Data -> result.value
            is ZfRowsResult.Failure -> throw com.japt.pocket.v2.core.error.AppError.Parse(result.message)
        }

    /** 严格解析学业预警：显式空 rows → Data(empty)；行字段异常/业务失败 → Failure。 */
    fun parseAcademicWarningsChecked(raw: String): ZfRowsResult<List<String>> {
        val rows = when (val checked = ZfResponseChecks.completeObjectRows(raw, "学业预警")) {
            is ZfRowsResult.Failure -> return checked
            is ZfRowsResult.Data -> checked.value
        }
        if (rows.any { !it.hasAny(*WARNING_KEYS) }) {
            return ZfRowsResult.Failure("学业预警包含无法识别的记录")
        }
        val parsed = rows.mapNotNull { row ->
            listOf(
                row.textOf("yjlxmc", "yjmc"),
                row.textOf("yjyy", "yjnr", "bz"),
                row.textOf("xnmc", "xnm"),
            ).filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }
        }
        if (rows.size != parsed.size || rows.any { it.textOf("yjlxmc", "yjmc", "yjyy", "yjnr", "bz").isNullOrBlank() }) {
            return ZfRowsResult.Failure("学业预警数据格式异常（预警内容为空），暂无法确认预警状态，请稍后重试。")
        }
        return ZfRowsResult.Data(parsed, explicitRows = true)
    }

    /** 缺少明确列表或零总数时，保留旧快照并呈现未确认状态。 */
    fun parseAcademicWarnings(raw: String): List<String> {
        return when (val result = parseAcademicWarningsChecked(raw)) {
            is ZfRowsResult.Data -> result.value
            is ZfRowsResult.Failure -> throw com.japt.pocket.v2.core.error.AppError.Parse(result.message)
        }
    }

    private fun parseTeacherFromJsxx(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.split(';', '；', ',')
            .mapNotNull { part ->
                val segs = part.split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "无" }
                when {
                    segs.size >= 2 -> segs[1]
                    segs.size == 1 -> segs[0]
                    else -> null
                }
            }
            .distinct()
            .joinToString("、")
    }

    private fun extractHiddenInput(html: String, idOrName: String): String? {
        val esc = Regex.escape(idOrName)
        val patterns = listOf(
            Regex("""(?i)<input[^>]*\b(?:id|name)\s*=\s*["']$esc["'][^>]*\bvalue\s*=\s*["']([^"']+)["']"""),
            Regex("""(?i)<input[^>]*\bvalue\s*=\s*["']([^"']+)["'][^>]*\b(?:id|name)\s*=\s*["']$esc["']"""),
        )
        return patterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractSelectedOption(html: String, selectId: String): String? {
        val selectRe = Regex("""(?is)<select[^>]*(?:id|name)\s*=\s*["']?${Regex.escape(selectId)}["']?[^>]*>(.*?)</select>""")
        val body = selectRe.find(html)?.groupValues?.get(1) ?: return null
        val selectedRe = Regex("""(?is)<option[^>]*selected[^>]*>""")
        val tag = selectedRe.find(body)?.value ?: return null
        return Regex("""(?i)value\s*=\s*["']?([^"'>\s]+)""").find(tag)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun parseSelectOptions(html: String, selectId: String): List<ZfRoomOption> {
        val selectRe = Regex("""(?is)<select[^>]*(?:id|name)\s*=\s*["']?${Regex.escape(selectId)}["']?[^>]*>(.*?)</select>""")
        val body = selectRe.find(html)?.groupValues?.get(1) ?: return emptyList()
        val optRe = Regex("""(?is)<option([^>]*)>(.*?)</option>""")
        return optRe.findAll(body).mapNotNull { m ->
            val attrs = m.groupValues[1]
            val label = stripTags(m.groupValues[2]).trim()
            val code = Regex("""(?i)value\s*=\s*["']([^"']*)["']""").find(attrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (label.isBlank()) null else ZfRoomOption(code, label)
        }.distinctBy { it.code }.toList()
    }

    private fun stripTags(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
