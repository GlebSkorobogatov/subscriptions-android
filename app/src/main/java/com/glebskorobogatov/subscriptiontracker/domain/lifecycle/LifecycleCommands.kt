package com.glebskorobogatov.subscriptiontracker.domain.lifecycle

import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import java.time.LocalDate

sealed interface LifecycleCommand {
    data class Cancel(val reviewed: CancellationReview? = null) : LifecycleCommand
    data object Archive : LifecycleCommand
    data class Reactivate(val price: RubPrice, val schedule: ScheduleEdit) : LifecycleCommand
}

/** Confirmation records what the screen showed. The schedule remains the source of the date. */
data class CancellationReview(val endExclusive: LocalDate?)
