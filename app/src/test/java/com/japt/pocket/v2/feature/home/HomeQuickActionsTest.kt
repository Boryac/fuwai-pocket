package com.japt.pocket.v2.feature.home

import com.japt.pocket.v2.core.navigation.AppDestination
import com.japt.pocket.v2.data.prefs.UiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeQuickActionsTest {

    @Test
    fun metricsRequireUsefulValuesButIncludeZeroBalance() {
        assertFalse(hasHomeMetrics(null, null))
        assertFalse(hasHomeMetrics(Double.NaN, 0))
        assertTrue(hasHomeMetrics(0.0, null))
        assertTrue(hasHomeMetrics(null, 1))
    }

    @Test
    fun fuistDefaultGridHasEightDistinctSupportedRoutes() {
        assertEquals(
            listOf(
                AppDestination.Grades,
                AppDestination.Countdown,
                AppDestination.YiXiaoyuan,
                AppDestination.Library,
                AppDestination.FreeRoom,
                AppDestination.Notice(),
                AppDestination.Parcel,
                AppDestination.Xiaoyi,
            ),
            HomeQuickActions.default.map { it.destination },
        )
        assertEquals(8, HomeQuickActions.SLOT_COUNT)
        assertEquals(HomeQuickActions.SLOT_COUNT, HomeQuickActions.default.toSet().size)
        assertTrue(HomeQuickActions.enabledActions.containsAll(HomeQuickActions.default))
    }

    @Test
    fun actionCatalogHasStableUniqueKeysAndRoutableEntries() {
        val actions = HomeQuickAction.entries
        assertEquals(actions.size, actions.map { it.key }.toSet().size)
        assertTrue(actions.all { it.key.isNotBlank() })
        assertTrue(actions.all { it.label.isNotBlank() })
        assertTrue(actions.all { it.key.none(Char::isWhitespace) })
    }

    @Test
    fun missingOrUnknownStoredValueFallsBackToDefaults() {
        assertEquals(HomeQuickActions.default, HomeQuickActions.decode(null))
        assertEquals(HomeQuickActions.default, HomeQuickActions.decode(""))
        assertEquals(HomeQuickActions.default, HomeQuickActions.decode("  "))
        assertEquals(HomeQuickActions.default, HomeQuickActions.decode("removed,unknown"))
    }

    @Test
    fun customOrderRoundTripsThroughPreferencesString() {
        val custom = HomeQuickActions.enabledActions.reversed().take(8)
        assertEquals(custom, HomeQuickActions.decode(HomeQuickActions.encode(custom)))
    }

    @Test
    fun legacyFourSlotPreferenceDropsUnsupportedActionsButKeepsValidOrder() {
        val restored = HomeQuickActions.decode("free_room,grades,leave,countdown")
        assertEquals(
            listOf(HomeQuickAction.FREE_ROOM, HomeQuickAction.GRADES, HomeQuickAction.COUNTDOWN),
            restored.take(3),
        )
        assertFalse(HomeQuickAction.LEAVE in restored)
        assertEquals(8, restored.toSet().size)
    }

    @Test
    fun customOrderKeepsItsPrefixAndFillsRemainingSlotsWithDefaults() {
        val custom = listOf(HomeQuickAction.PARCEL, HomeQuickAction.GRADES, HomeQuickAction.XIAOYI)
        val restored = HomeQuickActions.decode(HomeQuickActions.encode(custom))
        assertEquals(custom, restored.take(custom.size))
        assertEquals(HomeQuickActions.SLOT_COUNT, restored.size)
        assertEquals(restored.size, restored.toSet().size)
    }

    @Test
    fun everyEnabledCatalogEntryCanBePersistedAndRestored() {
        for (action in HomeQuickActions.enabledActions) {
            val layout = listOf(action) + HomeQuickActions.default.filterNot { it == action }
            val restored = HomeQuickActions.decode(HomeQuickActions.encode(layout))
            assertEquals(action, restored.first())
            assertEquals(HomeQuickActions.normalize(layout), restored)
        }
    }

    @Test
    fun partiallyInvalidStorageKeepsValidOrderAndFillsMissingSlots() {
        assertEquals(
            listOf(
                HomeQuickAction.PARCEL,
                HomeQuickAction.GRADES,
                HomeQuickAction.COUNTDOWN,
                HomeQuickAction.CAMPUS_CARD,
                HomeQuickAction.LIBRARY,
                HomeQuickAction.FREE_ROOM,
                HomeQuickAction.NOTICE,
                HomeQuickAction.XIAOYI,
            ),
            HomeQuickActions.decode("parcel,removed,grades,parcel"),
        )
    }

    @Test
    fun replaceWithUnusedActionKeepsTheOtherSevenSlotsUntouched() {
        val expected = HomeQuickActions.default.toMutableList().apply { this[2] = HomeQuickAction.ACADEMIC }
        assertEquals(expected, HomeQuickActions.replace(HomeQuickActions.default, 2, HomeQuickAction.ACADEMIC))
    }

    @Test
    fun replacingWithAnAlreadyUsedActionSwapsBothPositionsWithoutDuplicates() {
        val expected = HomeQuickActions.default.toMutableList().apply {
            this[0] = HomeQuickAction.COUNTDOWN
            this[1] = HomeQuickAction.GRADES
        }
        assertEquals(expected, HomeQuickActions.replace(HomeQuickActions.default, 0, HomeQuickAction.COUNTDOWN))
    }

    @Test
    fun disabledLegacyEntriesAreNeitherRestoredNorSelectable() {
        val unavailable = listOf(HomeQuickAction.LEAVE, HomeQuickAction.ELECTRICITY, HomeQuickAction.CAMPUS_CODE)
        for (action in unavailable) {
            assertFalse(action in HomeQuickActions.enabledActions)
            assertFalse(action in HomeQuickActions.decode(action.key))
            assertEquals(HomeQuickActions.default, HomeQuickActions.replace(HomeQuickActions.default, 0, action))
        }
    }

    @Test
    fun replacingWithTheCurrentActionOrInvalidIndexIsANoOp() {
        val unchanged = HomeQuickActions.default
        assertEquals(
            unchanged,
            HomeQuickActions.replace(unchanged, 0, HomeQuickAction.GRADES),
        )
        assertEquals(
            unchanged,
            HomeQuickActions.replace(unchanged, -1, HomeQuickAction.PARCEL),
        )
        assertEquals(
            unchanged,
            HomeQuickActions.replace(unchanged, HomeQuickActions.SLOT_COUNT, HomeQuickAction.PARCEL),
        )
    }

    @Test
    fun normalizeRepairsOverlongAndDuplicateInput() {
        val prefix = listOf(HomeQuickAction.PARCEL, HomeQuickAction.GRADES, HomeQuickAction.COUNTDOWN)
        val overlong = listOf(HomeQuickAction.PARCEL) + prefix + HomeQuickActions.enabledActions
        val repaired = HomeQuickActions.normalize(overlong)
        assertEquals(8, repaired.size)
        assertEquals(8, repaired.toSet().size)
        assertEquals(prefix, repaired.take(prefix.size))
    }

    @Test
    fun editBadgesEnterHalfBeatLateAndStaggerAtMostSixSteps() {
        // 150ms 跟随延迟；每拍 45ms，到第 6 拍封顶后不再累加。
        assertEquals(150, quickEditBadgeEnterDelayMs(-1))
        assertEquals(150, quickEditBadgeEnterDelayMs(0))
        assertEquals(195, quickEditBadgeEnterDelayMs(1))
        assertEquals(240, quickEditBadgeEnterDelayMs(2))
        assertEquals(285, quickEditBadgeEnterDelayMs(3))
        assertEquals(420, quickEditBadgeEnterDelayMs(6))
        assertEquals(420, quickEditBadgeEnterDelayMs(60))
    }

    @Test
    fun quickActionsAreCollapsedByDefaultInUiStateAndPrefs() {
        assertFalse(UiPrefs().homeQuickActionsExpanded)
        assertFalse(HomeUiState().quickActionsExpanded)
    }

    @Test
    fun horizontalSwipeResolvesExpandAndCollapseWithFlingAndHysteresis() {
        // 右滑甩动直接展开，左滑甩动直接收起
        assertTrue(resolveQuickRowExpandTarget(progress = 0.05f, velocityPxPerSec = 500f, currentExpanded = false, flingThresholdPx = 260f))
        assertFalse(resolveQuickRowExpandTarget(progress = 0.95f, velocityPxPerSec = -500f, currentExpanded = true, flingThresholdPx = 260f))
        // 慢速拖动磁滞：收起态右拉过 28% 即可展开，未过则弹回
        assertTrue(resolveQuickRowExpandTarget(progress = 0.30f, velocityPxPerSec = 0f, currentExpanded = false, flingThresholdPx = 260f))
        assertFalse(resolveQuickRowExpandTarget(progress = 0.20f, velocityPxPerSec = 0f, currentExpanded = false, flingThresholdPx = 260f))
        // 展开态左拉回 72% 以下即可收起，微动保持展开
        assertFalse(resolveQuickRowExpandTarget(progress = 0.65f, velocityPxPerSec = 0f, currentExpanded = true, flingThresholdPx = 260f))
        assertTrue(resolveQuickRowExpandTarget(progress = 0.80f, velocityPxPerSec = 0f, currentExpanded = true, flingThresholdPx = 260f))
    }
}
