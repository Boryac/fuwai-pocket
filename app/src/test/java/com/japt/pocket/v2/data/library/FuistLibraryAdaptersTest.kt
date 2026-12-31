package com.japt.pocket.v2.data.library

import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.json.AppJson
import com.japt.pocket.v2.data.portal.PortalClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FuistLibraryAdaptersTest {
    private val url = "https://netlib.fzfu.com/opac/item.php?marc_no=abcd1234"

    @Test fun recognizesRealOpacResultShapeAndIgnoresForeignHref() {
        val row = """<li class="book_list_info"><h3><span>中文图书</span>
            <a href="https://example.invalid/item.php?marc_no=abcd1234&amp;list=1">1.&#x7ea2;&#x697c;&#x68a6;</a>
            I207.411/YM16</h3><p>馆藏复本：3 <br>可借复本：2</p></li>"""
        val page = LibsysOpacParser.searchPage("<p>检索到 <strong>203</strong> 条</p>" + row + row, 1)

        assertEquals(1, page.hits.size)
        assertEquals("红楼梦", page.hits.single().title)
        assertEquals("I207.411/YM16", page.hits.single().callNo)
        assertEquals(url, page.hits.single().detailUrl)
        assertEquals("可借 2 册", page.hits.single().holding)
        assertEquals(203, page.totalCount)
        assertEquals(11, page.totalPages)
    }

    @Test fun recognizesOfficialEmptyMarkerButRejectsUnrelatedPage() {
        val empty = LibsysOpacParser.searchPage("<p>本馆没有您检索的图书</p>", 1)
        assertTrue(empty.hits.isEmpty())
        assertEquals(0, empty.totalCount)
        assertThrows(AppError.Parse::class.java) {
            LibsysOpacParser.searchPage("<h1>网页登录</h1>", 1)
        }
    }

    @Test fun detailPreservesSlashesInTitleAndReadsOnlyHoldingTable() {
        val body = """
            <dl><dt>题名/责任者:</dt><dd><a href="openlink.php">入门/进阶</a>/编者</dd>
            <dt>个人责任者:</dt><dd>编者</dd></dl>
            <table><tr><td>其他</td><td>随机编号</td><td></td><td>其他</td><td>未知</td></tr></table>
            <table><tr><td>索书号</td><td>条码号</td><td>年卷期</td><td>馆藏地</td><td>书刊状态</td></tr>
            <tr><td>I1</td><td>B123</td><td>&nbsp;</td><td><img src="map.png">文科书库</td><td>可借</td></tr>
            </table>
        """.trimIndent()
        val book = LibsysOpacParser.detail(body, "abcd1234", url)
        assertEquals("入门/进阶", book.title)
        assertEquals("编者", book.author)
        assertEquals("I1", book.callNo)
        assertEquals("文科书库", book.copies.single().local)
        assertTrue(book.copies.single().available)
    }

    @Test fun distinguishesConfirmedNoLoansFromUnknownOrConflictingPayload() {
        fun parse(raw: String) = LibParser.parsePortalLoans(AppJson.Lenient.parseToJsonElement(raw))
        assertEquals(emptyList<LibLoan>(), parse("""{"rows":[],"total":0}"""))
        assertEquals(emptyList<LibLoan>(), parse("""{"borrowCount":"0"}"""))
        assertNull(parse("""{"rows":[],"total":3}"""))
        assertNull(parse("""{"rows":[{"unknown":"book"}],"total":0}"""))
        assertNull(parse("""{"status":"ok"}"""))
        assertEquals("示例藏书", parse("""{"rows":[{"title":"示例藏书","dueDate":"2027-01-02"}]}""")!!.single().title)
    }

    @Test fun officialSummaryWithFailedDetailsDistinguishesZeroPositiveAndMalformed() {
        fun info(count: String) = com.japt.pocket.v2.data.portal.PortalClient.Envelope(
            true, "", 0, AppJson.Lenient.parseToJsonElement("""[{"historyBooksNumber":2,"extendedNumber":0,"borrowBooksNumber":$count,"zh":"MOCK","expiredNumber":0}]"""), 200,
        )
        val failed = com.japt.pocket.v2.data.portal.PortalClient.Envelope(false, "", 500, null, 500)
        val owner = libraryCacheOwner("account-a")
        val old = LibLoansSnapshot(listOf(LibLoan("Old title")), 7L, ownerFingerprint = owner)
        val zero = resolveFuistLoans(failed, info("0"), old, owner, 7L)!!
        assertEquals(0, zero.borrowedCount)
        assertTrue(zero.detailsAvailable)
        assertTrue(zero.loans.isEmpty())
        val positive = resolveFuistLoans(failed, info("3"), old, owner, 7L)!!
        assertEquals(3, positive.borrowedCount)
        assertTrue(!positive.detailsAvailable)
        assertEquals(old.loans, positive.loans)
        val foreign = resolveFuistLoans(failed, info("3"), old, libraryCacheOwner("account-b"), 7L)!!
        assertTrue(foreign.loans.isEmpty())
        assertNull(resolveFuistLoans(failed, info("-1"), old, owner, 7L))
        assertNull(resolveFuistLoans(failed, info("null"), old, owner, 7L))
    }

    @Test fun cachedLoanRowsRequireOwnerAndAccountEpoch() {
        val owner = libraryCacheOwner("account-a")
        val snap = LibLoansSnapshot(listOf(LibLoan("Old title")), 7L, ownerFingerprint = owner)
        assertTrue(snap.belongsTo(owner, 7L))
        assertTrue(!snap.belongsTo(owner, 8L))
        assertTrue(!snap.belongsTo(libraryCacheOwner("account-b"), 7L))
        assertTrue(!snap.belongsTo("", 7L))
    }

    private fun loanPage(total: Int, rows: IntRange, status: Int = 3): PortalClient.Envelope {
        val items = rows.joinToString(",") {
            """{"bookname":"Book $it","borrowTime":"2026-01-02","limitedTime":"2026-03-04","status":$status}"""
        }
        val data = AppJson.Lenient.parseToJsonElement("""{"items":[$items],"totalCount":"$total"}""")
        return PortalClient.Envelope(true, "", 0, data)
    }

    @Test fun readsAllActiveLoanPagesWithPortalDates() = runBlocking {
        var calls = 0
        val loans = readFuistLoanDetails { params ->
            calls++
            assertEquals(mapOf("flag" to "123", "currentPage" to "$calls", "pageSize" to "10"), params)
            if (calls == 1) loanPage(11, 1..10) else loanPage(11, 11..11)
        }!!
        assertEquals(2, calls)
        assertEquals(11, loans.size)
        assertEquals("Book 11", loans.last().title)
        assertEquals("2026-01-02", loans.first().loanDateIso)
        assertEquals("2026-03-04", loans.first().dueDateIso)
    }

    @Test fun rejectsIncompleteRepeatedOrReturnedLoanPages() = runBlocking {
        assertTrue(readFuistLoanDetails { loanPage(0, 1..0) }!!.isEmpty())
        assertNull(readFuistLoanDetails { loanPage(1, 1..0) })
        assertNull(readFuistLoanDetails { loanPage(20, 1..10) })
        assertNull(readFuistLoanDetails { loanPage(1, 1..1, 4) })
        assertNull(readFuistLoanDetails {
            if (it["currentPage"] == "1") loanPage(11, 1..10) else loanPage(12, 11..12)
        })
    }
}
