package com.japt.pocket.v2.feature.xiaoyi

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.AppleCenterHudHost
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton
import com.japt.pocket.v2.core.designsystem.CorporateButtonShape
import com.japt.pocket.v2.core.designsystem.HyperSecondaryButton
import com.japt.pocket.v2.core.designsystem.HyperTextField
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor
import com.japt.pocket.v2.core.designsystem.appTopBarColors
import com.japt.pocket.v2.core.designsystem.liquidGlassTopBar
import com.japt.pocket.v2.data.xiaoyi.XiaoyiLauncherAdapter
import com.japt.pocket.v2.domain.xiaoyi.XiaoyiLaunchResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XiaoyiScreen(onBack: () -> Unit, viewModel: XiaoyiViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val launcher = remember(context) { XiaoyiLauncherAdapter(context.applicationContext) }

    fun showLaunchResult(result: XiaoyiLaunchResult) {
        val message = when (result) {
            XiaoyiLaunchResult.OpenedApp -> "已打开小依洗衣"
            XiaoyiLaunchResult.OpenedWeChat -> "已打开微信，请打开「小依洗衣」小程序"
            XiaoyiLaunchResult.OpenedOfficialSite -> "未找到小依洗衣 App，已打开官网"
            is XiaoyiLaunchResult.Unavailable -> result.message
        }
        scope.launch { snackbar.showSnackbar(message) }
    }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        snackbarHost = { AppleCenterHudHost(snackbar) },
        topBar = {
            TopAppBar(
                modifier = Modifier.liquidGlassTopBar(),
                title = { Text("小依洗衣", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { AppleGlassBackButton(onBack) },
                colors = appTopBarColors(),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.PageTop,
                bottom = AppSpacing.PageBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap),
        ) {
            item(key = "overview") {
                LaundryCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Ios3dIconTile(
                            systemName = "water.waves",
                            startColor = Ios3dGradients.Blue.first,
                            endColor = Ios3dGradients.Blue.second,
                            size = 48.dp, iconSize = 24.dp, cornerRadius = 14.dp,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("宿舍共享洗衣", style = MaterialTheme.typography.titleLarge)
                            LaundryNote("凭机身编号查询设备状态与服务端参考价。")
                        }
                    }
                }
            }
            item(key = "account") {
                LaundryCard {
                    LaundryTitle("小依账号")
                    val account = state.account
                    when {
                        state.busy == LaundryOperation.RESTORE -> LaundryProgress("正在检查本机登录状态")
                        account != null -> {
                            Text(account.maskedPhone, style = MaterialTheme.typography.titleMedium)
                            LaundryNote("已登录小依洗衣，与校园账号独立。")
                            TextButton(
                                onClick = viewModel::logout,
                                enabled = state.busy == null,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("退出小依账号") }
                        }
                        state.showLogin -> LaundryLogin(state, viewModel)
                        else -> {
                            LaundryNote("查询设备前，请用你在小依洗衣注册的手机号登录。")
                            LaundryButton("登录小依洗衣", onClick = { viewModel.openLogin(true) })
                        }
                    }
                    if (account == null || state.busy == LaundryOperation.LOGOUT) LaundryError(state.error)
                }
            }
            if (state.account != null) {
                item(key = "device") { LaundryDevice(state, viewModel) }
            }
            item(key = "official") {
                LaundryCard {
                    LaundryTitle("在官方渠道办理")
                    LaundryNote("绑定设备、下单、支付与启动洗衣机，请在小依洗衣 App 或微信小程序完成。")
                    HyperSecondaryButton(
                        onClick = { showLaunchResult(launcher.launchOfficialEntry()) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = CorporateButtonShape,
                    ) { Text("打开小依洗衣 App") }
                    TextButton(
                        onClick = { showLaunchResult(launcher.launchWeChat()) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("打开微信") }
                }
            }
        }
    }
}

@Composable
private fun LaundryLogin(state: XiaoyiUiState, model: XiaoyiViewModel) {
    val keyboard = LocalSoftwareKeyboardController.current
    val enabled = state.busy == null
    var phone by remember(state.inputEpoch) { mutableStateOf("") }
    var passwordMode by remember(state.inputEpoch) { mutableStateOf(false) }
    var secret by remember(state.inputEpoch, passwordMode) { mutableStateOf("") }
    var imageCode by remember(state.inputEpoch, state.captcha?.uuid) { mutableStateOf("") }
    val captcha = state.captcha
    val bitmap = remember(captcha) {
        captcha?.imageBytes?.let { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth in 1..1024 && bounds.outHeight in 1..1024) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } else null
        }
    }
    val validPhone = mobilePattern.matches(phone)

    LaundryNote(if (passwordMode) "使用小依洗衣密码登录。" else "使用小依洗衣发送的短信验证码登录。")
    TextButton(
        onClick = { passwordMode = !passwordMode; model.resetChallenge() },
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text(if (passwordMode) "改用短信登录" else "改用密码登录") }
    HyperTextField(
        value = phone,
        onValueChange = {
            if (it.length <= 32 && it != phone) {
                phone = it
                secret = ""
                model.resetChallenge()
            }
        },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        singleLine = true,
        label = { Text("小依注册手机号") },
        isError = phone.isNotEmpty() && !validPhone,
        supportingText = { if (phone.isNotEmpty() && !validPhone) Text("请输入 11 位手机号，不加区号。") },
    )
    if (!state.smsSent) {
        TextButton(
            onClick = { model.fetchCaptcha() },
            enabled = enabled && validPhone,
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(if (captcha == null) "获取图形验证码" else "换一张验证码") }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "小依洗衣图形验证码。请输入图片中的字符。",
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 72.dp),
            )
            HyperTextField(
                value = imageCode,
                onValueChange = { imageCode = it.filter { char -> char in '0'..'9' || char in 'A'..'Z' || char in 'a'..'z' }.take(16) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("图形验证码") },
                singleLine = true,
            )
        } else if (captcha != null) {
            LaundryError("无法显示验证码，请换一张。")
        }
    }
    if (!passwordMode && !state.smsSent) {
        LaundryButton(
            label = "发送短信验证码",
            enabled = enabled && validPhone && bitmap != null && imageCode.isNotBlank(),
            onClick = { keyboard?.hide(); model.sendSms(phone, imageCode) },
        )
    } else {
        if (state.smsSent) {
            LaundryNote("短信验证码已发送。", announce = true)
            TextButton(
                onClick = { secret = ""; model.resetChallenge() },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("重新获取验证码") }
        }
        HyperTextField(
            value = secret,
            onValueChange = {
                secret = if (passwordMode) it.take(256) else it.filter { char -> char in '0'..'9' }.take(16)
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (passwordMode) "小依密码" else "短信验证码") },
            keyboardOptions = KeyboardOptions(keyboardType = if (passwordMode) KeyboardType.Password else KeyboardType.Number),
            visualTransformation = if (passwordMode) PasswordVisualTransformation() else VisualTransformation.None,
            singleLine = true,
        )
        LaundryButton(
            label = "登录",
            enabled = enabled && validPhone && secret.isNotBlank() &&
                (state.smsSent || bitmap != null && imageCode.isNotBlank()),
            onClick = {
                keyboard?.hide()
                model.login(phone, passwordMode, secret, imageCode)
                secret = ""
            },
        )
    }
    val progress = when (state.busy) {
        LaundryOperation.CAPTCHA -> "正在获取图形验证码"
        LaundryOperation.SEND_SMS -> "正在发送短信"
        LaundryOperation.LOGIN -> "正在登录小依洗衣"
        else -> null
    }
    progress?.let { LaundryProgress(it) }
    TextButton(
        onClick = { model.openLogin(false) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text("取消登录") }
}

@Composable
private fun LaundryDevice(state: XiaoyiUiState, model: XiaoyiViewModel) {
    val keyboard = LocalSoftwareKeyboardController.current
    LaundryCard {
        LaundryTitle("查询洗衣机")
        HyperTextField(
            value = state.deviceInput,
            onValueChange = model::editDevice,
            enabled = state.busy == null,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("设备编号") },
            supportingText = {
                Text(
                    if (state.deviceInput.isNotBlank() && !deviceIdPattern.matches(state.deviceInput.trim()))
                        "请用机身编号，不要输入二维码链接。"
                    else "通常可在机身标签或二维码旁找到。",
                )
            },
            isError = state.deviceInput.isNotBlank() && !deviceIdPattern.matches(state.deviceInput.trim()),
            singleLine = true,
        )
        LaundryButton(
            if (state.device != null) "刷新设备状态" else "查询设备",
            enabled = state.canLookup,
            onClick = { keyboard?.hide(); model.lookup() },
        )
        val remembered = state.account?.localDeviceId
        if (remembered != null) {
            LaundryNote("本机已记住：$remembered。此记录不等于绑定设备。", announce = true)
            TextButton(
                onClick = model::forgetDevice,
                enabled = state.busy == null,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("移除本机记录") }
        }
        LaundryError(state.error)
        val progress = when (state.busy) {
            LaundryOperation.LOOKUP -> if (state.device == null) "正在查询设备" else "正在查询洗衣价格"
            LaundryOperation.REMEMBER -> "正在保存本机设备编号"
            LaundryOperation.FORGET -> "正在移除本机设备编号"
            LaundryOperation.LOGOUT -> "正在退出小依账号"
            else -> null
        }
        progress?.let { LaundryProgress(it) }
    }

    val device = state.device ?: return
    Column(modifier = Modifier.padding(top = AppSpacing.SectionGap),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap)) {
        LaundryCard {
            LaundryTitle(device.deviceName)
            device.address?.takeIf { it.isNotBlank() }?.let { LaundryNote(it) }
            Text("设备状态：${device.statusText ?: "未提供"}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            device.online?.let { LaundryNote(if (it) "设备在线" else "设备离线") }
            device.leftMinutes?.takeIf { it > 0 }?.let { LaundryNote("剩余约 $it 分钟") }
            LaundryNote("状态为本次查询结果，请以现场设备为准。")
            if (!state.hasRememberedThisDevice) {
                HyperSecondaryButton(
                    onClick = model::rememberDevice,
                    enabled = state.busy == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = CorporateButtonShape,
                ) { Text("记住此设备（仅本机）") }
            }
        }
        LaundryCard {
            LaundryTitle("服务端参考价")
            val programs = laundryPrograms(device, state.prices)
            when {
                state.pricesFailed -> LaundryError("暂时查不到价格，可刷新设备重试。")
                state.busy != LaundryOperation.LOOKUP && state.prices == null ->
                    LaundryNote("小依未返回这台设备的价格。")
            }
            if (programs.isEmpty() && state.busy != LaundryOperation.LOOKUP) {
                LaundryNote("小依未返回可显示的模式。")
            }
            programs.forEachIndexed { index, program ->
                if (index > 0) HorizontalDivider()
                Text(program.label, style = MaterialTheme.typography.titleSmall)
                val price = program.price?.let(::laundryPriceText) ?: "未提供参考价"
                val details = listOfNotNull(program.minutes?.takeIf { it > 0 }?.let { "约 $it 分钟" }, price)
                LaundryNote(details.joinToString(" · "))
            }
            if (programs.isNotEmpty()) LaundryNote("以上为服务端返回的模式信息和参考价，不代表当前可用。费用以官方结算为准。")
        }
    }
}

@Composable
private fun LaundryCard(content: @Composable ColumnScope.() -> Unit) {
    PrecisionSurface(
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(AppSpacing.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun LaundryTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() })
}

@Composable
private fun LaundryNote(message: String, announce: Boolean = false) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
}

@Composable
private fun LaundryError(message: String?) {
    if (message == null) return
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun LaundryProgress(label: String) {
    LaundryNote(label, announce = true)
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
}

@Composable
private fun LaundryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CorporateButtonShape,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(label) }
}
