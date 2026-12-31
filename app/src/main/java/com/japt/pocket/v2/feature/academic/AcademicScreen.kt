package com.japt.pocket.v2.feature.academic

import com.japt.pocket.v2.core.time.CampusTime
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton

import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor

import com.japt.pocket.v2.core.designsystem.AppRadii
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.japt.pocket.v2.core.designsystem.AppElevation
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.AppMotion
import com.japt.pocket.v2.core.designsystem.HyperPullToRefreshBox
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.rememberReduceMotion
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.core.designsystem.BentoCard
import com.japt.pocket.v2.core.designsystem.EmptyStateCard
import com.japt.pocket.v2.core.designsystem.ErrorStateCard
import com.japt.pocket.v2.core.designsystem.ExpressiveSectionHeader
import com.japt.pocket.v2.core.designsystem.FreshnessBadge
import com.japt.pocket.v2.core.designsystem.SkeletonHeroCard
import com.japt.pocket.v2.core.designsystem.SkeletonListItems
import com.japt.pocket.v2.core.designsystem.StatusPill
import com.japt.pocket.v2.core.designsystem.tabular
import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.error.toUserMessage
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.zf.zfAccountOwner
import com.japt.pocket.v2.data.zf.ZfAcademicStatusSnapshot
import com.japt.pocket.v2.data.zf.AcademicOwnerScope
import com.japt.pocket.v2.data.zf.AcademicSnapshotRepository
import com.japt.pocket.v2.data.zf.ZfAcademicParser
import com.japt.pocket.v2.data.zf.ZfCalendarInfo
import com.japt.pocket.v2.data.zf.ZfEnrolledCourse
import com.japt.pocket.v2.data.zf.ZfEnrolledCoursesSnapshot
import com.japt.pocket.v2.data.zf.ZfStudentProfile
import com.japt.pocket.v2.data.zf.ZfSyncCoordinator
import com.japt.pocket.v2.domain.auth.AuthKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class AcademicUiState(
    val casConnected: Boolean = false,
    val zfConnected: Boolean = false,
    val calendar: ZfCalendarInfo? = null,
    val profile: ZfStudentProfile? = null,
    val enrolledCourses: List<ZfEnrolledCourse> = emptyList(),
    /** null=尚未成功同步过选课名单；非 null 且 courses 为空=教务明确返回的真实空课表。 */
    val enrolledSnapshot: ZfEnrolledCoursesSnapshot? = null,
    val status: ZfAcademicStatusSnapshot? = null,
    val calendarUpdatedAtMillis: Long = 0L,
    val enrollmentUpdatedAtMillis: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
    val requiresZfLogin: Boolean = false,
    val moduleErrors: Map<String, String> = emptyMap(),
) {
    val preferredLoginKind: AuthKind
        get() = AuthKind.ZF

    val hasAnyCachedData: Boolean
        get() = calendar != null || profile != null || enrolledSnapshot != null || enrolledCourses.isNotEmpty() || status != null
}

private data class AcademicLoadStatus(
    val scope: AcademicOwnerScope? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val requiresZfLogin: Boolean = false,
    val moduleErrors: Map<String, String> = emptyMap(),
)

@HiltViewModel
class AcademicViewModel @Inject constructor(
    private val authSession: AuthSessionController,
    private val syncCoordinator: ZfSyncCoordinator,
    private val snapshotRepository: AcademicSnapshotRepository,
) : ViewModel() {

    private val loadStatus = MutableStateFlow(AcademicLoadStatus())
    private var syncJob: Job? = null
    private var lastSyncedVersion: Long = Long.MIN_VALUE
    private var lastSyncedScope: AcademicOwnerScope? = null
    private val publishedScope = MutableStateFlow<AcademicOwnerScope?>(null)

    /** Epoch changes invalidate a published identity before accountInfo publishes its replacement. */
    private fun currentAcademicScope(): AcademicOwnerScope? {
        val published = publishedScope.value ?: return null
        return published.takeIf {
            authSession.currentCasAccountEpoch() == it.casEpoch &&
                authSession.currentZfAccountEpoch() == it.zfEpoch &&
                zfAccountOwner(authSession.accountInfo.value) == it.owner
        }
    }

    private val ownerScope = combine(
        publishedScope, authSession.casAccountEpoch, authSession.zfAccountEpoch,
    ) { published, cas, zf ->
        published?.takeIf { it.casEpoch == cas && it.zfEpoch == zf }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val dataBundle = snapshotRepository.observe(ownerScope)

    val state: StateFlow<AcademicUiState> = combine(
        authSession.connectedKinds,
        ownerScope,
        dataBundle,
        loadStatus,
    ) { kinds, scope, tagged, load ->
        val current = currentAcademicScope()?.takeIf { it == scope && AuthKind.ZF in kinds }
        // A buffered old bundle can still be emitted during a switch; never accept it for the new owner.
        val bundle = tagged.forScope(current)
        val st = load.takeIf { it.scope == current } ?: AcademicLoadStatus()
        AcademicUiState(
            casConnected = AuthKind.CAS in kinds,
            zfConnected = current != null && AuthKind.ZF in kinds,
            calendar = bundle.calendar?.value,
            profile = bundle.profile?.value,
            enrolledCourses = bundle.enrolled?.value?.courses.orEmpty(),
            enrolledSnapshot = bundle.enrolled?.value,
            status = bundle.status?.value,
            calendarUpdatedAtMillis = bundle.calendar?.updatedAtMillis ?: 0L,
            enrollmentUpdatedAtMillis = bundle.enrolled?.updatedAtMillis ?: 0L,
            loading = st.loading,
            error = st.error,
            requiresZfLogin = st.requiresZfLogin,
            moduleErrors = st.moduleErrors,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0),
        initialValue = AcademicUiState(),
    )

    init {
        // Match the coordinator's synchronous publication capture; a queued observer must not
        // stamp an old account with a newer epoch during account-cache invalidation.
        viewModelScope.launch(Dispatchers.Unconfined) {
            authSession.accountInfo.collect { info ->
                publishedScope.value = zfAccountOwner(info)?.let {
                    AcademicOwnerScope(it, authSession.currentCasAccountEpoch(), authSession.currentZfAccountEpoch())
                }
            }
        }
        viewModelScope.launch {
            combine(ownerScope, authSession.zfSessionVersion) { scope, ver -> scope to ver }
                .distinctUntilChanged()
                .collectLatest { (scope, ver) ->
                    if (scope != lastSyncedScope) {
                        syncJob?.cancel()
                        syncJob = null
                        loadStatus.value = AcademicLoadStatus(scope)
                        lastSyncedVersion = Long.MIN_VALUE
                        lastSyncedScope = scope
                    }
                    if (scope != null && scope == currentAcademicScope() && ver != lastSyncedVersion) {
                        val isInitial = lastSyncedVersion == Long.MIN_VALUE
                        lastSyncedVersion = ver
                        if (isInitial) delay(220L)
                        if (scope == currentAcademicScope()) refresh()
                    }
                }
        }
    }

    private fun publishStatus(scope: AcademicOwnerScope, status: AcademicLoadStatus) {
        if (scope == currentAcademicScope()) loadStatus.value = status.copy(scope = scope)
    }

    fun refresh(): Job? {
        val scope = currentAcademicScope()
        if (scope == null || !authSession.isConnected(AuthKind.ZF)) {
            // During an account switch do not display an old account or announce a false logout.
            if (!authSession.isConnected(AuthKind.ZF)) {
                loadStatus.value = AcademicLoadStatus(
                    error = "请连接教务账号以同步个人选课与学籍档案。",
                    requiresZfLogin = true,
                )
            }
            return null
        }
        if (syncJob?.isActive == true) return null
        val job = viewModelScope.launch {
            if (scope != currentAcademicScope()) return@launch
            publishStatus(scope, AcademicLoadStatus(loading = true))
            try {
                var failures = emptyMap<String, Throwable>()
                syncCoordinator.refreshAcademicOnly(onModuleFailures = { failures = it })
                val labels = mapOf("calendar" to "校历", "profile" to "学籍", "enrolled" to "选课", "evaluation" to "评教", "warnings" to "预警")
                publishStatus(scope, AcademicLoadStatus(
                    moduleErrors = failures.mapValues { (key, cause) -> "${labels[key]}：${cause.toUserMessage()}" },
                    requiresZfLogin = failures.values.any { it is AppError.ReLoginRequired },
                ))
            } catch (e: CancellationException) {
                publishStatus(scope, AcademicLoadStatus())
                throw e
            } catch (e: AppError.ReLoginRequired) {
                publishStatus(scope, AcademicLoadStatus(error = e.toUserMessage(), requiresZfLogin = true))
            } catch (e: Throwable) {
                publishStatus(scope, AcademicLoadStatus(error = e.toUserMessage()))
            }
        }
        syncJob = job
        return job
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AcademicScreen(
    onBack: () -> Unit,
    onOpenLogin: (AuthKind) -> Unit,
    viewModel: AcademicViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val reduceMotion = rememberReduceMotion()

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            TopAppBar(
                title = { Text("校历与学业") },
                navigationIcon = {
                    AppleGlassBackButton(onBack)
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PrimaryTabRow(selectedTabIndex = tabIndex) {
                listOf("官方校历", "本期选课", "学籍与状态").forEachIndexed { idx, label ->
                    Tab(
                        selected = tabIndex == idx,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tabIndex = idx
                        },
                        text = { Text(label) },
                    )
                }
            }

            HyperPullToRefreshBox(
                onRefreshJob = { viewModel.refresh() },
                enabled = state.zfConnected,
                modifier = Modifier.weight(1f),
            ) {
                if (!state.zfConnected && tabIndex != 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        item(key = "unauth") {
                            EmptyStateCard(
                                icon = AppIcons.CalendarMonth,
                                title = "登录正方教务",
                                message = "登录后可查看个人选课、学籍信息和评教状态。",
                                actionLabel = "登录正方教务",
                                onAction = { onOpenLogin(state.preferredLoginKind) },
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = tabIndex,
                        transitionSpec = {
                            fadeIn(
                                animationSpec = if (reduceMotion) snap<Float>() else AppMotion.enterSpec<Float>(),
                            ) togetherWith fadeOut(
                                animationSpec = if (reduceMotion) snap<Float>() else AppMotion.exitSpec<Float>(),
                            )
                        },
                        label = "academic_tab",
                    ) { activeTab ->
                        if (activeTab != 0 && !state.zfConnected) {
                            Box(Modifier.fillMaxSize().padding(16.dp)) {
                                EmptyStateCard(
                                    icon = AppIcons.CalendarMonth,
                                    title = "登录后查看",
                                    message = "登录教务后可查看个人学业信息。",
                                    actionLabel = "登录教务账号",
                                    onAction = { onOpenLogin(AuthKind.ZF) },
                                )
                            }
                        } else when (activeTab) {
                            0 -> CalendarTab(
                                state = state.copy(error = state.error ?: state.moduleErrors["calendar"]),
                                onOpenLogin = onOpenLogin,
                                onRefresh = { viewModel.refresh() },
                            )
                            1 -> EnrolledCoursesTab(
                                state = state.copy(error = state.error ?: state.moduleErrors["enrolled"]),
                                onOpenLogin = onOpenLogin,
                                onRefresh = { viewModel.refresh() },
                            )
                            else -> ProfileAndStatusTab(
                                state = state.copy(error = state.error ?: listOfNotNull(state.moduleErrors["profile"], state.moduleErrors["evaluation"], state.moduleErrors["warnings"]).joinToString("\n").ifBlank { null }),
                                onOpenLogin = onOpenLogin,
                                onRefresh = { viewModel.refresh() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Public display is never inserted into the authenticated state/cache and never reveals a stale account. */
internal fun academicCalendarForDisplay(
    zfConnected: Boolean,
    personalCalendar: ZfCalendarInfo?,
    today: LocalDate,
): ZfCalendarInfo? =
    personalCalendar.takeIf { zfConnected } ?: ZfAcademicParser.publicFuistCalendarForDate(today)

@Composable
private fun CalendarTab(
    state: AcademicUiState,
    onOpenLogin: (AuthKind) -> Unit,
    onRefresh: () -> Unit,
) {
    var showAllWeeks by remember { mutableStateOf(false) }
    val today by produceState(initialValue = CampusTime.today()) {
        while (true) {
            delay(60_000L)
            value = CampusTime.today()
        }
    }
    val cal = remember(state.zfConnected, state.calendar, today) {
        academicCalendarForDisplay(state.zfConnected, state.calendar, today)
    }
    val publicFallback = !state.zfConnected || state.calendar == null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "official_calendar_link") {
            val uriHandler = LocalUriHandler.current
            var openError by remember { mutableStateOf(false) }
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Text("福州外语外贸学院 · 官方校历", fontWeight = FontWeight.SemiBold)
                Text(
                    "2026–2027 学年，教务处公示原图；无需登录。教学调整以学校通知为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    openError = runCatching {
                        uriHandler.openUri(ZfAcademicParser.FUIST_PUBLIC_CALENDAR_URL)
                    }.isFailure
                }) { Text("查看教务处校历原文") }
                if (openError) Text("无法打开浏览器，请稍后重试。", color = MaterialTheme.colorScheme.error)
            }
        }
        if (!state.error.isNullOrBlank()) {
            item(key = "cal_err") {
                AcademicErrorCard(state = state, onOpenLogin = onOpenLogin, onRefresh = onRefresh)
            }
        }

        if (state.loading && cal == null) {
            item(key = "cal_skel_h") { SkeletonHeroCard() }
            item(key = "cal_skel_l") { SkeletonListItems(count = 4) }
        } else if (cal == null) {
            item(key = "cal_empty") {
                EmptyStateCard(
                    icon = AppIcons.CalendarMonth,
                    title = if (state.zfConnected) "暂未获取到校历" else "暂无已核实的当前校历",
                    message = if (state.zfConnected) "下拉刷新或点击下方按钮同步本学期教学周历。"
                    else "公开校历只覆盖已核实的 2026–2027 学年两个学期，当前日期不在该区间。",
                    actionLabel = if (state.zfConnected) "同步校历" else "登录正方教务",
                    onAction = if (state.zfConnected) onRefresh else { { onOpenLogin(AuthKind.ZF) } },
                )
            }
        } else {
            item(key = "calendar_hero") {
                CalendarHeroCard(
                    calendar = cal,
                    updatedAtMillis = state.calendarUpdatedAtMillis,
                    today = today,
                    publicFallback = publicFallback,
                )
            }
            if (publicFallback && !state.zfConnected) {
                item(key = "personal_calendar_login") {
                    TextButton(onClick = { onOpenLogin(AuthKind.ZF) }) {
                        Text("登录教务，查看个人选课与学籍")
                    }
                }
            }
            item(key = "calendar_weeks_hdr") {
                ExpressiveSectionHeader(
                    title = if (publicFallback) "公开校历周次" else "学期教学周历",
                    trailing = {
                        TextButton(onClick = { showAllWeeks = !showAllWeeks }) {
                            Text(if (showAllWeeks) "只看近期" else "全部 ${cal.totalWeeks} 周")
                            MorphIcon(
                                icon = if (showAllWeeks) AppIcons.ExpandLess else AppIcons.ExpandMore,
                                contentDescription = null,
                                size = 18.dp,
                            )
                        }
                    },
                )
            }
            item(key = "calendar_weeks_list") {
                SemesterWeeksCard(calendar = cal, showAll = showAllWeeks, today = today)
            }
        }
        item(key = "cal_pad") { Spacer(Modifier.height(16.dp)) }
    }
}

internal fun normalizedAcademicCategory(selected: String, categories: List<String>): String =
    selected.takeIf { categories.size > 1 && it in categories }.orEmpty()

@Composable
private fun EnrolledCoursesTab(
    state: AcademicUiState,
    onOpenLogin: (AuthKind) -> Unit,
    onRefresh: () -> Unit,
) {
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    val categories = remember(state.enrolledCourses) {
        state.enrolledCourses.map { it.category }.filter { it.isNotBlank() }.distinct()
    }
    val effectiveCategory = normalizedAcademicCategory(selectedCategory, categories)
    LaunchedEffect(categories, selectedCategory) {
        if (selectedCategory != effectiveCategory) selectedCategory = effectiveCategory
    }
    val visibleCourses = remember(state.enrolledCourses, effectiveCategory) {
        if (effectiveCategory.isBlank()) state.enrolledCourses else state.enrolledCourses.filter { it.category == effectiveCategory }
    }
    val totalCredits = remember(visibleCourses) {
        Math.round(visibleCourses.sumOf { it.creditValue } * 10.0) / 10.0
    }
    val reduceMotion = rememberReduceMotion()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.error.isNullOrBlank()) {
            item(key = "enr_err") {
                AcademicErrorCard(state = state, onOpenLogin = onOpenLogin, onRefresh = onRefresh)
            }
        }

        if (state.loading && state.enrolledCourses.isEmpty()) {
            item(key = "enr_skel") { SkeletonListItems(count = 5) }
        } else if (state.enrolledCourses.isEmpty()) {
            item(key = "enr_empty") {
                val syncedEmpty = state.enrolledSnapshot != null
                EmptyStateCard(
                    icon = AppIcons.MenuBook,
                    title = if (syncedEmpty) "暂无本学期选课记录" else "尚未同步选课名单",
                    message = if (syncedEmpty) {
                        "教务已明确返回空课表；可下拉刷新重试或稍后再查看。"
                    } else {
                        "当前没有可用的选课缓存，下拉刷新或点击下方按钮同步已选课程与学分。"
                    },
                    actionLabel = "同步选课",
                    onAction = onRefresh,
                )
            }
        } else {
            item(key = "enr_summary") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "本学期已选 ${visibleCourses.size} 门课程",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "共 ${totalCredits} 学分",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FreshnessBadge(updatedAtMillis = state.enrollmentUpdatedAtMillis)
                    }
                }
            }

            if (categories.size > 1) {
                item(key = "enr_cats") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = effectiveCategory.isBlank(),
                            onClick = { selectedCategory = "" },
                            label = { Text("全部 (${state.enrolledCourses.size})") },
                        )
                        categories.forEach { cat ->
                            FilterChip(
                                selected = effectiveCategory == cat,
                                onClick = { selectedCategory = if (effectiveCategory == cat) "" else cat },
                                label = { Text(cat) },
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = visibleCourses,
                key = { idx, c -> "${idx}_${c.courseCode}_${c.courseName}" },
            ) { _, course ->
                // 选课条目：入场常规 300ms，排序/移位落位使用 AppMotion.settleSpec；系统“移除动画”时全部关闭。
                val itemMotion = if (reduceMotion) {
                    Modifier
                } else {
                    Modifier.animateItem(
                        fadeInSpec = AppMotion.enterSpec<Float>(),
                        placementSpec = AppMotion.settleSpec<IntOffset>(),
                        fadeOutSpec = AppMotion.exitSpec<Float>(),
                    )
                }
                BentoCard(modifier = Modifier.fillMaxWidth().then(itemMotion)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course.courseName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            val sub = listOf(course.teacher, course.college, course.courseCode)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (course.credit.isNotBlank()) {
                            StatusPill(
                                text = "${course.credit} 学分",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }

                    if (course.category.isNotBlank() || course.isRetake) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (course.category.isNotBlank()) {
                                StatusPill(
                                    text = course.category,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (course.isRetake) {
                                StatusPill(
                                    text = "重修",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }

                    if (course.scheduleText.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formatCourseScheduleText(course.scheduleText),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (course.locationText.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "地点：${course.locationText}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item(key = "enr_pad") { Spacer(Modifier.height(16.dp)) }
    }
}

/**
 * 仅给“星期X”内部加 U+2060 WORD JOINER，避免换行把“星期五”拆成“星 / 期五”。
 * 不删改任何可见文字、节次、周次或分隔符；周末的“六/日/天”同样处理。
 */
internal fun formatCourseScheduleText(raw: String): String {
    if (raw.isEmpty() || raw.indexOf('星') < 0) return raw
    val out = StringBuilder(raw.length + 8)
    for (i in raw.indices) {
        val c = raw[i]
        out.append(c)
        if (i == raw.lastIndex) continue
        val next = raw[i + 1]
        if (c == '星' && next == '期' && i + 2 <= raw.lastIndex && raw[i + 2] in "一二三四五六日天") {
            out.append('\u2060')
        } else if (c == '期' && next in "一二三四五六日天") {
            out.append('\u2060')
        }
    }
    return out.toString()
}

@Composable
private fun ProfileAndStatusTab(
    state: AcademicUiState,
    onOpenLogin: (AuthKind) -> Unit,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!state.error.isNullOrBlank()) {
            item(key = "prof_err") {
                AcademicErrorCard(state = state, onOpenLogin = onOpenLogin, onRefresh = onRefresh)
            }
        }

        if (state.loading && state.profile == null && state.status == null) {
            item(key = "prof_skel") { SkeletonListItems(count = 4) }
        } else {
            state.profile?.takeIf { it.hasAcademicInfo }?.let { prof ->
                item(key = "profile_hdr") { ExpressiveSectionHeader(title = "个人学籍档案") }
                item(key = "profile_card") { AcademicProfileCard(profile = prof) }
            }

            item(key = "status_hdr") { ExpressiveSectionHeader(title = "教务实时状态") }
            item(key = "status_grid") {
                val st = state.status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoCard(
                        modifier = Modifier.weight(1f),
                        containerColor = if ((st?.warningCount ?: 0) > 0) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ) {
                        MorphIcon(
                            icon = if (st?.warningChecked != true || st.warningCount > 0) AppIcons.Warning else AppIcons.CheckCircle,
                            contentDescription = null,
                            tint = if ((st?.warningCount ?: 0) > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            size = 22.dp,
                            active = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("学业预警", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                st == null || !st.warningChecked -> "下拉刷新核查"
                                st.warningCount == 0 -> "状态正常，无预警"
                                else -> "发现 ${st.warningCount} 条预警"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    BentoCard(
                        modifier = Modifier.weight(1f),
                        containerColor = if ((st?.evalPendingCount ?: 0) > 0) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ) {
                        MorphIcon(
                            icon = AppIcons.RateReview,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 22.dp,
                            active = (st?.evalPendingCount ?: 0) > 0,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("学生评教", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                st == null || !st.evalChecked -> "下拉刷新核查"
                                st.evalPendingCount == 0 -> "当前无待评教任务"
                                else -> "有 ${st.evalPendingCount} 门待评教"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            val warnings = state.status?.takeIf { it.warningChecked }?.warnings.orEmpty()
            if (warnings.isNotEmpty()) {
                item(key = "warn_list") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Text("学业预警详情", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        warnings.forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        item(key = "prof_pad") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AcademicErrorCard(
    state: AcademicUiState,
    onOpenLogin: (AuthKind) -> Unit,
    onRefresh: () -> Unit,
) {
    ErrorStateCard(
        title = if (state.requiresZfLogin) "教务会话需要重新连接" else "同步未完成",
        message = state.error.orEmpty(),
        primaryLabel = if (state.requiresZfLogin) "重新连接" else "重试",
        onPrimary = {
            if (state.requiresZfLogin) onOpenLogin(state.preferredLoginKind) else onRefresh()
        },
    )
}

@Composable
private fun CalendarHeroCard(
    calendar: ZfCalendarInfo,
    updatedAtMillis: Long,
    today: LocalDate,
    publicFallback: Boolean,
) {
    val curWeek = remember(calendar, today) { calendar.currentWeek(today) }
    val daysLeft = remember(calendar, today) { calendar.daysUntilEnd(today) }
    val progress = (curWeek.toFloat() / calendar.totalWeeks.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    PrecisionSurface(
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(AppRadii.Control),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        MorphIcon(AppIcons.CalendarMonth, contentDescription = null, size = 18.dp, active = true)
                    }
                }
                Spacer(Modifier.width(10.dp))
                // 更新时间单独放在标题下一行，避免挤占学期标题导致“期”字孤行。
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = calendar.termLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (publicFallback) {
                        StatusPill(
                            text = "公开校历 · 无需登录",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FreshnessBadge(updatedAtMillis = updatedAtMillis)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Text(
                    text = "第 $curWeek 周",
                    style = MaterialTheme.typography.displaySmall.tabular(),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "/ 共 ${calendar.totalWeeks} 周",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(AppRadii.Pill)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(12.dp))
            if (calendar.sourceUrl == ZfAcademicParser.FUIST_PUBLIC_CALENDAR_URL) {
                Text(
                    text = "学校公布校历 · 周日起算；节假日及调课以教务通知为准",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = buildString {
                        append("第1周起 ${calendar.startDate}")
                        if (calendar.endDate.isNotBlank()) append(" · 结课 ${calendar.endDate}")
                    },
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                daysLeft?.let { d ->
                    StatusPill(
                        text = when {
                            d > 0 -> "距结课 ${d} 天"
                            d == 0L -> "今日结课"
                            else -> "本学期已结课"
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun SemesterWeeksCard(
    calendar: ZfCalendarInfo,
    showAll: Boolean,
    today: LocalDate,
) {
    val curWeek = remember(calendar, today) { calendar.currentWeek(today) }
    val fmt = remember { DateTimeFormatter.ofPattern("MM/dd") }
    val classDateSet = remember(calendar.classDates) { calendar.classDates.toSet() }
    val weeks = remember(calendar.totalWeeks, curWeek, showAll) {
        val total = calendar.totalWeeks.coerceAtLeast(1)
        if (showAll) {
            (1..total).toList()
        } else {
            val lo = (curWeek - 1).coerceAtLeast(1)
            val hi = (curWeek + 3).coerceAtMost(total)
            (lo..hi).toList()
        }
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            weeks.forEach { week ->
                val range = calendar.weekDateRange(week)
                val isCurrent = week == curWeek
                val classDaysInWeek = if (range != null && classDateSet.isNotEmpty()) {
                    (0L..6L).count { offset -> range.first.plusDays(offset).toString() in classDateSet }
                } else {
                    0
                }
                Surface(
                    shape = RoundedCornerShape(AppRadii.Nested),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                    },
                    contentColor = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "第 $week 周",
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.width(68.dp),
                        )
                        Text(
                            text = range?.let { "${it.first.format(fmt)} – ${it.second.format(fmt)}" } ?: "—",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            modifier = Modifier.weight(1f),
                        )
                        if (isCurrent) {
                            StatusPill(
                                text = "本周",
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else if (classDaysInWeek > 0) {
                            Text(
                                text = "${classDaysInWeek} 天有课",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AcademicProfileCard(profile: ZfStudentProfile) {
    val items = remember(profile) {
        listOf(
            "学院" to profile.college,
            "专业" to profile.major,
            "班级" to profile.className,
            "年级" to profile.grade.takeIf { it.isNotBlank() }?.let { "${it}级" }.orEmpty(),
            "学历层次" to profile.educationLevel,
            "学制" to profile.studyYears.takeIf { it.isNotBlank() }?.let { "${it}年" }.orEmpty(),
            "学籍状态" to profile.status,
            "入学日期" to profile.enrollmentDate,
        ).filter { it.second.isNotBlank() }
    }

    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MorphIcon(
                AppIcons.School,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                size = 20.dp,
                active = true,
            )
            Text(
                text = listOf(profile.name, profile.studentId)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { "在校学生" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (profile.status.isNotBlank()) {
                StatusPill(
                    text = profile.status,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { (label, value) ->
                            Surface(
                                shape = RoundedCornerShape(AppRadii.Nested),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
