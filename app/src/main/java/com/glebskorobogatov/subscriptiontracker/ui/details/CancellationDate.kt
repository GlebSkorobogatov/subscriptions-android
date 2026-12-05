package com.glebskorobogatov.subscriptiontracker.ui.details

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val CompactDetailsDate = DateTimeFormatter.ofPattern("dd.MM.uu", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun LocalDate.compactDetailsDate(): String = format(CompactDetailsDate)

/** Keep the full year when shortening would change the date represented by the draft. */
internal fun LocalDate.cancellationDateInput(): String =
    if (year in 2000..2099) compactDetailsDate() else toString()

/** Accept the compact input and the original ISO format used by existing drafts. */
internal fun parseCancellationDate(input: String): LocalDate {
    val value = input.trim()
    return if ('.' in value) LocalDate.parse(value, CompactDetailsDate) else LocalDate.parse(value)
}
