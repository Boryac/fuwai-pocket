package com.japt.pocket.v2.data.library

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.error.AppError
import java.net.URLEncoder

/**
 * 汇文 Libsys OPAC（福州外语外贸学院 https://netlib.fzfu.com/opac/search.php）纯函数解析器。
 *
 * 与原校图创 Interlib 协议分离，独立支持汇文检索 URL 构造与书目列表 HTML 解析。
 */
data class LibsysBookItem(
    val marcNo: String,
    val title: String,
    val callNo: String = "",
    val detailUrl: String,
    val meta: String = "",
    val availableCount: Int? = null,
    val totalCount: Int? = null,
)

object LibsysOpacParser {

    private val LIST_ITEM = Regex(
        """<li\b[^>]*class\s*=\s*["'][^"']*book_list_info[^"']*["'][^>]*>(.*?)</li\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DETAIL_LINK = Regex(
        """<a\b[^>]*href\s*=\s*["']([^"']*item\.php\?marc_no=([A-Za-z0-9]+)[^"']*)["'][^>]*>(.*?)</a\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val AVAILABLE_RE = Regex("""可借复本\s*[:：]?\s*(\d+)""")
    private val TOTAL_RE = Regex("""馆藏复本\s*[:：]?\s*(\d+)""")
    private val TAGS = Regex("""<[^>]+>""")
    private val WS = Regex("""\s+""")

    fun buildSearchUrl(
        keyword: String,
        page: Int = 1,
        base: String = SchoolConfig.LIBRARY_BASE,
        field: SearchField = SearchField.TITLE,
    ): String {
        val root = base.trimEnd('/')
        val encoded = URLEncoder.encode(keyword.trim(), "UTF-8")
        val safePage = page.coerceAtLeast(1)
        val type = when (field) {
            SearchField.CLASS -> "coden"
            SearchField.SUBJECT -> "keyword"
            else -> field.way ?: "title"
        }
        return "$root/opac/openlink.php?strSearchType=$type&strText=$encoded&page=$safePage&displaypg=20"
    }

    fun parseSearchResults(
        html: String,
        base: String = SchoolConfig.LIBRARY_BASE,
    ): List<LibsysBookItem> {
        val root = base.trimEnd('/')
        val results = mutableListOf<LibsysBookItem>()
        val seen = mutableSetOf<String>()
        for (match in LIST_ITEM.findAll(html)) {
            val block = match.groupValues[1]
            val link = DETAIL_LINK.find(block) ?: continue
            val marcNo = link.groupValues[2]
            val title = clean(link.groupValues[3]).replace(Regex("""^\d+\.\s*"""), "")
            if (title.isBlank() || !marcNo.matches(Regex("[A-Za-z0-9]{1,128}")) || !seen.add(marcNo)) continue
            val detailUrl = "$root/opac/item.php?marc_no=$marcNo"
            val plain = clean(block)
            val available = AVAILABLE_RE.find(plain)?.groupValues?.get(1)?.toIntOrNull()
            val total = TOTAL_RE.find(plain)?.groupValues?.get(1)?.toIntOrNull()
            val callNo = clean(block.substring(link.range.last + 1).substringBefore("</h3>")).takeIf { it.length <= 60 }.orEmpty()
            results += LibsysBookItem(
                marcNo = marcNo,
                title = title,
                callNo = callNo,
                detailUrl = detailUrl,
                meta = plain.removePrefix(title).trim().take(160),
                availableCount = available,
                totalCount = total,
            )
        }
        return results
    }

    private val numericEntity = Regex("""&#(x[0-9a-fA-F]+|[0-9]+);""")
    private val fieldCells = Regex("""(?is)<dt[^>]*>(.*?)</dt>\s*<dd[^>]*>(.*?)</dd>""")
    private val tables = Regex("""(?is)<table\b[^>]*>(.*?)</table>""")
    private val titleAnchor = Regex("""(?is)<a\b[^>]*>(.*?)</a>""")
    private val rows = Regex("""(?is)<tr\b[^>]*>(.*?)</tr>""")
    private val cells = Regex("""(?is)<td\b[^>]*>(.*?)</td>""")

    fun searchPage(html: String, page: Int): LibSearchPage {
        val hits = parseSearchResults(html).map { item ->
            LibSearchHit(
                title = item.title, callNo = item.callNo, bookRecno = item.marcNo,
                detailUrl = item.detailUrl,
                holding = item.availableCount?.let { "可借 $it 册" }.orEmpty(), note = item.meta,
            )
        }
        val count = Regex("""检索到\s*(\d+)\s*条""").find(clean(html))?.groupValues?.get(1)?.toIntOrNull()
        val explicitlyEmpty = count == 0 || clean(html).let {
            listOf("本馆没有您检索的图书", "本馆没有您要检索的图书", "没有检索到", "未检索到").any(it::contains)
        }
        if (hits.isEmpty() && !explicitlyEmpty) {
            throw AppError.Parse("图书馆未返回有效书目，请稍后重试")
        }
        val total = count ?: hits.size
        return LibSearchPage(hits, page, total, ((total + 19) / 20).coerceAtLeast(1), hits.size)
    }

    fun detail(html: String, recno: String, url: String): LibBookDetail {
        val fields = fieldCells.findAll(html).map {
            clean(it.groupValues[1]).trimEnd(':', '：') to clean(it.groupValues[2])
        }.toList()
        fun field(key: String) = fields.firstOrNull { it.first == key }?.second.orEmpty()
        val rawTitle = fieldCells.findAll(html).firstOrNull {
            clean(it.groupValues[1]).trimEnd(':', '：') == "题名/责任者"
        }?.groupValues?.get(2).orEmpty()
        val title = titleAnchor.find(rawTitle)?.groupValues?.get(1)?.let(::clean)
            ?: field("题名/责任者").substringBefore("/").trim()
        if (title.isBlank()) throw AppError.Parse("未能读取汇文书目详情")
        val holdings = tables.findAll(html).firstOrNull {
            val table = it.groupValues[1]
            table.contains("索书号") && table.contains("条码号") && table.contains("书刊状态")
        }?.groupValues?.get(1).orEmpty()
        val copies = rows.findAll(holdings).mapNotNull { row ->
            val parts = cells.findAll(row.groupValues[1]).map { clean(it.groupValues[1]) }.toList()
            if (parts.size < 5 || parts[1].isBlank() || parts[1] == "条码号") return@mapNotNull null
            LibCopy(local = parts[3], callNo = parts[0], barcode = parts[1], state = parts[4],
                available = parts[4].startsWith("可借"))
        }.toList()
        return LibBookDetail(
            bookRecno = recno, title = title, author = field("个人责任者"), publisher = field("出版发行项"),
            isbn = field("ISBN及定价").substringBefore("/"), summary = field("提要文摘附注"),
            callNo = copies.firstOrNull()?.callNo.orEmpty(), copies = copies, webUrl = url,
        )
    }

    private fun clean(raw: String): String =
        raw.replace(TAGS, " ").replace(numericEntity) { match ->
            val text = match.groupValues[1]
            val code = if (text.startsWith("x")) text.drop(1).toIntOrNull(16) else text.toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
        }
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace(WS, " ")
            .trim()
}
