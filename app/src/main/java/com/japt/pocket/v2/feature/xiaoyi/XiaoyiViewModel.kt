package com.japt.pocket.v2.feature.xiaoyi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.data.xiaoyi.XiaoyiAccount
import com.japt.pocket.v2.data.xiaoyi.XiaoyiCaptcha
import com.japt.pocket.v2.data.xiaoyi.XiaoyiDevice
import com.japt.pocket.v2.data.xiaoyi.XiaoyiPriceTable
import com.japt.pocket.v2.data.xiaoyi.XiaoyiRepository
import com.japt.pocket.v2.data.xiaoyi.XiaoyiRepositoryException
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LaundryOperation { RESTORE, CAPTCHA, SEND_SMS, LOGIN, LOOKUP, REMEMBER, FORGET, LOGOUT }

data class XiaoyiUiState(
    val account: XiaoyiAccount? = null,
    val showLogin: Boolean = false,
    val captcha: XiaoyiCaptcha? = null,
    val smsSent: Boolean = false,
    val deviceInput: String = "",
    val device: XiaoyiDevice? = null,
    val prices: XiaoyiPriceTable? = null,
    val pricesFailed: Boolean = false,
    val busy: LaundryOperation? = LaundryOperation.RESTORE,
    val error: String? = null,
    val inputEpoch: Long = 0,
) {
    val canLookup get() = account != null && busy == null && deviceIdPattern.matches(deviceInput.trim())
    val hasRememberedThisDevice get() = account?.localDeviceId?.equals(deviceInput.trim(), ignoreCase = true) == true
}

internal val deviceIdPattern = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")
internal val mobilePattern = Regex("1[0-9]{10}")

internal data class LaundryProgram(val label: String, val minutes: Int?, val price: BigDecimal?)

internal fun laundryPrograms(device: XiaoyiDevice, prices: XiaoyiPriceTable?): List<LaundryProgram> = listOf(
    LaundryProgram("强力洗", device.strongTime, prices?.strong),
    LaundryProgram("标准洗", device.standTime, prices?.standard),
    LaundryProgram("快洗", device.fastTime, prices?.fast),
    LaundryProgram("单脱水", null, prices?.drain),
    LaundryProgram("筒自洁", null, prices?.clean),
    LaundryProgram("烘干", device.dryerTime, null),
).filter { (it.minutes ?: 0) > 0 || it.price != null }

internal fun laundryPriceText(price: BigDecimal): String =
    "¥${price.stripTrailingZeros().let { if (it.scale() <= 2) it.setScale(2) else it }.toPlainString()}"

@HiltViewModel
class XiaoyiViewModel @Inject constructor(
    private val repository: XiaoyiRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(XiaoyiUiState())
    val state = mutableState.asStateFlow()
    private var request: Job? = null
    private var ownerEpoch = repository.casAccountEpoch.value

    init {
        viewModelScope.launch {
            repository.casAccountEpoch.collect { epoch ->
                if (ownerEpoch != epoch) {
                    ownerEpoch = epoch
                    request?.cancel()
                    mutableState.value = XiaoyiUiState(inputEpoch = state.value.inputEpoch + 1)
                    restore()
                }
            }
        }
        restore()
    }

    private fun restore() = run(LaundryOperation.RESTORE, allowRestore = true) { epoch ->
        val account = repository.account()
        publish(epoch) { it.copy(account = account, deviceInput = account?.localDeviceId.orEmpty()) }
    }

    fun openLogin(show: Boolean) {
        if (state.value.busy != null) return
        mutableState.update { it.copy(showLogin = show, captcha = null, smsSent = false,
            error = null, inputEpoch = it.inputEpoch + 1) }
    }

    fun resetChallenge() {
        if (state.value.busy != null) return
        mutableState.update { it.copy(captcha = null, smsSent = false, error = null) }
    }

    fun fetchCaptcha() = run(LaundryOperation.CAPTCHA) { epoch ->
        publish(epoch) { it.copy(captcha = null, smsSent = false) }
        val captcha = repository.fetchCaptcha()
        publish(epoch) { it.copy(captcha = captcha) }
    }

    fun sendSms(phone: String, imageCode: String) {
        val captcha = state.value.captcha ?: return
        if (!mobilePattern.matches(phone) || imageCode.isBlank() || state.value.smsSent) return
        run(LaundryOperation.SEND_SMS) { epoch ->
            publish(epoch) { it.copy(captcha = null) }
            repository.sendSmsCode(phone, captcha, imageCode)
            publish(epoch) { it.copy(captcha = captcha, smsSent = true) }
        }
    }

    fun login(phone: String, passwordMode: Boolean, secret: String, imageCode: String) {
        val snapshot = state.value
        val captcha = snapshot.captcha ?: return
        if (!mobilePattern.matches(phone) || secret.isBlank() ||
            (if (passwordMode) imageCode.isBlank() else !snapshot.smsSent)) return
        run(LaundryOperation.LOGIN) { epoch ->
            publish(epoch) { it.copy(captcha = null, smsSent = false) }
            val account = if (passwordMode) {
                repository.loginWithPassword(phone, secret, captcha, imageCode)
            } else {
                repository.loginWithSms(phone, captcha, secret)
            }
            publish(epoch) {
                it.copy(account = account, showLogin = false, deviceInput = account.localDeviceId.orEmpty(),
                    inputEpoch = it.inputEpoch + 1)
            }
        }
    }

    fun editDevice(value: String) {
        if (state.value.busy != null || value.length > 64) return
        mutableState.update { it.copy(deviceInput = value, device = null, prices = null,
            pricesFailed = false, error = null) }
    }

    fun lookup() {
        if (!state.value.canLookup) return
        val id = state.value.deviceInput.trim()
        run(LaundryOperation.LOOKUP) { epoch ->
            publish(epoch) { it.copy(deviceInput = id, device = null, prices = null, pricesFailed = false) }
            val device = repository.lookupDevice(id)
            publish(epoch) { it.copy(device = device) }
            if (isCurrent(epoch)) {
                try {
                    val prices = repository.lookupPrices(id)
                    publish(epoch) { it.copy(prices = prices) }
                } catch (e: XiaoyiRepositoryException) {
                    if (isSessionExpired(e)) throw e
                    publish(epoch) { it.copy(pricesFailed = true) }
                }
            }
        }
    }

    fun rememberDevice() {
        val current = state.value
        if (current.device == null || current.hasRememberedThisDevice) return
        run(LaundryOperation.REMEMBER) { epoch ->
            val account = repository.rememberDevice(current.deviceInput.trim())
            publish(epoch) { it.copy(account = account) }
        }
    }

    fun forgetDevice() = run(LaundryOperation.FORGET) { epoch ->
        val account = repository.forgetDevice()
        publish(epoch) {
            if (it.hasRememberedThisDevice) it.copy(account = account, deviceInput = "", device = null,
                prices = null, pricesFailed = false)
            else it.copy(account = account)
        }
    }

    fun logout() = run(LaundryOperation.LOGOUT) { epoch ->
        repository.logout()
        publish(epoch) { XiaoyiUiState(busy = it.busy, inputEpoch = it.inputEpoch + 1) }
    }

    private fun isCurrent(epoch: Long) = epoch == ownerEpoch && epoch == repository.casAccountEpoch.value

    private fun publish(epoch: Long, change: (XiaoyiUiState) -> XiaoyiUiState) {
        if (isCurrent(epoch)) mutableState.update(change)
    }

    private fun run(operation: LaundryOperation, allowRestore: Boolean = false, work: suspend (Long) -> Unit) {
        val epoch = ownerEpoch
        if (!isCurrent(epoch) || (state.value.busy != null && !allowRestore)) return
        mutableState.update { it.copy(busy = operation, error = null) }
        request = viewModelScope.launch {
            try {
                work(epoch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: XiaoyiRepositoryException) {
                publish(epoch) {
                    if (isSessionExpired(e)) XiaoyiUiState(busy = operation, showLogin = true,
                        error = e.message, inputEpoch = it.inputEpoch + 1)
                    else it.copy(error = e.message ?: "暂时无法完成操作，请重试。")
                }
            } finally {
                publish(epoch) { it.copy(busy = null) }
            }
        }
    }

    private fun isSessionExpired(error: XiaoyiRepositoryException) =
        error.reason == XiaoyiRepositoryException.Reason.SESSION_EXPIRED
}
