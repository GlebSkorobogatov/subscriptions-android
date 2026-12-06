package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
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

    private fun show(initial: LocalDate, motion: Boolean = true, showInitialWheels: Boolean = true) {
        compose.setContent {
            var date by remember { mutableStateOf<LocalDate?>(initial) }
            TrackerTheme {
                ProvideTrackerMotion(motion) {
                    Box(Modifier.fillMaxSize().padding(12.dp)) {
                        TrackerDateField(date, initial, R.string.editor_date, "test_date", "test_calendar", true,
                            onChange = { date = it }, onOpenCalendar = {}, onMotion = {})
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
