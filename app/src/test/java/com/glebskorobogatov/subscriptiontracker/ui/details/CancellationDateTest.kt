package com.glebskorobogatov.subscriptiontracker.ui.details

import java.time.LocalDate
import java.time.format.DateTimeParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CancellationDateTest {
    @Test fun compactInputRoundTripsLeapDayAndDatePickedFromCalendar() {
        val leapDay = LocalDate.of(2028, 2, 29)
        assertEquals("29.02.28", leapDay.cancellationDateInput())
        assertEquals(leapDay, parseCancellationDate(leapDay.cancellationDateInput()))
    }

    @Test fun existingFullYearDraftsAndDatesOutsideCompactCenturyStayExact() {
        for (year in listOf(1999, 2027, 2100)) {
            val date = LocalDate.of(year, 12, 31)
            assertEquals(date, parseCancellationDate(date.toString()))
            assertEquals(date, parseCancellationDate(date.cancellationDateInput()))
        }
        assertEquals("31.12.00", LocalDate.of(2100, 12, 31).compactDetailsDate())
    }

    @Test fun invalidCompactDatesAreNotSilentlyCorrected() {
        for (value in listOf("29.02.27", "31.04.28", "01.13.28", "01.04.2028")) {
            assertThrows(DateTimeParseException::class.java) { parseCancellationDate(value) }
        }
    }
}
