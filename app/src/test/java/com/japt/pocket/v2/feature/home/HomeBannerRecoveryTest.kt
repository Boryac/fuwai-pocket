package com.japt.pocket.v2.feature.home

import com.japt.pocket.v2.core.error.SyncFailureCategory
import com.japt.pocket.v2.core.error.SyncFailureInfo
import com.japt.pocket.v2.domain.auth.AuthKind
import org.junit.Assert.*
import org.junit.Test

class HomeBannerRecoveryTest {
    private val zfExpired = SyncFailureInfo(SyncFailureCategory.SESSION_EXPIRED, "test")

    @Test fun teachingSessionFailureOpensTeachingLogin() {
        val state = HomeUiState(zfDegradedInfo = zfExpired)
        assertTrue(homeBannerUsesTeaching(state))
        assertEquals(AuthKind.ZF, homeBannerLoginKind(state))
    }

    @Test fun casExpirationTakesPriorityWhenBothSourcesFailed() {
        val state = HomeUiState(requiresCasLogin = true, zfDegradedInfo = zfExpired)
        assertFalse(homeBannerUsesTeaching(state))
        assertEquals(AuthKind.CAS, homeBannerLoginKind(state))
        assertEquals(AuthKind.CAS, homeBannerLoginKind(state.copy(requiresCasLogin = false,
            syncFailureCategory = SyncFailureCategory.SESSION_EXPIRED)))
    }

    @Test fun nonAuthTeachingFailureRetriesTeachingAndOfflineDoesNotPromptLogin() {
        val state = HomeUiState(zfDegradedInfo = SyncFailureInfo(SyncFailureCategory.API_CHANGED, "test"))
        assertTrue(homeBannerUsesTeaching(state))
        assertNull(homeBannerLoginKind(state))
        assertFalse(homeBannerUsesTeaching(state.copy(isOffline = true)))
        assertNull(homeBannerLoginKind(HomeUiState(isOffline = true, zfDegradedInfo = zfExpired)))
    }
}
