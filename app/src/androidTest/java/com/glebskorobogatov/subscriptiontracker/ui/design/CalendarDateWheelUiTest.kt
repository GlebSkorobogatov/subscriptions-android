package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CalendarDateWheelUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun leapDayClampsOnYearChangeAndMonthAndDayDoNotCarry() {
        show(LocalDate.of(2028, 1, 31))
        assertDate(2028, 1, 31)
        step("month", 1)
        assertDate(2028, 2, 29)
        step("year", 1)
        assertDate(2029, 2, 28)
        step("day", 1)
        assertDate(2029, 2, 1)
        step("month", -1)
        step("month", -1)
        assertDate(2029, 12, 1)
        step("month", 1)
        assertDate(2029, 1, 1)
        assertCentered("day", "1")
        assertCentered("month", "Январь")
        assertCentered("year", "2029")
    }

    @Test fun yearStopsAtContractBoundaryWhileDayAndMonthStillRespondWithoutMotion() {
        show(LocalDate.of(2100, 3, 31), motion = false)
        wheel("year").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertFalse(scroll(0f, 1f))
        }
        assertDate(2100, 3, 31)
        step("month", 1)
        assertDate(2100, 4, 30)
        step("year", -1)
        assertDate(2099, 4, 30)
        assertCentered("day", "30")
        assertCentered("month", "Апрель")
        assertCentered("year", "2099")
        wheel("day").performTouchInput {
            swipe(center + Offset(0f, height * .32f), center - Offset(0f, height * .32f), durationMillis = 320)
        }
        val selected = wheelValue("day")
        assertTrue("Dragging still changes the day with decorative animations off", selected != "30")
        assertCentered("day", selected)
        assertDate(2099, 4, selected.toInt())
    }

    @Test fun firstYearKeepsTheDayAndMonthEditableAtItsLowerBoundary() {
        show(LocalDate.of(1900, 1, 31))
        wheel("year").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertFalse(scroll(0f, -1f))
        }
        assertDate(1900, 1, 31)
        step("month", 1)
        assertDate(1900, 2, 28)
        assertCentered("year", "1900")
        step("year", 1)
        assertDate(1901, 2, 28)
    }

    @Test fun legacyOutOfRangeDateRequiresAnExplicitChange() {
        show(LocalDate.of(2200, 3, 31), showInitialWheels = false)
        wheel("year").assertDoesNotExist()
        assertDate(2200, 3, 31)
        compose.onNodeWithText("Изменить дату").performClick()
        wheel("year").assertIsDisplayed()
        assertDate(2200, 3, 31)
        compose.onNodeWithText("Использовать предложенную дату").performClick()
        assertDate(2100, 12, 31)
    }

    @Test fun dragMovesUnderFingerAndTouchInterruptsInertiaBeforeReverseGesture() {
        show(LocalDate.of(2028, 1, 20))
        val day = wheel("day")
        val startingCenter = itemCenter("day", "20")
        compose.mainClock.autoAdvance = false
        try {
            day.performTouchInput {
                down(center)
                moveBy(Offset(0f, -height / 5f), delayMillis = 24)
            }
            compose.mainClock.advanceTimeByFrame()
            assertTrue(itemCenter("day", "20") < startingCenter - 2f)
            day.performTouchInput {
                moveBy(Offset(0f, -height / 7f), delayMillis = 16)
                moveBy(Offset(0f, -height / 7f), delayMillis = 16)
                up()
            }
            compose.mainClock.advanceTimeByFrame()
            val released = wheelValue("day")
            compose.mainClock.advanceTimeBy(130)
            assertTrue("Inertia crosses a row after the finger is released", released != wheelValue("day"))
            day.performTouchInput { down(center) }
            compose.mainClock.advanceTimeByFrame()
            val stopped = wheelValue("day")
            compose.mainClock.advanceTimeBy(100)
            assertEquals(stopped, wheelValue("day"))
            day.performTouchInput {
                moveBy(Offset(0f, height * .27f), delayMillis = 100)
                up()
                advanceEventTime(32)
                swipe(center, center - Offset(0f, height * .4f), durationMillis = 90)
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        val chosen = wheelValue("day")
        assertCentered("day", chosen)
        assertDate(2028, 1, chosen.toInt())
        assertCentered("month", "Январь")
        assertCentered("year", "2028")
    }

    @Test fun boundedWeekCannotWrapAndKeepsSingleMonthFixedAcrossDecemberJanuary() {
        val today = LocalDate.of(2026, 12, 28)
        show(today, allowed = today..today.plusWeeks(1))
        wheel("month").assertIsNotEnabled()
        wheel("day").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertFalse(scroll(0f, -1f))
        }
        step("day", 1)
        assertDate(2026, 12, 29)
        step("year", 1)
        assertDate(2027, 1, 4)
        assertCentered("month", "Январь")
        assertCentered("day", "4")
        wheel("month").assertIsNotEnabled()
        wheel("day").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertFalse(scroll(0f, 1f))
        }
        step("day", -1)
        assertDate(2027, 1, 3)
    }

    @Test fun boundedMonthKeepsYearFixedAndClampsToLeapDay() {
        val today = LocalDate.of(2028, 1, 31)
        show(today, allowed = today..today.plusMonths(1))
        wheel("year").assertIsNotEnabled()
        wheel("day").assertIsNotEnabled()
        step("month", 1)
        assertDate(2028, 2, 29)
        assertCentered("day", "29")
        assertCentered("month", "Февраль")
        wheel("month").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertFalse(scroll(0f, 1f))
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun materialCalendarDisablesDatesOutsideTheSameWindowAndCancelKeepsWheelDate() {
        val today = LocalDate.of(2027, 1, 15)
        val allowed = today..today.plusWeeks(1)
        compose.setContent {
            var date by remember { mutableStateOf<LocalDate?>(today) }
            var calendar by remember { mutableStateOf(false) }
            TrackerTheme {
                TrackerDateField(date, today, R.string.editor_date, "test_date", "test_calendar", true,
                    onChange = { date = it }, onOpenCalendar = { calendar = true }, onMotion = {}, allowedDates = allowed)
                if (calendar) TrackerCalendarSheet(date, today, { calendar = false }, allowedDates = allowed) {
                    date = it
                }
            }
        }
        val formatter = DatePickerDefaults.dateFormatter()
        val russian = Locale.forLanguageTag("ru")
        fun calendarDay(number: Int): SemanticsNodeInteraction {
            val date = today.withDayOfMonth(number)
            val millis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val label = requireNotNull(formatter.formatDate(millis, russian, forContentDescription = true))
            return compose.onNode(SemanticsMatcher("calendar cell for $date") { node ->
                // Material3 may prefix today's qualifier and keeps adjacent months composed.
                node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith(label) }
            })
        }
        compose.onNodeWithTag("test_calendar").performClick()
        compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed()
        calendarDay(14).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        calendarDay(23).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        calendarDay(22).performScrollTo().assertIsEnabled().performClick()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
        assertDate(2027, 1, 15)
        compose.onNodeWithTag("test_calendar").performClick()
        calendarDay(22).performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("editor_date_confirm").performClick()
        assertDate(2027, 1, 22)
        assertCentered("day", "22")
    }

    private fun show(initial: LocalDate, motion: Boolean = true, showInitialWheels: Boolean = true,
        allowed: ClosedRange<LocalDate>? = null) {
        compose.setContent {
            var date by remember { mutableStateOf<LocalDate?>(initial) }
            TrackerTheme {
                ProvideTrackerMotion(motion) {
                    Box(Modifier.fillMaxSize().padding(12.dp)) {
                        TrackerDateField(date, initial, R.string.editor_date, "test_date", "test_calendar", true,
                            onChange = { date = it }, onOpenCalendar = {}, onMotion = {}, allowedDates = allowed)
                    }
                }
            }
        }
        if (showInitialWheels) {
            wheel("day").assertIsDisplayed()
            wheel("month").assertIsDisplayed()
            wheel("year").assertIsDisplayed()
        }
    }

    private fun assertDate(year: Int, month: Int, day: Int) {
        val formatted = LocalDate.of(year, month, day).formatCalendarDate()
        compose.waitUntil(5_000) {
            compose.onNodeWithTag("test_date").fetchSemanticsNode().config[SemanticsProperties.Text]
                .single().text == formatted
        }
        compose.onNodeWithTag("test_date").assertTextContains(formatted)
    }

    private fun step(unit: String, direction: Int) {
        wheel(unit).performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, direction.toFloat())) }
    }

    private fun wheel(unit: String) = compose.onNodeWithTag("test_date_$unit")

    private fun wheelValue(unit: String) = wheel(unit).fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun itemCenter(unit: String, value: String): Float =
        compose.onNodeWithTag("test_date_${unit}_item_$value", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center.y

    private fun assertCentered(unit: String, value: String) {
        assertEquals(value, wheelValue(unit))
        val viewport = wheel(unit).fetchSemanticsNode().boundsInRoot
        assertTrue(abs(viewport.center.y - itemCenter(unit, value)) <= 2f)
    }
}
