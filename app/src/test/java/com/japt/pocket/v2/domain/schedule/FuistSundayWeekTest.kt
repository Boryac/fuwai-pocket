package com.japt.pocket.v2.domain.schedule

import com.japt.pocket.v2.data.db.SemesterEntity
import com.japt.pocket.v2.data.db.toDomain
import com.japt.pocket.v2.data.db.toEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FuistSundayWeekTest {
    private val sunday = Semester(
        id = 42L, name = "2026-2027", term = 1,
        startDate = "2026-08-30", totalWeeks = 20, weekStartDay = 7,
    )
    private fun date(raw: String) = LocalDate.parse(raw)

    @Test
    fun sundayAcademicWeekKeepsIsoDayAndChronologicalDates() {
        assertEquals(date("2026-08-30"), WeekCalculator.dateOf(sunday, 1, 7))
        assertEquals(date("2026-08-31"), WeekCalculator.dateOf(sunday, 1, 1))
        assertEquals(date("2026-09-05"), WeekCalculator.dateOf(sunday, 1, 6))
        assertEquals(date("2026-08-31"), WeekCalculator.mondayOf(sunday, 1))
        assertEquals((0..6).map { date("2026-08-30").plusDays(it.toLong()) }, WeekCalculator.datesOfWeek(sunday, 1))
        assertEquals(0, WeekCalculator.weekOf(sunday, date("2026-08-29")))
        assertEquals(17, WeekCalculator.weekOf(sunday, date("2026-12-26")))
        assertEquals(18, WeekCalculator.weekOf(sunday, date("2026-12-27")))
        assertEquals(18, WeekCalculator.weekOf(sunday, date("2026-12-28")))
        assertEquals(20, WeekCalculator.weekOf(sunday, date("2027-01-16")))
        assertEquals(0, WeekCalculator.weekOf(sunday, date("2027-01-17")))
        assertNull(WeekCalculator.dateOf(sunday, 1, 0))
        assertNull(WeekCalculator.dateOf(sunday, 1, 8))
        assertEquals(2, WeekCalculator.weekOf(sunday, date("2026-09-06")))
    }

    @Test
    fun personalCourseSessionsFollowSundayBoundaryAndOldManualWeekUnchanged() {
        val classes = listOf(
            Course(name = "Monday", day = 1, sections = listOf(1), weeks = setOf(18)),
            Course(name = "Sunday", day = 7, sections = listOf(1), weeks = setOf(18)),
        )
        val sessions = SessionExpander.sessionsInWeek(classes, sunday, 18, null)
        assertEquals(listOf(date("2026-12-27"), date("2026-12-28")), sessions.map { it.date })
        assertEquals("Sunday", SessionExpander.sessionsOn(classes, sunday, date("2026-12-27"), null).single().course.name)
        assertEquals("Monday", SessionExpander.sessionsOn(classes, sunday, date("2026-12-28"), null).single().course.name)
        val manual = sunday.copy(weekStartDay = 1)
        assertEquals(date("2026-08-24"), WeekCalculator.dateOf(manual, 1, 1))
        assertEquals(date("2026-08-30"), WeekCalculator.dateOf(manual, 1, 7))
        assertEquals(18, WeekCalculator.weekOf(manual, date("2026-12-27")))
        assertEquals(19, WeekCalculator.weekOf(manual, date("2026-12-28")))
    }

    @Test
    fun weekStartRoundTripsRoomModelAndOldSerializedBackupsRemainMonday() {
        assertEquals(7, sunday.toEntity().toDomain().weekStartDay)
        val legacy = SemesterEntity(1L, "2026-2027", 1, "2026-08-30", 20, true)
        assertEquals(1, legacy.toDomain().weekStartDay)
        val encoded = Json.encodeToString(Semester.serializer(), sunday)
        assertEquals(sunday, Json.decodeFromString(Semester.serializer(), encoded))
        val beforeField = Json.decodeFromString(
            Semester.serializer(),
            """{"id":1,"name":"2026-2027","term":1,"startDate":"2026-08-30","totalWeeks":20}""",
        )
        assertEquals(1, beforeField.weekStartDay)
    }
}
