package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import java.time.YearMonth
import org.junit.Assert.assertTrue

/** Lazy content can be composed underneath floating controls. Make room for a real tap or swipe. */
internal fun ComposeContentTestRule.revealForecastTouchTarget(tag: String): SemanticsNodeInteraction {
    val list = onNodeWithTag("finance_screen")
    list.performScrollToKey("monthly_chart")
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

internal fun ComposeContentTestRule.seekForecastMonth(month: YearMonth): SemanticsNodeInteraction {
    val tag = "finance_month_$month"
    repeat(12) {
        if (onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) return onNodeWithTag(tag)
        val earliest = visibleForecastMonths().first()
        val arrow = if (month < earliest) "finance_chart_previous" else "finance_chart_next"
        revealForecastTouchTarget(arrow).assertIsEnabled().performClick()
    }
    error("Could not reach forecast month $month")
}

internal fun ComposeContentTestRule.visibleForecastMonths(): List<YearMonth> {
    val monthTag = Regex("^finance_month_\\d{4}-\\d{2}$")
    return onAllNodes(SemanticsMatcher("forecast window month") {
        monthTag.matches(it.config.getOrNull(SemanticsProperties.TestTag).orEmpty())
    }).fetchSemanticsNodes()
        .map { YearMonth.parse(it.config[SemanticsProperties.TestTag].removePrefix("finance_month_")) }
        .sorted()
}
