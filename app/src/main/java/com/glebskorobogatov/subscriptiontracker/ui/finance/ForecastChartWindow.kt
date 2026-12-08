package com.glebskorobogatov.subscriptiontracker.ui.finance

import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal data class ForecastChartWindow(
    val firstMonth: YearMonth,
    val monthCount: Int,
    val visibleCount: Int,
    val start: Int,
    val selected: Int,
) {
    val lastStart get() = monthCount - visibleCount
    val visibleIndices get() = start until start + visibleCount
    val startMonth: YearMonth get() = firstMonth.plusMonths(start.toLong())
    val selectedMonth: YearMonth get() = firstMonth.plusMonths(selected.toLong())

    fun move(by: Int): ForecastChartWindow {
        val next = (start + by).coerceIn(0, lastStart)
        return copy(start = next, selected = selected.coerceIn(next, next + visibleCount - 1))
    }
}

internal fun FinanceUiState.chartWindow(visibleCount: Int): ForecastChartWindow? {
    val forecast = snapshot?.forecast ?: return null
    val first = YearMonth.from(forecast.fromInclusive)
    val total = forecast.months.size
    val visible = visibleCount.coerceIn(1, total)
    val selected = (month?.let { first.until(it, ChronoUnit.MONTHS) } ?: 0L)
        .coerceIn(0, (total - 1).toLong()).toInt()
    val start = (chartStartMonth?.let { first.until(it, ChronoUnit.MONTHS) } ?: 0L)
        .coerceIn((selected - visible + 1).coerceAtLeast(0).toLong(), minOf(selected, total - visible).toLong())
    return ForecastChartWindow(first, total, visible, start.toInt(), selected)
}

internal fun FinanceUiState.moveChartWindow(by: Int, visibleCount: Int): FinanceUiState {
    val window = chartWindow(visibleCount)?.move(by) ?: return this
    return copy(month = window.selectedMonth, chartStartMonth = window.startMonth)
}
