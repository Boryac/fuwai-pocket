package com.japt.pocket.v2.feature.schedule

import com.japt.pocket.v2.domain.schedule.TimeSlot
import com.japt.pocket.v2.domain.schedule.TimeTable
import org.junit.Assert.*
import org.junit.Test

class ScheduleSettingsTimetableTest {
    @Test fun missingOrEmptyTableDisplaysCanonicalElevenSlots() {
        for (table in listOf(null, TimeTable())) {
            val result = scheduleDisplayTimeTable(table)
            assertEquals((1..11).toList(), result.slots.map { it.index })
            assertEquals("08:25", result.slots.first().start)
            assertEquals("13:55", result.slots[4].start)
            assertEquals("20:55", result.slots.last().end)
        }
    }

    @Test fun configuredLocalScheduleRemainsUnchanged() {
        val local = TimeTable(id = 9L, name = "Local", slots = listOf(TimeSlot(1, "09:00", "09:45")))
        assertSame(local, scheduleDisplayTimeTable(local))
    }
}
