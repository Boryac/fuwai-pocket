package com.japt.pocket.v2.feature.home

import com.japt.pocket.v2.data.portal.PortalAcademicCalendar
import com.japt.pocket.v2.data.portal.PortalOverviewSnapshot
import com.japt.pocket.v2.data.zf.ZfCalendarInfo
import com.japt.pocket.v2.domain.auth.AuthKind
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class HomeWeekLabelTest {
    private val local = HomeCourseFocus(localWeek = 3, totalWeeks = 18, hasAnyCourseInSemester = true)
    private val tick = Instant.parse("2026-09-14T02:00:00Z").toEpochMilli()
    private fun portal(week: Int?, total: Int?) = PortalOverviewSnapshot(
        academicCalendar = PortalAcademicCalendar(week, total, null),
    )

    @Test fun officialPortalWeekWithoutTotalDoesNotBorrowLocalOrZfTotal() {
        val state = HomeUiState(
            connectedKinds = setOf(AuthKind.CAS),
            overview = portal(17, null),
            courseFocus = local,
            zfCalendar = ZfCalendarInfo(startDate = "2026-08-30", endDate = "2027-01-16", totalWeeks = 20),
            clockTickMillis = tick,
        )
        assertEquals("门户 · 第 17 周", homeWeekLabel(state))
        assertEquals("门户 · 第 17/20 周", homeWeekLabel(state.copy(overview = portal(17, 20))))
        assertEquals("门户 · 第 17 周", homeWeekLabel(state.copy(overview = portal(17, 12))))
    }

    @Test fun stalePortalAndLocalWeekAreSourceLabeledAndUnknownOmitted() {
        assertEquals("门户缓存 · 第 17 周", homeWeekLabel(HomeUiState(overview = portal(17, null), courseFocus = local)))
        assertEquals("本地课表 · 第 3/18 周", homeWeekLabel(HomeUiState(courseFocus = local)))
        assertNull(homeWeekLabel(HomeUiState(courseFocus = local.copy(hasAnyCourseInSemester = false))))
        assertNull(homeWeekLabel(HomeUiState()))
    }

    @Test fun validDatedTeachingCalendarUsesItsOwnWeekAndTotal() {
        val state = HomeUiState(
            zfCalendar = ZfCalendarInfo(startDate = "2026-08-30", endDate = "2027-01-16", totalWeeks = 20),
            clockTickMillis = tick,
            courseFocus = local,
        )
        assertEquals("教务校历 · 第 3/20 周", homeWeekLabel(state))
        assertEquals("本地课表 · 第 3/18 周", homeWeekLabel(state.copy(
            zfCalendar = state.zfCalendar?.copy(endDate = "2026-09-01"),
        )))
    }
}
