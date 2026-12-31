package com.japt.pocket.v2.feature.me

import com.japt.pocket.v2.core.designsystem.AppleCenterHudHost

import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor

import com.japt.pocket.v2.core.designsystem.AppRadii
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.AppMotion
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.ExpressiveSectionHeader
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.StatusPill
import com.japt.pocket.v2.core.designsystem.rememberReduceMotion
import com.japt.pocket.v2.core.navigation.LocalBottomBarOverlayPadding
import com.japt.pocket.v2.data.auth.AuthAccountInfo
import com.japt.pocket.v2.data.me.ME_DEFAULT_SIGNATURE
import com.japt.pocket.v2.domain.auth.AuthKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val ProfileCardShape = RoundedCornerShape(AppRadii.Modal)

@Composable
fun MeScreen(
    onOpenLogin: (AuthKind) -> Unit,
    onOpenCampusCard: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCoverVisibilityChanged: (Boolean) -> Unit = {},
    scrollToTopTick: Int = 0,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val account by viewModel.accountInfo.collectAsStateWithLifecycle()
    val wanxiaoCard by viewModel.wanxiaoCardStatus.collectAsStateWithLifecycle()
    val profile by viewModel.studentProfile.collectAsStateWithLifecycle()
    val customization by viewModel.profileCustomization.collectAsStateWithLifecycle()
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val avatarPhoto = rememberMeProfileImage(customization.avatarPath)
    val coverPhoto = rememberMeProfileImage(customization.coverPath)
    val scrollState = rememberScrollState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val density = LocalDensity.current
    val coverThresholdPx = with(density) { 102.dp.toPx() }
    val isOverCover by remember(coverThresholdPx) {
        derivedStateOf { scrollState.value < coverThresholdPx }
    }
    LaunchedEffect(isOverCover) {
        onCoverVisibilityChanged(isOverCover)
    }
    val maxCoverPullPx = with(density) { MeCoverMaxPull.toPx() }
    val coverPullPx = remember { mutableFloatStateOf(0f) }
    val coverSettleJob = remember { mutableStateOf<Job?>(null) }
    val coverPullConnection = remember(scrollState, maxCoverPullPx, reduceMotion) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f || scrollState.value != 0) {
                    return Offset.Zero
                }
                val current = coverPullPx.floatValue
                val next = nextMeCoverPull(current, available.y, maxCoverPullPx)
                if (next <= current) return Offset.Zero
                coverSettleJob.value?.cancel()
                coverSettleJob.value = null
                coverPullPx.floatValue = next
                // 已转成封面展开幅度的下拉全部由个人页消费，避免同时触发系统 Overscroll 拉伸。
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (coverPullPx.floatValue <= 0f) return Velocity.Zero
                coverSettleJob.value?.cancel()
                coverSettleJob.value = scope.launch {
                    animate(
                        initialValue = coverPullPx.floatValue,
                        targetValue = 0f,
                        animationSpec = if (reduceMotion) snap() else AppMotion.settleSpec(),
                    ) { value, _ ->
                        coverPullPx.floatValue = value
                    }
                    coverPullPx.floatValue = 0f
                }
                return Velocity.Zero
            }
        }
    }
    val coverPullExtra = with(density) { coverPullPx.floatValue.toDp() }
    var pendingSignOut by remember { mutableStateOf<AuthKind?>(null) }
    var pendingWanxiaoSignOut by remember { mutableStateOf(false) }
    var showProfileEditor by rememberSaveable { mutableStateOf(false) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.updateAvatar(uri)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.updateCover(uri)
    }
    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) scrollState.animateScrollTo(0)
    }

    val hasCustomSignature = customization.signature.isNotBlank() && customization.signature != ME_DEFAULT_SIGNATURE
    val displayName = profile?.name?.trim().takeUnless { it.isNullOrBlank() } ?: "校园同学"
    val avatarInitial = remember(displayName) { avatarInitialOf(displayName) }
    val identityLine = when {
        !profile?.studentId.isNullOrBlank() -> "学号 ${profile?.studentId?.trim().orEmpty()}"
        !profile?.college.isNullOrBlank() -> profile?.college?.trim().orEmpty()
        account.casConnected || account.zfConnected -> listOfNotNull(
            account.zfAccountHint?.takeIf { it.isNotBlank() },
            account.casAccountHint?.takeIf { it.isNotBlank() },
        ).firstOrNull() ?: "校园账号已连接"
        account.initialized -> "未登录"
        else -> "正在整理你的校园主页"
    }
    Scaffold(
        containerColor = appScaffoldContainerColor(),
        snackbarHost = { AppleCenterHudHost(snackbar) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .nestedScroll(coverPullConnection)
                .clipToBounds(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                MeProfileHero(
                    displayName = displayName,
                    avatarInitial = avatarInitial,
                    avatarPhoto = avatarPhoto,
                    coverPhoto = coverPhoto,
                    identityLine = identityLine,
                    extraHeight = coverPullExtra,
                    onEditProfile = {
                        viewModel.clearEditorFeedback()
                        showProfileEditor = true
                    },
                    onOpenSettings = onOpenSettings,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AppSpacing.ScreenHorizontal,
                            end = AppSpacing.ScreenHorizontal,
                            top = 4.dp,
                            bottom = AppSpacing.PageBottom + LocalBottomBarOverlayPadding.current + 24.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
                ) {
                    if (hasCustomSignature) {
                        Text(
                            text = customization.signature,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    AccountsSection(
                        account = account,
                        wanxiaoCard = wanxiaoCard,
                        onOpenLogin = onOpenLogin,
                        onOpenCampusCard = onOpenCampusCard,
                        onRequestSignOut = { pendingSignOut = it },
                        onRequestWanxiaoSignOut = { pendingWanxiaoSignOut = true },
                    )
                }
            }
            if (!isOverCover) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(appScaffoldContainerColor()),
                )
            }
        }
    }

    pendingSignOut?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingSignOut = null },
            title = { Text("退出${target.displayName}？") },
            text = {
                Text("退出后将清除${target.shortLabel}的登录信息与缓存，不影响本地课表。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.signOut(target)
                        pendingSignOut = null
                        scope.launch { snackbar.showSnackbar("已退出${target.displayName}") }
                    },
                ) {
                    Text("退出登录")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSignOut = null }) {
                    Text("取消")
                }
            },
        )
    }

    if (pendingWanxiaoSignOut) {
        AlertDialog(
            onDismissRequest = { pendingWanxiaoSignOut = false },
            title = { Text("解绑校园卡？") },
            text = {
                Text("将清除校园卡登录信息与本地余额缓存，不影响宿舍电费查询。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.signOutWanxiaoCard()
                        pendingWanxiaoSignOut = false
                        scope.launch { snackbar.showSnackbar("已解绑校园卡") }
                    },
                ) {
                    Text("解绑")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingWanxiaoSignOut = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showProfileEditor) {
        MeProfileEditSheet(
            initialSignature = customization.signature,
            avatarInitial = avatarInitial,
            avatarPhoto = avatarPhoto,
            coverPhoto = coverPhoto,
            editorState = editorState,
            onDismiss = { showProfileEditor = false },
            onPickAvatar = {
                avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onResetAvatar = viewModel::resetAvatar,
            onPickCover = {
                coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onResetCover = viewModel::resetCover,
            onSaveSignature = viewModel::saveSignature,
        )
    }
}

private fun avatarInitialOf(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "校"
    val end = runCatching { trimmed.offsetByCodePoints(0, 1) }
        .getOrDefault(1)
        .coerceIn(1, trimmed.length)
    return trimmed.substring(0, end).uppercase()
}

@Composable
private fun AccountsSection(
    account: AuthAccountInfo,
    wanxiaoCard: MeWanxiaoCardStatus,
    onOpenLogin: (AuthKind) -> Unit,
    onOpenCampusCard: () -> Unit,
    onRequestSignOut: (AuthKind) -> Unit,
    onRequestWanxiaoSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ExpressiveSectionHeader(
            title = "账号管理",
        )
        PrecisionSurface(
            shape = ProfileCardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                AccountRow(
                    title = AuthKind.CAS.displayName,
                    sfSymbol = "person.crop.circle.fill",
                    gradient = Ios3dGradients.Blue,
                    connected = account.casConnected,
                    statusLabel = if (account.casConnected) "已登录" else "未登录",
                    detail = if (account.casConnected) "" else "门户与办事",
                    primaryLabel = "重新登录",
                    onPrimary = { onOpenLogin(AuthKind.CAS) },
                    dangerLabel = "退出登录",
                    onDanger = { onRequestSignOut(AuthKind.CAS) },
                )

                AccountCardDivider()

                AccountRow(
                    title = AuthKind.ZF.displayName,
                    sfSymbol = "graduationcap.fill",
                    gradient = Ios3dGradients.Indigo,
                    connected = account.zfConnected,
                    statusLabel = if (account.zfConnected) "已登录" else "未登录",
                    detail = if (account.zfConnected) "" else "课表与成绩",
                    primaryLabel = "重新登录",
                    onPrimary = { onOpenLogin(AuthKind.ZF) },
                    dangerLabel = "退出登录",
                    onDanger = { onRequestSignOut(AuthKind.ZF) },
                )

                if (wanxiaoCard.connected) {
                    AccountCardDivider()

                    WanxiaoAccountRowItem(
                        status = wanxiaoCard,
                        onOpenCard = onOpenCampusCard,
                        onSignOut = onRequestWanxiaoSignOut,
                    )
                }
            }
        }
    }
}


@Composable
private fun AccountCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}

@Composable
private fun AccountIconBadge(
    sfSymbol: String,
    connected: Boolean,
    gradient: Pair<Color, Color>,
) {
    val activeGradient = if (connected) gradient else Ios3dGradients.Slate
    Ios3dIconTile(
        systemName = sfSymbol,
        startColor = activeGradient.first,
        endColor = activeGradient.second,
        size = 42.dp,
        iconSize = 20.dp,
        cornerRadius = 12.dp,
        iconTint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AccountRow(
    title: String,
    sfSymbol: String,
    gradient: Pair<Color, Color>,
    connected: Boolean,
    statusLabel: String,
    detail: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    dangerLabel: String,
    onDanger: () -> Unit,
) {
    var actionsOpen by remember(connected) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val status: @Composable () -> Unit = {
        StatusPill(
            text = statusLabel,
            containerColor = if (connected) scheme.tertiaryContainer else scheme.surfaceContainer,
            contentColor = if (connected) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
            showDot = true,
            dotColor = if (connected) scheme.tertiary else scheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
    }
    val label: @Composable (Modifier) -> Unit = { modifier ->
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = modifier,
            )
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackMeta = maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.3f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(AppRadii.Control))
                .clickable(onClickLabel = if (connected) "管理$title" else "打开$title") {
                    if (connected) actionsOpen = true else onPrimary()
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountIconBadge(sfSymbol = sfSymbol, connected = connected, gradient = gradient)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                if (stackMeta) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        status()
                        label(Modifier)
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        status()
                        label(Modifier.weight(1f))
                    }
                }
            }
            MorphIcon(
                icon = AppIcons.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                size = 18.dp,
            )
        }
        if (connected && actionsOpen) {
            DropdownMenu(expanded = true, onDismissRequest = { actionsOpen = false }) {
                DropdownMenuItem(
                    text = { Text(primaryLabel) },
                    onClick = {
                        actionsOpen = false
                        onPrimary()
                    },
                )
                DropdownMenuItem(
                    text = { Text(dangerLabel, color = scheme.error) },
                    onClick = {
                        actionsOpen = false
                        onDanger()
                    },
                )
            }
        }
    }
}

@Composable
private fun WanxiaoAccountRowItem(
    status: MeWanxiaoCardStatus,
    onOpenCard: () -> Unit,
    onSignOut: () -> Unit,
) {
    val maskedPhone = status.snapshot?.phoneMasked?.takeIf { it.isNotBlank() }
        ?: status.phoneHint.takeIf { it.length == 11 }?.let { "${it.take(3)}****${it.takeLast(4)}" }.orEmpty()
    AccountRow(
        title = "旧校园卡账号",
        sfSymbol = "creditcard.fill",
        gradient = Ios3dGradients.Teal,
        connected = status.connected,
        statusLabel = "已绑定",
        detail = maskedPhone,
        primaryLabel = "打开校园卡",
        onPrimary = onOpenCard,
        dangerLabel = "解绑",
        onDanger = onSignOut,
    )
}
