package com.japt.pocket.v2.feature.tools

import com.japt.pocket.v2.core.navigation.AppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSectionsTest {
    @Test
    fun defaultSectionsProvideUniqueRoutes() {
        val sections = toolSections(ToolsUiState())
        assertEquals(5, sections.size)
        val routes = sections.flatMap { it.entries }.map { it.destination }
        assertEquals(routes.size, routes.distinct().size)
        assertTrue(AppDestination.Academic in routes)
        assertTrue(AppDestination.Library in routes)
        assertTrue(AppDestination.YiXiaoyuan in routes)
    }

    @Test
    fun disabledModulesLeaveNoEmptySections() {
        val sections = toolSections(ToolsUiState(parcelModuleEnabled = false, campusCardModuleEnabled = false))
        assertTrue(sections.all { it.entries.isNotEmpty() })
        val routes = sections.flatMap { it.entries }.map { it.destination }
        assertFalse(AppDestination.YiXiaoyuan in routes)
        assertFalse(AppDestination.Parcel in routes)
    }
}
