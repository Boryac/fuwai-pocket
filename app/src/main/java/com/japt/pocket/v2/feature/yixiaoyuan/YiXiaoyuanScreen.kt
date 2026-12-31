package com.japt.pocket.v2.feature.yixiaoyuan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.AppleCenterHudHost
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton
import com.japt.pocket.v2.core.designsystem.CorporateButtonShape
import com.japt.pocket.v2.core.designsystem.ExpressiveSectionHeader
import com.japt.pocket.v2.core.designsystem.HyperSecondaryButton
import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor
import com.japt.pocket.v2.core.designsystem.appTopBarColors
import com.japt.pocket.v2.core.designsystem.liquidGlassTopBar
import com.japt.pocket.v2.data.yixiaoyuan.YiXiaoyuanLauncherAdapter
import com.japt.pocket.v2.domain.yixiaoyuan.YiXiaoyuanLaunchResult
import kotlinx.coroutines.launch

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.japt.pocket.v2.domain.auth.AuthKind
import com.japt.pocket.v2.data.portal.CardTransaction
import com.japt.pocket.v2.core.error.AppError

@dagger.hilt.android.lifecycle.HiltViewModel
class CampusCardViewModel @javax.inject.Inject constructor(
    private val portal: com.japt.pocket.v2.data.portal.PortalRepository,
    auth: com.japt.pocket.v2.data.auth.AuthSessionController,
) : androidx.lifecycle.ViewModel() {
    val epoch = auth.casAccountEpoch
    val connected = auth.connectedKinds
    suspend fun balance() = portal.fuistCardBalance()
    suspend fun transactions() = portal.fuistCardTransactions()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YiXiaoyuanScreen(
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    viewModel: CampusCardViewModel = androidx.hilt.navigation.compose.hiltViewModel(),
) {
    val epoch by viewModel.epoch.collectAsStateWithLifecycle()
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val signedIn = AuthKind.CAS in connected
    var refresh by remember { mutableIntStateOf(0) }
    var balance by remember(epoch, signedIn, refresh) { mutableStateOf("正在查询余额…") }
    var rows by remember(epoch, signedIn, refresh) { mutableStateOf(emptyList<CardTransaction>()) }
    var status by remember(epoch, signedIn, refresh) { mutableStateOf("正在查询明细…") }
    var login by remember(epoch, signedIn, refresh) { mutableStateOf(!signedIn) }
    var loading by remember(epoch, signedIn, refresh) { mutableStateOf(signedIn) }
    LaunchedEffect(epoch, signedIn, refresh) {
        if (!signedIn) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch {
                balance = try {
                    viewModel.balance()?.let { "余额 ¥%.2f".format(it) } ?: "门户未提供余额，请在易校园查看"
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { "余额查询失败" }
            }
            launch {
                status = try {
                    rows = viewModel.transactions()
                    if (rows.isEmpty()) "近 30 天暂无消费记录" else ""
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: AppError.ReLoginRequired) { login = true; "请重新登录统一认证" }
                catch (e: Exception) { "消费明细查询失败" }
            }
        }
        loading = false
    }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val launcher = remember(context) { YiXiaoyuanLauncherAdapter(context.applicationContext) }

    fun handleResult(result: YiXiaoyuanLaunchResult) {
        val message = when (result) {
            YiXiaoyuanLaunchResult.OpenedApp -> "正在打开易校园…"
            YiXiaoyuanLaunchResult.OpenedWeChat -> "已拉起微信，请进入「福州外语外贸学院服务号 → 校园服务」"
            YiXiaoyuanLaunchResult.OpenedOfficialSite -> "已打开易校园官方入口"
            is YiXiaoyuanLaunchResult.Unavailable -> result.message
        }
        scope.launch { snackbar.showSnackbar(message) }
    }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        snackbarHost = { AppleCenterHudHost(snackbar) },
        topBar = {
            TopAppBar(
                modifier = Modifier.liquidGlassTopBar(),
                title = {
                    Text(
                        text = "易校园 · 校园卡",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { AppleGlassBackButton(onBack) },
                colors = appTopBarColors(),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.PageTop,
                bottom = AppSpacing.PageBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (signedIn) balance else "登录统一认证后查看校园卡", Modifier.weight(1f))
                    androidx.compose.material3.TextButton(
                        enabled = !loading,
                        onClick = { if (login) onOpenLogin() else refresh++ },
                    ) { Text(if (login) "登录" else "刷新") }
                }
                HyperSecondaryButton(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CorporateButtonShape,
                    onClick = { handleResult(launcher.launchOfficialApp()) },
                ) { Text("打开易校园") }
            }
            if (signedIn) {
                item {
                    ExpressiveSectionHeader(title = "近 30 天消费 · 最多 10 笔")
                    if (status.isNotBlank()) Text(status)
                }
                items(rows.size) { index ->
                    val row = rows[index]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.place)
                            Text(row.time, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("¥${row.amount}", fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}
