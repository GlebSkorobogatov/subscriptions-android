package com.glebskorobogatov.subscriptiontracker.ui.finance

import com.glebskorobogatov.subscriptiontracker.domain.forecast.ForecastEngine
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartWindowTest {
    private val first = YearMonth.of(2026, 12)
    private val forecast = ForecastEngine().calculate(emptyList(), first.atEndOfMonth())
    private val state = FinanceUiState(FinancePhase.Empty, FinanceSnapshot(forecast, emptyList()), first)

    @Test fun selectedMonthUsesTheMinimumShiftInBothDirectionsWhenRestoringOrRelayouting() {
        fun start(offset: Int) = state.copy(month = first.plusMonths(offset.toLong()), chartStartMonth = first.plusMonths(2))
            .chartWindow(visibleCount = 4)!!.start
        assertEquals(2, start(4))
        assertEquals(1, start(1))
        assertEquals(3, start(6))
    }

    @Test fun futureAndPreviousSavedWindowPositionsClampToTheNewHorizon() {
        val last = first.plusMonths(11)
        assertEquals(0, state.copy(chartStartMonth = first.minusMonths(4)).chartWindow(6)!!.start)
        assertEquals(6, state.copy(month = last, chartStartMonth = last).chartWindow(6)!!.start)
        assertEquals(0, state.copy(month = last, chartStartMonth = last).chartWindow(12)!!.start)
    }

    @Test fun windowArrowsOnlyMoveOneMonthAndSelectionStaysUntilAnEdgePassesIt() {
        val selected = first.plusMonths(2)
        val initial = state.copy(month = selected)
        val next = initial.moveChartWindow(by = 1, visibleCount = 6)
        assertEquals(first.plusMonths(1), next.chartStartMonth)
        assertEquals(selected, next.month)
        val nextAgain = next.moveChartWindow(by = 1, visibleCount = 6)
        assertEquals(selected, nextAgain.chartStartMonth)
        assertEquals(selected, nextAgain.month)
        val afterExit = nextAgain.moveChartWindow(by = 1, visibleCount = 6)
        assertEquals(first.plusMonths(3), afterExit.chartStartMonth)
        assertEquals(afterExit.chartStartMonth, afterExit.month)
        val previous = afterExit.moveChartWindow(by = -1, visibleCount = 6)
        assertEquals(selected, previous.chartStartMonth)
        assertEquals(afterExit.month, previous.month)
    }

    @Test fun disabledArrowsStayWithinTheHorizonAndLeavingTheTrailingEdgeClampsSelection() {
        val last = first.plusMonths(11)
        val terminal = state.copy(month = last, chartStartMonth = first.plusMonths(6))
        assertEquals(terminal, terminal.moveChartWindow(by = 1, visibleCount = 6))
        val shifted = terminal.moveChartWindow(by = -1, visibleCount = 6)
        assertEquals(first.plusMonths(5), shifted.chartStartMonth)
        assertEquals(last.minusMonths(1), shifted.month)
        val initial = state.copy(chartStartMonth = first)
        assertEquals(initial, initial.moveChartWindow(by = -1, visibleCount = 6))
    }
}
