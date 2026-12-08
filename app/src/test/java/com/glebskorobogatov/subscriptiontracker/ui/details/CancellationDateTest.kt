package com.glebskorobogatov.subscriptiontracker.ui.details

import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import com.glebskorobogatov.subscriptiontracker.domain.model.Frequency
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.domain.model.SubscriptionId
import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CancellationDateTest {
    private val domain = SubscriptionDomain()
    private fun create(due: LocalDate, frequency: Frequency? = null) = domain.create(
        SubscriptionId.random(), "Сервис", RubPrice(100), ScheduleEdit(due,frequency), due)

    @Test fun automaticMonthlyEndUsesAndFormatsLeapDay() {
        val leapDay = LocalDate.of(2028, 2, 29)
        val record = create(LocalDate.of(2028,1,31),Frequency(FrequencyUnit.MONTH,1))
        val cancelled = domain.cancel(record,leapDay.minusDays(2))
        assertEquals(leapDay,cancelled.cancelledAccessEndExclusive)
        assertEquals("29.02.28",cancelled.cancelledAccessEndExclusive?.formatCalendarDate())
    }

    @Test fun manualDatesOutsideCompactCenturyPersistExactlyAndDisplayCompactly() {
        for (year in listOf(1999, 2027, 2100)) {
            val date = LocalDate.of(year, 12, 31)
            val cancelled = domain.cancel(create(date),date.minusDays(7))
            assertEquals(date,cancelled.cancelledAccessEndExclusive)
            assertNull(domain.period(cancelled,date.minusDays(1)).remainingFraction)
        }
        assertEquals("31.12.00", LocalDate.of(2100, 12, 31).formatCalendarDate())
    }

    @Test fun expiredManualDateDoesNotInventCancellationEndOrRenewal() {
        val date = LocalDate.of(2027,12,31)
        val cancelled = domain.cancel(create(date),date.plusDays(1))
        assertEquals(SubscriptionState.CANCELLED,cancelled.state)
        assertNull(cancelled.cancelledAccessEndExclusive)
        assertNull(cancelled.frozenCancelledPeriodStart)
        assertNull(domain.period(cancelled,date.plusDays(1)).due)
    }
}
