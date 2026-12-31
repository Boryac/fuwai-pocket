package com.japt.pocket.v2.data.countdown

import com.japt.pocket.v2.data.countdown.ZfExamSyncRepository.Companion.toCountdown
import com.japt.pocket.v2.data.zf.ZfExamItem
import com.japt.pocket.v2.data.zf.ZfExamParser
import com.japt.pocket.v2.data.zf.ZfRowsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZfExamCountdownTest {
    private val scopeA = "fuist-zf:first:2026:3:"
    private val scopeB = "fuist-zf:second:2026:3:"
    private val scopeNext = "fuist-zf:first:2026:12:"

    @Test
    fun officialRowMapsToCountdownWithStableScopeAndExactClock() {
        val exams = (ZfExamParser.parseChecked(
            """{"items":[{"kcmc":"线性代数","ksmc":"期末","kssj":"2027年1月8日 9：00-11：00","cdmc":"A101","zwh":"12"}],"totalResult":1,"totalPage":1}""",
        ) as ZfRowsResult.Data<List<ZfExamItem>>).value
        val exam = requireNotNull(exams.single().toCountdown(scopeA))

        assertEquals("2027-01-08", exam.date)
        assertEquals("09:00-11:00", exam.time)
        assertEquals("A101 · 座位 12", exam.location)
        assertEquals(exam.sourceKey, exams.single().toCountdown(scopeA)?.sourceKey)
        assertFalse(exam.sourceKey == exams.single().toCountdown(scopeB)?.sourceKey)
        assertEquals("09:00", exam.examReminderTargetOrNull()?.time)
        assertEquals("正方教务考试", exam.examReminderTargetOrNull()?.title)
        assertFalse(exam.examReminderTargetOrNull()?.location.orEmpty().contains("A101"))
    }

    @Test
    fun unknownDateIsNotACountdownAndDateOnlyNeverGetsAnInventedAlarm() {
        val exams = (ZfExamParser.parseChecked(
            """{"items":[{"kcmc":"待安排","kssj":"待定"},{"kcmc":"仅公布日期","ksrq":"2027-01-08"}]}""",
        ) as ZfRowsResult.Data<List<ZfExamItem>>).value
        assertNull(exams[0].toCountdown(scopeA))
        val dateOnly = requireNotNull(exams[1].toCountdown(scopeA))
        assertEquals("2027-01-08", dateOnly.date)
        assertTrue(dateOnly.time.isEmpty())
        assertNull(dateOnly.examReminderTargetOrNull())
        assertEquals("", dateOnly.copy(sourceKey = "").examReminderTargetOrNull()?.time)
    }

    @Test
    fun oldSchoolOtherAccountAndOtherTermNeverLeakIntoTheActiveTable() {
        val manual = exam("man", "")
        val legacy = exam("legacy", "old-school-row", modified = true)
        val oldA = exam("a", scopeA + "exam", modified = true)
        val newB = exam("b", scopeB + "exam")
        val all = CountdownSnapshot(items = listOf(manual, legacy, oldA), syncMeta = meta("first", scopeA))
        assertEquals(setOf("man"), CountdownRepository.visibleSnapshot(all, null).items.map { it.id }.toSet())
        assertEquals(setOf("man"), CountdownRepository.visibleSnapshot(all, "second").items.map { it.id }.toSet())
        assertEquals(setOf("man", "a"), CountdownRepository.visibleSnapshot(all, "first").items.map { it.id }.toSet())

        val switched = CountdownRepository.mergeZfExams(all, listOf(newB), meta("second", scopeB))
        assertEquals(setOf("man", "b"), switched.items.map { it.id }.toSet())
        assertEquals(setOf("legacy", "a"), switched.archivedExamItems.map { it.id }.toSet())
        assertTrue(CountdownRepository.visibleSnapshot(switched, "second").archivedExamItems.isEmpty())

        val nextTerm = CountdownRepository.mergeZfExams(all, listOf(exam("new", scopeNext + "exam")), meta("first", scopeNext))
        assertEquals(setOf("man", "new"), nextTerm.items.map { it.id }.toSet())
        val empty = CountdownRepository.mergeZfExams(all, emptyList(), meta("first", scopeA))
        assertEquals(setOf("man"), empty.items.map { it.id }.toSet())
    }

    @Test
    fun sameExamRetainsEditsAndDismissalsButRestoringOnlyAffectsItsOwnTerm() {
        val edited = exam("edited", scopeA + "edited", modified = true)
        val incoming = listOf(exam("fresh", edited.sourceKey), exam("new", scopeA + "dismissed"))
        val otherDismissed = scopeB + "other"
        val old = CountdownSnapshot(
            items = listOf(edited),
            dismissedSourceKeys = setOf(incoming[1].sourceKey, otherDismissed),
        )
        val synced = CountdownRepository.mergeZfExams(old, incoming, meta("first", scopeA))
        assertEquals(listOf(edited), synced.items)
        val restored = CountdownRepository.mergeZfExams(old, incoming, meta("first", scopeA), resetUserOverrides = true)
        assertEquals(setOf("fresh", "new"), restored.items.map { it.title }.toSet())
        assertEquals(setOf(otherDismissed), restored.dismissedSourceKeys)
    }

    private fun meta(owner: String, prefix: String) = ServerExamSyncMeta(zfOwner = owner, zfScopePrefix = prefix)

    private fun exam(id: String, sourceKey: String, modified: Boolean = false) = CampusCountdown(
        id = id,
        title = id,
        date = "2027-01-08",
        sourceKey = sourceKey,
        userModified = modified,
    )
}
