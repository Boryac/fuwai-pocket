package com.japt.pocket.v2.feature.auth

import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton

import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor

import com.japt.pocket.v2.core.designsystem.AppRadii
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.MorphIcon
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.japt.pocket.v2.core.designsystem.HyperSecondaryButton
import com.japt.pocket.v2.core.designsystem.HyperTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.core.designsystem.BentoCard
import com.japt.pocket.v2.core.designsystem.CorporateButtonShape
import com.japt.pocket.v2.core.designsystem.ErrorStateCard
import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.auth.ZfLoginOutcome
import com.japt.pocket.v2.domain.auth.LoginInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ZfLoginUiState(
    val submitting: Boolean = false,
    val loadingCaptcha: Boolean = false,
    val captchaBytes: ByteArray? = null,
    val error: String? = null,
    val done: Boolean = false,
)

@HiltViewModel
class ZfLoginViewModel @Inject constructor(
    private val authSession: AuthSessionController,
) : ViewModel() {

    private val _state = MutableStateFlow(ZfLoginUiState())
    val state: StateFlow<ZfLoginUiState> = _state.asStateFlow()

    val accountHint: String = authSession.prefilledAccount(com.japt.pocket.v2.domain.auth.AuthKind.ZF)
    val initialPassword = authSession.prefilledPassword(com.japt.pocket.v2.domain.auth.AuthKind.ZF)
    val accountInfo = authSession.accountInfo
    var rememberPassword by mutableStateOf(authSession.remembersZfPassword())
    var autoLogin by mutableStateOf(authSession.autoLoginZfEnabled())
    var persistDebugHttpCookie by mutableStateOf(false)
    var compatibility by mutableStateOf(false)
        private set

    fun enableCompatibility() { compatibility = com.japt.pocket.v2.BuildConfig.DEBUG }

    fun revokeSavedZfHttpSession() {
        persistDebugHttpCookie = false
        authSession.revokeSavedZfHttpSession()
    }

    fun refreshCaptcha() {
        if (_state.value.loadingCaptcha) return
        viewModelScope.launch {
            _state.update { it.copy(loadingCaptcha = true) }
            val bytes = runCatching { authSession.fetchZfCaptcha(compatibility) }.getOrNull()
            _state.update {
                it.copy(
                    loadingCaptcha = false,
                    captchaBytes = bytes ?: it.captchaBytes,
                )
            }
        }
    }

    fun submitNative(account: String, password: String, captchaCode: String) {
        if (_state.value.submitting) return
        viewModelScope.launch {
            _state.update { it.copy(submitting = true, error = null) }
            when (val outcome = authSession.loginZfNative(
                account, password, captchaCode.takeIf { it.isNotBlank() },
                rememberCredentials = rememberPassword && !compatibility,
                compatibility = compatibility, autoLogin = autoLogin && !compatibility,
                persistDebugHttpCookie = compatibility && persistDebugHttpCookie,
            )) {
                ZfLoginOutcome.Success -> _state.update { it.copy(submitting = false, done = true) }
                is ZfLoginOutcome.BadCredentials -> _state.update {
                    it.copy(submitting = false, error = outcome.message)
                }
                is ZfLoginOutcome.CaptchaRequired -> _state.update {
                    it.copy(
                        submitting = false,
                        captchaBytes = outcome.captchaBytes,
                        error = outcome.message,
                    )
                }
                is ZfLoginOutcome.Error -> _state.update {
                    it.copy(submitting = false, error = outcome.message)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZfLoginScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: ZfLoginViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val accountInfo by viewModel.accountInfo.collectAsStateWithLifecycle()
    var account by rememberSaveable { mutableStateOf(viewModel.accountHint) }
    var password by remember { mutableStateOf(viewModel.initialPassword) }
    var captchaCode by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    val inputIssue = remember(account, password) {
        LoginInput.inspect(account) ?: LoginInput.inspect(password)
    }

    LaunchedEffect(state.done) {
        if (state.done) onDone()
    }
    LaunchedEffect(state.captchaBytes) {
        captchaCode = ""
    }

    val zfHttpsAvailable = remember {
        SchoolConfig.ZF_ORIGIN.startsWith("https://", ignoreCase = true)
    }
    val needsCaptcha = state.captchaBytes != null
    val canSubmit = (zfHttpsAvailable || viewModel.compatibility) &&
        !state.submitting &&
        account.isNotBlank() &&
        password.isNotBlank() &&
        inputIssue == null &&
        (!needsCaptcha || captchaCode.isNotBlank())

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            TopAppBar(
                title = { Text("正方教务登录") },
                navigationIcon = {
                    AppleGlassBackButton(onBack)
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (accountInfo.hasRememberedZfHttpSession) {
                HyperSecondaryButton(onClick = viewModel::revokeSavedZfHttpSession, modifier = Modifier.fillMaxWidth()) {
                    Text("清除已保存的教务会话")
                }
            }
            if (!zfHttpsAvailable && !viewModel.compatibility) {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Text("学号密码登录", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "学校正方页面仅提供 HTTP。密码按网页规则加密，但公钥、学号、会话和教务数据仍可能被截获或篡改。仅在可信网络使用。仅调试版可手动启用；不会保存密码或在后台自动登录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (com.japt.pocket.v2.BuildConfig.DEBUG) {
                        HyperSecondaryButton(onClick = viewModel::enableCompatibility, modifier = Modifier.fillMaxWidth()) {
                            Text("了解风险，本次使用 HTTP 登录")
                        }
                    }
                }
            } else BentoCard(modifier = Modifier.fillMaxWidth()) {
                Text("学号密码登录", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (viewModel.compatibility) "默认仅保留本次会话。你可以另行选择是否加密保存 Cookie。"
                    else "使用正方网页的学号和教务密码。会话加密保存在本机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                HyperTextField(
                    value = account,
                    onValueChange = {
                        if (it != account && password == viewModel.initialPassword) password = ""
                        account = it
                    },
                    label = { Text("教务学号") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                HyperTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("教务密码") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            MorphIcon(
                                icon = if (showPassword) AppIcons.VisibilityOff else AppIcons.Visibility,
                                contentDescription = "切换密码可见",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (needsCaptcha) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSubmit) viewModel.submitNative(account, password, captchaCode)
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (needsCaptcha) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyperTextField(
                            value = captchaCode,
                            onValueChange = { captchaCode = it },
                            label = { Text("教务验证码") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (canSubmit) viewModel.submitNative(account, password, captchaCode)
                                },
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        ZfCaptchaBox(
                            bytes = state.captchaBytes,
                            loading = state.loadingCaptcha,
                            onRefresh = viewModel::refreshCaptcha,
                        )
                    }
                }

                if (viewModel.compatibility) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(
                            checked = viewModel.persistDebugHttpCookie,
                            enabled = !state.submitting,
                            onCheckedChange = { viewModel.persistDebugHttpCookie = it },
                        )
                        Text("加密保留本次教务会话", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        "仅保留 Cookie，最长 24 小时或学校会话到期。HTTP 仍可能被截获；不保存密码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!viewModel.compatibility) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(
                            checked = accountInfo.autoReloginEnabled && viewModel.rememberPassword,
                            enabled = accountInfo.autoReloginEnabled && !state.submitting,
                            onCheckedChange = {
                                viewModel.rememberPassword = it
                                if (!it) viewModel.autoLogin = false
                            },
                        )
                        Text("记住密码", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.material3.Checkbox(
                            checked = accountInfo.autoReloginEnabled && viewModel.autoLogin,
                            enabled = accountInfo.autoReloginEnabled && !state.submitting,
                            onCheckedChange = {
                                viewModel.autoLogin = it
                                if (it) viewModel.rememberPassword = true
                            },
                        )
                        Text("自动登录", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (!accountInfo.autoReloginEnabled) {
                        Text(
                            "凭据保活已在隐私设置中关闭。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (viewModel.rememberPassword) {
                        Text(
                            if (viewModel.autoLogin) "密码加密保存在本机。HTTPS 会话过期时可自动重登，验证码需手动输入。"
                            else "密码加密保存在本机，仅在登录时填入。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (inputIssue != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        inputIssue.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (inputIssue.fixableByHalfWidth) {
                        Spacer(Modifier.height(6.dp))
                        HyperSecondaryButton(onClick = {
                            account = LoginInput.toHalfWidth(account)
                            password = LoginInput.toHalfWidth(password)
                        }) {
                            Text("一键转为半角")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { viewModel.submitNative(account, password, captchaCode) },
                    enabled = canSubmit,
                    shape = CorporateButtonShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("正在登录…")
                    } else {
                        Text("登录正方教务")
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            if (!state.error.isNullOrBlank()) {
                ErrorStateCard(
                    title = "登录提示",
                    message = state.error.orEmpty(),
                    primaryLabel = if (needsCaptcha) "刷新验证码" else null,
                    onPrimary = if (needsCaptcha) viewModel::refreshCaptcha else null,
                )
            }
        }
    }
}

@Composable
private fun ZfCaptchaBox(
    bytes: ByteArray?,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    var bitmap by remember(bytes) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(bytes) {
        bitmap = if (bytes == null || bytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(AppRadii.Nested),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .size(width = 116.dp, height = 54.dp)
            .clip(RoundedCornerShape(AppRadii.Nested))
            .clickable(enabled = !loading, onClick = onRefresh),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                bitmap != null -> bitmap?.let { img ->
                    Image(
                        bitmap = img,
                        contentDescription = "点击刷新教务验证码",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                    )
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    MorphIcon(AppIcons.Refresh, contentDescription = null, size = 16.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("刷新", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
