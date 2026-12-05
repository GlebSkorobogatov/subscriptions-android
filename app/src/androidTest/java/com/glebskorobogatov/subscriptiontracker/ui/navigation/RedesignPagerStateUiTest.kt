package com.glebskorobogatov.subscriptiontracker.ui.navigation

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTab
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RedesignPagerStateUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun savingDuringAnUnreleasedSwipeRestoresTheCommittedTabAndAllowsAnotherSwipe() {
        var route by mutableStateOf(TrackerTab.Subscriptions)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            TrackerTheme {
                TrackerRootPager(route, onSettled = { route = it }, onAdd = {}) { tab ->
                    Box(Modifier.fillMaxSize().testTag("fixture_${tab.tag}"))
                }
            }
        }
        val home = compose.onNodeWithTag(TrackerTab.Subscriptions.tag)
        val finance = compose.onNodeWithTag(TrackerTab.Finance.tag)
        val pager = compose.onNodeWithTag("root_pager", useUnmergedTree = true)
        fun indicator() = compose.onNodeWithTag("root_nav_indicator", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center.x
        val homeX = home.fetchSemanticsNode().boundsInRoot.center.x

        pager.performTouchInput {
            down(Offset(width * 0.8f, centerY))
            moveTo(Offset(width * 0.6f, centerY), delayMillis = 64)
            moveTo(Offset(width * 0.53f, centerY), delayMillis = 64)
        }
        try {
            assertTrue("The in-progress swipe must be saved with a fractional position", indicator() > homeX + 1f)
            compose.runOnIdle { assertEquals(TrackerTab.Subscriptions, route) }
            restoration.emulateSavedInstanceStateRestore()
            home.assertIsSelected()
            assertEquals(homeX, indicator(), 1f)
        } finally {
            // The input dispatcher keeps the injected pointer until the test ends that gesture.
            pager.performTouchInput { cancel() }
        }

        pager.performTouchInput {
            swipe(Offset(width * 0.84f, centerY), Offset(width * 0.16f, centerY))
        }
        finance.assertIsSelected()
        compose.onNodeWithTag("fixture_${TrackerTab.Finance.tag}").assertIsDisplayed()
    }

    @Test fun nonAdjacentTapDisplaysTheDestinationWhileTheIndicatorIsStillMoving() {
        val saved = shell("settings get global animator_duration_scale")
        try {
            shell("settings put global animator_duration_scale 1")
            var route by mutableStateOf(TrackerTab.Subscriptions)
            val motion = AtomicBoolean()
            val financePlaced = AtomicBoolean()
            compose.setContent {
                TrackerTheme {
                    val enabled = trackerMotionDuration() > 0
                    SideEffect { motion.set(enabled) }
                    TrackerRootPager(route, onSettled = { route = it }, onAdd = {}) { tab ->
                        Box(Modifier.fillMaxSize().testTag("fixture_${tab.tag}").onGloballyPositioned {
                            if (tab == TrackerTab.Finance && it.boundsInRoot().width > 0) financePlaced.set(true)
                        })
                    }
                }
            }
            compose.waitUntil(5_000) { motion.get() }
            val home = compose.onNodeWithTag(TrackerTab.Subscriptions.tag)
            val settings = compose.onNodeWithTag(TrackerTab.Settings.tag)
            val start = home.fetchSemanticsNode().boundsInRoot.center.x
            val end = settings.fetchSemanticsNode().boundsInRoot.center.x
            compose.mainClock.autoAdvance = false
            settings.performClick()
            compose.mainClock.advanceTimeBy(96)
            compose.onNodeWithTag("fixture_${TrackerTab.Settings.tag}").assertIsDisplayed()
            val moving = compose.onNodeWithTag("root_nav_indicator").fetchSemanticsNode().boundsInRoot.center.x
            assertTrue("Indicator must animate directly from home to settings", moving > start && moving < end)
            compose.mainClock.autoAdvance = true
            settings.assertIsSelected()
            assertFalse("The intermediate Finance page must not be visible", financePlaced.get())
        } finally {
            compose.mainClock.autoAdvance = true
            if (saved == "null") shell("settings delete global animator_duration_scale")
            else shell("settings put global animator_duration_scale $saved")
        }
    }

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }
    }
}
