package com.glebskorobogatov.subscriptiontracker.ui.finance

import android.util.Log
import com.glebskorobogatov.subscriptiontracker.ui.openArchive
import com.glebskorobogatov.subscriptiontracker.ui.performScrollToIfScrollable
import com.glebskorobogatov.subscriptiontracker.ui.F4Evidence
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import java.time.YearMonth
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FinanceNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()
    private fun forecastReady() {
        // Wait for the actual load, not for a virtualized/offscreen child of LazyColumn.
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("finance_screen").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Загружаем прогноз…").fetchSemanticsNodes().isEmpty()
        }
    }
    private fun scrollToSection(key: String) {
        // A direct lazy-item jump avoids scanning through restored scroll and floating chrome.
        compose.onNodeWithTag("finance_screen").performScrollToKey(key)
    }
    @Test fun createdSubscriptionAppearsInForecastAndSelectionSurvivesRecreationAndSettingsBack() = F4Evidence(
        compose, "FinanceNavigationTest.createdSubscriptionAppearsInForecastAndSelectionSurvivesRecreationAndSettingsBack",
    ).run {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Добавить подписку").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field_name").performTextInput("Учебная подписка")
        compose.onNodeWithTag("field_amount").performTextInput("499")
        compose.onNodeWithText("Сохранить").performScrollToIfScrollable().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("tab_finance").performClick()
        forecastReady(); scrollToSection("finance_summary")
        compose.onNodeWithTag("finance_total").assertIsDisplayed()
        ranking(compose.activity, "initial ranking")
        compose.onNodeWithTag("finance_currency_RUB").assertDoesNotExist()
        scrollToSection("calendar_heading")
        compose.onNodeWithTag("finance_horizon_6").performClick().assertIsSelected()
        val month = YearMonth.now().plusMonths(1)
        compose.revealForecastTouchTarget("finance_month_$month").performClick().assertIsSelected()
        val eventName = hasText("Учебная подписка") and hasAnyAncestor(SemanticsMatcher("forecast event") {
            it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("finance_charge_")
        })
        scrollToSection("month_details_heading")
        compose.onNode(eventName).performScrollTo().assertIsDisplayed()
        val annual = "finance_ranking_period_YEAR"
        scrollToSection("ranking_heading")
        val annualButton = compose.onNodeWithTag(annual)
        awaitSaveFeedbackGone()
        val navigation = compose.onAllNodesWithTag("bottom_navigation", useUnmergedTree = true)
        val island = navigation.fetchSemanticsNodes().singleOrNull()?.boundsInWindow
        val row = annualButton.fetchSemanticsNode().boundsInWindow
        if (island != null && !island.isEmpty && row.overlaps(island)) {
            val distance = row.bottom - island.top + 8f
            compose.onNodeWithTag("finance_screen").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
            compose.waitForIdle()
            note("scrolled YEAR clear of navigation by $distance px")
        }
        val target = annualButton.fetchSemanticsNode().boundsInWindow
        assertTrue("YEAR must be clear of the navigation island", navigation.fetchSemanticsNodes().none {
            val bounds = it.boundsInWindow
            !bounds.isEmpty && bounds.overlaps(target)
        })
        annualButton.assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        val before = tapSnapshot("before YEAR click", annualButton)
        try {
            annualButton.assertIsNotSelected().performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithTag(annual).fetchSemanticsNodes().any {
                    it.config.getOrElse(SemanticsProperties.Selected) { false }
                }
            }
        } catch (failure: Throwable) {
            note(before)
            runCatching { ranking(compose.activity, "at original YEAR timeout") }
                .onFailure { note("failure probe: $it") }
            throw failure
        }
        note(before)
        ranking(compose.activity, "after YEAR click", expected = "YEAR")
        Log.i("FinanceNavigationTest", "Recreating the Activity after selecting YEAR")
        compose.activityRule.scenario.recreate()
        Log.i("FinanceNavigationTest", "Checking the restored finance tab and forecast")
        compose.onNodeWithTag("tab_finance").assertIsSelected()
        forecastReady(); scrollToSection("calendar_heading")
        compose.onNodeWithTag("finance_horizon_6").assertIsSelected()
        scrollToSection("ranking_heading")
        compose.onNodeWithTag(annual).assertIsSelected()
        ranking(compose.activity, "after Activity recreation", expected = "YEAR")
        scrollToSection("monthly_chart")
        compose.onNodeWithTag("finance_month_$month").assertIsSelected()
        Log.i("FinanceNavigationTest", "Checking forecast and ranking after returning from Settings")
        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithTag("tab_finance").performClick()
        compose.onNodeWithTag("tab_finance").assertIsSelected()
        forecastReady(); scrollToSection("calendar_heading")
        compose.onNodeWithTag("finance_horizon_6").assertIsSelected()
        scrollToSection("ranking_heading")
        compose.onNodeWithTag(annual).assertIsSelected()
        ranking(compose.activity, "after Settings tab return", expected = "YEAR")
        scrollToSection("monthly_chart")
        compose.onNodeWithTag("finance_month_$month").assertIsSelected()
    }
    @Test fun lastChartMonthSurvivesThemeTabReturnRecreationAndActualRotation() = F4Evidence(
        compose, "FinanceNavigationTest.lastChartMonthSurvivesThemeTabReturnRecreationAndActualRotation",
    ).run {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Добавить подписку").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field_name").performTextInput("График — учебный сервис")
        compose.onNodeWithTag("field_amount").performTextInput("100")
        compose.onNodeWithText("Сохранить").performScrollToIfScrollable().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("tab_finance").performClick(); forecastReady()
        scrollToSection("calendar_heading")
        compose.onNodeWithTag("finance_horizon_12").assertIsSelected()
        val last = YearMonth.now().plusMonths(11)
        fun chartSelected() {
            forecastReady(); scrollToSection("monthly_chart")
            // No explicit horizontal scroll: the selected column must be brought into view by the chart.
            compose.onNodeWithTag("finance_month_$last").assertIsSelected().assertIsDisplayed()
        }
        compose.revealForecastTouchTarget("finance_month_$last").performClick().assertIsSelected()
        compose.activityRule.scenario.recreate(); chartSelected()
        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithTag("settings_theme_DARK").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasTestTag("settings_theme_DARK") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("tab_finance").performClick(); chartSelected()
        compose.openArchive(); compose.onNodeWithContentDescription("Назад").performClick(); compose.onNodeWithTag("tab_finance").performClick(); chartSelected()
        fun orient(request: Int,expected: Int) {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = request }
            compose.waitUntil(10_000) {
                var matches = false
                compose.activityRule.scenario.onActivity { matches = it.resources.configuration.orientation == expected }
                matches
            }
        }
        try {
            orient(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            chartSelected()
            // Vertical travel hides the island. R-UI-07 brings it back at the top; the selected month stays in state.
            val finance = compose.onNodeWithTag("finance_screen")
            val offset = finance.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (offset > 1f) finance.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -offset) }
            compose.waitForIdle()
            compose.onNodeWithTag("tab_finance").assertIsSelected()
            val content = compose.onNodeWithTag("finance_screen").fetchSemanticsNode().boundsInRoot
            val island = compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(content.bottom > island.top) // Root viewport extends behind the floating island.
        } finally { orient(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,android.content.res.Configuration.ORIENTATION_PORTRAIT) }
        chartSelected()

        fun horizontalOffset() = compose.onNodeWithTag("finance_month_chart").fetchSemanticsNode()
            .config[SemanticsProperties.HorizontalScrollAxisRange].value()
        compose.onNodeWithTag("finance_month_${last.minusMonths(6)}").performScrollTo().assertIsDisplayed()
        val manualOffset = horizontalOffset()
        org.junit.Assert.assertTrue(manualOffset > 0f)
        compose.onNodeWithTag("finance_month_$last").assertIsSelected().assertIsNotDisplayed()
        compose.activityRule.scenario.recreate()
        forecastReady(); scrollToSection("monthly_chart")
        org.junit.Assert.assertEquals(manualOffset, horizontalOffset(), 1f)
        compose.onNodeWithTag("finance_month_$last").assertIsSelected().assertIsNotDisplayed()
    }

}
