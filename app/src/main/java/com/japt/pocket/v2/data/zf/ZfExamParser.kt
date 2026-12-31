package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.json.JsonTree
import com.japt.pocket.v2.core.json.JsonTree.hasAny
import com.japt.pocket.v2.core.json.JsonTree.textOf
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
data class ZfExamItem(
    val courseName: String,
    val examName: String = "",
    val timeText: String = "",
    val dateIso: String = "",
    val room: String = "",
    val seatNo: String = "",
    val campus: String = "",
    val college: String = "",
    val credit: String = "",
    val xnm: String = "",
    val xqm: String = "",
) {
    fun daysUntil(today: LocalDate = LocalDate.now()): Long? {
        if (dateIso.isBlank()) return null
        val target = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(today, target)
    }

    fun sortKey(today: LocalDate = LocalDate.now()): Long {
        val d = daysUntil(today) ?: return Long.MAX_VALUE - 1
        // 未考的按从近到远排前面，已考的排后面
        return if (d >= 0) d else 100_000L - d
    }
}

@Serializable
data class ZfExamSnapshot(
    val xnm: String = "",
    val xqm: String = "",
    val exams: List<ZfExamItem> = emptyList(),
)

/**
 * 正方教务考试安排接口（`/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105`）纯 JVM 可单测解析器。
 */
object ZfExamParser {

    private val json = AppJson.Lenient

    /** Only explicit, unambiguous selected fields from the authenticated exam page qualify. */
    internal fun parseSelectedExamTerm(html: String): Pair<String, String>? {
        val markup = html.replace(Regex("""(?is)<!--.*?-->|<(script|style|template)\b[^>]*>.*?</\1\s*>"""), "")
        val selects = Regex("""(?is)<select(?=\s|>)([^>]*)>(.*?)</select\s*>""").findAll(markup).toList()
        fun selectedValue(field: String): String? {
            val select = selects.filter { match ->
                val attrs = htmlAttributes(match.groupValues[1])
                attrs["id"] == field || attrs["name"] == field
            }.singleOrNull() ?: return null
            val chosen = Regex("""(?is)<option(?=\s|>)([^>]*)>""").findAll(select.groupValues[2])
                .map { htmlAttributes(it.groupValues[1]) }
                .filter { "selected" in it }
                .toList().singleOrNull() ?: return null
            return chosen["value"]?.trim()
        }
        val year = selectedValue("xnm")?.takeIf { it.matches(Regex("""[0-9]{4}(?:-[0-9]{4})?""")) }
            ?.substringBefore('-') ?: return null
        val term = selectedValue("xqm")?.let(ZfGradeParser::normalizeXqm) ?: return null
        return (year to term).takeIf(ZfSyncPolicy::isRecognizableLiveTerm)
    }

    private fun htmlAttributes(raw: String): Map<String, String> =
        Regex("""([A-Za-z_:][\w:.-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>]+)))?""")
            .findAll(raw)
            .associate { match ->
                match.groupValues[1].lowercase() to
                    (match.groups[2]?.value ?: match.groups[3]?.value ?: match.groups[4]?.value ?: "")
            }

    private val COURSE_KEYS = arrayOf("kcmc", "courseName", "kc", "课程名称")
    private val TIME_KEYS = arrayOf("kssj", "examTime", "考试时间")
    private val DATE_KEYS = arrayOf("ksrq", "examDate", "考试日期")
    private val ROOM_KEYS = arrayOf("cdmc", "ksdd", "jsmc", "examRoom", "考试地点", "考场")
    private val SEAT_KEYS = arrayOf("zwh", "seatNo", "座位号")
    private val CAMPUS_KEYS = arrayOf("cdxqmc", "xqmc", "campus", "校区")
    private val EXAM_NAME_KEYS = arrayOf("ksmc", "ksfs", "examName", "考试名称")
    private val COLLEGE_KEYS = arrayOf("kkxy", "kkbmmc", "college", "开课学院")
    private val CREDIT_KEYS = arrayOf("xf", "credit", "学分")

    fun parse(raw: String): List<ZfExamItem> {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        return parseRoot(root)
    }

    /** 严格解析考试安排：空白/非 JSON/业务失败/缺少行容器或课程字段 → Failure；显式空列表才是真实无考试。 */
    fun parseChecked(raw: String): ZfRowsResult<List<ZfExamItem>> {
        if (raw.isBlank()) return ZfRowsResult.Failure("考试安排接口返回空响应，可能登录已失效，请重新登录后重试。")
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull()
            ?: return ZfRowsResult.Failure("考试安排数据解析失败（响应不是 JSON，可能登录已失效或教务接口变更）。")
        if (root !is JsonObject && root !is JsonArray) {
            return ZfRowsResult.Failure("考试安排数据格式异常，请稍后重试。")
        }
        val envelopes = objectEnvelopes(root).toList()
        envelopes.firstNotNullOfOrNull { envelope ->
            ZfResponseChecks.businessFailure(envelope, hasRows = false)
                ?: envelope.textOf("message", "msg", "error", "errorMessage")?.takeIf { message ->
                    ZfResponseChecks.isPermissionDeniedMessage(message) ||
                        LOGIN_FAILURE_WORDS.any { it in message }
                }
        }
            ?.let { return ZfRowsResult.Failure(it) }
        val containers = if (root is JsonArray) listOf(root) else envelopes.flatMap { obj ->
            obj.entries.mapNotNull { (key, value) -> if (key in ROW_CONTAINER_KEYS) value as? JsonArray else null }
        }
        val data = containers.singleOrNull()
        if (containers.size > 1) return ZfRowsResult.Failure("考试安排包含多个数据列表，未能确认需要同步的考表。")
        val rowCount = data?.size ?: 0
        val totalPages = numericMetadata(envelopes, "totalPage", "totalPages")
        val totals = numericMetadata(envelopes, "totalResult", "totalCount", "total", "recordsTotal")
        if (totalPages.any { it > 1 } || totals.any { it != rowCount }) {
            return ZfRowsResult.Failure("考试安排响应不完整，未替换已同步的考表。")
        }
        if (data == null) {
            if (ZfResponseChecks.totalIsZero(root)) return ZfRowsResult.Data(emptyList())
            return ZfRowsResult.Failure("考试安排响应中未找到数据列表，可能登录已失效或接口变更。")
        }
        val rows = data.map { node ->
            val obj = node as? JsonObject
            if (obj == null || obj.textOf(*COURSE_KEYS).isNullOrBlank()) {
                return ZfRowsResult.Failure("考试安排包含无法识别的考试行，未替换已同步的考表。")
            }
            obj
        }
        return ZfRowsResult.Data(parseRows(rows))
    }

    private fun objectEnvelopes(node: JsonElement): Sequence<JsonObject> = sequence {
        if (node is JsonObject) {
            yield(node)
            for ((key, child) in node) {
                if (key in ROW_CONTAINER_KEYS || key in setOf("result", "queryModel", "page")) yieldAll(objectEnvelopes(child))
            }
        }
    }

    private fun numericMetadata(envelopes: List<JsonObject>, vararg keys: String): List<Int> =
        envelopes.flatMap { envelope -> keys.mapNotNull { (envelope[it] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() } }

    private val ROW_CONTAINER_KEYS = setOf("rows", "items", "data", "list", "records", "datas")
    private val LOGIN_FAILURE_WORDS = listOf("未登录", "请先登录", "登录失效", "登录已失效", "登录过期", "会话过期")

    private fun parseRoot(root: JsonElement): List<ZfExamItem> {
        val rows = JsonTree.pickRows(root) { obj -> obj.hasAny(*COURSE_KEYS) }
        return parseRows(rows)
    }

    private fun parseRows(rows: List<JsonObject>): List<ZfExamItem> =
        rows.mapNotNull { obj ->
            val name = obj.textOf(*COURSE_KEYS)?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val time = obj.textOf(*TIME_KEYS).orEmpty().trim()
            ZfExamItem(
                courseName = name,
                examName = obj.textOf(*EXAM_NAME_KEYS).orEmpty().trim(),
                timeText = time,
                dateIso = extractDateIso(time).ifBlank { extractDateIso(obj.textOf(*DATE_KEYS).orEmpty()) },
                room = obj.textOf(*ROOM_KEYS).orEmpty().trim(),
                seatNo = obj.textOf(*SEAT_KEYS).orEmpty().trim(),
                campus = obj.textOf(*CAMPUS_KEYS).orEmpty().trim(),
                college = obj.textOf(*COLLEGE_KEYS).orEmpty().trim(),
                credit = obj.textOf(*CREDIT_KEYS).orEmpty().trim(),
                xnm = obj.textOf("xnm", "xnmc").orEmpty().trim().substringBefore('-').substringBefore('年'),
                xqm = obj.textOf("xqm", "xqmmc").orEmpty().trim()
                    .let { raw -> ZfGradeParser.normalizeXqm(raw) ?: raw },
            )
        }.distinct()

    internal fun extractDateIso(timeText: String): String {
        val m = Regex("""(20\d{2})[-/.年](\d{1,2})[-/.月](\d{1,2})""").find(timeText) ?: return ""
        val y = m.groupValues[1].toIntOrNull() ?: return ""
        val mo = m.groupValues[2].toIntOrNull() ?: return ""
        val d = m.groupValues[3].toIntOrNull() ?: return ""
        val date = runCatching { LocalDate.of(y, mo, d) }.getOrNull() ?: return ""
        return date.toString()
    }
}
