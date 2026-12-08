package com.glebskorobogatov.subscriptiontracker.data.mapping

import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.domain.calendar.RenewalAnchor
import com.glebskorobogatov.subscriptiontracker.domain.model.*
import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import java.time.Instant
import java.util.UUID

fun SubscriptionEntity.toDomain() = SubscriptionRecord(SubscriptionId(id), name, RubPrice(priceMinor),
    paymentSchedule(),
    accountLabel, SubscriptionAppearance(catalogLogoId, logoAssetId?.toString()), state,
    currentPeriodStartOverride?.let { PeriodStart(it, requireNotNull(currentPeriodEnd)) },
    cancelledAccessEndExclusive, frozenCancelledPeriodStart, archivedAt)

fun SubscriptionRecord.toEntity(createdAt: Instant, updatedAt: Instant = createdAt): SubscriptionEntity {
    val recurring = schedule as? RecurringSchedule
    val manualDate = (schedule as? ManualPaymentSchedule)?.date
    val anchor = recurring?.anchor ?: RenewalAnchor.from(requireNotNull(manualDate))
    // V5 interval columns are non-null. They are unused when manualPaymentDate is present.
    return SubscriptionEntity(
        id.value, name, accountLabel, price.amountMinor, recurring?.frequency?.unit ?: FrequencyUnit.DAY,
        recurring?.frequency?.count ?: 1, state,
        anchor.yearMonth.year, anchor.yearMonth.monthValue, anchor.day,
        periodStart?.start, periodStart?.due, cancelledAccessEndExclusive, frozenCancelledPeriodStart,
        appearance.logoAssetId?.let(UUID::fromString), appearance.catalogLogoId, createdAt, updatedAt, archivedAt,
        manualPaymentDate = manualDate,
    )
}

fun SubscriptionEntity.withDomain(s: SubscriptionRecord, changedAt: Instant): SubscriptionEntity {
    require(id == s.id.value)
    return s.toEntity(createdAt, changedAt)
}
