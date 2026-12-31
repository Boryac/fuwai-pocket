package com.japt.pocket.v2.data.xiaoyi

import com.japt.pocket.v2.data.auth.InMemorySharedPreferences
import com.japt.pocket.v2.data.auth.TokenStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaoyiRepositoryTest {
    private val store = TokenStore(InMemorySharedPreferences())
    private val owners = MutableStateFlow(0L)
    private val cas = Mutex()
    private val api = FakeVendor()
    private fun repository(): XiaoyiRepository = XiaoyiRepository(store, owners, { epoch, block ->
        cas.withLock {
            if (owners.value != epoch) false else {
                block()
                true
            }
        }
    }, api)

    @Test
    fun pendingLoginCannotCommitAfterSchoolOwnerChanges() = runBlocking {
        val repo = repository()
        val challenge = repo.fetchCaptcha()
        val pending = async { runCatching { repo.loginWithPassword(PHONE, "vendor password", challenge, "1234") } }
        api.started.await()
        cas.withLock {
            store.casAccountHint = "different-school-user"
            owners.value++
        }
        api.finish.complete(XiaoyiLoginResult(PHONE, "token"))
        assertTrue(pending.await().isFailure)
        assertNull(repo.account())
        assertNull(store.getSecret(TokenStore.XIAOYI_SESSION_KEY))
    }

    @Test
    fun manualSmsIsScopedToPhoneAndChallengeAndConsumesSubmission() = runBlocking {
        val repo = repository()
        val challenge = repo.fetchCaptcha()
        assertTrue(runCatching { repo.loginWithSms(PHONE, challenge, "1234") }.isFailure)
        repo.sendSmsCode(PHONE, challenge, "1234")
        assertTrue(runCatching { repo.sendSmsCode(PHONE, challenge, "1234") }.isFailure)
        assertTrue(runCatching { repo.loginWithSms("13912345678", challenge, "1234") }.isFailure)
        assertEquals("138****5678", repo.loginWithSms(PHONE, challenge, "1234").maskedPhone)
        assertEquals(1, api.smsSends)
        assertEquals(1, api.smsLogins)
        assertTrue(runCatching { repo.loginWithSms(PHONE, challenge, "1234") }.isFailure)
    }

    @Test
    fun verifiedSelectionIsEncryptedAndCannotOutliveVendorLogout() = runBlocking {
        val repo = repository()
        val challenge = repo.fetchCaptcha()
        repo.sendSmsCode(PHONE, challenge, "1234")
        repo.loginWithSms(PHONE, challenge, "1234")
        assertTrue(runCatching { repo.rememberDevice("M123") }.isFailure)
        assertNotNull(repo.lookupDevice("M123"))
        assertEquals("M123", repo.rememberDevice("M123").localDeviceId)
        val restarted = repository()
        assertEquals("M123", restarted.account()?.localDeviceId)
        restarted.logout()
        assertNull(restarted.account())
        assertNull(store.getSecret(TokenStore.XIAOYI_SESSION_KEY))
    }

    @Test
    fun malformedStoredTokenDoesNotReachVendor() = runBlocking {
        store.putSecret(TokenStore.XIAOYI_SESSION_KEY, """{"owner":null,"phone":"13812345678","token":"not a token"}""")
        assertNull(repository().account())
    }

    private class FakeVendor : XiaoyiVendorApi {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<XiaoyiLoginResult>()
        var smsSends = 0
        var smsLogins = 0
        override suspend fun fetchCaptcha() = XiaoyiCaptcha("manual", byteArrayOf(1, 2, 3))
        override suspend fun sendSmsCode(phone: String, uuid: String, imageCode: String): String {
            smsSends++
            return ""
        }
        override suspend fun loginWithPassword(
            phone: String, passwordPlain: String, uuid: String, validCode: String,
        ): XiaoyiLoginResult {
            started.complete(Unit)
            return finish.await()
        }
        override suspend fun loginWithSms(phone: String, uuid: String, smsCode: String): XiaoyiLoginResult {
            smsLogins++
            return XiaoyiLoginResult(phone, "token")
        }
        override suspend fun getDevice(phone: String, token: String, deviceName: String) =
            XiaoyiDevice(deviceName)
        override suspend fun getStrategy(phone: String, token: String, deviceName: String): XiaoyiPriceTable? = null
    }

    companion object {
        private const val PHONE = "13812345678"
    }
}
