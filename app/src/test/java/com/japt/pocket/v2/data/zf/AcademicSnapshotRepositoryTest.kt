package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.data.db.CachedSnapshot
import com.japt.pocket.v2.data.db.EncryptedCacheStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AcademicSnapshotRepositoryTest {
    @Test
    fun repositoryPinsEachReadToOwnerAndPreservesIndependentFreshness() = runTest {
        val cache = mockk<EncryptedCacheStore>()
        val scope = AcademicOwnerScope("a".repeat(64), 1, 2)
        val calendar = ZfCalendarInfo(xnm = "2026", xqm = "3")
        val enrolled = ZfEnrolledCoursesSnapshot(xnm = "2026", xqm = "3")
        every {
            cache.observe(ownerScopedKey(ZfSyncCoordinator.KEY_CALENDAR, scope.owner), ZfCalendarInfo.serializer())
        } returns flowOf(CachedSnapshot(calendar, 10L))
        every {
            cache.observe(ownerScopedKey(ZfSyncCoordinator.KEY_PROFILE, scope.owner), ZfStudentProfile.serializer())
        } returns flowOf(null)
        every {
            cache.observe(ownerScopedKey(ZfSyncCoordinator.KEY_ENROLLED, scope.owner), ZfEnrolledCoursesSnapshot.serializer())
        } returns flowOf(CachedSnapshot(enrolled, 80L))
        every {
            cache.observe(ownerScopedKey(ZfSyncCoordinator.KEY_STATUS, scope.owner), ZfAcademicStatusSnapshot.serializer())
        } returns flowOf(CachedSnapshot(ZfAcademicStatusSnapshot(), 100L))
        val snapshot = AcademicSnapshotRepository(cache).observe(flowOf(scope)).last()
        assertEquals(scope, snapshot.scope)
        assertEquals(AcademicSnapshotValue(calendar, 10L), snapshot.calendar)
        assertEquals(AcademicSnapshotValue(enrolled, 80L), snapshot.enrolled)
        assertEquals(100L, snapshot.status?.updatedAtMillis)
        assertNull(snapshot.profile)
    }
}
