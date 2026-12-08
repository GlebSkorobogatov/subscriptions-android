package com.glebskorobogatov.subscriptiontracker.data.settings

import java.time.LocalTime

enum class Theme { SYSTEM, LIGHT, DARK }
enum class CostRankingPeriod { MONTH, YEAR }
internal val DefaultReminderTime: LocalTime = LocalTime.of(9, 0)
internal const val MinutesPerDay = 24 * 60

internal fun reminderTimeAtMinute(minute: Int): LocalTime {
    require(minute in 0 until MinutesPerDay)
    return LocalTime.of(minute / 60, minute % 60)
}

internal fun LocalTime.minuteOfDay(): Int = hour * 60 + minute

data class Settings(
    val theme: Theme = Theme.SYSTEM,
    // Keep the persisted v1 key; these are renewal offsets, not actual payment facts.
    val renewalOffsets: Set<Int> = setOf(3, 1),
    /** Missing preference reads as enabled. The settings version stays 1. */
    val animationsEnabled: Boolean = true,
    val version: Int = 1,
    val costRankingPeriod: CostRankingPeriod = CostRankingPeriod.MONTH,
    val reminderLocalTime: LocalTime = DefaultReminderTime,
) {
    init {
        require(renewalOffsets.all { it in setOf(7, 3, 1, 0) })
        require(version == 1)
        require(reminderLocalTime.second == 0 && reminderLocalTime.nano == 0)
    }
}
