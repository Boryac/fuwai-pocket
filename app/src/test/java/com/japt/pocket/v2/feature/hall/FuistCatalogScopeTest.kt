package com.japt.pocket.v2.feature.hall

import com.japt.pocket.v2.data.hall.FuistCatalogReport
import com.japt.pocket.v2.data.hall.FuistCatalogSection
import com.japt.pocket.v2.data.hall.FuistCatalogStatus
import com.japt.pocket.v2.data.hall.FuistCatalogScope
import org.junit.Assert.*
import org.junit.Test

class FuistCatalogScopeTest {
    @Test fun lateOldAccountCatalogNeverRendersUnderNewEpochOrSameAccountNewSession() {
        val scope = FuistCatalogScope(11L, 1L)
        val old = FuistCatalogAttempt(scope, false, FuistCatalogReport(applications = FuistCatalogSection(FuistCatalogStatus.LOADED, 5)))
        assertEquals(old.report, projectFuistCatalogState(true, scope, old).report)
        assertNull(projectFuistCatalogState(true, FuistCatalogScope(12L, 1L), old).report)
        assertNull(projectFuistCatalogState(true, FuistCatalogScope(11L, 2L), old).report)
        assertNull(projectFuistCatalogState(true, null, old).report)
        assertNull(projectFuistCatalogState(false, scope, old).report)
        assertTrue(projectFuistCatalogState(true, FuistCatalogScope(12L, 1L), old).connected)
    }
    @Test fun oldLoadingStateDoesNotDisableNewAccountsManualSync() {
        val scope = FuistCatalogScope(1L, 5L)
        val old = FuistCatalogAttempt(scope, true)
        assertTrue(projectFuistCatalogState(true, scope, old).loading)
        assertFalse(projectFuistCatalogState(true, FuistCatalogScope(2L, 5L), old).loading)
        assertFalse(projectFuistCatalogState(true, FuistCatalogScope(1L, 6L), old).loading)
        assertFalse(projectFuistCatalogState(false, scope, old).loading)
    }
}
