package com.japt.pocket.v2.feature.countdown

import com.japt.pocket.v2.domain.auth.AuthKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ExamSyncPresentationTest {
    @Test fun primaryActionRequiresZfEvenWhenPortalIsConnected() {
        val logins = mutableListOf<AuthKind>()
        var syncCount = 0
        for (sessions in listOf(emptySet(), setOf(AuthKind.CAS), setOf(AuthKind.ZF))) {
            examSyncAccess(sessions).primaryAction({ syncCount++ }) { logins.add(it) }
        }
        assertEquals(listOf(AuthKind.ZF, AuthKind.ZF), logins)
        assertEquals(1, syncCount)
    }

    @Test fun portalSessionDoesNotAuthorizeNativeExamSync() {
        assertEquals(ExamSyncAccess.PORTAL_CONNECTED, examSyncAccess(setOf(AuthKind.CAS)))
    }

    @Test fun signedOutUserCanUseOfficialBrowserEntry() {
        assertEquals(ExamSyncAccess.PORTAL_REQUIRED, examSyncAccess(emptySet()))
    }

    @Test fun verifiedZfSessionTakesPrecedenceOverPortalSession() {
        assertEquals(ExamSyncAccess.NATIVE, examSyncAccess(setOf(AuthKind.ZF)))
        assertEquals(ExamSyncAccess.NATIVE, examSyncAccess(setOf(AuthKind.CAS, AuthKind.ZF)))
    }
}
