package com.glebskorobogatov.subscriptiontracker.ui.settings

import com.glebskorobogatov.subscriptiontracker.data.settings.MinutesPerDay
import com.glebskorobogatov.subscriptiontracker.data.settings.reminderTimeAtMinute
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderClockTest {
    @Test fun everyClockControlProducesLegalTimeWithoutChangingTheOtherPair() {
        for (minute in 0 until MinutesPerDay) {
            val time = reminderTimeAtMinute(minute)
            for (digit in ReminderClockDigit.entries) for (direction in listOf(-1, 1)) {
                val result = changeReminderTimeDigit(time, digit, direction)
                assertTrue(result.hour in 0..23 && result.minute in 0..59)
                assertEquals(0, result.second)
                when (digit) {
                    ReminderClockDigit.HourTens, ReminderClockDigit.HourUnits -> assertEquals(time.minute, result.minute)
                    ReminderClockDigit.MinuteTens, ReminderClockDigit.MinuteUnits -> assertEquals(time.hour, result.hour)
                }
            }
        }
    }

    @Test fun digitWrapUsesTheTwentyFourHourLimits() {
        val late = LocalTime.of(23, 59)
        assertEquals(LocalTime.of(20, 59), changeReminderTimeDigit(late, ReminderClockDigit.HourUnits, 1))
        assertEquals(LocalTime.of(3, 59), changeReminderTimeDigit(late, ReminderClockDigit.HourTens, 1))
        assertEquals(LocalTime.of(23, 9), changeReminderTimeDigit(late, ReminderClockDigit.MinuteTens, 1))
        assertEquals(LocalTime.of(23, 50), changeReminderTimeDigit(late, ReminderClockDigit.MinuteUnits, 1))
        assertEquals(late, changeReminderTimeDigit(LocalTime.of(19, 59), ReminderClockDigit.HourTens, 1))
        assertEquals(LocalTime.of(0, 50), changeReminderTimeDigit(LocalTime.MIDNIGHT, ReminderClockDigit.MinuteTens, -1))
    }
}
