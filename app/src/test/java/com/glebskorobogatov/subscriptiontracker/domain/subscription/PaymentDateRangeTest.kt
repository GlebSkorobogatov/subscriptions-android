package com.glebskorobogatov.subscriptiontracker.domain.subscription

import com.glebskorobogatov.subscriptiontracker.domain.model.Frequency
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.domain.model.SubscriptionId
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PaymentDateRangeTest {
    private val domain = SubscriptionDomain()
    private val month = Frequency(FrequencyUnit.MONTH, 1)
    private val today = LocalDate.of(2027, 1, 31)

    @Test fun regularLimitsUseInclusiveCalendarArithmetic() {
        val cases = listOf(
            Frequency(FrequencyUnit.WEEK, 1) to LocalDate.of(2027, 2, 7),
            month to LocalDate.of(2027, 2, 28),
            Frequency(FrequencyUnit.MONTH, 3) to LocalDate.of(2027, 4, 30),
            Frequency(FrequencyUnit.YEAR, 1) to LocalDate.of(2028, 1, 31),
            Frequency(FrequencyUnit.DAY, 30) to LocalDate.of(2027, 3, 2),
            Frequency(FrequencyUnit.WEEK, 2) to LocalDate.of(2027, 2, 14),
            Frequency(FrequencyUnit.MONTH, 2) to LocalDate.of(2027, 3, 31),
            Frequency(FrequencyUnit.YEAR, 2) to LocalDate.of(2029, 1, 31),
        )
        for ((frequency, last) in cases) {
            val allowed = paymentDateRange(today, frequency)
            assertEquals(today, allowed.start)
            assertEquals(last, allowed.endInclusive)
            assertTrue(today in allowed)
            assertTrue(last in allowed)
            assertFalse(today.minusDays(1) in allowed)
            assertFalse(last.plusDays(1) in allowed)
        }
    }

    @Test fun leapAndDecemberBoundsUseLocalDateWithoutWrapping() {
        val leap = LocalDate.of(2028, 2, 29)
        assertEquals(leap, paymentDateRange(LocalDate.of(2028, 1, 31), month).endInclusive)
        assertEquals(LocalDate.of(2029, 2, 28), paymentDateRange(leap, Frequency(FrequencyUnit.YEAR, 1)).endInclusive)
        val december = LocalDate.of(2026, 12, 31)
        assertEquals(LocalDate.of(2027, 1, 7), paymentDateRange(december, Frequency(FrequencyUnit.WEEK, 1)).endInclusive)
        assertEquals(LocalDate.MAX, paymentDateRange(LocalDate.MAX, month).endInclusive)
    }

    @Test fun createEditAndReactivateAllEnforceTheSameBounds() {
        val last = paymentDateRange(today, month).endInclusive
        val active = create(last, month)
        val archived = domain.archive(active, today, confirmed = true)
        assertEquals(last, domain.period(active, today).due)
        for (invalid in listOf(today.minusDays(1), last.plusDays(1))) {
            val edit = ScheduleEdit(invalid, month)
            assertThrows(IllegalArgumentException::class.java) { create(invalid, month) }
            assertThrows(IllegalArgumentException::class.java) { domain.edit(active, today, scheduleEdit = edit) }
            assertThrows(IllegalArgumentException::class.java) { domain.reactivate(archived, active.price, edit, today) }
        }
    }

    @Test fun manualScheduleHasOnlyItsKnownPaymentAndNoRegularProgress() {
        val date = today.plusYears(3)
        val record = create(date, null)
        assertEquals(ManualPaymentSchedule(date), record.schedule)
        assertEquals(date, domain.period(record, today).due)
        assertNull(domain.period(record, today).remainingFraction)
        assertEquals(0L, domain.period(record, date).remainingDays)
        assertNull(domain.period(record, date.plusDays(1)).due)
        assertEquals(record.schedule, domain.edit(record, date.plusDays(1), name = "Переименовано").schedule)
        assertThrows(IllegalArgumentException::class.java) { create(today.minusDays(1), null) }
        assertThrows(IllegalArgumentException::class.java) {
            domain.edit(record, today, scheduleEdit = ScheduleEdit(date, null, date.dayOfMonth))
        }
    }

    @Test fun legacyFutureDateSurvivesUnrelatedEditUntilOwnerChangesSchedule() {
        val legacy = create(today.plusYears(1), month, authoredToday = today.plusYears(1))
        assertEquals(legacy.schedule, domain.edit(legacy, today, price = RubPrice(200)).schedule)
        val repaired = domain.edit(legacy, today, scheduleEdit = ScheduleEdit(today.plusDays(7), month))
        assertEquals(legacy.id, repaired.id)
        assertEquals(today.plusDays(7), domain.period(repaired, today).due)
    }

    private fun create(date: LocalDate, frequency: Frequency?, authoredToday: LocalDate = today) =
        domain.create(SubscriptionId.random(), "Тест", RubPrice(100), ScheduleEdit(date, frequency), authoredToday)
}
