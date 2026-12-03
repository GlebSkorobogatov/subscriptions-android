package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertTrue

/** Lazy content can be composed underneath floating controls. Make room for a real tap or swipe. */
internal fun ComposeContentTestRule.revealForecastTouchTarget(tag: String): SemanticsNodeInteraction {
    val list = onNodeWithTag("finance_screen")
    list.performScrollToNode(hasTestTag("finance_month_chart"))
    val target = onNodeWithTag(tag).performScrollTo()

    fun clearance(): Float {
        val bounds = target.fetchSemanticsNode().boundsInWindow
        val viewport = list.fetchSemanticsNode().boundsInWindow
        val overlayTop = listOf("bottom_navigation", "editor_save_feedback")
            .flatMap { onAllNodesWithTag(it).fetchSemanticsNodes() }
            .map { it.boundsInWindow }
            .filter { !it.isEmpty && it.left < bounds.right && it.right > bounds.left }
            .minOfOrNull { it.top } ?: viewport.bottom
        return minOf(viewport.bottom, overlayTop) - bounds.bottom
    }

    val initialClearance = clearance()
    if (initialClearance < 0f) {
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            scroll(0f, -initialClearance + 2f)
        }
        waitForIdle()
    }
    val finalClearance = clearance()
    assertTrue("$tag overlaps the floating controls by ${-finalClearance} px", finalClearance >= -1f)
    return target.assertIsDisplayed()
}
