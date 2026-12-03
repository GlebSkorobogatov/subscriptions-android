package com.glebskorobogatov.subscriptiontracker.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTab
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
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
}
