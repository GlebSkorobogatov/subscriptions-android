package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** Selects a date via the same increment/decrement actions Android exposes to accessibility services. */
internal fun SemanticsNodeInteractionsProvider.selectWheelDate(tag: String, date: LocalDate) {
    fun step(unit: String, delta: Int) {
        if (delta == 0) return
        val wheel = onNodeWithTag("${tag}_$unit").performScrollTo()
        repeat(abs(delta)) {
            wheel.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
                check(scroll(0f, delta.compareTo(0).toFloat()))
            }
        }
    }
    fun value(unit: String) = onNodeWithTag("${tag}_$unit").fetchSemanticsNode()
        .config[SemanticsProperties.StateDescription]
    step("year", date.year - value("year").toInt())
    val monthName = value("month")
    val currentMonth = Month.values().single {
        it.getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("ru")).equals(monthName, ignoreCase = true)
    }
    val monthDelta = Math.floorMod(date.monthValue - currentMonth.value + 6, 12) - 6
    step("month", monthDelta)
    val dayDelta = Math.floorMod(date.dayOfMonth - value("day").toInt() + date.lengthOfMonth() / 2, date.lengthOfMonth()) -
        date.lengthOfMonth() / 2
    step("day", dayDelta)
    onNodeWithTag(tag).performScrollTo().assertTextContains(date.formatCalendarDate())
}
