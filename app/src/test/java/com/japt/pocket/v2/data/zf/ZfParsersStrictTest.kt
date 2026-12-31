package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.time.CampusTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class ZfParsersStrictTest {

    private fun <T> dataOf(result: ZfRowsResult<T>): ZfRowsResult.Data<T> =
        result as? ZfRowsResult.Data<T> ?: throw AssertionError("expected Data but was $result")

    private fun assertFailure(result: ZfRowsResult<*>) {
        assertTrue("expected Failure but was $result", result is ZfRowsResult.Failure)
    }

    private inline fun <reified T : Throwable> expectThrows(block: () -> Unit): T {
        var thrown: Throwable? = null
        try {
            block()
        } catch (t: Throwable) {
            thrown = t
        }
        val actual = thrown ?: throw AssertionError("expected ${T::class.java.simpleName} but nothing was thrown")
        if (actual is T) return actual
        throw AssertionError("expected ${T::class.java.simpleName} but got $actual", actual)
    }

    // ---------- 成绩 ----------

    @Test
    fun gradesBlankNonJsonAndHtmlAreFailuresNotEmptyResults() {
        assertFailure(ZfGradeParser.parseChecked(""))
        assertFailure(ZfGradeParser.parseChecked("   "))
        assertFailure(ZfGradeParser.parseChecked("<html><body>login</body></html>"))
        assertFailure(ZfGradeParser.parseChecked("null"))
        assertFailure(ZfGradeParser.parseChecked("{\"success\":true}"))
    }

    @Test
    fun gradesBusinessFailureWinsEvenWhenRowsArePresent() {
        val result = ZfGradeParser.parseChecked(
            """{"success":false,"message":"会话已失效，请重新登录","rows":[{"kcmc":"高等数学","bfzcj":"90"}]}""",
        )
        val failure = result as? ZfRowsResult.Failure ?: throw AssertionError("expected Failure but was $result")
        assertEquals("会话已失效，请重新登录", failure.message)
        val codeFailure = ZfGradeParser.parseChecked("""{"code":"500","msg":"系统繁忙","total":0}""")
        assertTrue((codeFailure as? ZfRowsResult.Failure)?.message?.contains("系统繁忙") == true)
    }

    @Test
    fun explicitEmptyGradesIsRealEmptyButUnknownRowsAreMalformed() {
        val empty = dataOf(ZfGradeParser.parseChecked("""{"code":"0","rows":[]}"""))
        assertTrue(empty.explicitRows)
        assertTrue(empty.value.isEmpty())
        val totalZero = dataOf(ZfGradeParser.parseChecked("""{"success":true,"totalResult":0}"""))
        assertTrue(totalZero.value.isEmpty())
        assertFailure(ZfGradeParser.parseChecked("""{"code":"0","rows":[{"foo":"bar"}]}"""))
        val nestedEmpty = dataOf(ZfGradeParser.parseChecked("""{"success":true,"data":{"items":[]}}"""))
        assertTrue(nestedEmpty.value.isEmpty())
    }

    @Test
    fun gradeRowsKeepRetakeMakeupAndNormalLabelsSeparately() {
        val json = """
            {"success":true,"rows":[
              {"kcmc":"高等数学","kch":"C001","jsxm":"李老师","bfzcj":"78","jd":"2.8","xf":"3","ksxzmc":"重修","bz":"","xnm":"2025","xqm":"3"},
              {"kcmc":"高等数学","kch":"C001","jsxm":"李老师","bfzcj":"82","jd":"3.2","xf":"3","ksxzmc":"补考","xnm":"2025","xqm":"3"},
              {"kcmc":"大学英语","kch":"C002","jsxm":"王老师","bfzcj":"90","jd":"4.0","xf":"2","ksxzmc":"正常考试","xnm":"2025","xqm":"3"}
            ]}
        """.trimIndent()
        val grades = dataOf(ZfGradeParser.parseChecked(json)).value
        assertEquals(3, grades.size)
        val retake = grades.first { it.examType == "重修" }
        val makeup = grades.first { it.examType == "补考" }
        val normal = grades.first { it.examType == "正常考试" }
        assertTrue(retake.isRetake)
        assertTrue(retake.isRetakeCourse)
        assertFalse(retake.isMakeup)
        assertEquals("重修", retake.attemptLabel)
        assertTrue(makeup.isMakeup)
        assertFalse(makeup.isRetakeCourse)
        assertEquals("补考", makeup.attemptLabel)
        assertFalse(normal.isRetake)
        assertTrue(normal.isNormalAttempt)
        assertEquals("正常考试", normal.attemptLabel)
        assertEquals(78.0, retake.score!!, 0.0001)
        assertEquals(3.0, retake.credit!!, 0.0001)
        assertEquals("C001", retake.code)
        assertEquals("李老师", retake.teacher)

        val stats = ZfGradeParser.stats(grades)
        assertEquals("高数两条、英语一条，只按课程计一次", 2, stats.count)
        assertEquals(3, grades.size)
    }

    @Test
    fun gradesRejectIncompleteMixedPrimitiveAndWrongTermButKeepUnpublishedScores() {
        for (raw in listOf(
            """{"items":[],"totalResult":5}""",
            """{"items":[{"kcmc":"数学"}],"totalPage":2}""",
            """{"items":["error"]}""",
            """{"items":[{"kcmc":"数学"},{"foo":"bar"}]}""",
        )) assertFailure(ZfGradeParser.parseChecked(raw))
        val grade = dataOf(ZfGradeParser.parseChecked("""{"cjData":[{"kcmc":"数学","xnm":"2026","xqm":"3"}]}""")).value.single()
        assertNull(grade.score)
        assertTrue(ZfGradeParser.matchesRequestedTerm(grade, "2026", "3"))
        assertFalse(ZfGradeParser.matchesRequestedTerm(grade, "2026", "12"))
        assertFalse(ZfGradeParser.matchesRequestedTerm(grade, "2025", "3"))
    }

    @Test
    fun timetableKeepsRealPracticeWeeksButRejectsCorruptTimeAndPartialRows() {
        val timed = """{"kcmc":"数学","xqj":"2","jcs":"1-2","zcd":"1-16周"}"""
        val practice = """{"kcmc":"实训","qsjsz":"第9周"}"""
        val entries = dataOf(ZfScheduleParser.parseChecked("""{"kbList":[$timed],"sjkList":[$practice]}""")).value
        assertEquals(2, entries.size)
        assertEquals(0, entries.last().day)
        assertEquals(setOf(9), entries.last().weeks)
        for (raw in listOf(
            """{"kbList":[$timed,"bad"]}""",
            """{"kbList":[$timed,{"kcmc":"物理","xqj":"2","jcs":"1-2"}]}""",
            """{"kbList":[{"kcmc":"物理","xqj":"9","jcs":"1-2","zcd":"1"}]}""",
            """{"kbList":[{"kcmc":"物理","xqj":"2","jcs":"invalid","zcd":"1"}]}""",
            """{"kbList":[],"totalResult":4}""",
        )) assertFailure(ZfScheduleParser.parseChecked(raw))
    }

    @Test
    fun requestedTermNeverRelabelsStaleCalendarAndSundayRangeIsExact() {
        val old = """<input id="ksrq" value="2026-02-22"><input id="jsrq" value="2026-07-04">"""
        assertNull(ZfAcademicParser.parseCalendarHtml(old, "2026", "3"))
        val new = """<input id="ksrq" value="2026-08-30"><input id="jsrq" value="2027-01-16">"""
        val calendar = requireNotNull(ZfAcademicParser.parseCalendarHtml(new, "2026", "3"))
        assertEquals(20, calendar.totalWeeks)
        assertEquals(java.time.LocalDate.of(2026,8,30) to java.time.LocalDate.of(2026,9,5), calendar.weekDateRange(1))
        assertEquals(2, calendar.currentWeek(java.time.LocalDate.of(2026,9,6)))
    }

    @Test
    fun normalizeXqmMapsOnlyKnownTermCodes() {
        assertEquals("3", ZfGradeParser.normalizeXqm("3"))
        assertEquals("3", ZfGradeParser.normalizeXqm("1"))
        assertEquals("3", ZfGradeParser.normalizeXqm("第一学期"))
        assertEquals("12", ZfGradeParser.normalizeXqm("12"))
        assertEquals("12", ZfGradeParser.normalizeXqm("2"))
        assertEquals("12", ZfGradeParser.normalizeXqm("第二学期"))
        assertEquals("16", ZfGradeParser.normalizeXqm("16"))
        assertEquals("16", ZfGradeParser.normalizeXqm("3学期"))
        assertNull(ZfGradeParser.normalizeXqm("9"))
        assertNull(ZfGradeParser.normalizeXqm("abc"))
    }

    // ---------- 考试 ----------

    @Test
    fun examsDistinguishRealEmptyFromBrokenOrFailedResponses() {
        val empty = dataOf(ZfExamParser.parseChecked("""{"success":true,"rows":[]}"""))
        assertTrue(empty.value.isEmpty())
        assertTrue(empty.explicitRows)
        assertFailure(ZfExamParser.parseChecked(""))
        assertFailure(ZfExamParser.parseChecked("<html></html>"))
        assertFailure(ZfExamParser.parseChecked("""{"success":true}"""))
        val failed = ZfExamParser.parseChecked("""{"success":false,"msg":"未登录","rows":[]}""")
        assertEquals("未登录", (failed as? ZfRowsResult.Failure)?.message)
        assertFailure(ZfExamParser.parseChecked("""{"success":true,"rows":[{"foo":"bar"}]}"""))
    }

    @Test
    fun examsRejectPartialContradictoryOrMixedTables() {
        assertTrue(dataOf(ZfExamParser.parseChecked("""{"items":[],"totalResult":0,"totalPage":0}""")).value.isEmpty())
        assertFailure(ZfExamParser.parseChecked("""{"items":[],"totalResult":5}"""))
        assertFailure(ZfExamParser.parseChecked("""{"items":[{"kcmc":"课程"}],"totalPage":2}"""))
        assertFailure(ZfExamParser.parseChecked("""{"items":["error"]}"""))
        assertFailure(ZfExamParser.parseChecked("""{"items":[{"kcmc":"课程"},{"unexpected":"结构变化"}]}"""))
        assertFailure(ZfExamParser.parseChecked("""{"code":403,"items":[{"kcmc":"课程"}]}"""))
        assertFailure(ZfExamParser.parseChecked("""{"msg":"会话过期，请先登录","items":[]}"""))
    }

    @Test
    fun incompleteCalendarDoesNotInventSemesterWeeks() {
        assertNull(ZfAcademicParser.parseCalendarHtml("""<input id="ksrq" value="2026-08-30">""", "2026", "3"))
        assertNull(ZfAcademicParser.parseCalendarHtml("""<input id="ksrq" value="2026-08-30"><input id="jsrq" value="2026-08-01">""", "2026", "3"))
    }

    @Test
    fun examRowsAreMappedAndInvalidCalendarDateIsDropped() {
        val json = """
            {"success":true,"rows":[
              {"kcmc":"高等数学","ksmc":"期末考试","kssj":"2026年1月8日 09:00-11:00","cdmc":"A101","zwh":"12","xqmc":"本部校区","kkxy":"数学学院","xf":"3","xnm":"2025","xqm":"第一学期"},
              {"kcmc":"大学英语","kssj":"2026-02-30 09:00"}
            ]}
        """.trimIndent()
        val exams = dataOf(ZfExamParser.parseChecked(json)).value
        assertEquals(2, exams.size)
        val math = exams.first { it.courseName == "高等数学" }
        assertEquals("期末考试", math.examName)
        assertEquals("A101", math.room)
        assertEquals("12", math.seatNo)
        assertEquals("本部校区", math.campus)
        assertEquals("2026-01-08", math.dateIso)
        assertEquals("2025", math.xnm)
        assertEquals("3", math.xqm)
        val bad = exams.first { it.courseName == "大学英语" }
        assertEquals("", bad.dateIso)
        assertNull(bad.daysUntil(java.time.LocalDate.of(2026, 1, 1)))
    }

    // ---------- 空闲教室 ----------

    @Test
    fun roomsDistinguishRealEmptyFromBrokenOrFailedResponses() {
        val empty = dataOf(ZfRoomParser.parseChecked("""{"success":true,"data":{"list":[]}}"""))
        assertTrue(empty.value.isEmpty())
        assertFailure(ZfRoomParser.parseChecked(""))
        assertFailure(ZfRoomParser.parseChecked("not-json"))
        assertFailure(ZfRoomParser.parseChecked("""{"success":true}"""))
        val failed = ZfRoomParser.parseChecked("""{"success":false,"msg":"会话失效","rows":[]}""")
        assertEquals("会话失效", (failed as? ZfRowsResult.Failure)?.message)
        assertFailure(ZfRoomParser.parseChecked("""{"rows":[{"foo":"bar"}]}"""))
    }

    @Test
    fun roomRowsMapBuildingStatusAndFreeState() {
        val json = """
            {"rows":[
              {"cdmc":"A101","xqmc":"本部校区","jxlmc":"一号教学楼","syzt":"空闲"},
              {"CDMC":"B202","XQMC":"本部校区","JXLMC":"二号教学楼","SYZT":"占用","ZWS":"0"}
            ]}
        """.trimIndent()
        val entries = dataOf(ZfRoomParser.parseChecked(json)).value
        assertEquals(2, entries.size)
        val a = entries.first { it.name == "A101" }
        assertEquals("本部校区 · 一号教学楼", a.building)
        assertEquals("空闲", a.statusText)
        assertTrue(ZfRoomParser.isFree(a.statusText) == true)
        val b = entries.first { it.name == "B202" }
        assertEquals("占用", b.statusText)
        assertFalse(ZfRoomParser.isFree(b.statusText) == true)
        assertNull(ZfRoomParser.isFree(""))
    }

    // ---------- 选课名单 / 评教 / 预警 ----------

    @Test
    fun enrolledCoursesRejectFailuresAndParseValidRows() {
        val valid = """
            {"rows":[
              {"kcmc":"高等数学","kch":"C001","xf":"3","kcxzmc":"必修","jsxx":"01/李老师","jxdd":"A101;A102","cxbj":"1"},
              {"kcmc":"大学英语","kch":"C002","xf":"2"}
            ]}
        """.trimIndent()
        val checked = dataOf(ZfAcademicParser.parseEnrolledCoursesChecked(valid))
        assertEquals(2, checked.value.size)
        val math = ZfAcademicParser.parseEnrolledCoursesJson(valid).first()
        assertEquals("高等数学", math.courseName)
        assertEquals("李老师", math.teacher)
        assertEquals("A101 / A102", math.locationText)
        assertEquals(3.0, math.creditValue, 0.0001)
        assertTrue(math.isRetake)
        assertEquals("2", ZfAcademicParser.parseEnrolledCoursesJson(valid)[1].credit)

        val empty = dataOf(ZfAcademicParser.parseEnrolledCoursesChecked("""{"success":true,"rows":[]}"""))
        assertTrue(empty.value.isEmpty())
        expectThrows<AppError.Parse> { ZfAcademicParser.parseEnrolledCoursesJson("") }
        expectThrows<AppError.Parse> { ZfAcademicParser.parseEnrolledCoursesJson("<html></html>") }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseEnrolledCoursesJson("""{"success":false,"msg":"登录已失效","rows":[]}""")
        }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseEnrolledCoursesJson("""{"success":true,"rows":[{"foo":"bar"}]}""")
        }
    }

    @Test
    fun evalPendingRejectsFailuresAndCountsOnlyRealPendingRows() {
        val json = """
            {"rows":[
              {"kcmc":"高数","pjzt":"未评"},
              {"kcmc":"英语","pjzt":"已评"},
              {"kcmc":"体育","zt":"1"},
              {"kcmc":"实验","tjzt":"已提交"}
            ]}
        """.trimIndent()
        assertEquals(1, dataOf(ZfAcademicParser.parseEvalPendingChecked(json)).value)
        assertEquals(1, ZfAcademicParser.parseEvalPendingCount(json))
        assertEquals(0, ZfAcademicParser.parseEvalPendingCount("""{"success":true,"rows":[]}"""))
        expectThrows<AppError.Parse> { ZfAcademicParser.parseEvalPendingCount("") }
        expectThrows<AppError.Parse> { ZfAcademicParser.parseEvalPendingCount("null") }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseEvalPendingCount("""{"success":false,"msg":"登录已失效","rows":[]}""")
        }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseEvalPendingCount("""{"success":true,"rows":[{"foo":"bar"}]}""")
        }
    }

    @Test
    fun academicWarningsAllowOnlyTrueEmptyButRejectFailuresAndMalformedRows() {
        expectThrows<AppError.Parse> { ZfAcademicParser.parseAcademicWarnings("") }
        expectThrows<AppError.Parse> { ZfAcademicParser.parseAcademicWarnings("   ") }
        expectThrows<AppError.Parse> { ZfAcademicParser.parseAcademicWarnings("null") }
        expectThrows<AppError.Parse> { ZfAcademicParser.parseAcademicWarnings(" null ") }
        assertTrue(ZfAcademicParser.parseAcademicWarnings("""{"success":true,"rows":[]}""").isEmpty())
        val valid = """{"rows":[{"yjlxmc":"学业预警","yjyy":"不及格课程过多","xnmc":"2025-2026"}]}"""
        assertEquals(listOf("学业预警 · 不及格课程过多 · 2025-2026"), ZfAcademicParser.parseAcademicWarnings(valid))
        expectThrows<AppError.Parse> { ZfAcademicParser.parseAcademicWarnings("<html>login</html>") }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseAcademicWarnings("""{"success":false,"msg":"登录已失效","rows":[]}""")
        }
        expectThrows<AppError.Parse> {
            ZfAcademicParser.parseAcademicWarnings("""{"success":true,"rows":[{"foo":"bar"}]}""")
        }
    }

    @Test
    fun fuistRoomOptionsNeverInventAnotherSchoolAndKeepServerOrder() {
        val unknown = ZfAcademicParser.parseRoomOptionsHtml("<html><body></body></html>")
        assertEquals(listOf(""), unknown.campuses.map { it.code })
        assertEquals(listOf(""), unknown.buildings.map { it.code })
        val actual = ZfAcademicParser.parseRoomOptionsHtml("""
            <select name="xqh_id"><option value="">全部</option><option value="F">福建校区</option></select>
            <select name="lh"><option value="12">教学楼甲</option><option value="01">教学楼乙</option></select>
        """.trimIndent())
        assertEquals(listOf("", "F"), actual.campuses.map { it.code })
        assertEquals(listOf("", "12", "01"), actual.buildings.map { it.code })
        assertFalse(FreeRoomRepository.BOOKING_VERIFIED_FOR_SCHOOL)
    }

    @Test
    fun academicAndRoomSnapshotsRejectPartialMixedAndUnknownResponses() {
        for (raw in listOf(
            """{"items":[],"totalResult":5}""",
            """{"items":[],"totalPage":2}""",
            """{"items":["error"]}""",
            """{"data":{"success":false,"items":[],"msg":"会话失效"}}""",
            """{"foo":[]}""",
        )) {
            assertFailure(ZfRoomParser.parseChecked(raw))
            assertFailure(ZfAcademicParser.parseAcademicWarningsChecked(raw))
            assertFailure(ZfAcademicParser.parseEnrolledCoursesChecked(raw))
            assertFailure(ZfAcademicParser.parseEvalPendingChecked(raw))
        }
        assertFailure(ZfRoomParser.parseChecked("""{"items":[{"cdmc":"A101"},{"foo":"bar"}]}"""))
        assertFailure(ZfAcademicParser.parseAcademicWarningsChecked("""{"items":[{"yjyy":"预警"},{"xnm":"2026"}]}"""))
        assertFailure(ZfAcademicParser.parseEnrolledCoursesChecked("""{"items":[{"kcmc":"数学"},{"kcmc":""}]}"""))
        assertFailure(ZfAcademicParser.parseEvalPendingChecked("""{"items":[{"kcmc":"数学"}]}"""))
    }

    @Test
    fun gradeSemesterDefaultsUseShanghaiCampusDateNotDeviceDefaultTimeZone() {
        val shanghai = CampusTime.today()
        // 选取一个此刻日期与上海不同的时区作为“设备时区”，验证无参默认值不随之漂移。
        val foreign = ZoneId.getAvailableZoneIds()
            .map(ZoneId::of)
            .firstOrNull { LocalDate.now(it) != shanghai }
            ?: error("需要找到与上海日期不同的时区")

        val original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(foreign))
        try {
            assertEquals(ZfGradeParser.fallbackSemesters(shanghai), ZfGradeParser.fallbackSemesters())
            assertEquals(ZfGradeParser.currentSemester(shanghai), ZfGradeParser.currentSemester())
            assertEquals(ZfGradeParser.currentAcademicYear(shanghai), ZfGradeParser.currentAcademicYear())
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
