package com.japt.pocket.v2.feature.guide

import com.japt.pocket.v2.core.designsystem.AppleCenterHudHost
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton

import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor

import com.japt.pocket.v2.core.designsystem.AppRadii
import com.japt.pocket.v2.core.designsystem.copyPlainText
import com.japt.pocket.v2.core.config.SchoolConfig
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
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
import androidx.compose.foundation.shape.RoundedCornerShape
import com.japt.pocket.v2.core.designsystem.AppIcons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.japt.pocket.v2.core.designsystem.AppMotion
import com.japt.pocket.v2.core.designsystem.BentoCard
import com.japt.pocket.v2.core.designsystem.ExpressiveSectionHeader
import com.japt.pocket.v2.core.designsystem.HyperInlineAction
import com.japt.pocket.v2.core.designsystem.MorphCopyIconButton
import com.japt.pocket.v2.core.designsystem.MorphGlyph
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.StatusPill
import com.japt.pocket.v2.core.designsystem.rememberCopyMorphTrigger
import com.japt.pocket.v2.core.designsystem.rememberReduceMotion
import com.japt.pocket.v2.core.designsystem.tabular
import com.japt.pocket.v2.domain.schedule.ScheduleDefaults
import com.japt.pocket.v2.core.navigation.AppDestination
import kotlinx.coroutines.launch

private data class NativeGuideShortcut(
    val destination: AppDestination,
    val title: String,
    val subtitle: String,
    val icon: MorphGlyph,
    val tag: String,
)

private data class CampusContact(
    val department: String,
    val value: String,
    val detail: String,
)

private data class GuideTip(
    val title: String,
    val summary: String,
    val body: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusGuideScreen(
    onBack: () -> Unit,
    onOpenDestination: (AppDestination) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()

    val quickLinks = remember {
        listOf(
            NativeGuideShortcut(AppDestination.Notice("school_tzgg"), "全校通知", "学校官网通知", AppIcons.Campaign, "校园"),
            NativeGuideShortcut(AppDestination.Notice("school_jzyw"), "福外要闻", "学校新闻", AppIcons.Description, "校园"),
            NativeGuideShortcut(AppDestination.Notice("xgc_tzgg"), "学工公告", "学生工作通知", AppIcons.CardGiftcard, "学工"),
            NativeGuideShortcut(AppDestination.Notice("jwc_tzgg"), "教务公告", "选课、考试与教学通知", AppIcons.Campaign, "教务"),
            NativeGuideShortcut(AppDestination.Academic, "校历与选课", "官方周历、选课与学籍", AppIcons.CalendarMonth, "学业"),
            NativeGuideShortcut(AppDestination.Countdown, "考试与倒计时", "查看考试安排与提醒", AppIcons.EventNote, "学业"),
        )
    }

    val contacts = remember {
        listOf(
            CampusContact("图书馆", "0591-27561092", "公开咨询邮箱：libsys@fzfu.edu.cn"),
            CampusContact("校园官方门户", SchoolConfig.PORTAL_HOME, "i福外统一身份认证"),
            CampusContact("校外 VPN", SchoolConfig.WEBVPN_BASE, "校方官方访问入口；在浏览器中自行登录"),
            CampusContact("双校区出行指南", SchoolConfig.CAMPUS_TRANSPORT_GUIDE_URL, "学校发布的长乐、滨海校区交通指引"),
        )
    }

    val tips = remember {
        listOf(
            GuideTip(
                title = "统一身份认证（i福外）如何登录？",
                summary = "使用学号/工号与统一身份认证密码登录",
                body = "福州外语外贸学院统一身份认证平台：https://portal.fzfu.edu.cn/cas/login\n" +
                    "个人中心（i福外）：https://cas.fzfu.edu.cn/personal-center\n" +
                    "支持账号密码、手机验证码与扫码登录。如忘记密码，请通过认证页面自助找回。",
            ),
            GuideTip(
                title = "校内服务入口",
                summary = "正方教务、汇文图书馆、超星学习通与自助打印",
                body = "• 教务及校园服务：从学校 HTTPS 统一认证入口或校外 VPN 进入相应系统。\n" +
                    "• 图书馆检索（汇文 OPAC）：https://netlib.fzfu.com/opac/search.php\n" +
                    "• 教学云平台（超星）：https://fzfu.fanya.chaoxing.com/portal\n" +
                    "• 自助打印：https://zzdy.fzfu.edu.cn/cas/managelogin.jsp\n" +
                    "• 校外 VPN：${SchoolConfig.WEBVPN_BASE}（学校官网链接；不保证所有教务接口可用）",
            ),
            GuideTip(
                title = "双校区出行",
                summary = "长乐、滨海校区与交通枢纽",
                body = "长乐校区：可乘611路衔接首占站（长乐站）、613路衔接郑和站、620路衔接航城地铁站。\n" +
                    "滨海校区：可乘636路衔接吴航站、642路衔接大数据站。请查看校方出行指南及实时运营公告。",
            ),
            GuideTip(
                title = "宿舍与生活服务说明",
                summary = "已适配小依洗衣，保留胖乖生活与校园卡入口",
                body = "福外口袋已根据学校实际使用情况移除原校的趣智蓝牙热水、闪开充电与宿舍电费模块，并移除蓝牙与定位权限；新增「小依洗衣」（qtx2015.com），保留「胖乖生活」「快递取件」与「福州公交 / 12306」。\n" +
                    "校园卡官方通道：微信关注「福州外语外贸学院服务号」进入校付宝（https://webapp.xiaofubao.com/，仅限微信内访问）。",
            ),
        )
    }

    fun copyText(label: String, text: String) {
        context.copyPlainText(label, text)
        scope.launch { snackbar.showSnackbar("已复制：$text") }
    }

    fun openContact(contact: CampusContact) {
        val value = contact.value
        val intent = if (value.startsWith("https://")) {
            // Launch the exact official HTTPS URL externally, without cookies, tokens or credentials.
            Intent(Intent.ACTION_VIEW, Uri.parse(value))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$value"))
        }
        runCatching { context.startActivity(intent) }.onFailure {
            copyText(contact.department, value)
        }
    }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        snackbarHost = { AppleCenterHudHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("福外校园指南") },
                navigationIcon = {
                    AppleGlassBackButton(onBack)
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "portal_hdr") {
                ExpressiveSectionHeader(title = "校内专题直达")
            }

            val rows = quickLinks.chunked(2)
            items(rows.size, key = { "link_row_$it" }) { idx ->
                val pair = rows[idx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { link ->
                        BentoCard(
                            modifier = Modifier.weight(1f),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            onClick = { onOpenDestination(link.destination) },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(AppRadii.Control),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        MorphIcon(link.icon, contentDescription = null, size = 19.dp)
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                StatusPill(
                                    text = link.tag,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                link.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                link.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            item(key = "tips_hdr") {
                ExpressiveSectionHeader(title = "高频实用锦囊")
            }

            items(tips.size, key = { "tip_$it" }) { idx ->
                val tip = tips[idx]
                var expanded by remember { mutableStateOf(idx == 0) }
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { expanded = !expanded },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tip.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tip.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MorphIcon(
                            icon = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = null,
                        )
                    }
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn(animationSpec = if (reduceMotion) snap() else AppMotion.followSpec()) +
                            expandIn(animationSpec = if (reduceMotion) snap() else AppMotion.followSpec()),
                        exit = fadeOut(animationSpec = if (reduceMotion) snap() else AppMotion.exitSpec()) +
                            shrinkOut(animationSpec = if (reduceMotion) snap() else AppMotion.exitSpec()),
                    ) {
                        Column {
                            HorizontalDivider(Modifier.padding(vertical = 10.dp))
                            Text(tip.body, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item(key = "timetable_hdr") {
                ExpressiveSectionHeader(title = "官方作息时间速查")
            }

            item(key = "timetable_card") {
                val slots = ScheduleDefaults.DEFAULT_SLOTS
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MorphIcon(AppIcons.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "福外作息（11 节）",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    slots.forEachIndexed { idx, slot ->
                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("第 ${slot.index} 节 ${slot.label}".trim(), style = MaterialTheme.typography.bodySmall)
                            Text(slot.rangeText, style = MaterialTheme.typography.bodySmall.tabular(), fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            item(key = "contacts_hdr") {
                ExpressiveSectionHeader(title = "校园常用电话与地点")
            }

            item(key = "address_card") {
                val addr = SchoolConfig.SCHOOL_ADDRESS
                val (addrCopied, markAddrCopied) = rememberCopyMorphTrigger()
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = {
                        copyText("address", addr)
                        markAddrCopied()
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MorphIcon(AppIcons.LocationOn, contentDescription = null, active = true)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("长乐校区地址", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(addr, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.width(8.dp))
                        MorphIcon(
                            icon = if (addrCopied) AppIcons.Check else AppIcons.ContentCopy,
                            contentDescription = "复制地址",
                            size = 18.dp,
                        )
                    }
                }
            }

            item(key = "contacts_card") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    contacts.forEachIndexed { idx, contact ->
                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(contact.department, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    contact.value,
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    contact.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MorphCopyIconButton(
                                onCopy = { copyText(contact.department, contact.value) },
                                contentDescription = "复制联系方式",
                                iconSize = 18.dp,
                            )
                            val isLink = contact.value.startsWith("https://")
                            IconButton(onClick = { openContact(contact) }) {
                                MorphIcon(
                                    if (isLink) AppIcons.OpenInNew else AppIcons.Call,
                                    contentDescription = if (isLink) "浏览器打开官方入口" else "拨打电话",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
