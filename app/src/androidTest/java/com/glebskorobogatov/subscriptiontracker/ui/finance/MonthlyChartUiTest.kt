package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.data.integration.forecastSnapshot
import com.glebskorobogatov.subscriptiontracker.data.mapping.toDomain
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.domain.forecast.ForecastEngine
import com.glebskorobogatov.subscriptiontracker.ui.design.ProvideTrackerMotion
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.design.formatTrackerRub
import com.glebskorobogatov.subscriptiontracker.ui.preview.FinancePreviewData
import java.io.File
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MonthlyChartUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val format = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru"))
    private fun screen() = compose.onNodeWithTag("finance_screen")
    private fun chart() = screen().performScrollToKey("monthly_chart")
    private fun column(month: YearMonth) = compose.onNodeWithTag("finance_month_$month")
    private fun select(month: YearMonth) {
        chart()
        compose.seekForecastMonth(month).performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
    }
    private fun description(month: YearMonth, minor: Long) =
        "${month.format(format)}. Ожидаемые платежи: ${formatTrackerRub(minor)}"

    private fun content(
        state: () -> FinanceUiState,
        update: (FinanceUiState) -> Unit,
        theme: () -> Theme = { Theme.LIGHT },
        animations: Boolean = true,
    ) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
            TrackerTheme(theme()) {
                ProvideTrackerMotion(animations) {
                    Box(Modifier.width(390.dp).fillMaxHeight()) {
                        FinancePane(
                            state(),
                            onMonth = { update(state().copy(month = it)) },
                            onMove = { by, visible -> update(state().moveChartWindow(by, visible)) },
                        )
                    }
                }
            }
        }
    }

    @Test fun initialAndFinalSixMonthWindowsUseTheSameTwelveMonthScale() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        var theme by mutableStateOf(Theme.LIGHT)
        content({ ui }, { ui = it }, { theme })
        val forecast = requireNotNull(ui.snapshot?.forecast)
        val months = forecast.months.keys.toList()
        val maximum = forecast.months.values.maxOf { it.totalMinor }
        chart()
        assertEquals(months.take(6), compose.visibleForecastMonths())
        captureChart("initial-light")
        val measured = mutableMapOf<YearMonth, Int>()
        val next = compose.onNodeWithTag("finance_chart_next")
        for (start in 0..6) {
            val window = months.drop(start).take(6)
            assertEquals(window, compose.visibleForecastMonths())
            for (month in window) {
                val amount = forecast.months.getValue(month).totalMinor
                column(month).assertHasClickAction().assertContentDescriptionEquals(description(month, amount))
                val plot = compose.onNodeWithTag("finance_plot_$month", useUnmergedTree = true).fetchSemanticsNode().size.height
                val actual = compose.onNodeWithTag("finance_bar_$month", useUnmergedTree = true).fetchSemanticsNode().size.height
                val expected = if (amount == 0L) 0 else BigInteger.valueOf(amount)
                    .multiply(BigInteger.valueOf(plot.toLong())).divide(BigInteger.valueOf(maximum)).toInt().coerceAtLeast(1)
                assertEquals("Height of $month at window $start", expected, actual)
                measured.put(month, actual)?.let { assertEquals("Fixed height of $month", it, actual) }
            }
            if (start < 6) next.performScrollTo().performTouchInput { click() }
        }
        next.assertIsNotEnabled()
        assertEquals(months.toSet(), measured.keys)
        captureChart("final-light")
        compose.runOnIdle { theme = Theme.DARK }
        captureChart("final-dark")
    }

    @Test fun rapidTouchesWithAnimationsDisabledUpdateWindowSelectionAndTimeline() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        content({ ui }, { ui = it }, animations = false)
        val months = requireNotNull(ui.snapshot?.forecast).months.keys.toList()
        // Start on a month with an empty timeline so the list cannot scroll back when the next
        // month is also empty. All three native contacts then hit the same arrow bounds.
        select(months[1])
        val next = compose.onNodeWithTag("finance_chart_next").performScrollTo().assertIsEnabled()
        val touchBounds = next.fetchSemanticsNode().boundsInRoot
        next.performTouchInput {
            repeat(3) {
                click()
                advanceEventTime(30)
            }
        }
        assertEquals(touchBounds, next.fetchSemanticsNode().boundsInRoot)
        assertEquals(months.drop(3).take(6), compose.visibleForecastMonths())
        column(months[3]).assertIsSelected()
        compose.onNodeWithTag("finance_chart_previous").performScrollTo().performTouchInput { click() }
        assertEquals(months.drop(2).take(6), compose.visibleForecastMonths())
        column(months[3]).assertIsSelected()
        compose.onNodeWithTag("finance_chart_tooltip", useUnmergedTree = true).assertIsDisplayed()
        screen().performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("499 ₽")
        val charge = ui.snapshot!!.forecast!!.months.getValue(months[3]).charges.single()
        val tag = "finance_charge_${charge.subscriptionId}_${charge.dueDate}"
        screen().performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).assertIsDisplayed()
        screen().performScrollToNode(hasTestTag("finance_30_total"))
        compose.onNodeWithTag("finance_30_total").assertTextEquals("1 098 ₽")
    }

    @Test fun tapSelectsExactMonthTotalAndEventsAndCurrencyChangeCannotMixAmounts() {
        var ui by mutableStateOf(FinancePreviewData.state())
        content({ ui }, { ui = it })
        select(YearMonth.of(2027, 2))
        screen().performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("499 ₽")
        val personal = FinancePreviewData.rows.first().id
        val family = FinancePreviewData.rows.last().id
        val event = "finance_charge_${personal}_2027-02-28"
        screen().performScrollToNode(hasTestTag(event))
        compose.onNode(hasText("Личный") and hasAnyAncestor(hasTestTag(event))).assertIsDisplayed()
        compose.onNodeWithTag("finance_charge_${family}_2027-02-28").assertDoesNotExist()
        compose.onNodeWithTag("finance_currency_KWD").assertDoesNotExist()
        compose.onNodeWithText("Другой сервис").assertDoesNotExist()
    }

    @Test fun allTwelveMonthsIncludingZerosAndYearBoundaryAreSelectable() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        content({ ui }, { ui = it })
        for ((month, data) in ui.snapshot!!.forecast!!.months) {
            select(month)
            column(month).assertContentDescriptionEquals(description(month, data.totalMinor))
            if (data.totalMinor == 0L) {
                assertEquals(0, compose.onNodeWithTag("finance_bar_$month", useUnmergedTree = true).fetchSemanticsNode().size.height)
                screen().performScrollToNode(hasTestTag("finance_month_empty"))
                compose.onNodeWithTag("finance_month_empty").assertIsDisplayed()
            }
        }
        chart()
        compose.seekForecastMonth(YearMonth.of(2026, 12)).assertContentDescriptionEquals("декабрь 2026. Ожидаемые платежи: 0 ₽")
        compose.seekForecastMonth(YearMonth.of(2027, 1)).assertContentDescriptionEquals("январь 2027. Ожидаемые платежи: 0 ₽")
    }

    @Test fun reactivePriceSnapshotsUpdateBarsWithoutStaleCachedSums() {
        var ui by mutableStateOf(FinancePreviewData.state())
        content({ ui }, { ui = it })
        select(YearMonth.of(2027, 2))
        val rows = FinancePreviewData.rows.map { if (it.id == FinancePreviewData.rows.first().id) it.copy(priceMinor = 10000) else it }
        val result = ForecastEngine().calculate(rows.map { it.toDomain() }, FinancePreviewData.day)
        compose.runOnIdle { ui = ui.copy(snapshot = FinanceSnapshot(result, rows), month = YearMonth.of(2027, 2)) }
        chart()
        column(YearMonth.of(2027, 2)).assertIsSelected().assertContentDescriptionEquals("февраль 2027. Ожидаемые платежи: 100 ₽")
        screen().performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("100 ₽")
        compose.runOnIdle { ui = FinancePreviewData.state() }
        chart()
        compose.seekForecastMonth(YearMonth.of(2027, 1)).assertContentDescriptionEquals("январь 2027. Ожидаемые платежи: 1 098 ₽")
    }

    @Test fun separateArrowsAlignWithChartEdgesAndClampSelectionAtEitherEdge() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        content({ ui }, { ui = it })
        chart()
        val months = ui.snapshot!!.forecast!!.months.keys.toList()
        val previous = compose.onNodeWithTag("finance_chart_previous").assertContentDescriptionEquals("На месяц назад")
        val next = compose.onNodeWithTag("finance_chart_next").assertContentDescriptionEquals("На месяц вперёд")
        previous.assertIsNotEnabled().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        next.assertIsEnabled().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val controls = compose.onNodeWithTag("finance_chart_controls").performScrollTo().fetchSemanticsNode().boundsInRoot
        val plot = compose.onNodeWithTag("finance_month_chart").fetchSemanticsNode().boundsInRoot
        val back = previous.fetchSemanticsNode().boundsInRoot
        val forward = next.fetchSemanticsNode().boundsInRoot
        assertEquals(plot.left, back.left, 1f)
        assertEquals(plot.right, forward.right, 1f)
        assertEquals(back.center.y, forward.center.y, 1f)
        assertTrue(back.right < plot.center.x && forward.left > plot.center.x)
        assertEquals(controls.bottom, plot.bottom, 1f)
        next.performTouchInput { click() }
        assertEquals(months.drop(1).take(6), compose.visibleForecastMonths())
        column(months[1]).assertIsSelected()
        previous.performTouchInput { click() }
        column(months[0]).assertIsNotSelected().assertIsDisplayed()
        column(months[1]).assertIsSelected()
        previous.assertIsNotEnabled()
        compose.seekForecastMonth(months.last()).performScrollTo().performClick().assertIsSelected()
        next.assertIsNotEnabled()
        previous.performScrollTo().performTouchInput { click() }
        column(months.last()).assertDoesNotExist()
        column(months[10]).assertIsSelected()
    }

    @Test fun chartMovesDuringTheAnimationAndRetargetsWhenTheArrowReverses() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val oldScale = device.executeShellCommand("settings get global animator_duration_scale").trim()
        device.executeShellCommand("settings put global animator_duration_scale 1")
        try {
            var ui by mutableStateOf(FinancePreviewData.state())
            content({ ui }, { ui = it })
            chart()
            val month = YearMonth.of(2027, 3)
            val next = compose.onNodeWithTag("finance_chart_next").performScrollTo()
            val previous = compose.onNodeWithTag("finance_chart_previous")
            val before = column(month).fetchSemanticsNode().boundsInRoot.left
            val width = column(month).fetchSemanticsNode().boundsInRoot.width
            compose.mainClock.autoAdvance = false
            next.performTouchInput { click() }
            compose.mainClock.advanceTimeBy(110)
            val intermediate = column(month).fetchSemanticsNode().boundsInRoot.left
            assertTrue("Column was $before, moved to $intermediate, cell width was $width", intermediate in (before - width + 1)..(before - 1))
            previous.performTouchInput { click() }
            compose.mainClock.advanceTimeBy(400)
            assertEquals(before, column(month).fetchSemanticsNode().boundsInRoot.left, 1f)
            column(YearMonth.of(2027, 2)).assertIsSelected()
            previous.assertIsNotEnabled()
        } finally {
            compose.mainClock.autoAdvance = true
            if (oldScale == "null") device.executeShellCommand("settings delete global animator_duration_scale")
            else device.executeShellCommand("settings put global animator_duration_scale $oldScale")
        }
    }

    @Test fun calendarRolloverDropsThePreviousMonthAndAddsExactlyOneForecastMonth() {
        val rows = FinancePreviewData.rows
        val december = forecastSnapshot(rows, LocalDate.of(2026, 12, 31))
        val january = forecastSnapshot(rows, LocalDate.of(2027, 1, 1))
        var ui by mutableStateOf(FinanceUiState(FinancePhase.Content, december, YearMonth.of(2026, 12)))
        content({ ui }, { ui = it })
        chart()
        column(YearMonth.of(2026, 12)).assertIsSelected()
        compose.runOnIdle { ui = ui.copy(snapshot = january, month = YearMonth.of(2027, 1)) }
        column(YearMonth.of(2026, 12)).assertDoesNotExist()
        column(YearMonth.of(2027, 1)).assertIsSelected()
        compose.seekForecastMonth(YearMonth.of(2027, 12)).assertIsDisplayed()
        compose.onNodeWithTag("finance_chart_next").assertIsNotEnabled()
        column(YearMonth.of(2028, 1)).assertDoesNotExist()
        assertEquals(12, january.forecast!!.months.size)
    }

    private fun captureChart(window: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val node = compose.onNodeWithTag("finance_month_chart").performScrollTo()
        val target = File(output, "round3/finance-chart-$window.png")
        target.parentFile?.mkdirs()
        target.outputStream().use { node.captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
