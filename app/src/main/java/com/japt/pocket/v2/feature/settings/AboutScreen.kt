package com.japt.pocket.v2.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.japt.pocket.v2.BuildConfig
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.AppRadii
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.AppleCenterHudHost
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.StatusPill
import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor
import com.japt.pocket.v2.core.designsystem.appTopBarColors
import com.japt.pocket.v2.core.designsystem.liquidGlassTopBar
import com.japt.pocket.v2.core.legal.FirstLaunchDisclaimerDialog
import kotlinx.coroutines.launch

private data class OpenSourceItem(
    val name: String,
    val license: String,
    val url: String,
    val subtitle: String? = null,
)

private data class TechStackRow(
    val category: String,
    val stack: String,
)

private val TECH_STACK_ROWS = listOf(
    TechStackRow("语言与界面", "Kotlin · Jetpack Compose · Material 3"),
    TechStackRow("液态玻璃", "Glasmio"),
    TechStackRow("架构与网络", "Hilt · Coroutines · OkHttp"),
    TechStackRow("存储与安全", "Room · DataStore · Keystore"),
)

private val OPEN_SOURCE_ITEMS = listOf(
    OpenSourceItem("xyg-xjzzqy / japt-pocket", "MIT", "https://github.com/xyg-xjzzqy/japt-pocket", subtitle = "上游基线"),
    OpenSourceItem("Yun1uo-07 / Mju-tool", "MIT", "https://github.com/Yun1uo-07/Mju-tool", subtitle = "小依洗衣协议"),
    OpenSourceItem("Kotlin", "Apache-2.0", "https://github.com/JetBrains/kotlin"),
    OpenSourceItem("Android Jetpack", "Apache-2.0", "https://developer.android.com/jetpack"),
    OpenSourceItem("Dagger Hilt", "Apache-2.0", "https://github.com/google/dagger"),
    OpenSourceItem("OkHttp", "Apache-2.0", "https://github.com/square/okhttp"),
    OpenSourceItem("MaterialKolor", "Apache-2.0", "https://github.com/jordond/MaterialKolor"),
    OpenSourceItem("NEORUAA / Glasmio", "Apache-2.0", "https://github.com/NEORUAA/Glasmio"),
    OpenSourceItem("ZXing", "Apache-2.0", "https://github.com/zxing/zxing"),
    OpenSourceItem("Andtun02 / school-charge-open", "MIT", "https://github.com/Andtun02/school-charge-open"),
    OpenSourceItem("zuwei522 / perfect-campus_electricity-alert", "GitHub", "https://github.com/zuwei522/perfect-campus_electricity-alert"),
    OpenSourceItem("yehu-imei / linyu", "GitHub", "https://github.com/yehu-imei/linyu"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenSponsor: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showDisclaimer by remember { mutableStateOf(false) }

    if (showDisclaimer) {
        FirstLaunchDisclaimerDialog(
            readOnly = true,
            onDismissReadOnly = { showDisclaimer = false },
        )
    }

    fun openUrl(url: String) {
        val ok = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (!ok) {
            scope.launch { snackbar.showSnackbar("未找到可用浏览器打开链接") }
        }
    }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        snackbarHost = { AppleCenterHudHost(snackbar) },
        topBar = {
            TopAppBar(
                modifier = Modifier.liquidGlassTopBar(),
                title = {
                    Text(
                        text = "关于",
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = AppSpacing.ScreenHorizontal,
                    end = AppSpacing.ScreenHorizontal,
                    top = AppSpacing.PageTop,
                    bottom = AppSpacing.PageBottom,
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
        ) {
            // ① 名称与版本号
            PrecisionSurface(
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.CardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Ios3dIconTile(
                        systemName = "graduationcap.fill",
                        startColor = Ios3dGradients.Blue.first,
                        endColor = Ios3dGradients.Blue.second,
                        size = 48.dp,
                        iconSize = 24.dp,
                        cornerRadius = 12.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "福外口袋",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} · 非官方校园工具（基于 japt-pocket）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ② 赞助入口暂隐：上游收款码归属未在本分支明确确认，避免误导用户
            @Suppress("UNUSED_VARIABLE")
            val sponsorCallbackHidden = onOpenSponsor

            // ②-b 法律与免责声明
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionLabelGap)) {
                AboutSectionLabel("法律与声明")

                PrecisionSurface(
                    onClick = { showDisclaimer = true },
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(AppSpacing.CardPadding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Ios3dIconTile(
                            systemName = "lock.shield.fill",
                            startColor = Ios3dGradients.Blue.first,
                            endColor = Ios3dGradients.Blue.second,
                            size = 44.dp,
                            iconSize = 22.dp,
                            cornerRadius = 12.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "免责声明",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "第三方开源定位与本机加密存储说明",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MorphIcon(
                            icon = AppIcons.ChevronRight,
                            contentDescription = "查看免责声明",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 20.dp,
                        )
                    }
                }
            }

            // ③ 技术栈
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionLabelGap)) {
                AboutSectionLabel("技术栈")

                PrecisionSurface(
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TECH_STACK_ROWS.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = AppSpacing.CardPadding, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = row.category,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = row.stack,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (idx != TECH_STACK_ROWS.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = AppSpacing.CardPadding),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }

            // ④ 开源项目
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionLabelGap)) {
                AboutSectionLabel("开源项目")

                PrecisionSurface(
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OPEN_SOURCE_ITEMS.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(
                                        when {
                                            OPEN_SOURCE_ITEMS.size == 1 -> MaterialTheme.shapes.large
                                            idx == 0 -> RoundedCornerShape(topStart = AppRadii.Card, topEnd = AppRadii.Card)
                                            idx == OPEN_SOURCE_ITEMS.lastIndex -> RoundedCornerShape(bottomStart = AppRadii.Card, bottomEnd = AppRadii.Card)
                                            else -> RoundedCornerShape(0.dp)
                                        },
                                    )
                                    .clickable { openUrl(item.url) }
                                    .padding(horizontal = AppSpacing.CardPadding, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!item.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                StatusPill(
                                    text = item.license,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                MorphIcon(
                                    icon = AppIcons.OpenInNew,
                                    contentDescription = "打开主页",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 17.dp,
                                )
                            }
                            if (idx != OPEN_SOURCE_ITEMS.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = AppSpacing.CardPadding),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
