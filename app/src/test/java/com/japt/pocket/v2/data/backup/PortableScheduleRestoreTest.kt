package com.japt.pocket.v2.data.backup

import com.japt.pocket.v2.data.db.*
import com.japt.pocket.v2.domain.schedule.*
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PortableScheduleRestoreTest {
    private class Fixture : ScheduleDao by mockk<ScheduleDao>(relaxed = true) {
        val tables = mutableListOf<TimeTableEntity>()
        val semesters = mutableListOf<SemesterEntity>()
        val courses = mutableListOf<CourseEntity>()
        var active: Long? = null
        override suspend fun upsertTimeTable(entity: TimeTableEntity): Long {
            tables += entity
            return 900L
        }
        override suspend fun upsertSemester(entity: SemesterEntity): Long {
            semesters += entity
            return 800L
        }
        override suspend fun upsertCourses(list: List<CourseEntity>) { courses += list }
        override suspend fun setActiveSemester(id: Long) { active = id }
        override suspend fun restorePortableSchedule(semesters: List<SemesterEntity>, tables: List<TimeTableEntity>, courses: List<CourseEntity>): Int =
            super<ScheduleDao>.restorePortableSchedule(semesters, tables, courses)
    }

    @Test fun portableForeignIdsNeverOverwriteExistingRows() = runBlocking {
        val dao = Fixture()
        val result = dao.restorePortableSchedule(
            listOf(Semester(id = 1L, isActive = true).toEntity()),
            listOf(TimeTable(id = 2L).toEntity()),
            listOf(Course(id = 3L, semesterId = 1L, timeTableId = 2L, source = "zf").toEntity()),
        )
        assertEquals(1, result)
        assertEquals(0L, dao.tables.single().id)
        assertEquals(0L, dao.semesters.single().id)
        assertEquals(0L, dao.courses.single().id)
        assertEquals(800L, dao.courses.single().semesterId)
        assertEquals(900L, dao.courses.single().timeTableId)
        assertEquals("backup", dao.courses.single().source)
        assertEquals(800L, dao.active)
    }
}
