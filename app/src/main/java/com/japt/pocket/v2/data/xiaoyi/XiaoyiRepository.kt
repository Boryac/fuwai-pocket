package com.japt.pocket.v2.data.xiaoyi

import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.auth.TokenStore
import com.japt.pocket.v2.domain.auth.AuthIdentityPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface XiaoyiVendorApi {
    suspend fun fetchCaptcha(): XiaoyiCaptcha
    suspend fun sendSmsCode(phone: String, uuid: String, imageCode: String): String
    suspend fun loginWithPassword(phone: String, passwordPlain: String, uuid: String, validCode: String): XiaoyiLoginResult
    suspend fun loginWithSms(phone: String, uuid: String, smsCode: String): XiaoyiLoginResult
    suspend fun getDevice(phone: String, token: String, deviceName: String): XiaoyiDevice
    suspend fun getStrategy(phone: String, token: String, deviceName: String): XiaoyiPriceTable?
}

data class XiaoyiAccount(val maskedPhone: String, val localDeviceId: String?)

class XiaoyiRepositoryException(message: String, val reason: Reason = Reason.RETRY) : IOException(message) {
    enum class Reason { RETRY, SESSION_EXPIRED, SCOPE_CHANGED }
}

@Singleton
class XiaoyiRepository internal constructor(
    private val store: TokenStore,
    val casAccountEpoch: StateFlow<Long>,
    private val commitCas: suspend (Long, suspend () -> Unit) -> Boolean,
    private val api: XiaoyiVendorApi,
) {
    @Inject
    constructor(store: TokenStore, auth: AuthSessionController) : this(
        store, auth.casAccountEpoch, auth::commitCasCacheIfCurrent, XiaoyiHttpClient(),
    )

    @Serializable
    private class Session(
        val owner: String?,
        val phone: String,
        val token: String,
        val localDeviceId: String? = null,
    ) {
        fun account() = XiaoyiAccount(phone.take(3) + "****" + phone.takeLast(4), localDeviceId)
        fun withSelection(deviceId: String?) = Session(owner, phone, token, deviceId)
    }

    private data class SmsRequest(val uuid: String, val phone: String)
    private data class Access(val session: Session, val revision: Long)
    private data class CheckedDevice(val revision: Long, val query: String, val canonicalId: String)

    // Read and change all in-memory state only under the existing CAS commit mutex.
    private var observedOwnerEpoch = -1L
    private var sessionRevision = 0L
    private var challengeRevision = 0L
    private var deviceRevision = 0L
    private var activeChallenge: String? = null
    private var sms: SmsRequest? = null
    private var checkedDevice: CheckedDevice? = null

    suspend fun account(): XiaoyiAccount? = atOwner(casAccountEpoch.value) { read()?.account() }

    suspend fun fetchCaptcha(): XiaoyiCaptcha {
        val owner = casAccountEpoch.value
        val request = atOwner(owner) {
            requireSignedOut()
            resetChallenge()
            challengeRevision
        }
        val captcha = network("无法获取图形验证码，请重试。") { api.fetchCaptcha() }
        return atOwner(owner) {
            checkChallengeRevision(request)
            activeChallenge = captcha.uuid
            captcha
        }
    }

    suspend fun sendSmsCode(phone: String, captcha: XiaoyiCaptcha, imageCode: String) {
        val mobile = validatePhone(phone)
        val code = validateCode(imageCode, "请输入图形验证码。")
        val owner = casAccountEpoch.value
        val request = atOwner(owner) {
            requireSignedOut()
            consumeCaptcha(captcha.uuid)
        }
        network("未能发送短信。请获取新图形验证码后再试。") { api.sendSmsCode(mobile, captcha.uuid, code) }
        atOwner(owner) {
            checkChallengeRevision(request)
            sms = SmsRequest(captcha.uuid, mobile)
        }
    }

    suspend fun loginWithPassword(
        phone: String, password: String, captcha: XiaoyiCaptcha, imageCode: String,
    ): XiaoyiAccount {
        val mobile = validatePhone(phone)
        if (password.isBlank() || password.length > 256) throw XiaoyiRepositoryException("请输入小依洗衣密码。")
        val code = validateCode(imageCode, "请输入图形验证码。")
        val owner = casAccountEpoch.value
        val request = atOwner(owner) {
            requireSignedOut()
            consumeCaptcha(captcha.uuid)
        }
        val login = network("无法登录。请核对小依账号和密码，并获取新图形验证码。") {
            api.loginWithPassword(mobile, password, captcha.uuid, code)
        }
        return finishLogin(owner, request, mobile, login)
    }

    suspend fun loginWithSms(phone: String, captcha: XiaoyiCaptcha, smsCode: String): XiaoyiAccount {
        val mobile = validatePhone(phone)
        val code = validateCode(smsCode, "请输入收到的短信验证码。")
        val owner = casAccountEpoch.value
        val request = atOwner(owner) {
            requireSignedOut()
            if (sms != SmsRequest(captcha.uuid, mobile)) {
                throw XiaoyiRepositoryException("请先为当前手机号发送短信验证码。")
            }
            resetChallenge()
            challengeRevision
        }
        val login = network("短信验证未通过或已过期。请重新获取图形验证码和短信。") {
            api.loginWithSms(mobile, captcha.uuid, code)
        }
        return finishLogin(owner, request, mobile, login)
    }

    suspend fun logout() = atOwner(casAccountEpoch.value) { clearSession() }

    suspend fun lookupDevice(deviceId: String): XiaoyiDevice {
        val id = validateDevice(deviceId)
        val owner = casAccountEpoch.value
        val (access, request) = atOwner(owner) {
            checkedDevice = null
            currentAccess() to ++deviceRevision
        }
        val device = query(owner, access) { api.getDevice(access.session.phone, access.session.token, id) }
        return atOwner(owner) {
            verify(access)
            if (deviceRevision != request) throw scopeChanged()
            if (!DEVICE_ID.matches(device.deviceName) || !device.deviceName.equals(id, ignoreCase = true)) {
                throw XiaoyiRepositoryException("服务返回的设备编号与查询不符。")
            }
            checkedDevice = CheckedDevice(access.revision, id, device.deviceName)
            device
        }
    }

    suspend fun lookupPrices(deviceId: String): XiaoyiPriceTable? {
        val id = validateDevice(deviceId)
        val owner = casAccountEpoch.value
        val (access, verifiedId) = atOwner(owner) {
            val access = currentAccess()
            access to requireCheckedDevice(access, id)
        }
        val prices = query(owner, access) { api.getStrategy(access.session.phone, access.session.token, verifiedId) }
        return atOwner(owner) {
            verify(access)
            requireCheckedDevice(access, id)
            prices
        }
    }

    suspend fun rememberDevice(deviceId: String): XiaoyiAccount {
        val id = validateDevice(deviceId)
        return atOwner(casAccountEpoch.value) {
            val access = currentAccess()
            access.session.withSelection(requireCheckedDevice(access, id)).also(::write).account()
        }
    }

    suspend fun forgetDevice(): XiaoyiAccount = atOwner(casAccountEpoch.value) {
        currentAccess().session.withSelection(null).also(::write).account()
    }

    private suspend fun finishLogin(
        owner: Long, request: Long, phone: String, login: XiaoyiLoginResult,
    ): XiaoyiAccount = atOwner(owner) {
        checkChallengeRevision(request)
        if (login.phone != phone || !validToken(login.token)) {
            throw XiaoyiRepositoryException("无法确认小依登录账户。")
        }
        sessionRevision++
        resetChallenge()
        checkedDevice = null
        Session(store.casAccountHint, phone, login.token).also(::write).account()
    }

    private fun requireSignedOut() {
        if (read() != null) throw XiaoyiRepositoryException("切换小依账号前，请先退出本机小依会话。")
    }

    private fun consumeCaptcha(uuid: String): Long {
        if (activeChallenge != uuid) throw XiaoyiRepositoryException("请先获取新的图形验证码。")
        resetChallenge()
        return challengeRevision
    }

    private fun resetChallenge() {
        challengeRevision++
        activeChallenge = null
        sms = null
    }

    private fun clearSession() {
        sessionRevision++
        resetChallenge()
        checkedDevice = null
        store.putSecret(TokenStore.XIAOYI_SESSION_KEY, null)
    }

    private fun checkChallengeRevision(expected: Long) {
        if (challengeRevision != expected) throw scopeChanged()
    }

    private fun currentAccess(): Access = Access(read() ?: throw expired(), sessionRevision)

    private fun verify(access: Access) {
        val current = read()
        if (access.revision != sessionRevision || current == null ||
            current.phone != access.session.phone || current.token != access.session.token) throw scopeChanged()
    }

    private fun requireCheckedDevice(access: Access, id: String): String =
        checkedDevice?.takeIf {
            it.revision == access.revision && (it.query == id || it.canonicalId == id)
        }?.canonicalId ?: throw XiaoyiRepositoryException("请先查询并确认设备编号。")

    private suspend fun <T> query(owner: Long, access: Access, block: suspend () -> T): T = try {
        withContext(Dispatchers.IO) { block() }
    } catch (_: XiaoyiSessionExpiredException) {
        atOwner(owner) {
            verify(access)
            clearSession()
        }
        throw expired()
    } catch (e: IOException) {
        android.util.Log.d("LaundryShape",e.javaClass.simpleName)
        atOwner(owner) { verify(access) }
        throw XiaoyiRepositoryException("暂时无法查询小依洗衣服务，请重试或使用官方入口。")
    }

    private suspend fun <T> network(message: String, block: suspend () -> T): T = try {
        withContext(Dispatchers.IO) { block() }
    } catch (_: IOException) {
        throw XiaoyiRepositoryException(message)
    }

    private suspend fun <T> atOwner(owner: Long, block: () -> T): T = withContext(Dispatchers.IO) {
        var result: (() -> T)? = null
        val committed = commitCas(owner) {
            if (observedOwnerEpoch != owner) {
                observedOwnerEpoch = owner
                sessionRevision++
                resetChallenge()
                checkedDevice = null
            }
            val value = block()
            result = { value }
        }
        if (!committed || casAccountEpoch.value != owner) throw scopeChanged()
        checkNotNull(result).invoke()
    }

    private fun read(): Session? = store.getSecret(TokenStore.XIAOYI_SESSION_KEY)?.takeIf { it.length <= 26_000 }?.let { raw ->
        runCatching { Json.decodeFromString(Session.serializer(), raw) }.getOrNull()?.takeIf {
            val owner = store.casAccountHint
            (it.owner == owner || AuthIdentityPolicy.isSameAccount(it.owner, owner)) &&
                PHONE.matches(it.phone) && validToken(it.token) &&
                (it.localDeviceId == null || DEVICE_ID.matches(it.localDeviceId))
        }
    }

    private fun write(session: Session) =
        store.putSecret(TokenStore.XIAOYI_SESSION_KEY, Json.encodeToString(Session.serializer(), session))

    private fun validToken(value: String): Boolean = value.length in 1..4096 && value.all { it in '!'..'~' }

    private fun validatePhone(value: String): String = value.trim().takeIf(PHONE::matches)
        ?: throw XiaoyiRepositoryException("请输入小依洗衣账号的 11 位手机号码。")

    private fun validateCode(value: String, message: String): String =
        value.trim().takeIf { it.length in 1..16 && it.all { char -> char in '0'..'9' || char in 'A'..'Z' || char in 'a'..'z' } }
            ?: throw XiaoyiRepositoryException(message)

    private fun validateDevice(value: String): String = value.trim().takeIf(DEVICE_ID::matches)
        ?: throw XiaoyiRepositoryException("请输入设备铭牌上的设备编号，不要输入链接。")

    private fun scopeChanged() = XiaoyiRepositoryException(
        "本机账号或会话已变化，请重新操作。", XiaoyiRepositoryException.Reason.SCOPE_CHANGED,
    )

    private fun expired() = XiaoyiRepositoryException(
        "请重新登录小依洗衣。", XiaoyiRepositoryException.Reason.SESSION_EXPIRED,
    )

    companion object {
        private val PHONE = Regex("1[0-9]{10}")
        private val DEVICE_ID = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")
    }
}
