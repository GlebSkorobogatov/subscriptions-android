package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.domain.forecast.MonthlyForecast
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import java.time.YearMonth
import org.junit.Rule
import org.junit.Test

class HorizontalChartBringIntoViewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chartHasNoHorizontalScrollActionAndExposesWindowArrows() {
        val months = (1..12).associate { month ->
            val key = YearMonth.of(2027, month)
            key to MonthlyForecast(key, emptyList(), 0L)
        }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                TrackerTheme {
                    Box(Modifier.width(300.dp)) { MonthlyForecastChart(months, ForecastChartWindow(months.keys.first(), 12, 6, 0, 0), {}) {} }
                }
            }
        }
        val first = compose.onNodeWithTag("finance_month_2027-01").assertIsDisplayed()
        compose.onNodeWithTag("finance_month_chart")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performTouchInput { swipeLeft() }
        first.assertIsDisplayed()
        compose.onNodeWithTag("finance_chart_previous").assertContentDescriptionEquals("На месяц назад")
        compose.onNodeWithTag("finance_chart_next").assertContentDescriptionEquals("На месяц вперёд")
    }
}
