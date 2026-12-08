package com.glebskorobogatov.subscriptiontracker.ui.design

import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarDateWheelTest {
    @Test fun clampsOnlyTheDayForShortMonthsAndCenturyLeapRules() {
        assertEquals(LocalDate.of(2027, 2, 28), calendarWheelDate(2027, 2, 31))
        assertEquals(LocalDate.of(2028, 2, 29), calendarWheelDate(2028, 2, 31))
        assertEquals(LocalDate.of(2029, 2, 28), calendarWheelDate(2029, 2, 29))
        assertEquals(LocalDate.of(2027, 4, 30), calendarWheelDate(2027, 4, 31))
        assertEquals(LocalDate.of(1900, 2, 28), calendarWheelDate(1900, 2, 29))
        assertEquals(LocalDate.of(2000, 2, 29), calendarWheelDate(2000, 2, 29))
        assertEquals(LocalDate.of(2100, 2, 28), calendarWheelDate(2100, 2, 29))
    }

    @Test fun displayFormattingKeepsCalendarDaysAndDoesNotDefineDraftStorage() {
        val date = LocalDate.of(2026, 12, 6)
        assertEquals("06.12.26", date.formatCalendarDate())
        assertEquals(date, readDraftDate("2026-12-06"))
        assertNull(readDraftDate("06.12.26"))
        assertNull(readDraftDate("2027-02-29"))
    }
}
