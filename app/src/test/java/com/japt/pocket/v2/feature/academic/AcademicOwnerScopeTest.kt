package com.japt.pocket.v2.feature.academic

import com.japt.pocket.v2.data.zf.AcademicOwnerScope
import com.japt.pocket.v2.data.zf.AcademicScopedBundle
import com.japt.pocket.v2.data.zf.AcademicSnapshotValue
import com.japt.pocket.v2.data.zf.academicScopedBundles
import com.japt.pocket.v2.data.zf.ZfAcademicStatusSnapshot
import com.japt.pocket.v2.data.zf.ZfEnrolledCoursesSnapshot
import com.japt.pocket.v2.data.zf.ZfStudentProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AcademicOwnerScopeTest {
    private val accountA = AcademicOwnerScope("a".repeat(64), 1, 1)
    private val accountB = AcademicOwnerScope("b".repeat(64), 1, 2)

    @Test
    fun switchingOwnersClearsImmediatelyAndDelayedOldUpdatesNeverEnterNewBundle() = runTest {
        val active = MutableStateFlow<AcademicOwnerScope?>(accountA)
        val streamA = MutableStateFlow<AcademicScopedBundle?>(
            AcademicScopedBundle(
                accountA,
                profile = AcademicSnapshotValue(ZfStudentProfile(name = "旧账号 fixture"), 1),
                status = AcademicSnapshotValue(ZfAcademicStatusSnapshot(warningChecked = true, warningCount = 1), 1),
            ),
        )
        val streamB = MutableStateFlow<AcademicScopedBundle?>(null)
        val received = mutableListOf<AcademicScopedBundle>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            academicScopedBundles(active) { scope ->
                if (scope == accountA) streamA.filterNotNull() else streamB.filterNotNull()
            }.collect { received += it }
        }
        runCurrent()
        assertEquals("旧账号 fixture", received.last().profile?.value?.name)
        active.value = accountB
        runCurrent()
        assertEquals(AcademicScopedBundle(accountB), received.last())
        val switchIndex = received.size
        streamA.value = AcademicScopedBundle(accountA, profile = AcademicSnapshotValue(ZfStudentProfile(name = "旧账户迟到"), 2))
        runCurrent()
        assertEquals(switchIndex, received.size)
        streamB.value = AcademicScopedBundle(
            accountB,
            profile = AcademicSnapshotValue(ZfStudentProfile(name = "新账号 fixture"), 3),
            enrolled = AcademicSnapshotValue(ZfEnrolledCoursesSnapshot(xnm = "2026", xqm = "3"), 3),
        )
        runCurrent()
        assertEquals("新账号 fixture", received.last().profile?.value?.name)
        assertNull(received.last().status)
        active.value = null
        runCurrent()
        assertEquals(AcademicScopedBundle(null), received.last())
    }

    @Test
    fun staleCategoryClearsInsteadOfRenderingEmptyOrInvisibleFilter() {
        assertEquals("必修", normalizedAcademicCategory("必修", listOf("必修", "选修")))
        assertEquals("", normalizedAcademicCategory("旧类别", listOf("必修", "选修")))
        assertEquals("", normalizedAcademicCategory("必修", listOf("必修")))
        assertEquals("", normalizedAcademicCategory("必修", emptyList()))
    }

    @Test
    fun bufferedDataIsRejectedForDifferentOwnerOrEpochEvenBeforeNewBundleArrives() {
        val stale = AcademicScopedBundle(accountA, profile = AcademicSnapshotValue(ZfStudentProfile(name = "fixture"), 1))
        assertEquals(stale, stale.forScope(accountA))
        assertEquals(AcademicScopedBundle(accountB), stale.forScope(accountB))
        assertEquals(AcademicScopedBundle(null), stale.forScope(null))
        val sameOwnerNewEpoch = accountA.copy(zfEpoch = 3)
        assertEquals(AcademicScopedBundle(sameOwnerNewEpoch), stale.forScope(sameOwnerNewEpoch))
        assertTrue(stale.forScope(sameOwnerNewEpoch).profile == null)
    }
}
