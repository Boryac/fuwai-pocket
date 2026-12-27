package com.japt.pocket.v2.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationMotionPolicyTest {
    @Test
    fun movingToTabOnTheRightSlidesForward() {
        assertEquals(1, topLevelSlideDirection(TopLevelTab.HOME, TopLevelTab.SCHEDULE))
        assertEquals(1, topLevelSlideDirection(TopLevelTab.SCHEDULE, TopLevelTab.TOOLS))
        assertEquals(1, topLevelSlideDirection(TopLevelTab.TOOLS, TopLevelTab.ME))
        assertEquals(1, topLevelSlideDirection(TopLevelTab.HOME, TopLevelTab.ME))
    }

    @Test
    fun movingToTabOnTheLeftSlidesBackward() {
        assertEquals(-1, topLevelSlideDirection(TopLevelTab.ME, TopLevelTab.TOOLS))
        assertEquals(-1, topLevelSlideDirection(TopLevelTab.TOOLS, TopLevelTab.SCHEDULE))
        assertEquals(-1, topLevelSlideDirection(TopLevelTab.SCHEDULE, TopLevelTab.HOME))
        assertEquals(-1, topLevelSlideDirection(TopLevelTab.ME, TopLevelTab.HOME))
    }

    @Test
    fun sameOrUnknownTabHasNoDirection() {
        assertEquals(0, topLevelSlideDirection(TopLevelTab.HOME, TopLevelTab.HOME))
        assertEquals(0, topLevelSlideDirection(null, TopLevelTab.ME))
        assertEquals(0, topLevelSlideDirection(TopLevelTab.ME, null))
        assertEquals(0, topLevelSlideDirection(null, null))
    }

    @Test
    fun commitFrameBeforeSnapClampsProgressToZeroWithoutFlash() {
        val entering = resolveTopLevelTabVisualState(
            isActive = true,
            isLeaving = false,
            hasLeavingTab = true,
            transitionDirection = 1,
            rawProgress = 1f,
            transitionSeq = 2,
            activeAnimSeq = 1,
            reduceMotion = false,
        )
        val leaving = resolveTopLevelTabVisualState(
            isActive = false,
            isLeaving = true,
            hasLeavingTab = true,
            transitionDirection = 1,
            rawProgress = 1f,
            transitionSeq = 2,
            activeAnimSeq = 1,
            reduceMotion = false,
        )
        assertEquals(0f, entering.alpha, 0.0001f)
        assertEquals(0.10f, entering.translationXFraction, 0.0001f)
        assertEquals(1f, leaving.alpha, 0.0001f)
        assertEquals(0f, leaving.translationXFraction, 0.0001f)
    }

    @Test
    fun midTransitionKeepsLeavingTabOpaqueSoCompositeAlphaStaysFull() {
        val entering = resolveTopLevelTabVisualState(
            isActive = true,
            isLeaving = false,
            hasLeavingTab = true,
            transitionDirection = -1,
            rawProgress = 0.5f,
            transitionSeq = 3,
            activeAnimSeq = 3,
            reduceMotion = false,
        )
        val leaving = resolveTopLevelTabVisualState(
            isActive = false,
            isLeaving = true,
            hasLeavingTab = true,
            transitionDirection = -1,
            rawProgress = 0.5f,
            transitionSeq = 3,
            activeAnimSeq = 3,
            reduceMotion = false,
        )
        assertEquals(0.5f, entering.alpha, 0.0001f)
        assertEquals(-0.05f, entering.translationXFraction, 0.0001f)
        assertEquals(1f, leaving.alpha, 0.0001f)
        assertEquals(0.03f, leaving.translationXFraction, 0.0001f)
    }
}
