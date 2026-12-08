package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class RootScrollPolicyTest {
    private fun scrolling() = RootScrollPolicy().apply { viewport(true,false) }
    @Test fun twentyFourDpDownHidesAndTwentyFourUpShows() {
        val p = scrolling(); p.scroll(0f,-23f); assertFalse(p.hidden)
        p.scroll(0f,-1f); assertTrue(p.hidden)
        p.scroll(0f,23f); assertTrue(p.hidden)
        p.scroll(0f,1f); assertFalse(p.hidden)
    }
    @Test fun tinyIndependentGesturesNeverAccumulateToAnAccidentalHide() {
        val p = scrolling(); repeat(100) { p.scroll(0f,-5f); p.stop() }; assertFalse(p.hidden)
    }
    @Test fun reversingDirectionResetsHysteresisInsteadOfJittering() {
        val p = scrolling(); repeat(30) { p.scroll(0f,-10f); p.scroll(0f,10f) }
        assertFalse(p.hidden)
        p.scroll(0f,-24f); assertTrue(p.hidden)
        repeat(30) { p.scroll(0f,5f); p.scroll(0f,-5f) }; assertTrue(p.hidden)
    }
    @Test fun horizontalGesturesCannotHideThePanels() {
        val p = scrolling(); repeat(30) { p.scroll(-100f,-3f) }; assertFalse(p.hidden)
    }
    @Test fun topAlwaysShowsBothPanels() {
        val p = scrolling(); p.scroll(0f,-40f); assertTrue(p.hidden)
        p.viewport(true,true); assertFalse(p.hidden); p.scroll(0f,-50f); assertFalse(p.hidden)
    }
    @Test fun shortOrEmptyViewportNeverHides() {
        val p = RootScrollPolicy(); p.viewport(false,true); p.scroll(0f,-200f); assertFalse(p.hidden)
        p.viewport(true,false); p.scroll(0f,-40f); p.viewport(false,false); assertFalse(p.hidden)
    }
    @Test fun emptyFinanceUsesARealDragWithoutInventingAContentOffset() {
        val controller = RootPanelController(TrackerTab.Finance)
        controller.readViewport = {
            RootViewport(scrollable = false, top = true, dragging = true, allowEmptyGestures = true)
        }
        controller.refresh()
        controller.scroll(0f, 0f, -80f, animated = true)
        controller.refresh()
        assertTrue(controller.hidden)
        assertFalse(controller.scrolledPastTop)
        controller.scroll(0f, 0f, 80f, animated = true)
        assertFalse(controller.hidden)
        controller.keepVisible = true
        controller.scroll(0f, 0f, -80f, animated = true)
        assertFalse(controller.hidden)
    }
    @Test fun talkBackCanPinPanelsWithoutAnotherPreference() {
        val p = scrolling(); p.scroll(0f,-40f); p.viewport(true,false,true)
        p.scroll(0f,-200f); assertFalse(p.hidden)
    }
    @Test fun stoppingKeepsChosenVisibilityAndDropsOnlyPartialTravel() {
        val p = scrolling(); p.scroll(0f,-24f); p.stop(); assertTrue(p.hidden)
        p.scroll(0f,23f); p.stop(); p.scroll(0f,1f); assertTrue(p.hidden)
    }
    @Test fun unavailableViewportAndNonfiniteCoordinatesNeverInventScroll() {
        val p = RootScrollPolicy(); p.scroll(0f,-100f); assertFalse(p.hidden)
        p.viewport(true,false); p.scroll(Float.NaN,-50f); p.scroll(0f,Float.NaN); assertFalse(p.hidden)
    }
    @Test fun islandHasThreeRootsAndCompactAccessibleGeometry() {
        assertEquals(listOf(TrackerTab.Subscriptions,TrackerTab.Finance,TrackerTab.Settings),TrackerTab.entries)
        assertEquals(256.dp, TrackerDimensions.navigationMaxWidth)
        assertEquals(58.dp, TrackerDimensions.navigationHeight)
        assertEquals(28.dp, TrackerDimensions.navigationIconSize)
        assertTrue((256 - 10) / 3 >= 48)
    }
    @Test fun foregroundContrastOnOpaquePanels() {
        fun ratio(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }
        for (c in listOf(LightTrackerColors, DarkTrackerColors)) {
            assertEquals(1f, c.surface.alpha)
            assertEquals(1f, c.surfaceRaised.alpha)
            assertTrue(ratio(c.textSecondary, c.surfaceRaised) >= 3f)
            assertTrue(ratio(c.textPrimary, c.selectedTabBg) >= 3f)
            assertTrue(ratio(c.textPrimary, c.surface) >= 4.5f)
        }
    }
    @Test fun animatedPanelsFollowVerticalDistanceAndReverseImmediately() {
        val p = scrolling()
        p.scroll(0f, -28f, animated = true)
        assertEquals(0.5f, p.exposure, 0.001f)
        p.scroll(30f, -15f, animated = true)
        assertEquals(0.5f, p.exposure, 0.001f)
        p.scroll(0f, 14f, animated = true)
        assertEquals(0.75f, p.exposure, 0.001f)
        p.scroll(0f, -100f, animated = true)
        assertTrue(p.hidden)
    }
    @Test fun controllerOnlyHidesForVerticalDragFromItsOwnScrollState() {
        val controller = RootPanelController(TrackerTab.Finance)
        var viewport = RootViewport(scrollable = true, top = false, scrolling = true)
        controller.readViewport = { viewport }
        controller.scroll(0f, -80f, 0f, animated = true)
        assertFalse(controller.hidden)
        viewport = viewport.copy(dragging = true)
        controller.scroll(-80f, -15f, 0f, animated = true)
        assertFalse(controller.hidden)
        controller.scroll(0f, -80f, 0f, animated = true)
        assertTrue(controller.hidden)
    }
    @Test fun restoredExposureSurvivesFirstMeasuredScrolledViewport() {
        val p = RootScrollPolicy(0.25f)
        p.viewport(true, false)
        assertEquals(0.25f, p.exposure, 0.001f)
        p.viewport(true, true)
        assertEquals(1f, p.exposure, 0.001f)
    }
    @Test fun futureAnimationPreferenceAndSystemZeroBothGiveInstantTransitions() {
        assertEquals(0,TrackerMotion.durationMillis(false,1f))
        assertEquals(0,TrackerMotion.durationMillis(true,0f))
        assertEquals(220,TrackerMotion.durationMillis(true,1f))
    }

    @Test fun aFocusTargetFitsBetweenBothIslandsWhenThereIsEnoughRoom() {
        assertEquals(-48f, verticalSafeBringIntoViewDistance(0f, 24f, 40f, 640f, 82f, 72f), 0f)
        assertEquals(35f, verticalSafeBringIntoViewDistance(10f, 545f, 48f, 640f, 82f, 72f), 0f)
        assertEquals(8f, verticalSafeBringIntoViewDistance(8f, 24f, 520f, 640f, 82f, 72f), 0f)
    }

    @Test fun titleProgressDoesNotJumpWhenThePagerChangesItsClosestIndex() {
        assertEquals(RootTitlePosition(0, 1, 0.25f), rootTitlePosition(0.25f))
        assertEquals(RootTitlePosition(0, 1, 0.75f), rootTitlePosition(1f - 0.25f))
        assertEquals(RootTitlePosition(1, 2, 0.25f), rootTitlePosition(1f + 0.25f))
        assertEquals(RootTitlePosition(2, 2, 0f), rootTitlePosition(2f))
    }
}
