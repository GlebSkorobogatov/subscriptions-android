package com.glebskorobogatov.subscriptiontracker.domain.subscription

import com.glebskorobogatov.subscriptiontracker.domain.model.Frequency
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import java.time.DateTimeException
import java.time.LocalDate

/** Inclusive bounds for a newly chosen payment date. A manual payment has no interval limit. */
fun paymentDateRange(today: LocalDate, frequency: Frequency?): ClosedRange<LocalDate> {
    val last = try {
        when (frequency?.unit) {
            FrequencyUnit.DAY -> today.plusDays(frequency.count.toLong())
            FrequencyUnit.WEEK -> today.plusWeeks(frequency.count.toLong())
            FrequencyUnit.MONTH -> today.plusMonths(frequency.count.toLong())
            FrequencyUnit.YEAR -> today.plusYears(frequency.count.toLong())
            null -> LocalDate.MAX
        }
    } catch (_: DateTimeException) {
        // A positive interval can only exceed the upper boundary of LocalDate.
        LocalDate.MAX
    }
    return today..last
}
