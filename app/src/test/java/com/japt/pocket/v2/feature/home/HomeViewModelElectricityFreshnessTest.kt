package com.japt.pocket.v2.feature.home

import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.data.auth.AuthAccountInfo
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.countdown.CampusCountdown
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.db.CachedSnapshot
import com.japt.pocket.v2.data.electricity.ElectricityRepository
import com.japt.pocket.v2.data.electricity.ElectricitySnapshot
import com.japt.pocket.v2.data.electricity.WanxiaoConfig
import com.japt.pocket.v2.data.portal.PortalOverviewSnapshot
import com.japt.pocket.v2.data.portal.OwnedPortalCache
import com.japt.pocket.v2.data.portal.PortalRepository
import com.japt.pocket.v2.data.portal.PortalProfile
import com.japt.pocket.v2.data.portal.PortalRefreshReport
import com.japt.pocket.v2.data.prefs.HomeLayoutEditCoordinator
import com.japt.pocket.v2.data.prefs.NetworkStatusChecker
import com.japt.pocket.v2.data.prefs.SyncRefreshStrategy
import com.japt.pocket.v2.data.prefs.UiPrefs
import com.japt.pocket.v2.data.prefs.UiPrefsStore
import com.japt.pocket.v2.data.schedule.ScheduleRepository
import com.japt.pocket.v2.data.wanxiao.WanxiaoCardRepository
import com.japt.pocket.v2.data.wanxiao.WanxiaoCardSnapshot
import com.japt.pocket.v2.data.zf.GradeRepository
import com.japt.pocket.v2.data.zf.ZfCalendarInfo
import com.japt.pocket.v2.data.zf.ZfStudentProfile
import com.japt.pocket.v2.data.zf.ZfSyncCoordinator
import com.japt.pocket.v2.domain.auth.AuthKind
import com.japt.pocket.v2.domain.schedule.Course
import com.japt.pocket.v2.domain.schedule.Semester
import com.japt.pocket.v2.domain.schedule.TimeTable
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelElectricityFreshnessTest {

    private val dispatcher = StandardTestDispatcher()
    private var viewModel: HomeViewModel? = null
    private lateinit var electricityFlow: MutableStateFlow<ElectricitySnapshot?>
    private lateinit var electricityRepository: ElectricityRepository
    private lateinit var portalRepository: PortalRepository
    private lateinit var portalCacheFlow: MutableStateFlow<OwnedPortalCache<PortalOverviewSnapshot>?>
    private lateinit var wanxiaoCardRepository: WanxiaoCardRepository
    private lateinit var gradeRepository: GradeRepository
    private lateinit var zfSyncCoordinator: ZfSyncCoordinator
    private lateinit var accountFlow: MutableStateFlow<AuthAccountInfo>
    private lateinit var casEpochFlow: MutableStateFlow<Long>
    private lateinit var casVersionFlow: MutableStateFlow<Long>
    private lateinit var prefsFlow: MutableStateFlow<UiPrefs>
    private var wifiAvailable: Boolean = true
    private lateinit var kindsFlow: MutableStateFlow<Set<AuthKind>>

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        viewModel?.viewModelScope?.cancel()
        viewModel = null
        Dispatchers.resetMain()
    }

    @Test
    fun fuistDoesNotRequestDisabledElectricityEvenWhenLegacyConfigExists() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(updatedAtMillis = 0L))
        vm.ensureLoaded(maxAgeMs = MAX_AGE_MS)
        val manualRefresh = vm.refreshOverview()
        runCurrent()

        assertEquals(null, manualRefresh)
        coVerify(exactly = 0) { electricityRepository.refresh() }
        coVerify(exactly = 0) { portalRepository.refreshOverview(any()) }
        coVerify(exactly = 0) { wanxiaoCardRepository.refreshCard() }
    }

    @Test
    fun verifiedFuistOverviewRefreshesOnLoginAndManualPullWithoutDuplicateRequests() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), casConnected = true)
        runCurrent()
        coVerify(exactly = 1) { portalRepository.refreshOverview(any()) }

        vm.ensureLoaded(maxAgeMs = MAX_AGE_MS)
        vm.ensureLoaded(maxAgeMs = MAX_AGE_MS)
        runCurrent()
        coVerify(exactly = 1) { portalRepository.refreshOverview(any()) }

        var waiting = false
        var cancelled = false
        coEvery { portalRepository.refreshOverview(any()) } coAnswers {
            waiting = true
            try { awaitCancellation() } finally { cancelled = true }
        }
        val pull = vm.refreshOverview()
        runCurrent()
        assertTrue(waiting)
        assertEquals(null, vm.refreshOverview())
        vm.ensureLoaded()
        runCurrent()
        coVerify(exactly = 2) { portalRepository.refreshOverview(any()) }
        pull?.cancelAndJoin()
        assertTrue(cancelled)
        coVerify(exactly = 0) { electricityRepository.refresh() }
        coVerify(exactly = 0) { wanxiaoCardRepository.refreshCard() }
    }

    @Test
    fun casAccountChangeCancelsOldOverviewAndRejectsItsLateResult() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), casConnected = true)
        runCurrent()
        var cancelled = false
        coEvery { portalRepository.refreshOverview(any()) } coAnswers {
            if (casEpochFlow.value == 0L) {
                try { awaitCancellation() } finally { cancelled = true }
            } else portalReport("new-account")
        }
        vm.refreshOverview()
        runCurrent()
        casEpochFlow.value = 1L
        accountFlow.value = accountFlow.value.copy(casAccountHint = "new-account")
        repeat(100) {
            runCurrent()
            if (vm.state.value.overview.profile?.userId == "new-account") return@repeat
            Thread.sleep(5L)
        }
        assertTrue(cancelled)
        assertEquals("new-account", vm.state.value.overview.profile?.userId)
        coVerify(exactly = 3) { portalRepository.refreshOverview(any()) }
    }

    @Test
    fun cachedOverviewFromPreviousAccountCannotRenderEvenBeforeCacheFlowInvalidates() = runHomeTest {
        val vm = createAndSettle(
            electricitySnapshot(0L), casConnected = true,
            preferences = UiPrefs(syncRefreshStrategy = SyncRefreshStrategy.MANUAL_ONLY),
        )
        fun cached(epoch: Long, owner: String, value: String, updatedAt: Long) =
            OwnedPortalCache(CachedSnapshot(PortalOverviewSnapshot(profile = PortalProfile(value, value)), updatedAt), epoch, owner)

        portalCacheFlow.value = cached(0L, "initial-account", "old-private-profile", 123L)
        runCurrent()
        assertEquals("old-private-profile", vm.state.value.overview.profile?.userId)
        assertEquals(123L, vm.state.value.overviewUpdatedAt)

        // Room has not delivered invalidation yet; the retained cache still belongs to A.
        casEpochFlow.value = 1L
        accountFlow.value = accountFlow.value.copy(casAccountHint = "new-account")
        runCurrent()
        assertEquals("old-private-profile", portalCacheFlow.value?.snapshot?.value?.profile?.userId)
        assertEquals(null, vm.state.value.overview.profile)
        assertEquals(0L, vm.state.value.overviewUpdatedAt)

        // Even a cache emitted in the new epoch must have the current owner.
        portalCacheFlow.value = cached(1L, "initial-account", "wrong-owner", 456L)
        runCurrent()
        assertEquals(null, vm.state.value.overview.profile)

        portalCacheFlow.value = cached(1L, "new-account", "new-private-profile", 789L)
        runCurrent()
        assertEquals("new-private-profile", vm.state.value.overview.profile?.userId)
        assertEquals(789L, vm.state.value.overviewUpdatedAt)
        coVerify(exactly = 0) { portalRepository.refreshOverview(any()) }
    }

    @Test
    fun manualOnlyStartupAndResumeDoNotRefreshButExplicitPullDoes() = runHomeTest {
        val vm = createAndSettle(
            electricitySnapshot(0L), casConnected = true,
            preferences = UiPrefs(syncRefreshStrategy = SyncRefreshStrategy.MANUAL_ONLY),
        )
        vm.ensureLoaded()
        runCurrent()
        coVerify(exactly = 0) { portalRepository.refreshOverview(any()) }
        vm.refreshHomeData()?.join()
        runCurrent()
        coVerify(exactly = 1) { portalRepository.refreshOverview(any()) }
    }

    @Test
    fun automaticOverviewHonorsWifiAndBackgroundSettingsFromStore() = runHomeTest {
        val vm = createAndSettle(
            electricitySnapshot(0L), casConnected = true,
            preferences = UiPrefs(syncRefreshStrategy = SyncRefreshStrategy.WIFI_ONLY_AUTO, backgroundSyncEnabled = false),
            wifiConnected = false,
        )
        vm.ensureLoaded()
        runCurrent()
        coVerify(exactly = 0) { portalRepository.refreshOverview(any()) }
        prefsFlow.value = prefsFlow.value.copy(backgroundSyncEnabled = true)
        vm.ensureLoaded()
        runCurrent()
        coVerify(exactly = 0) { portalRepository.refreshOverview(any()) }
        wifiAvailable = true
        vm.ensureLoaded()
        runCurrent()
        coVerify(exactly = 1) { portalRepository.refreshOverview(any()) }
    }

    @Test
    fun sameAccountSessionRotationDoesNotCancelOrDuplicateInFlightOverview() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), casConnected = true)
        val pending = CompletableDeferred<PortalRefreshReport>()
        coEvery { portalRepository.refreshOverview(any()) } coAnswers { pending.await() }
        val active = vm.refreshOverview() ?: error("Manual refresh was not started")
        runCurrent()
        casVersionFlow.value = 1L
        runCurrent()
        casVersionFlow.value = 2L
        vm.ensureLoaded()
        runCurrent()
        assertTrue(active.isActive)
        coVerify(exactly = 2) { portalRepository.refreshOverview(any()) }
        pending.complete(portalReport("initial-account"))
        active.join()
        runCurrent()
        coVerify(exactly = 2) { portalRepository.refreshOverview(any()) }
    }

    @Test
    fun manualPullJobWaitsForTeachingEvenWhenPortalFinishesFirst() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), zfConnected = true, casConnected = true)
        val pendingGrade = CompletableDeferred<Unit>()
        coEvery { gradeRepository.refreshAll(any()) } coAnswers { pendingGrade.await() }
        val joined = vm.refreshHomeData() ?: error("Both data sources should be eligible")
        runCurrent()
        coVerify(exactly = 2) { portalRepository.refreshOverview(any()) }
        coVerify(exactly = 1) { gradeRepository.refreshAll(0L) }
        assertTrue(joined.isActive)
        pendingGrade.complete(Unit)
        runCurrent()
        joined.join()
        assertTrue(joined.isCompleted)
    }

    private fun portalReport(owner: String) = PortalRefreshReport(
        snapshot = PortalOverviewSnapshot(profile = PortalProfile(displayName = owner, userId = owner)),
        updatedAtMillis = 1_000_000L,
        failures = emptyList(),
        requiresLogin = false,
        succeededCount = 4,
        totalCount = 4,
        persisted = true,
    )

    @Test
    fun enabledSourceFreshnessDistinguishesStaleOrUndatedCacheFromFreshCache() {
        val now = 3 * MAX_AGE_MS
        assertTrue(HomeRefreshPolicy.isSourceStale(now, 0L, MAX_AGE_MS))
        assertTrue(HomeRefreshPolicy.isSourceStale(now, now - MAX_AGE_MS - 1, MAX_AGE_MS))
        assertFalse(HomeRefreshPolicy.isSourceStale(now, now - MAX_AGE_MS, MAX_AGE_MS))
        assertFalse(HomeRefreshPolicy.isSourceStale(now, now, MAX_AGE_MS))
    }

    @Test
    fun foregroundRefreshRunsScheduleAndGradesThenThrottlesUntilThirtyMinutes() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), zfConnected = true)
        coVerify(exactly = 0) { zfSyncCoordinator.syncScheduleAndCalendar() }
        val visible = backgroundScope.launch { vm.runForegroundTeachingRefresh() }
        runCurrent()
        coVerify(exactly = 1) { zfSyncCoordinator.syncScheduleAndCalendar() }
        coVerify(exactly = 1) { gradeRepository.refreshAll(0L) }

        advanceTimeBy(29 * 60_000L)
        runCurrent()
        coVerify(exactly = 1) { gradeRepository.refreshAll(0L) }
        advanceTimeBy(60_000L)
        runCurrent()
        coVerify(exactly = 2) { gradeRepository.refreshAll(0L) }

        visible.cancelAndJoin()
        advanceTimeBy(30 * 60_000L)
        runCurrent()
        coVerify(exactly = 2) { gradeRepository.refreshAll(0L) }
    }

    @Test
    fun leavingForegroundCancelsTheInFlightAutomaticScheduleBeforeFetchingGrades() = runHomeTest {
        val vm = createAndSettle(electricitySnapshot(0L), zfConnected = true)
        var cancelled = false
        coEvery { zfSyncCoordinator.syncScheduleAndCalendar() } coAnswers {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val visible = backgroundScope.launch { vm.runForegroundTeachingRefresh() }
        runCurrent()
        coVerify(exactly = 1) { zfSyncCoordinator.syncScheduleAndCalendar() }
        visible.cancelAndJoin()
        runCurrent()
        assertTrue(cancelled)
        coVerify(exactly = 0) { gradeRepository.refreshAll(any()) }
    }

    @Test
    fun transientFailureUsesShorterRetryIntervalWithoutInvalidatingSession() {
        val completed = 10_000L
        assertFalse(HomeRefreshPolicy.isTeachingRefreshDue(completed + 4 * 60_000L, completed, failed = true))
        assertTrue(HomeRefreshPolicy.isTeachingRefreshDue(completed + 5 * 60_000L, completed, failed = true))
        assertFalse(HomeRefreshPolicy.isTeachingRefreshDue(completed + 5 * 60_000L, completed, failed = false))
    }

    private fun runHomeTest(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            block()
        } finally {
            // Stop the perpetual VM clock before runTest drains its virtual scheduler;
            // @After happens only after runTest returns, including failed assertions.
            viewModel?.viewModelScope?.cancel()
            runCurrent()
        }
    }

    private fun electricitySnapshot(updatedAtMillis: Long) = ElectricitySnapshot(
        config = WanxiaoConfig(schoolCode = "10001", roomVerify = "room-101"),
        updatedAtMillis = updatedAtMillis,
    )

    private fun TestScope.createAndSettle(
        snapshot: ElectricitySnapshot,
        zfConnected: Boolean = false,
        casConnected: Boolean = false,
        preferences: UiPrefs = UiPrefs(),
        wifiConnected: Boolean = true,
    ): HomeViewModel {
        electricityFlow = MutableStateFlow<ElectricitySnapshot?>(snapshot)
        val scheduler = testScheduler
        val zone = ZoneId.of("Asia/Shanghai")
        val clock = object : Clock() {
            override fun getZone(): ZoneId = zone
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
            override fun instant(): Instant = Instant.ofEpochMilli(1_000_000L + scheduler.currentTime)
        }

        accountFlow = MutableStateFlow(AuthAccountInfo(initialized = true, zfConnected = zfConnected,
            casConnected = casConnected, casAccountHint = if (casConnected) "initial-account" else null))
        casEpochFlow = MutableStateFlow(0L)
        casVersionFlow = MutableStateFlow(0L)
        prefsFlow = MutableStateFlow(preferences)
        wifiAvailable = wifiConnected
        kindsFlow = MutableStateFlow(accountFlow.value.connectedKinds)
        val authSession = mockk<AuthSessionController>(relaxed = true).also { auth ->
            every { auth.accountInfo } returns accountFlow
            every { auth.connectedKinds } returns kindsFlow
            every { auth.casSessionVersion } returns casVersionFlow
            every { auth.casAccountEpoch } returns casEpochFlow
            every { auth.zfSessionVersion } returns MutableStateFlow(0L)
            every { auth.zfAccountEpoch } returns MutableStateFlow(0L)
            every { auth.currentCasAccountEpoch() } answers { casEpochFlow.value }
            every { auth.isConnected(any()) } answers { firstArg<AuthKind>() in accountFlow.value.connectedKinds }
        }
        portalCacheFlow = MutableStateFlow(null)
        portalRepository = mockk<PortalRepository>(relaxed = true).also { portal ->
            every { portal.observeOwnedOverview() } returns portalCacheFlow
            coEvery { portal.refreshOverview(any()) } answers {
                if (!casConnected) throw AssertionError("Portal overview unavailable without CAS")
                portalReport("initial-account")
            }
        }
        val scheduleRepository = mockk<ScheduleRepository>(relaxed = true).also { schedule ->
            every { schedule.activeSemester } returns MutableStateFlow<Semester?>(null)
            every { schedule.activeCourses } returns MutableStateFlow<List<Course>>(emptyList())
            every { schedule.timeTables } returns MutableStateFlow<List<TimeTable>>(emptyList())
            coEvery { schedule.ensureBootstrap(any()) } returns mockk<Semester>(relaxed = true)
        }
        gradeRepository = mockk(relaxed = true)
        zfSyncCoordinator = mockk<ZfSyncCoordinator>(relaxed = true).also { zf ->
            every { zf.observeProfile() } returns MutableStateFlow<CachedSnapshot<ZfStudentProfile>?>(null)
            every { zf.observeCalendar() } returns MutableStateFlow<CachedSnapshot<ZfCalendarInfo>?>(null)
        }
        wanxiaoCardRepository = mockk<WanxiaoCardRepository>(relaxed = true).also { card ->
            every { card.observeSnapshot() } returns MutableStateFlow<CachedSnapshot<WanxiaoCardSnapshot>?>(null)
            every { card.sessionConnected } returns MutableStateFlow(false)
            every { card.hasLoginSession() } returns false
            coEvery { card.refreshCard() } throws AssertionError("未登录完美校园不应刷新校园卡")
        }
        val countdownRepository = mockk<CountdownRepository>(relaxed = true).also { countdown ->
            every { countdown.observeAll() } returns MutableStateFlow<List<CampusCountdown>>(emptyList())
        }
        electricityRepository = mockk<ElectricityRepository>(relaxed = true).also { electricity ->
            every { electricity.observeSnapshot() } returns electricityFlow
            coEvery { electricity.refresh() } returns snapshot
        }
        val uiPrefsStore = mockk<UiPrefsStore>(relaxed = true).also { prefs ->
            every { prefs.flow } returns prefsFlow
        }
        val networkStatusChecker = mockk<NetworkStatusChecker>(relaxed = true).also { net ->
            every { net.isOnline() } returns true
            every { net.isWifiConnected() } answers { wifiAvailable }
            every { net.shouldAllowAutoRefresh(any(), any()) } answers {
                secondArg<Boolean>() && when (firstArg<SyncRefreshStrategy>()) {
                    SyncRefreshStrategy.AUTO_SMART -> true
                    SyncRefreshStrategy.WIFI_ONLY_AUTO -> wifiAvailable
                    SyncRefreshStrategy.MANUAL_ONLY -> false
                }
            }
        }

        val vm = HomeViewModel(
            authSession = authSession,
            portalRepository = portalRepository,
            scheduleRepository = scheduleRepository,
            zfSyncCoordinator = zfSyncCoordinator,
            gradeRepository = gradeRepository,
            wanxiaoCardRepository = wanxiaoCardRepository,
            countdownRepository = countdownRepository,
            electricityRepository = electricityRepository,
            uiPrefsStore = uiPrefsStore,
            homeLayoutEditCoordinator = HomeLayoutEditCoordinator(),
            networkStatusChecker = networkStatusChecker,
            clock = clock,
        )
        viewModel = vm
        backgroundScope.launch { vm.state.collect {} }
        repeat(200) {
            runCurrent()
            if (vm.state.value.electricity?.config?.isConfigured == true) return vm
            Thread.sleep(10L)
        }
        assertTrue("首页状态未汇总电费快照", false)
        return vm
    }

    private companion object {
        const val MAX_AGE_MS = 5 * 60_000L
    }
}
