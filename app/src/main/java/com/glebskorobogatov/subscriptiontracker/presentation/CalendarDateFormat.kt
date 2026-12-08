package com.glebskorobogatov.subscriptiontracker.presentation

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val calendarDateFormat = DateTimeFormatter.ofPattern("dd.MM.uu", Locale.ROOT)

internal fun LocalDate.formatCalendarDate(): String = format(calendarDateFormat)
