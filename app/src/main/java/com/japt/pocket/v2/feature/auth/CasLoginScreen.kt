package com.japt.pocket.v2.feature.auth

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.core.designsystem.AppIcons
import com.japt.pocket.v2.core.designsystem.AppRadii
import com.japt.pocket.v2.core.designsystem.AppSpacing
import com.japt.pocket.v2.core.designsystem.AppleGlassBackButton
import com.japt.pocket.v2.core.designsystem.CorporateButtonShape
import com.japt.pocket.v2.core.designsystem.ErrorStateCard
import com.japt.pocket.v2.core.designsystem.HyperSecondaryButton
import com.japt.pocket.v2.core.designsystem.HyperTextField
import com.japt.pocket.v2.core.designsystem.Ios3dGradients
import com.japt.pocket.v2.core.designsystem.Ios3dIconTile
import com.japt.pocket.v2.core.designsystem.MorphIcon
import com.japt.pocket.v2.core.designsystem.PrecisionSurface
import com.japt.pocket.v2.core.designsystem.appScaffoldContainerColor
import com.japt.pocket.v2.core.designsystem.appTopBarColors
import com.japt.pocket.v2.core.designsystem.liquidGlassTopBar
import com.japt.pocket.v2.core.error.toUserMessage
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.auth.FuistCasRepository
import com.japt.pocket.v2.data.auth.FuistCasLoginResult
import com.japt.pocket.v2.data.auth.FuistSmsResult
import com.japt.pocket.v2.domain.auth.AuthKind
import com.japt.pocket.v2.domain.auth.LoginInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class CasLoginMode(val label: String) {
    PASSWORD("学号密码"),
    SMS("手机验证码"),
}

data class CasLoginUiState(
    val mode: CasLoginMode = CasLoginMode.PASSWORD,
    val captchaRequired: Boolean = false,
    val captchaBytes: ByteArray? = null,
    val loadingCaptcha: Boolean = false,
    val showTacDialog: Boolean = false,
    val pendingSmsMobile: String = "",
    val sendingSms: Boolean = false,
    val smsCooldownSeconds: Int = 0,
    val smsHint: String? = null,
    val submitting: Boolean = false,
    val progressLabel: String = "",
    val error: String? = null,
    val done: Boolean = false,
)

@HiltViewModel
class CasLoginViewModel @Inject constructor(
    private val authSession: AuthSessionController,
    private val fuistCasRepository: FuistCasRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CasLoginUiState())
    val state: StateFlow<CasLoginUiState> = _state.asStateFlow()

    val accountHint: String = authSession.prefilledAccount(AuthKind.CAS)
    val savedPasswordHint: String = authSession.prefilledPassword(AuthKind.CAS)
    val defaultRemember: Boolean = authSession.accountInfo.value.autoReloginEnabled
    private var smsCooldownJob: Job? = null

    init {
        checkCaptchaStatus()
    }

    fun selectMode(mode: CasLoginMode) {
        if (_state.value.mode == mode || _state.value.submitting) return
        _state.update { it.copy(mode = mode, error = null, smsHint = null) }
    }

    fun checkCaptchaStatus() {
        viewModelScope.launch {
            val required = withContext(Dispatchers.IO) {
                runCatching { fuistCasRepository.isCaptchaRequired() }.getOrDefault(false)
            }
            _state.update { it.copy(captchaRequired = required) }
            if (required) refreshCaptcha()
        }
    }

    fun refreshCaptcha() {
        viewModelScope.launch {
            _state.update { it.copy(loadingCaptcha = true) }
            val bytes = withContext(Dispatchers.IO) {
                runCatching { fuistCasRepository.fetchCaptchaImage() }.getOrNull()
            }
            _state.update {
                it.copy(
                    loadingCaptcha = false,
                    captchaRequired = true,
                    captchaBytes = bytes,
                )
            }
        }
    }

    fun sendSms(mobile: String) {
        val st = _state.value
        if (st.sendingSms || st.smsCooldownSeconds > 0 || st.submitting) return
        val clean = mobile.trim()
        if (clean.length != 11) {
            _state.update { it.copy(error = "请输入正确的 11 位手机号") }
            return
        }
        _state.update { it.copy(error = null, smsHint = null, pendingSmsMobile = clean, showTacDialog = true) }
    }

    fun dismissTacDialog() {
        _state.update { it.copy(showTacDialog = false) }
    }

    fun onTacError(message: String) {
        _state.update { it.copy(showTacDialog = false, error = message) }
    }

    fun onTacVerified(randCode: String) {
        val mobile = _state.value.pendingSmsMobile
        _state.update { it.copy(showTacDialog = false) }
        if (mobile.length != 11) return
        viewModelScope.launch {
            _state.update { it.copy(sendingSms = true, error = null, smsHint = null) }
            val result = withContext(Dispatchers.IO) { fuistCasRepository.sendSmsCode(mobile, randCode) }
            when (result) {
                FuistSmsResult.Sent -> {
                    _state.update {
                        it.copy(sendingSms = false, smsHint = "短信验证码已发送，请注意查收")
                    }
                    startSmsCooldown()
                }
                is FuistSmsResult.SliderRequired -> {
                    _state.update {
                        it.copy(sendingSms = false, error = result.message)
                    }
                }
                is FuistSmsResult.Failure -> {
                    _state.update {
                        it.copy(sendingSms = false, error = result.message)
                    }
                }
            }
        }
    }

    private fun startSmsCooldown() {
        smsCooldownJob?.cancel()
        smsCooldownJob = viewModelScope.launch {
            for (sec in 60 downTo 1) {
                _state.update { it.copy(smsCooldownSeconds = sec) }
                delay(1_000L)
            }
            _state.update { it.copy(smsCooldownSeconds = 0) }
        }
    }

    fun submitPassword(
        account: String,
        password: String,
        captchaCode: String,
        rememberCredentials: Boolean,
    ) {
        if (_state.value.submitting) return
        viewModelScope.launch {
            _state.update {
                it.copy(submitting = true, progressLabel = "正在连接福外统一身份认证…", error = null)
            }
            val attempt = authSession.beginFuistCasLogin()
            try {
                val res = withContext(Dispatchers.IO) {
                    fuistCasRepository.loginWithPassword(
                        username = account,
                        passwordPlain = password,
                        authCode = captchaCode,
                    )
                }
                handleLoginResult(attempt, res, savedPassword = password, rememberCredentials = rememberCredentials)
            } finally {
                authSession.cancelFuistCasLogin(attempt)
            }
        }
    }

    fun submitSms(mobile: String, smsCode: String) {
        if (_state.value.submitting) return
        viewModelScope.launch {
            _state.update {
                it.copy(submitting = true, progressLabel = "正在验证短信验证码…", error = null)
            }
            val attempt = authSession.beginFuistCasLogin()
            try {
                val res = withContext(Dispatchers.IO) {
                    fuistCasRepository.loginWithSms(mobile = mobile, smsCode = smsCode)
                }
                handleLoginResult(attempt, res, savedPassword = null, rememberCredentials = false)
            } finally {
                authSession.cancelFuistCasLogin(attempt)
            }
        }
    }

    private suspend fun handleLoginResult(
        attemptEpoch: Long,
        result: FuistCasLoginResult,
        savedPassword: String?,
        rememberCredentials: Boolean,
    ) {
        when (result) {
            is FuistCasLoginResult.Success -> {
                try {
                    authSession.commitFuistCasSession(
                        attemptEpoch = attemptEpoch,
                        account = result.accountHint,
                        sessionMarker = result.sessionMarker,
                        cookies = result.cookies,
                        savedPassword = savedPassword,
                        rememberCredentials = rememberCredentials,
                    )
                    _state.update { it.copy(submitting = false, done = true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    _state.update { it.copy(submitting = false, error = e.toUserMessage()) }
                }
            }
            is FuistCasLoginResult.Failure -> {
                _state.update {
                    it.copy(submitting = false, error = result.message)
                }
                if (result.needsCaptcha) refreshCaptcha()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CasLoginScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: CasLoginViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var account by rememberSaveable { mutableStateOf(viewModel.accountHint) }
    var password by remember { mutableStateOf(viewModel.savedPasswordHint) }
    var captchaCode by rememberSaveable { mutableStateOf("") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var rememberCredentials by rememberSaveable { mutableStateOf(viewModel.defaultRemember) }

    val inputIssue = remember(state.mode, account, password) {
        if (state.mode == CasLoginMode.PASSWORD) {
            LoginInput.inspect(account) ?: LoginInput.inspect(password)
        } else null
    }

    LaunchedEffect(state.done) {
        if (state.done) onDone()
    }

    if (state.showTacDialog) {
        FuistTacCaptchaDialog(
            onSuccess = viewModel::onTacVerified,
            onDismiss = viewModel::dismissTacDialog,
            onError = viewModel::onTacError,
        )
    }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            TopAppBar(
                modifier = Modifier.liquidGlassTopBar(),
                title = {
                    Text(
                        text = "登录福外统一认证",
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = AppSpacing.ScreenHorizontal,
                    end = AppSpacing.ScreenHorizontal,
                    top = AppSpacing.PageTop,
                    bottom = AppSpacing.PageBottom,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Ios3dIconTile(
                        systemName = "lock.shield.fill",
                        startColor = Ios3dGradients.Blue.first,
                        endColor = Ios3dGradients.Blue.second,
                        size = 42.dp,
                        iconSize = 20.dp,
                        cornerRadius = 11.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "i福外统一身份认证",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "凭据仅经 Keystore 加密保存在本机",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                CasLoginMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { viewModel.selectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, CasLoginMode.entries.size),
                        enabled = !state.submitting,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = mode.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            PrecisionSurface(
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.CardPadding),
                ) {
                if (state.mode == CasLoginMode.PASSWORD) {
                    HyperTextField(
                        value = account,
                        onValueChange = { account = it },
                        label = { Text("学号 / 工号") },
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
                        label = { Text("统一认证密码") },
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
                            imeAction = if (state.captchaRequired) ImeAction.Next else ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!state.submitting && account.isNotBlank() && password.isNotBlank() && inputIssue == null) {
                                    viewModel.submitPassword(account, password, captchaCode, rememberCredentials)
                                }
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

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
                            }) { Text("一键转为半角") }
                        }
                    }

                    if (state.captchaRequired) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HyperTextField(
                                value = captchaCode,
                                onValueChange = { captchaCode = it },
                                label = { Text("图形验证码") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            RawCaptchaBox(
                                bytes = state.captchaBytes,
                                loading = state.loadingCaptcha,
                                onRefresh = viewModel::refreshCaptcha,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("记住密码并保持登录", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "仅保存于本机 Android Keystore",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = rememberCredentials,
                            onCheckedChange = { rememberCredentials = it },
                            enabled = !state.submitting,
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.submitPassword(account, password, captchaCode, rememberCredentials) },
                        enabled = !state.submitting &&
                            account.isNotBlank() &&
                            password.isNotBlank() &&
                            inputIssue == null &&
                            (!state.captchaRequired || captchaCode.isNotBlank()),
                        shape = CorporateButtonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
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
                            Text("登录")
                        }
                    }
                } else {
                    HyperTextField(
                        value = mobile,
                        onValueChange = { mobile = it.filter(Char::isDigit).take(11) },
                        label = { Text("绑定手机号") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyperTextField(
                            value = smsCode,
                            onValueChange = { smsCode = it.filter(Char::isDigit).take(8) },
                            label = { Text("短信验证码") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (!state.submitting && mobile.length == 11 && smsCode.isNotBlank()) {
                                        viewModel.submitSms(mobile, smsCode)
                                    }
                                },
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        HyperSecondaryButton(
                            onClick = { viewModel.sendSms(mobile) },
                            enabled = !state.sendingSms && state.smsCooldownSeconds == 0 && mobile.length == 11 && !state.submitting,
                        ) {
                            Text(
                                when {
                                    state.sendingSms -> "发送中…"
                                    state.smsCooldownSeconds > 0 -> "${state.smsCooldownSeconds}s"
                                    else -> "获取验证码"
                                },
                            )
                        }
                    }
                    if (!state.smsHint.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.smsHint.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.submitSms(mobile, smsCode) },
                        enabled = !state.submitting && mobile.length == 11 && smsCode.isNotBlank(),
                        shape = CorporateButtonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        if (state.submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在验证…")
                        } else {
                            Text("短信验证码登录")
                        }
                    }
                }

                if (state.submitting && state.progressLabel.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.progressLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                }
            }

            if (!state.error.isNullOrBlank()) {
                ErrorStateCard(
                    title = "登录未成功",
                    message = state.error.orEmpty(),
                    primaryLabel = if (state.mode == CasLoginMode.PASSWORD && state.captchaRequired) "刷新验证码" else "切换登录方式",
                    onPrimary = {
                        if (state.mode == CasLoginMode.PASSWORD && state.captchaRequired) {
                            viewModel.refreshCaptcha()
                        } else {
                            viewModel.selectMode(
                                if (state.mode == CasLoginMode.PASSWORD) CasLoginMode.SMS else CasLoginMode.PASSWORD,
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun RawCaptchaBox(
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
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
            }
        }
    }

    val captchaShape = RoundedCornerShape(AppRadii.Nested)
    Surface(
        shape = captchaShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .size(width = 116.dp, height = 54.dp)
            .clickable(enabled = !loading, onClick = onRefresh),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                bitmap != null -> bitmap?.let { img ->
                    Image(
                        bitmap = img,
                        contentDescription = "点击刷新验证码",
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
