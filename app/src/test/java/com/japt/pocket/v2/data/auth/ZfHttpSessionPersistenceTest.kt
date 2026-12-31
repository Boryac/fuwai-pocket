package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.network.MemoryCookieJar
import com.japt.pocket.v2.data.db.EncryptedCacheStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZfHttpSessionPersistenceTest {
    private val url = "http://jw.fzfu.edu.cn/jwglxt/index".toHttpUrl()

    @Test
    fun separateConsentRequiredBeforeStoringCookies() = runBlocking {
        val store = TokenStore(InMemorySharedPreferences())
        val original = fixture(store)
        original.initialize()
        original.manualLogin(rememberCookie = false)
        assertNotNull(original.session.authorizedZfCookies())
        assertNull(store.readZfHttpSession())
        assertFalse(store.zfLoggedIn)
        assertNull(store.zfSavedPassword)

        val reopened = fixture(store)
        reopened.initialize()
        assertNull(reopened.session.authorizedZfCookies())
        coVerify(exactly = 0) { reopened.client.loginNative(any(), any(), any(), any()) }
    }

    @Test
    fun optedInDebugCookieRestoresWithoutPasswordReplayAndRevocationRemovesIt() = runBlocking {
        val store = TokenStore(InMemorySharedPreferences())
        val original = fixture(store)
        original.initialize()
        original.manualLogin(rememberCookie = true)
        assertNotNull(store.readZfHttpSession())
        assertNull(store.zfSavedPassword)
        assertNull(store.zfCookiesJson)
        assertFalse(store.zfLoggedIn)

        // Unsupported legacy secure state cannot survive alongside a separately consented lease.
        store.zfLoggedIn = true
        store.zfLoginAt = 1L
        store.zfSavedPassword = "legacy-placeholder"
        store.zfCookiesJson = "legacy-placeholder"

        val reopened = fixture(store)
        reopened.initialize()
        val restored = requireNotNull(reopened.session.authorizedZfCookies())
        assertTrue(reopened.session.accountInfo.value.hasRememberedZfHttpSession)
        assertEquals("test-cookie", restored.loadForRequest(url).single().value)
        assertFalse(store.zfLoggedIn)
        assertEquals(0L, store.zfLoginAt)
        assertNull(store.zfSavedPassword)
        assertNull(store.zfCookiesJson)
        assertFalse(reopened.session.trySilentReloginZf())
        coVerify(exactly = 0) { reopened.client.loginNative(any(), any(), any(), any()) }

        reopened.session.revokeSavedZfHttpSession()
        assertNull(reopened.session.authorizedZfCookies())
        assertNull(store.readZfHttpSession())
        assertTrue(restored.loadForRequest(url).isEmpty())
    }

    @Test
    fun unsupportedStartupCannotRestoreLegacyConnectedFlagOrPasswordAndReleaseDropsDebugLease() = runBlocking {
        val store = TokenStore(InMemorySharedPreferences())
        store.zfAccountHint = "test-account"
        store.zfLoggedIn = true
        store.zfLoginAt = 1L
        store.zfSavedPassword = "legacy-placeholder"
        store.zfCookiesJson = "legacy-placeholder"
        val unsupported = fixture(store)
        unsupported.initialize()
        assertFalse(unsupported.session.accountInfo.value.zfConnected)
        assertFalse(unsupported.session.markZfSessionAlive(unsupported.session.zfSessionVersion.value))
        assertFalse(store.zfLoggedIn)
        assertNull(store.zfSavedPassword)
        assertNull(store.zfCookiesJson)
        assertEquals("test-account", store.zfAccountHint)
        store.saveZfHttpSession(ZfHttpSessionRecord("test-lease", "test-account", ZfHttpSessionRecord.ORIGIN,
            System.currentTimeMillis(), "placeholder"))
        store.sanitizeZfTransportStartup(secureSupported = false, debugCookieSupported = false)
        assertNull(store.readZfHttpSession())
        assertEquals("test-account", store.zfAccountHint)
    }

    @Test
    fun recordRejectsWrongAccountOriginExpiredLifetimeAndClockRollback() {
        val now = ZfHttpSessionRecord.MAX_AGE_MS + 100
        val record = ZfHttpSessionRecord("lease", "test-account", ZfHttpSessionRecord.ORIGIN, now, "snapshot")
        assertTrue(record.isCurrent("test-account", now))
        assertFalse(record.isCurrent("another-account", now))
        assertFalse(record.copy(origin = "http://other.invalid").isCurrent("test-account", now))
        assertFalse(record.isCurrent("test-account", now + ZfHttpSessionRecord.MAX_AGE_MS))
        assertFalse(record.isCurrent("test-account", now - 1))
    }

    @Test
    fun staleCookieWriteCannotResurrectClearedOrOverwrittenLease() {
        val store = TokenStore(InMemorySharedPreferences())
        store.zfAccountHint = "test-account"
        val record = ZfHttpSessionRecord(
            "new", "test-account", ZfHttpSessionRecord.ORIGIN, System.currentTimeMillis(), "new-cookie",
        )
        store.saveZfHttpSession(record)
        store.updateZfHttpCookies("old", "stale-cookie")
        assertEquals("new-cookie", store.readZfHttpSession()?.cookies)
        store.clearZf()
        store.updateZfHttpCookies("new", "stale-cookie")
        assertNull(store.readZfHttpSession())
    }

    private fun fixture(store: TokenStore): Fixture {
        val jar = MemoryCookieJar()
        val client = mockk<ZfAuthClient>(relaxed = true)
        every { client.temporaryCookies } returns jar
        every { client.supportsSecureLogin } returns false
        coEvery { client.loginNative("test-account", "test-password", null, true) } coAnswers {
            jar.saveFromResponse(
                url,
                listOf(Cookie.Builder().name("JSESSIONID").value("test-cookie")
                    .hostOnlyDomain("jw.fzfu.edu.cn").path("/jwglxt").build()),
            )
            ZfLoginOutcome.Success
        }
        return Fixture(
            client,
            AuthSessionController(
                store, mockk(relaxed = true), client, mockk<EncryptedCacheStore>(relaxed = true),
                MemoryCookieJar(), MemoryCookieJar(), MemoryCookieJar(), MemoryCookieJar(),
            ),
        )
    }

    private data class Fixture(val client: ZfAuthClient, val session: AuthSessionController) {
        suspend fun initialize() { withTimeout(5_000) { session.accountInfo.first { it.initialized } } }

        suspend fun manualLogin(rememberCookie: Boolean) {
            assertEquals(
                ZfLoginOutcome.Success,
                session.loginZfNative(
                    "test-account", "test-password",
                    rememberCredentials = true, compatibility = true, autoLogin = true,
                    persistDebugHttpCookie = rememberCookie,
                ),
            )
        }
    }
}
