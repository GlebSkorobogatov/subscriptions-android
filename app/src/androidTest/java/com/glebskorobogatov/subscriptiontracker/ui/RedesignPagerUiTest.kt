package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.notifications.dismissFirstSaveNotificationExplanationIfPermissionDenied
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class RedesignPagerUiTest {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()

    private fun tab(name: String) = compose.onNodeWithTag("tab_$name")
    private fun pager() = compose.onNodeWithTag("root_pager", useUnmergedTree = true)
    private fun indicatorX() = compose.onNodeWithTag("root_nav_indicator", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot.center.x
    private fun openFinance() {
        tab("finance").performClick().assertIsSelected()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("finance_summary").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun saveSubscription(addTag: String, name: String) {
        compose.onNodeWithTag(addTag).performClick()
        compose.onNodeWithTag("field_name").performTextInput(name)
        compose.onNodeWithTag("field_amount").performTextInput("99")
        // Weekly series leave enough calendar rows to exercise a complete vertical drag.
        compose.onNodeWithTag("frequency_week").performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithText("Сохранить").performScrollToIfScrollable().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
    }

    @Before fun homeReady() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("subscriptions_empty_add").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun indicatorTracksUnreleasedDragAndReversalThenMatchesTheSettledPage() {
        val subscriptionsX = tab("subscriptions").fetchSemanticsNode().boundsInRoot.center.x
        val financeX = tab("finance").fetchSemanticsNode().boundsInRoot.center.x
        val title = compose.onNodeWithTag("root_header").fetchSemanticsNode().boundsInRoot
        val action = compose.onNodeWithTag("root_action").assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        assertTrue(title.right < action.fetchSemanticsNode().boundsInRoot.left)

        pager().performTouchInput {
            down(Offset(width * 0.8f, centerY))
            moveTo(Offset(width * 0.6f, centerY), delayMillis = 64)
            moveTo(Offset(width * 0.55f, centerY), delayMillis = 64)
        }
        val movingX = indicatorX()
        assertTrue("indicator x=$movingX on drag", movingX > subscriptionsX && movingX < financeX)
        pager().performTouchInput {
            moveTo(Offset(width * 0.78f, centerY), delayMillis = 150)
            up()
        }
        tab("subscriptions").assertIsSelected()
        assertEquals(subscriptionsX, indicatorX(), 1f)

        pager().performTouchInput {
            swipe(Offset(width * 0.86f, centerY), Offset(width * 0.14f, centerY))
        }
        tab("finance").assertIsSelected()
        compose.onNodeWithTag("finance_screen").assertIsDisplayed()
        compose.onNodeWithTag("root_action").assertDoesNotExist()
        assertEquals(financeX, indicatorX(), 1f)
    }

    @Test fun rapidTabRequestsFollowTheLastTargetAndEditorSwipeStaysNested() {
        val targets = listOf("finance", "settings", "subscriptions", "finance", "settings").map {
            requireNotNull(tab(it).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        }
        compose.runOnUiThread { targets.forEach { it() } }
        tab("settings").assertIsSelected()
        compose.onNodeWithTag("settings_screen").assertIsDisplayed()
        assertEquals(tab("settings").fetchSemanticsNode().boundsInRoot.center.x, indicatorX(), 1f)

        tab("subscriptions").performClick().assertIsSelected()
        compose.onNodeWithTag("root_action").performClick()
        val editor = compose.onNodeWithTag("subscription_editor")
        editor.assertIsDisplayed().performTouchInput {
            swipe(Offset(width * 0.8f, height * 0.4f), Offset(width * 0.15f, height * 0.42f))
        }
        editor.assertIsDisplayed()
        pager().assertDoesNotExist()
        compose.onNodeWithContentDescription("Назад").performClick()
        tab("subscriptions").assertIsSelected()
    }

    @Test fun horizontalSwipesStartingInsideTheChartSwitchRootTabsInBothDirections() {
        openFinance()
        val finance = compose.onNodeWithTag("finance_screen")
        finance.performScrollToNode(hasTestTag("finance_month_chart"))
        val chart = compose.onNodeWithTag("finance_month_chart")
        chart.performTouchInput {
            swipe(Offset(width * 0.2f, centerY), Offset(width * 0.8f, centerY))
        }
        tab("subscriptions").assertIsSelected()
        openFinance()
        finance.performScrollToNode(hasTestTag("finance_month_chart"))
        chart.performTouchInput {
            swipe(Offset(width * 0.8f, centerY), Offset(width * 0.2f, centerY + height * 0.06f))
        }
        tab("settings").assertIsSelected()
    }

    @Test fun emptyFinanceHidesAndRestoresIslandsWithVerticalGestures() {
        openFinance()
        compose.onNodeWithTag("finance_empty").assertIsDisplayed()
        val finance = compose.onNodeWithTag("finance_screen")
        fun offset() = finance.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val initial = offset()
        pager().performTouchInput {
            swipe(Offset(centerX, height * 0.77f), Offset(centerX, height * 0.29f), 432)
        }
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
        compose.onNodeWithTag("root_header").assertDoesNotExist()
        pager().performTouchInput {
            swipe(Offset(centerX, height * 0.22f), Offset(centerX, height * 0.84f), 432)
        }
        tab("finance").assertIsSelected()
        compose.onNodeWithTag("root_header").assertIsDisplayed()
        assertEquals(initial, offset(), 0.001f)
    }

    @Test fun verticalDominantDiagonalHidesChromeAndSwipeAwayRestoresPositionAndVisibility() {
        saveSubscription("subscriptions_empty_add", "Учебная подписка 1")
        compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(compose.activity)
        saveSubscription("root_action", "Учебная подписка 2")
        saveSubscription("root_action", "Учебная подписка 3")
        openFinance()
        val finance = compose.onNodeWithTag("finance_screen")
        fun position() = finance.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        finance.performScrollToNode(hasTestTag("finance_30_total"))
        val beforeDrag = position()
        finance.performTouchInput {
            swipe(Offset(width * 0.7f, height * 0.76f), Offset(width * 0.52f, height * 0.22f), 400)
        }
        assertTrue("The vertical-dominant diagonal must move the finance list", position() > beforeDrag)
        // Keep the position produced by the real drag. A lazy-list search can return
        // to index zero and reveal the islands before the horizontal swipe.
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
        compose.onNodeWithTag("root_header").assertDoesNotExist()
        val before = position()
        assertTrue(before > 0f)
        pager().performTouchInput {
            swipe(Offset(width * 0.85f, centerY), Offset(width * 0.15f, centerY))
        }
        tab("settings").assertIsSelected()
        compose.activityRule.scenario.recreate()
        tab("settings").assertIsSelected()
        pager().performTouchInput {
            swipe(Offset(width * 0.16f, centerY), Offset(width * 0.84f, centerY))
        }
        finance.assertIsDisplayed()
        assertEquals(before, position(), 0.001f)
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
        compose.onNodeWithTag("root_header").assertDoesNotExist()
        finance.performTouchInput {
            swipe(Offset(centerX, height * 0.3f), Offset(centerX, height * 0.62f), 400)
        }
        tab("finance").assertIsSelected()
    }
}
