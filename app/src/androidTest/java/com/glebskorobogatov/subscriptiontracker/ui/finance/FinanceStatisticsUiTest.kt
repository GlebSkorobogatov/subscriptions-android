package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.data.integration.forecastSnapshot
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerRootChrome
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTab
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.preview.FinancePreviewData
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FinanceStatisticsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2027, 1, 1)
    private val weekly = FinancePreviewData.rows.first().copy(intervalUnit = FrequencyUnit.WEEK,
        priceMinor = 10_000, anchorDay = 1)
    private val outside = FinancePreviewData.rows.last().copy(priceMinor = 120_000, anchorYear = 2029)
    private fun snapshot(rows: List<SubscriptionEntity>) = forecastSnapshot(rows, today)
    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }

    @Test fun summaryAndTimelineKeepExactAmountsAfterSelectingAnotherMonth() {
        val finance = snapshot(listOf(weekly, outside))
        assertEquals(530_000L, finance.forecast!!.totalMinor)
        var state by mutableStateOf(FinanceUiState(FinancePhase.Content, finance, YearMonth.from(today)))
        compose.setContent {
            TrackerTheme { FinancePane(state, onMonth = { state = state.copy(month = it) },
                        onMove = { by, visible -> state = state.moveChartWindow(by, visible) }) }
        }
        fun card() {
            scroll("finance_30_total").assertTextEquals("500 ₽")
            scroll("finance_total").assertTextEquals("6 414,29 ₽")
            compose.onNode(hasText("Расчётная стоимость за год") and hasAnyAncestor(hasTestTag("finance_summary"))).assertExists()
            compose.onNode(hasText("За месяц") and hasAnyAncestor(hasTestTag("finance_summary"))).assertDoesNotExist()
        }
        card()
        val calculation = scroll("finance_calculation_details").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        calculation.performClick()
        compose.onNodeWithText(compose.activity.getString(com.glebskorobogatov.subscriptiontracker.R.string.finance_calculation_window))
            .assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(com.glebskorobogatov.subscriptiontracker.R.string.settings_done)).performClick()
        val month = "finance_month_2027-02"
        scroll("finance_month_chart")
        compose.onNodeWithTag(month).performScrollTo().performClick().assertIsSelected()
        scroll("finance_selected_total").assertTextEquals("400 ₽")
        for (date in listOf("05", "12", "19", "26")) {
            val tag = "finance_charge_${weekly.id}_2027-02-$date"
            scroll(tag)
            compose.onNode(hasText("100 ₽") and hasAnyAncestor(hasTestTag(tag))).assertIsDisplayed()
            compose.onNode(hasText("Ожидается $date.02.27") and hasAnyAncestor(hasTestTag(tag))).assertIsDisplayed()
        }
        compose.onNodeWithTag("finance_ranking_heading").assertDoesNotExist()
        compose.onNodeWithText("За месяц").assertDoesNotExist()
        compose.onNodeWithText("За год").assertDoesNotExist()
        scroll("finance_selected_total").assertTextEquals("400 ₽")
        card()
        assertEquals(YearMonth.of(2027, 2), state.month)
    }

    @Test fun calendarWithoutUpcomingChargesRetainsNonzeroAnnualEstimate() {
        val high = outside.copy(priceMinor = 1, intervalCount = 3)
        val low = weekly.copy(priceMinor = 1, intervalUnit = FrequencyUnit.YEAR, intervalCount = 4, anchorYear = 2029)
        val ui = FinanceUiState(FinancePhase.Content, snapshot(listOf(low, high)), YearMonth.from(today))
        compose.setContent { TrackerTheme { FinancePane(ui) } }
        scroll("finance_calendar_empty").assertIsDisplayed()
        compose.onNodeWithTag("finance_empty").assertDoesNotExist()
        scroll("finance_30_total").assertTextEquals("0 ₽")
        scroll("finance_total").assertTextEquals("0,01 ₽")
        scroll("finance_month_empty").assertIsDisplayed()
        compose.onNodeWithTag("finance_ranking_heading").assertDoesNotExist()
    }

    @Test fun selectedMonthStaysVisibleWhenWidthChanges() {
        var ui by mutableStateOf(FinanceUiState(FinancePhase.Content, snapshot(listOf(weekly)), YearMonth.from(today)))
        var width by mutableStateOf(390.dp)
        compose.setContent {
            // Android gives the root an exact width. A child can measure at both test widths.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = with(LocalDensity.current) { maxWidth.toPx() / 390f }
                CompositionLocalProvider(LocalDensity provides Density(scale, 1f)) {
                    // Material Surface propagates its minimum size. Set the test width outside the theme.
                    Box(Modifier.width(width).fillMaxHeight().testTag("finance_width_fixture")) {
                        TrackerTheme {
                            FinancePane(
                                ui,
                                onMonth = { ui = ui.copy(month = it) },
                                onMove = { by, visible -> ui = ui.moveChartWindow(by, visible) },
                            )
                        }
                    }
                }
            }
        }
        val july = YearMonth.of(2027, 7)
        fun assertWindow(expectedWidth: Dp, expectedMonths: Int) {
            for (tag in listOf("finance_width_fixture", "finance_screen")) {
                val viewport = compose.onNodeWithTag(tag).fetchSemanticsNode()
                val measuredWidth = with(viewport.layoutInfo.density) { viewport.size.width.toDp() }
                assertEquals("Measured width of $tag", expectedWidth.value, measuredWidth.value, 1f)
            }
            compose.onNodeWithTag("finance_month_$july").assertIsSelected().assertIsDisplayed()
            assertEquals(expectedMonths, compose.visibleForecastMonths().size)
        }
        scroll("finance_month_chart")
        compose.seekForecastMonth(july).performScrollTo().performClick().assertIsSelected()
        assertWindow(390.dp, 6)
        compose.runOnIdle { width = 270.dp }
        assertWindow(270.dp, 4)
        compose.runOnIdle { width = 390.dp }
        assertWindow(390.dp, 6)
    }

    @Test fun bothWindowEdgesUseAccessibleControlsAndPreserveAnnualEstimate() {
        var ui by mutableStateOf(FinanceUiState(FinancePhase.Content, snapshot(listOf(weekly)), YearMonth.from(today)))
        compose.setContent {
            TrackerTheme { FinancePane(ui, onMove = { by, visible -> ui = ui.moveChartWindow(by, visible) }) }
        }
        val previous = scroll("finance_chart_previous").assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp).assertIsNotEnabled()
        val next = scroll("finance_chart_next").assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp).assertIsEnabled()
        compose.seekForecastMonth(YearMonth.of(2027, 12)).assertIsDisplayed()
        next.assertIsNotEnabled()
        previous.assertIsEnabled()
        scroll("finance_total").assertTextEquals("5 214,29 ₽")
    }

    @Test fun timelineAndLongMoneyStayReachableAcrossWidthsFontsAndThemes() {
        val large = outside.copy(name = "Длинное учебное название подписки для проверки переноса",
            priceMinor = 9_000_000_000_000_000_007L, intervalUnit = FrequencyUnit.YEAR,
            anchorYear = 2027, anchorMonth = 1, anchorDay = 1)
        val ui = FinanceUiState(FinancePhase.Content, snapshot(listOf(large)), YearMonth.from(today))
        data class Case(val width: Int = 320, val font: Float = 1f, val theme: Theme = Theme.LIGHT)
        var case by mutableStateOf(Case())
        val matrix = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let { File(it, "long-money-matrix.txt").apply { parentFile?.mkdirs() } }
        val overflowFailures = mutableListOf<AssertionError>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font)) {
                Box(Modifier.requiredWidth(case.width.dp).fillMaxHeight()) {
                    TrackerTheme(case.theme) {
                        // Keep the island visible so every case checks clearance against it.
                        TrackerRootChrome(TrackerTab.Finance, {}, {}, animationsEnabled = false, visibleOverride = true) {
                            key(case) { FinancePane(ui) }
                        }
                    }
                }
            }
        }
        for (theme in listOf(Theme.LIGHT, Theme.DARK)) for (width in listOf(320, 360, 390, 412)) {
            for (font in listOf(1f, 1.5f, 2f)) {
                compose.runOnIdle { case = Case(width, font, theme) }
                val rowTag = "finance_charge_${large.id}_2027-01-01"
                val row = scroll(rowTag)
                // Finding the final lazy item can leave it partially exposed behind the island.
                val finance = compose.onNodeWithTag("finance_screen")
                val viewportHeight = finance.fetchSemanticsNode().boundsInRoot.height
                finance.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, viewportHeight) }
                row.assertIsDisplayed()
                val amount = compose.onNode(hasText("90 000 000 000 000 000,07 ₽") and hasAnyAncestor(hasTestTag(rowTag)))
                val layouts = mutableListOf<TextLayoutResult>()
                amount.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val current = Case(width, font, theme)
                val measurements = layouts.joinToString { result ->
                    "constraints=${result.layoutInput.constraints} size=${result.size} lines=${result.lineCount} " +
                        "paragraph=${result.multiParagraph.width}x${result.multiParagraph.height} " +
                        "overflow=${result.hasVisualOverflow} widthOverflow=${result.didOverflowWidth} heightOverflow=${result.didOverflowHeight}"
                }
                matrix?.appendText("$current $measurements\n")
                try {
                    assertTrue("$current $measurements", layouts.isNotEmpty() && layouts.none { it.hasVisualOverflow })
                } catch (failure: AssertionError) {
                    // Record the remaining cases before surfacing the original layout assertion.
                    overflowFailures += failure
                }
                val last = row.fetchSemanticsNode().boundsInRoot
                val island = compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot
                assertTrue("$current row=$last island=$island", last.bottom <= island.top)
                scroll("finance_chart_next").assertHasClickAction().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            }
        }
        overflowFailures.firstOrNull()?.let { first ->
            overflowFailures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }
}
