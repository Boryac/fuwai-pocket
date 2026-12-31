package com.japt.pocket.v2.feature.tools

import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor

import com.japt.pocket.v2.core.designsystem.AppRadii
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.japt.pocket.v2.core.config.SchoolConfig
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.HyperPageHeader
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.hyperSpringPress
import com.japt.pocket.v2.core.designsystem.tabular
import io.github.neoruaa.glasmio.ui.GlasmioCardTitle
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.prefs.UiPrefsStore
import com.japt.pocket.v2.core.navigation.AppDestination
import com.japt.pocket.v2.core.navigation.LocalBottomBarOverlayPadding
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import javax.inject.Inject

data class ToolsUiState(
    val upcomingCountdownCount: Int = 0,
    val chatEnabled: Boolean = false,
    val parcelModuleEnabled: Boolean = true,
    val campusCardModuleEnabled: Boolean = true,
)

@HiltViewModel
class ToolsViewModel @Inject constructor(
    countdownRepo: CountdownRepository,
    uiPrefsStore: UiPrefsStore,
) : ViewModel() {
    val state: StateFlow<ToolsUiState> = combine(
        countdownRepo.observeAll(),
        uiPrefsStore.flow,
        minuteTicker(),
    ) { countdowns, prefs, _ ->
        ToolsUiState(
            upcomingCountdownCount = countdowns.count { !it.isPast },
            chatEnabled = prefs.chatEnabled,
            parcelModuleEnabled = prefs.parcelModuleEnabled,
            campusCardModuleEnabled = prefs.campusCardModuleEnabled,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ToolsUiState(),
    )
}

/** 让“即将到来”的倒计时数量在跨午夜后自动重算，而不是等下一次缓存写入。 */
private fun minuteTicker() = flow {
    while (true) {
        emit(Unit)
        delay(60_000)
    }
}

internal data class ToolEntry(
    val title: String,
    val symbolName: String,
    val gradient: Pair<Color, Color>,
    val destination: AppDestination,
    val badge: String? = null,
)

internal data class ToolSection(
    val title: String,
    val entries: List<ToolEntry>,
)

internal fun toolSections(state: ToolsUiState): List<ToolSection> = listOf(
    ToolSection(
        title = "教务学习",
        entries = listOf(
            ToolEntry("成绩查询", "chart.bar.fill", Ios3dGradients.Blue, AppDestination.Grades),
            ToolEntry("空教室", "building.2.fill", Ios3dGradients.Indigo, AppDestination.FreeRoom),
            ToolEntry(
                title = "考试与倒计时",
                symbolName = "timer",
                gradient = Ios3dGradients.Orange,
                destination = AppDestination.Countdown,
                badge = state.upcomingCountdownCount.takeIf { it > 0 }?.let { if (it > 9) "9+" else it.toString() },
            ),
            ToolEntry("校历选课", "calendar", Ios3dGradients.Red, AppDestination.Academic),
        ),
    ),
    ToolSection(
        title = "校园生活",
        entries = buildList {
            if (state.campusCardModuleEnabled && SchoolConfig.ENABLE_CAMPUS_CARD) {
                add(ToolEntry("校园卡", "creditcard.fill", Ios3dGradients.Blue, AppDestination.YiXiaoyuan))
            }
            if (SchoolConfig.ENABLE_ELECTRICITY) {
                add(ToolEntry("宿舍电费", "bolt.fill", Ios3dGradients.Amber, AppDestination.Electricity))
            }
            if (SchoolConfig.ENABLE_CHARGING) {
                add(ToolEntry("闪开充电", "bolt.car.fill", Ios3dGradients.Green, AppDestination.Charging))
            }
            if (state.parcelModuleEnabled) {
                add(ToolEntry("取快递", "shippingbox.fill", Ios3dGradients.Orange, AppDestination.Parcel))
            }
            if (SchoolConfig.ENABLE_XIAOYI) {
                add(ToolEntry("小依洗衣", "water.waves", Ios3dGradients.Cyan, AppDestination.Xiaoyi))
            }
            if (SchoolConfig.ENABLE_QIEKJ) {
                add(ToolEntry("胖乖生活", "water.waves", Ios3dGradients.Teal, AppDestination.QiekjLife))
            }
            if (SchoolConfig.ENABLE_QZXY) {
                add(ToolEntry("趣智热水", "drop.fill", Ios3dGradients.Cyan, AppDestination.QzxyWater))
            }
        },
    ),
    ToolSection(
        title = "图书与资源",
        entries = listOf(
            ToolEntry("图书馆", "books.vertical.fill", Ios3dGradients.Purple, AppDestination.Library),
            ToolEntry("校园指南", "safari.fill", Ios3dGradients.Blue, AppDestination.CampusGuide),
        ),
    ),
    ToolSection(
        title = "校园事务",
        entries = buildList {
            add(ToolEntry("办事大厅", "rectangle.grid.2x2.fill", Ios3dGradients.Blue, AppDestination.ServiceHall))
            if (SchoolConfig.bpmConfigured) {
                add(ToolEntry("学生请假", "doc.text.fill", Ios3dGradients.Teal, AppDestination.Leave(0)))
            }
            add(ToolEntry("消息待办", "bell.badge.fill", Ios3dGradients.Red, AppDestination.MessageCenter))
            if (SchoolConfig.swzxConfigured) {
                add(ToolEntry("志愿服务", "heart.fill", Ios3dGradients.Pink, AppDestination.Volunteer))
            }
            add(ToolEntry("通知公告", "megaphone.fill", Ios3dGradients.Amber, AppDestination.Notice()))
            if (SchoolConfig.logisticsConfigured) {
                add(ToolEntry("后勤报修", "wrench.and.screwdriver.fill", Ios3dGradients.Blue, AppDestination.Logistics(0)))
                add(ToolEntry("失物二手", "bag.fill", Ios3dGradients.Pink, AppDestination.Logistics(2)))
            }
            if (SchoolConfig.chatEnabled && state.chatEnabled) {
                add(ToolEntry("聊天", "bubble.left.and.bubble.right.fill", Ios3dGradients.Green, AppDestination.Chat))
            }
        },
    ),
    ToolSection(
        title = "出行",
        entries = listOf(
            ToolEntry("火车票查询", "tram.fill", Ios3dGradients.Indigo, AppDestination.TrainTickets),
            ToolEntry("公交查询", "bus.fill", Ios3dGradients.Green, AppDestination.BusQuery),
        ),
    ),
).filter { it.entries.isNotEmpty() }

@Composable
fun ToolsScreen(
    onOpenDestination: (AppDestination) -> Unit,
    scrollToTopTick: Int = 0,
    viewModel: ToolsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val columns = toolGridColumns(LocalDensity.current.fontScale)

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) listState.animateScrollToItem(0)
    }

    val sections = remember(state) { toolSections(state) }


    Scaffold(
        containerColor = appScaffoldContainerColor(),
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = padding.calculateBottomPadding()),
            contentPadding = PaddingValues(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.PageTop,
                bottom = AppSpacing.PageBottom + LocalBottomBarOverlayPadding.current + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
        ) {
            item(key = "hyper_header") {
                HyperPageHeader(title = "工具")
            }
            sections.forEach { section ->
                item(key = "sec_${section.title}") {
                    Column(
                        modifier = Modifier.animateItem(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        GlasmioCardTitle(title = section.title)
                        PrecisionSurface(
                            shape = MaterialTheme.shapes.large,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                section.entries.chunked(columns).forEach { rowEntries ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowEntries.forEach { entry ->
                                            ToolGridItem(
                                                entry = entry,
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onOpenDestination(entry.destination)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(columns - rowEntries.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 四列布局在系统大字体下会把“成绩查询”“校历选课”等四字入口省略成三字加“…”。
 * 按字体缩放主动减少列数，让标签完整显示；默认字号仍保持原来的四列视觉。
 */
internal fun toolGridColumns(fontScale: Float): Int = when {
    fontScale >= 2.0f -> 2
    fontScale >= 1.35f -> 3
    else -> 4
}

@Composable
private fun ToolGridItem(
    entry: ToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .hyperSpringPress(interaction)
            .clip(RoundedCornerShape(AppRadii.Badge))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            val (startColor, endColor) = entry.gradient
            Ios3dIconTile(
                systemName = entry.symbolName,
                startColor = startColor,
                endColor = endColor,
                size = 48.dp,
                iconSize = 23.dp,
                cornerRadius = 14.dp,
                interactionSource = interaction,
            )
            if (!entry.badge.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(AppRadii.Pill),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.offset(x = 5.dp, y = (-5).dp),
                ) {
                    Text(
                        text = entry.badge,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        modifier = Modifier.padding(
                            horizontal = 5.dp,
                            vertical = 1.dp,
                        ),
                    )
                }
            }
        }
        val balancedExamLabel = entry.destination == AppDestination.Countdown
        Text(
            text = if (balancedExamLabel) "考试与\n倒计时" else entry.title,
            modifier = if (balancedExamLabel) Modifier.clearAndSetSemantics { text = AnnotatedString(entry.title) } else Modifier,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
