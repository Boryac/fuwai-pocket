package com.japt.pocket.v2.feature.academic

import com.japt.pocket.v2.data.zf.ZfAcademicParser
import com.japt.pocket.v2.data.zf.ZfCalendarInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AcademicPublicCalendarTest {
    private fun date(raw: String) = LocalDate.parse(raw)

    @Test
    fun verifiedPublicDatesExposeOnlyActualAcademicIntervals() {
        val fall = requireNotNull(academicCalendarForDisplay(false, null, date("2026-12-27")))
        assertEquals("2026-08-30", fall.startDate)
        assertEquals("2027-01-16", fall.endDate)
        assertEquals(20, fall.totalWeeks)
        assertEquals(18, fall.currentWeek(date("2026-12-27")))
        assertEquals(18, fall.currentWeek(date("2026-12-28")))
        assertEquals(ZfAcademicParser.FUIST_PUBLIC_CALENDAR_URL, fall.sourceUrl)
        assertTrue(fall.classDates.isEmpty())

        val spring = requireNotNull(academicCalendarForDisplay(false, null, date("2027-02-21")))
        assertEquals("12", spring.xqm)
        assertEquals("2027-07-03", spring.endDate)
        assertEquals(19, spring.totalWeeks)
        assertEquals(1, spring.currentWeek(date("2027-02-21")))
        for (gap in listOf("2026-08-29", "2027-01-17", "2027-02-20", "2027-07-04", "2028-01-01")) {
            assertNull(academicCalendarForDisplay(false, null, date(gap)))
        }
    }

    @Test
    fun loggingOutNeverDisplaysStalePersonalCalendarEvenDuringStateTransition() {
        val personal = ZfCalendarInfo(
            xnm = "2025", xqm = "3", startDate = "2025-09-01",
            endDate = "2026-01-10", totalWeeks = 19, classDates = listOf("2025-09-01"),
        )
        assertEquals(personal, academicCalendarForDisplay(true, personal, date("2026-12-27")))
        val fallback = requireNotNull(academicCalendarForDisplay(false, personal, date("2026-12-27")))
        assertEquals("2026", fallback.xnm)
        assertTrue(fallback.classDates.isEmpty())
        assertNull(academicCalendarForDisplay(false, personal, date("2027-01-31")))
    }
}
