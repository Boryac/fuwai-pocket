package com.japt.pocket.v2.core.legal

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.ios3dSurfaceDepth
import com.kyant.capsule.ContinuousRoundedRectangle

/** 轻量同步免责声明同意状态存储：首次启动必弹，已同意用户冷启动零阻塞。 */
object DisclaimerStore {
    private const val PREFS_NAME = "japt_legal_prefs_v1"
    private const val KEY_ACCEPTED_VERSION = "disclaimer_accepted_version"
    const val CURRENT_VERSION = 1

    fun isAccepted(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACCEPTED_VERSION, 0) >= CURRENT_VERSION

    fun markAccepted(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_ACCEPTED_VERSION, CURRENT_VERSION)
            .apply()
    }
}

private data class DisclaimerClause(
    val title: String,
    val body: String,
)

private val DisclaimerClauses = listOf(
    DisclaimerClause(
        title = "1. 第三方非官方软件声明",
        body = "「福外口袋」是基于开源项目 japt-pocket（MIT）与 Mju-tool（MIT）二次开发的第三方非官方校园效率工具，与福州外语外贸学院、易校园（校付宝）、小依洗衣、胖乖生活及各快递平台均无隶属、合作或官方授权关系。",
    ),
    DisclaimerClause(
        title = "2. 数据安全与网络传输说明",
        body = "凭据与会话使用 EncryptedSharedPreferences（Android Keystore MasterKey）保存在本机沙盒，且已关闭系统云端备份（allowBackup=false）。教务、门户、小依洗衣与快递等请求由本机直连对应服务接口，滑块验证由你本人手动完成；实际安全性仍受设备系统与解锁状态影响。",
    ),
    DisclaimerClause(
        title = "3. 接口变动与服务可用性风险",
        body = "受外部学校系统或第三方服务接口调整、网络波动等因素影响，本软件不保证所有功能持续无故障运行。重要课表、成绩、请假审批、考试安排与账户余额请始终以学校或对应平台官方为准。",
    ),
    DisclaimerClause(
        title = "4. 个人合规使用责任",
        body = "请妥善保管个人账号密码并遵守国家法律法规与学校规章制度，切勿将本软件用于任何违规或侵害他人权益的行为；因个人操作不当、账号泄露或第三方服务异常造成的损失需由使用者自行承担。",
    ),
)

/**
 * 首次启动免责声明弹窗（也支持在「设置 → 关于」以只读模式再次查阅）。
 */
@Composable
fun FirstLaunchDisclaimerDialog(
    readOnly: Boolean = false,
    onAccept: () -> Unit = {},
    onDeclineExit: () -> Unit = {},
    onDismissReadOnly: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val shape = remember { ContinuousRoundedRectangle(32.dp) }
    val innerShape = remember { ContinuousRoundedRectangle(20.dp) }
    var checked by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (readOnly) onDismissReadOnly() },
        properties = DialogProperties(
            dismissOnBackPress = readOnly,
            dismissOnClickOutside = readOnly,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .ios3dSurfaceDepth(shape = shape, elevation = 5.dp),
            shape = shape,
            color = scheme.surfaceContainerLowest,
            contentColor = scheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.HeroPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Ios3dIconTile(
                        systemName = "lock.shield.fill",
                        startColor = Ios3dGradients.Blue.first,
                        endColor = Ios3dGradients.Blue.second,
                        size = 44.dp,
                        iconSize = 22.dp,
                        cornerRadius = 12.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (readOnly) "免责声明" else "欢迎使用福外口袋",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (readOnly) "你可以随时在「关于」中查阅本声明" else "首次使用前，请先阅读并确认免责声明",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(innerShape)
                            .background(scheme.surfaceContainer)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DisclaimerClauses.forEach { clause ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = clause.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onSurface,
                                )
                                Text(
                                    text = clause.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        text = "可上下滑动查看全部条款",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                if (readOnly) {
                    Button(
                        onClick = onDismissReadOnly,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("我知道了", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(innerShape)
                            .clickable { checked = !checked }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { checked = it },
                            colors = CheckboxDefaults.colors(checkedColor = scheme.primary),
                        )
                        Text(
                            text = "我已完整阅读并同意以上免责声明",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurface,
                        )
                    }

                    Button(
                        onClick = onAccept,
                        enabled = checked,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("同意并继续", fontWeight = FontWeight.SemiBold)
                    }

                    TextButton(
                        onClick = onDeclineExit,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "不同意并退出",
                            color = scheme.error,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
