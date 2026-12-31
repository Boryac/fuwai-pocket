package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.json.AppJson
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuistPortalOnlyCapabilityTest {
    @Test
    fun portalOnlyMarkerCannotMintServiceTicketOrReachNetwork() = runTest {
        var requests = 0
        val http = OkHttpClient.Builder().addInterceptor {
            requests++
            error("Portal-only authentication must not transmit a ticket request")
        }.build()
        val failure = runCatching {
            CasClient(http, AppJson.Lenient).serviceTicket(
                FuistCasClient.PORTAL_ONLY_MARKER,
                SchoolConfig.CAS_PORTAL_SERVICE,
            )
        }.exceptionOrNull()
        assertTrue(failure is AppError.Business)
        assertEquals(0, requests)
    }
}
