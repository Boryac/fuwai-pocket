package com.japt.pocket.v2.feature.settings

import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.AppRadii
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.MorphGlyph
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.StatusPill
import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor
import com.japt.pocket.v2.core.designsystem.appTopBarColors
import com.japt.pocket.v2.core.designsystem.liquidGlassTopBar
import com.japt.pocket.v2.core.navigation.AppDestination
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.campuscode.CampusCodeProtocol
import com.japt.pocket.v2.data.qiekj.QiekjRepository
import com.japt.pocket.v2.data.qzxy.QzxyRepository
import com.japt.pocket.v2.data.wanxiao.WanxiaoCardRepository
import com.japt.pocket.v2.data.widget.WidgetSnapshotStore
import com.japt.pocket.v2.domain.auth.AuthKind
import com.japt.pocket.v2.domain.charging.ChargingGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AccountCenterItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val statusText: String,
    val connected: Boolean,
    val warning: Boolean = false,
    val icon: MorphGlyph,
    val destination: AppDestination,
)

data class AccountCenterUiState(
    val connectedCount: Int = 0,
    val totalCount: Int = 0,
    val sessionAlert: String? = null,
    val campusAccounts: List<AccountCenterItem> = emptyList(),
    val lifeAccounts: List<AccountCenterItem> = emptyList(),
)

@HiltViewModel
class AccountCenterViewModel @Inject constructor(
    private val authSession: AuthSessionController,
    private val wanxiaoCardRepository: WanxiaoCardRepository,
    private val qzxyRepository: QzxyRepository,
    private val qiekjRepository: QiekjRepository,
    private val chargingGateway: ChargingGateway,
    private val widgetSnapshotStore: WidgetSnapshotStore,
) : ViewModel() {

    val state: StateFlow<AccountCenterUiState> = combine(
        authSession.connectedKinds,
        authSession.accountInfo,
        wanxiaoCardRepository.sessionConnected,
        qzxyRepository.session,
        qiekjRepository.loggedIn,
    ) { kinds, info, wxConnected, qzSession, qkLoggedIn ->
        val casOk = AuthKind.CAS in kinds
        val zfOk = AuthKind.ZF in kinds
        val wxPhone = wanxiaoCardRepository.savedPhoneHint()
        val wxAutoRenew = wanxiaoCardRepository.hasSavedPassword()
        val chargingOk = chargingGateway.hasSession()
        val parcelSnap = runCatching { widgetSnapshotStore.readParcels() }.getOrNull()
        val parcelHasData = parcelSnap != null && parcelSnap.updatedAtMs > 0L

        val campus = listOf(
            AccountCenterItem(
                id = "cas",
                title = "统一身份认证",
                subtitle = when {
                    casOk && !info.casAccountHint.isNullOrBlank() ->
                        "学号 ${info.casAccountHint}" + if (info.hasSavedCredentials) " · 自动续期已开启" else ""
                    casOk -> "已连接门户、办事大厅与图书馆"
                    else -> "未登录 · 门户、办事大厅与图书馆"
                },
                statusText = if (casOk) "已连接" else "未登录",
                connected = casOk,
                warning = !casOk && !info.lastSessionAlert.isNullOrBlank(),
                icon = AppIcons.School,
                destination = AppDestination.CasLogin,
            ),
            AccountCenterItem(
                id = "zf",
                title = "正方教务系统",
                subtitle = when {
                    zfOk && !info.zfAccountHint.isNullOrBlank() ->
                        "学号 ${info.zfAccountHint}" + if (info.hasSavedCredentials) " · 已加密托管" else ""
                    zfOk -> "已连接课表、成绩、空教室与学籍信息"
                    else -> "未连接，可通过统一认证免密直连或单独登录"
                },
                statusText = if (zfOk) "已连接" else "未登录",
                connected = zfOk,
                icon = AppIcons.CalendarMonthFilled,
                destination = AppDestination.ZfLogin,
            ),
            AccountCenterItem(
                id = "wanxiao",
                title = "校园卡 / 福外码",
                subtitle = when {
                    wxConnected && wxPhone.isNotBlank() ->
                        "手机 ${CampusCodeProtocol.maskMobile(wxPhone)}" + if (wxAutoRenew) " · 自动保持登录" else " · 短信会话"
                    wxConnected -> "已连接校园卡余额与动态福外码"
                    else -> "福外官方通道为「福州外语外贸学院服务号 → 校付宝」（微信内打开）"
                },
                statusText = if (wxConnected) "已连接" else "微信通道",
                connected = wxConnected,
                icon = AppIcons.QrCode,
                destination = AppDestination.YiXiaoyuan,
            ),
        )

        val life = listOf(
            AccountCenterItem(
                id = "xiaoyi",
                title = "小依洗衣",
                subtitle = "宿舍共享云洗衣 · 官方 App / 微信小程序通道",
                statusText = "快捷入口",
                connected = false,
                icon = AppIcons.LocalLaundry,
                destination = AppDestination.Xiaoyi,
            ),
            AccountCenterItem(
                id = "qiekj",
                title = "胖乖生活",
                subtitle = if (qkLoggedIn) "已连接饮水机、洗衣机与吹风机" else "未登录，按需在胖乖生活页绑定",
                statusText = if (qkLoggedIn) "已连接" else "未登录",
                connected = qkLoggedIn,
                icon = AppIcons.LocalLaundry,
                destination = AppDestination.QiekjLife,
            ),
            AccountCenterItem(
                id = "parcel",
                title = "个人快递（拼多多 / 淘宝 / 京东 / 顺丰）",
                subtitle = if (parcelHasData) {
                    "已有同步快照（待取 ${parcelSnap.waitingCount} 件），点击管理各平台授权"
                } else {
                    "独立第三方账号，不与校园账号混用"
                },
                statusText = if (parcelHasData) "已同步" else "按需管理",
                connected = parcelHasData,
                icon = AppIcons.Parcel,
                destination = AppDestination.Parcel,
            ),
        )

        val all = campus + life
        AccountCenterUiState(
            connectedCount = all.count { it.connected },
            totalCount = all.size,
            sessionAlert = info.lastSessionAlert,
            campusAccounts = campus,
            lifeAccounts = life,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountCenterUiState(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountCenterScreen(
    onBack: () -> Unit,
    onOpenDestination: (AppDestination) -> Unit,
    viewModel: AccountCenterViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            TopAppBar(
                modifier = Modifier.liquidGlassTopBar(),
                title = {
                    Text(
                        text = "账号中心",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    AppleGlassBackButton(onBack)
                },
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
                bottom = AppSpacing.PageBottom + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
        ) {
            item(key = "acct_overview") {
                PrecisionSurface(
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AppSpacing.CardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "已连接 ${state.connectedCount} / ${state.totalCount} 项服务",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = "Keystore 加密",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = "点按任意条目可登录、续期或管理授权。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!state.sessionAlert.isNullOrBlank()) {
                            Text(
                                text = "最近提醒：${state.sessionAlert}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            item(key = "acct_campus") {
                AccountGroupSection(
                    title = "校园核心账号",
                    items = state.campusAccounts,
                    onSelect = onOpenDestination,
                )
            }

            item(key = "acct_life") {
                AccountGroupSection(
                    title = "宿舍与第三方生活服务",
                    items = state.lifeAccounts,
                    onSelect = onOpenDestination,
                )
            }
        }
    }
}

@Composable
private fun AccountGroupSection(
    title: String,
    items: List<AccountCenterItem>,
    onSelect: (AppDestination) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionLabelGap)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrecisionSurface(
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.CardPadding, vertical = 10.dp),
            ) {
                items.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onSelect(item.destination) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(AppRadii.Nested))
                                .background(
                                    if (item.connected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            MorphIcon(
                                icon = item.icon,
                                contentDescription = null,
                                tint = if (item.connected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                size = 19.dp,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusPill(
                            text = item.statusText,
                            containerColor = when {
                                item.warning -> MaterialTheme.colorScheme.errorContainer
                                item.connected -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = when {
                                item.warning -> MaterialTheme.colorScheme.onErrorContainer
                                item.connected -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        MorphIcon(
                            icon = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 18.dp,
                        )
                    }
                }
            }
        }
    }
}
