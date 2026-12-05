package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.glebskorobogatov.subscriptiontracker.data.mapping.toDomain
import com.glebskorobogatov.subscriptiontracker.domain.forecast.ForecastEngine
import com.glebskorobogatov.subscriptiontracker.domain.model.*
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.preview.FinancePreviewData
import java.io.File
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.*
import org.junit.Assert.*

class MonthlyChartUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val format = DateTimeFormatter.ofPattern("LLLL yyyy",Locale.forLanguageTag("ru"))
    private fun chart() = compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_month_chart"))
    private fun column(month: YearMonth) = compose.onNodeWithTag("finance_month_$month")
    private fun horizon(months: Int) = compose.onNodeWithTag("finance_horizon_$months")
    private fun select(month: YearMonth) { chart(); compose.seekForecastMonth(month).performScrollTo().assertIsDisplayed().performClick().assertIsSelected() }
    private fun description(month: YearMonth,money: Money) = "${month.format(format)}. Ожидаемые платежи: ${com.glebskorobogatov.subscriptiontracker.ui.design.formatTrackerRub(money.amountMinor)}"
    @Test fun everyHorizonMatchesForecastAmountsAndPixelProportions() {
        var ui by mutableStateOf(FinancePreviewData.state())
        compose.setContent { TrackerTheme { FinancePane(ui,onMonth = { ui = ui.copy(month = it) }) } }
        val forecast = requireNotNull(ui.snapshot!!.forecast)
        for (horizon in listOf(12, 3, 6)) {
            compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_horizon_$horizon"))
            horizon(horizon).performSemanticsAction(SemanticsActions.OnClick) { it() }
            horizon(horizon).assertIsSelected()
            chart()
            captureChart(horizon)
            val entries = forecast.months.entries.toList()
            for((month,data) in entries.take(horizon)) {
                compose.seekForecastMonth(month).performScrollTo().assertHasClickAction().assertContentDescriptionEquals(description(month,Money(data.totalMinor,CurrencyCode.of("RUB"))))
                val first = compose.visibleForecastMonths().first()
                val periodStart = entries.indexOfFirst { it.key == first }.coerceAtMost(entries.size - horizon)
                val maximum = entries.subList(periodStart, periodStart + horizon).maxOf { it.value.totalMinor }
                val plot = compose.onNodeWithTag("finance_plot_$month",useUnmergedTree = true).fetchSemanticsNode().size.height
                val actual = compose.onNodeWithTag("finance_bar_$month",useUnmergedTree = true).fetchSemanticsNode().size.height
                val expected = java.math.BigInteger.valueOf(data.totalMinor)
                    .multiply(java.math.BigInteger.valueOf(plot.toLong())).divide(java.math.BigInteger.valueOf(maximum)).toInt()
                assertEquals(expected,actual)
            }
            forecast.months.keys.drop(horizon).forEach { column(it).assertDoesNotExist() }
        }
    }

    @Test fun shrinkingAndRapidlyChangingHorizonKeepSelectionAndTotalsCurrent() {
        var ui by mutableStateOf(FinancePreviewData.state())
        compose.setContent { TrackerTheme { FinancePane(ui, onMonth = { ui = ui.copy(month = it) }) } }
        val months = requireNotNull(ui.snapshot?.forecast).months.keys.toList()
        select(months.last())
        val screen = compose.onNodeWithTag("finance_screen")
        screen.performScrollToNode(hasTestTag("finance_horizon_3"))
        horizon(3).performSemanticsAction(SemanticsActions.OnClick) { it() }.assertIsSelected()
        chart()
        column(months.first()).assertIsSelected().assertIsDisplayed()
        column(months.last()).assertDoesNotExist()
        compose.onNodeWithTag("finance_chart_tooltip", useUnmergedTree = true).assertIsDisplayed()

        screen.performScrollToNode(hasTestTag("finance_horizon_12"))
        val clicks = listOf(12, 3, 12, 6).map { horizon(it).fetchSemanticsNode().config[SemanticsActions.OnClick].action }
        compose.runOnUiThread { clicks.forEach { requireNotNull(it).invoke() } }
        horizon(6).assertIsSelected()
        chart()
        column(months.first()).assertIsSelected()
        compose.seekForecastMonth(months[5]).performScrollTo().assertIsDisplayed()
        column(months[6]).assertDoesNotExist()
        screen.performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("1 098 ₽")
        screen.performScrollToNode(hasTestTag("finance_30_total"))
        compose.onNodeWithTag("finance_30_total").assertTextEquals("1 597 ₽")
    }
    @Test fun tapSelectsExactMonthTotalAndEventsAndCurrencyChangeCannotMixAmounts() {
        var ui by mutableStateOf(FinancePreviewData.state())
        compose.setContent { TrackerTheme { FinancePane(ui,onMonth = { ui = ui.copy(month = it) }) } }
        select(YearMonth.of(2027,2))
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("499 ₽")
        val personal = FinancePreviewData.rows.first().id
        val family = FinancePreviewData.rows.last().id
        val event = "finance_charge_${personal}_2027-02-28"
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag(event))
        compose.onNode(hasText("Личный") and hasAnyAncestor(hasTestTag(event))).assertIsDisplayed()
        compose.onNodeWithTag("finance_charge_${family}_2027-02-28").assertDoesNotExist()
        compose.onNodeWithTag("finance_currency_KWD").assertDoesNotExist()
        compose.onNodeWithText("Другой сервис").assertDoesNotExist()
    }
    @Test fun allTwelveMonthsIncludingZerosAndYearBoundaryAreSelectable() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        compose.setContent { TrackerTheme { FinancePane(ui,onMonth = { ui = ui.copy(month = it) }) } }
        for((month,data) in ui.snapshot!!.forecast!!.months) {
            select(month)
            val money = Money(data.totalMinor,CurrencyCode.of("RUB"))
            column(month).assertContentDescriptionEquals(description(month,money))
            if(money.amountMinor == 0L) {
                assertEquals(0,compose.onNodeWithTag("finance_bar_$month",useUnmergedTree = true).fetchSemanticsNode().size.height)
                compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_month_empty"))
                compose.onNodeWithTag("finance_month_empty").assertIsDisplayed()
            }
        }
        chart()
        compose.seekForecastMonth(YearMonth.of(2026,12)).assertContentDescriptionEquals("декабрь 2026. Ожидаемые платежи: 0 ₽")
        compose.seekForecastMonth(YearMonth.of(2027,1)).assertContentDescriptionEquals("январь 2027. Ожидаемые платежи: 0 ₽")
    }
    @Test fun reactivePriceAndCurrencySnapshotsUpdateBarsWithoutStaleCachedSums() {
        var ui by mutableStateOf(FinancePreviewData.state())
        compose.setContent { TrackerTheme { FinancePane(ui,onMonth = { ui = ui.copy(month = it) }) } }
        select(YearMonth.of(2027,2))
        val rows = FinancePreviewData.rows.map { if(it.id == FinancePreviewData.rows.first().id) it.copy(priceMinor = 10000) else it }
        val result = ForecastEngine().calculate(rows.map { it.toDomain() },FinancePreviewData.day)
        compose.runOnIdle { ui = ui.copy(snapshot = FinanceSnapshot(result,rows),month = YearMonth.of(2027,2)) }
        chart(); column(YearMonth.of(2027,2)).assertIsSelected().assertContentDescriptionEquals("февраль 2027. Ожидаемые платежи: 100 ₽")
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_selected_total"))
        compose.onNodeWithTag("finance_selected_total").assertTextEquals("100 ₽")
        compose.runOnIdle { ui = FinancePreviewData.state() }
        chart(); compose.seekForecastMonth(YearMonth.of(2027,1)).assertContentDescriptionEquals("январь 2027. Ожидаемые платежи: 1 098 ₽")
    }

    @Test fun arrowsShiftOneMonthAndKeepSelectedTotalUntilAnotherMonthIsChosen() {
        var ui by mutableStateOf(FinancePreviewData.chartState())
        compose.setContent { TrackerTheme { FinancePane(ui, onMonth = { ui = ui.copy(month = it) }) } }
        chart()
        val months = ui.snapshot!!.forecast!!.months.keys.toList()
        val previous = compose.onNodeWithTag("finance_chart_previous").assertContentDescriptionEquals("На месяц назад")
        val next = compose.onNodeWithTag("finance_chart_next").assertContentDescriptionEquals("На месяц вперёд")
        previous.assertIsNotEnabled().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        next.assertIsEnabled().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val shift = next.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { repeat(2) { shift.invoke() } }
        column(months[0]).assertDoesNotExist()
        column(months[1]).assertDoesNotExist()
        column(months[2]).assertIsDisplayed()
        assertEquals(months[0], ui.month)
        previous.performClick()
        column(months[1]).assertIsDisplayed()
        compose.seekForecastMonth(months.last()).assertIsDisplayed().performClick().assertIsSelected()
        next.assertIsNotEnabled()
        previous.assertIsEnabled()
        assertEquals(months.last(), ui.month)
    }

    @Test fun shortHorizonIsCenteredAndUsesWiderBarsThanTheSixMonthHorizon() {
        val forecast = FinancePreviewData.state().snapshot!!.forecast!!
        val months = forecast.months.keys.toList()
        var horizon by mutableIntStateOf(3)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                TrackerTheme {
                    Box(Modifier.width(360.dp)) {
                        MonthlyForecastChart(forecast.months, months.first(), visibleMonthCount = horizon) {}
                    }
                }
            }
        }
        val start = column(months[0]).fetchSemanticsNode().boundsInRoot
        val end = column(months[2]).fetchSemanticsNode().boundsInRoot
        val previous = compose.onNodeWithTag("finance_chart_previous").assertIsNotEnabled().fetchSemanticsNode()
        val next = compose.onNodeWithTag("finance_chart_next").assertIsEnabled()
        assertEquals(
            (previous.boundsInRoot.right + next.fetchSemanticsNode().boundsInRoot.left) / 2f,
            (start.left + end.right) / 2f,
            1f,
        )
        val bar = compose.onNodeWithTag("finance_bar_${months.first()}", useUnmergedTree = true)
        val wider = bar.fetchSemanticsNode().size.width
        next.performClick()
        column(months[0]).assertDoesNotExist()
        column(months[3]).assertIsDisplayed()
        compose.onNodeWithTag("finance_chart_previous").performClick()
        compose.runOnIdle { horizon = 6 }
        assertTrue(wider > bar.fetchSemanticsNode().size.width)
        compose.onNodeWithTag("finance_chart_next").assertIsEnabled()
    }

    private fun captureChart(period: Int) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val node = compose.onNodeWithTag("finance_month_chart").performScrollTo()
        val target = File(output, "r01-r07-recheck/finance-chart-${period}.png")
        target.parentFile?.mkdirs()
        target.outputStream().use { node.captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
