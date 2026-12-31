package com.japt.pocket.v2.data.hall

import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.auth.AuthAccountInfo
import com.japt.pocket.v2.data.portal.PortalClient
import com.japt.pocket.v2.domain.auth.AuthKind
import io.mockk.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuistCatalogReadinessTest {
    private fun envelope(raw: String) = PortalClient.Envelope(true, "", 0, Json.parseToJsonElement(raw), 200)
    private fun auth(version: MutableStateFlow<Long> = MutableStateFlow(1L)) = mockk<AuthSessionController>().apply {
        every { isConnected(AuthKind.CAS) } returns true
        every { currentCasAccountEpoch() } returns 7L
        every { casSessionVersion } returns version
        every { verifiedZfWidgetAccountInfo() } returns AuthAccountInfo(initialized = true, casConnected = true, casAccountHint = "mock-account")
    }
    @Test fun deniedRoleMenuNeverQueriesCatalogEndpoints() = runBlocking {
        val client = mockk<PortalClient>()
        coEvery { client.get("/api/basic/info", emptyMap()) } returns envelope("""{"jsdm":"mock-role","userType":"mock-template"}""")
        coEvery { client.get("/api/commonInfo/menuByRole", mapOf("mbid" to "mock-template", "jsdm" to "mock-role")) } returns envelope("""{"main":[{"cdfgdz":"/personal-center"}]}""")
        val result = FuistCatalogRepository(client, auth()).checkCatalog()
        assertEquals(FuistCatalogStatus.NOT_ENABLED, result.applications.status)
        assertEquals(FuistCatalogStatus.NOT_ENABLED, result.services.status)
        coVerify(exactly = 0) { client.get("/api/application/applicationListByRoleAndMc", any()) }
        coVerify(exactly = 0) { client.get("/api/service/all", any()) }
        coVerify(exactly = 0) { client.post(any(), any()) }
    }
    @Test fun applicationMenuEnablesOnlyExactReadQuery() = runBlocking {
        val client = mockk<PortalClient>()
        coEvery { client.get("/api/basic/info", emptyMap()) } returns envelope("""{"jsdm":"mock-role","userType":"mock-template"}""")
        coEvery { client.get("/api/commonInfo/menuByRole", any()) } returns envelope("""{"main":[{"cdfgdz":"/application-center"}]}""")
        coEvery { client.get("/api/application/applicationListByRoleAndMc", mapOf("mc" to "", "mcen" to "", "jsdm" to "mock-role", "xsly" to "1")) } returns envelope("""[{"typeName":"Example","items":[{"mc":"Sample service"}]}]""")
        val result = FuistCatalogRepository(client, auth()).checkCatalog()
        assertEquals(FuistCatalogStatus.LOADED, result.applications.status)
        assertEquals("Sample service", result.applications.entries.single().title)
        assertEquals(FuistCatalogStatus.NOT_ENABLED, result.services.status)
        coVerify(exactly = 0) { client.get("/api/service/getFwjsdx", any()) }
    }

    @Test fun sameAccountSessionRotationInvalidatesRoleBeforeMenuQuery() = runBlocking {
        val version = MutableStateFlow(1L)
        val client = mockk<PortalClient>()
        coEvery { client.get("/api/basic/info", emptyMap()) } coAnswers {
            version.value = 2L
            envelope("""{"jsdm":"old-role","userType":"old-template"}""")
        }
        val error = runCatching { FuistCatalogRepository(client, auth(version)).checkCatalog() }.exceptionOrNull()
        assertTrue(error is CancellationException)
        coVerify(exactly = 0) { client.get("/api/commonInfo/menuByRole", any()) }
        coVerify(exactly = 0) { client.get("/api/service/all", any()) }
    }

    @Test fun inconsistentPublishedLiveAccountDoesNotStartAnyQuery() = runBlocking {
        val auth = auth().apply { every { verifiedZfWidgetAccountInfo() } returns null }
        val client = mockk<PortalClient>()
        assertEquals(FuistCatalogStatus.UNVERIFIED, FuistCatalogRepository(client, auth).checkCatalog().applications.status)
        coVerify(exactly = 0) { client.get(any(), any()) }
    }
}
