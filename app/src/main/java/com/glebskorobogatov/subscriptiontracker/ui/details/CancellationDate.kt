package com.glebskorobogatov.subscriptiontracker.ui.details

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val LegacyCancellationDate = DateTimeFormatter.ofPattern("dd.MM.uu", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

/** Existing cancellation drafts used a compact 2000–2099 representation. */
internal fun parseCancellationDate(input: String): LocalDate {
    val value = input.trim()
    return if ('.' in value) LocalDate.parse(value, LegacyCancellationDate) else LocalDate.parse(value)
}
