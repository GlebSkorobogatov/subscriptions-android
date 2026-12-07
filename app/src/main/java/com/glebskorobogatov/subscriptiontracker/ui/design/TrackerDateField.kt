package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

internal val CalendarPickerYears = 1900..2100

internal fun LocalDate.coerceInCalendarPickerYears(): LocalDate =
    coerceIn(LocalDate.of(CalendarPickerYears.first, 1, 1), LocalDate.of(CalendarPickerYears.last, 12, 31))

private const val CyclicDateWheelItems = 1_000_000
private val monthNames = Month.values().map {
    it.getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("ru"))
        .replaceFirstChar(Char::uppercase)
}

internal fun readDraftDate(value: String?): LocalDate? =
    value?.takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

internal fun calendarWheelDate(year: Int, month: Int, day: Int): LocalDate {
    val yearMonth = YearMonth.of(year, month)
    return yearMonth.atDay(day.coerceIn(1, yearMonth.lengthOfMonth()))
}

@Composable
internal fun TrackerDateField(
    value: LocalDate?,
    fallback: LocalDate,
    @StringRes label: Int,
    tag: String,
    calendarTag: String,
    enabled: Boolean,
    onChange: (LocalDate?) -> Unit,
    onOpenCalendar: () -> Unit,
    onMotion: (Boolean) -> Unit,
    optional: Boolean = false,
    error: String? = null,
    errorModifier: Modifier = Modifier,
) {
    val heading = stringResource(label)
    val focus = LocalFocusManager.current
    val inRange = value == null || value.year in CalendarPickerYears
    var editingLegacy by rememberSaveable { mutableStateOf(false) }
    var wheelsMoving by remember { mutableStateOf(false) }
    val canChoose = enabled && (inRange || editingLegacy)
    val wheelFallback = fallback.coerceInCalendarPickerYears()
    val motionCallback by rememberUpdatedState(onMotion)
    DisposableEffect(Unit) { onDispose { motionCallback(false) } }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        Text(
            value?.formatCalendarDate() ?: stringResource(R.string.date_unspecified),
            Modifier.testTag(tag).semantics {
                if (!enabled) disabled()
                if (error != null) this.error(error)
            },
            style = MaterialTheme.typography.titleMedium,
            color = if (value != null) TrackerDesign.colors.textPrimary else TrackerDesign.colors.textSecondary,
        )
        if (enabled && !inRange && !editingLegacy) {
            TrackerSecondaryButton(stringResource(R.string.date_change), { editingLegacy = true })
        }
        if (canChoose && (!optional || value != null)) {
            DateWheels(
                value.takeIf { inRange }, wheelFallback, tag, onChange,
                onMotion = {
                    wheelsMoving = it
                    motionCallback(it)
                },
            )
            if (value == null || !inRange) {
                TrackerSecondaryButton(stringResource(R.string.date_use_suggested), { onChange(wheelFallback) },
                    enabled = !wheelsMoving)
            }
        }
        if (optional && value == null && enabled) {
            TrackerSecondaryButton(stringResource(R.string.date_set), { onChange(wheelFallback) },
                Modifier.testTag("${tag}_set"))
        }
        if ((inRange || editingLegacy) && (!optional || value != null)) {
            val description = stringResource(R.string.editor_pick_date_for, heading)
            TrackerSecondaryButton(
                stringResource(R.string.date_open_calendar),
                { focus.clearFocus(); onOpenCalendar() },
                Modifier.testTag(calendarTag).semantics { contentDescription = description },
                enabled = enabled && !wheelsMoving,
            )
        }
        if (optional && value != null && enabled) {
            TrackerTextButton(stringResource(R.string.date_clear), { onChange(null) },
                Modifier.testTag("${tag}_clear"), enabled = !wheelsMoving)
        }
        error?.let {
            Text(it, color = TrackerDesign.colors.error, modifier = errorModifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateWheels(
    value: LocalDate?,
    fallback: LocalDate,
    tag: String,
    onSelected: (LocalDate) -> Unit,
    onMotion: (Boolean) -> Unit,
) {
    var lastEmitted by remember { mutableStateOf(value) }
    var resetDate by remember { mutableStateOf(value ?: fallback) }
    var settledDate by remember { mutableStateOf(resetDate) }
    val onSelection by rememberUpdatedState(onSelected)
    val motion by rememberUpdatedState(onMotion)

    LaunchedEffect(value) {
        if (value != lastEmitted) {
            resetDate = value ?: fallback
            settledDate = resetDate
            lastEmitted = value
        }
    }
    val daysInMonth = settledDate.lengthOfMonth()
    val days = remember(resetDate, daysInMonth) {
        LazyListState(cycleIndex(settledDate.dayOfMonth - 1, daysInMonth))
    }
    val months = remember(resetDate) { LazyListState(cycleIndex(resetDate.monthValue - 1, monthNames.size)) }
    val years = remember(resetDate) { LazyListState(resetDate.year - CalendarPickerYears.first) }
    LaunchedEffect(days, months, years) {
        fun moving() = days.isScrollInProgress || months.isScrollInProgress || years.isScrollInProgress
        fun selection() = calendarWheelDate(
            CalendarPickerYears.first + years.centeredIndex(),
            months.centeredIndex() % monthNames.size + 1,
            days.centeredIndex() % daysInMonth + 1,
        )
        snapshotFlow { moving() to selection() }.collect { (scrolling, candidate) ->
            if (scrolling) {
                motion(true)
            } else {
                // A fling can acquire the list immediately after the drag releases it.
                withFrameNanos { }
                if (!moving() && candidate == selection()) {
                    if (candidate != settledDate) {
                        settledDate = candidate
                        lastEmitted = candidate
                        onSelection(candidate)
                    }
                    motion(false)
                }
            }
        }
    }

    val numberStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp, lineHeight = 38.sp)
    val monthStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)
    val measurer = rememberTextMeasurer(cacheSize = 40)
    val density = LocalDensity.current
    val sizes = remember(measurer, numberStyle, monthStyle, density) {
        with(density) {
            val dayWidth = (1..31).maxOf { measurer.measure(it.toString(), numberStyle, maxLines = 1).size.width }
            val monthWidth = monthNames.maxOf { measurer.measure(it, monthStyle, maxLines = 1).size.width }
            val yearWidth = (0..9).maxOf { measurer.measure(it.toString().repeat(4), numberStyle, maxLines = 1).size.width }
            val numberHeight = measurer.measure("28", numberStyle, maxLines = 1).size.height
            val monthHeight = measurer.measure("Сентябрь", monthStyle, maxLines = 1).size.height
            DateWheelSizes(
                day = maxOf(64.dp, dayWidth.toDp() + 26.dp),
                month = monthWidth.toDp() + 26.dp,
                year = yearWidth.toDp() + 26.dp,
                row = maxOf(48.dp, maxOf(numberHeight, monthHeight).toDp() + 10.dp).roundToPx().toDp(),
            )
        }
    }
    val animateNumbers = trackerMotionDuration() != 0
    val tick = rememberWheelTick()
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TrackerWheel(
            days, CyclicDateWheelItems, { (it % daysInMonth + 1).toString() },
            stringResource(R.string.date_day), "${tag}_day",
            sizes.day, sizes.row, sizes.row * 3, measurer, numberStyle, true, true, animateNumbers, tick,
            stepTarget = { wrapCycleIndex(it, daysInMonth) },
        )
        TrackerWheel(
            months, CyclicDateWheelItems, { monthNames[it % monthNames.size] },
            stringResource(R.string.date_month), "${tag}_month",
            sizes.month, sizes.row, sizes.row * 3, measurer, monthStyle, true, true, animateNumbers, tick,
            stepTarget = { wrapCycleIndex(it, monthNames.size) },
        )
        TrackerWheel(
            years, CalendarPickerYears.count(), { (CalendarPickerYears.first + it).toString() },
            stringResource(R.string.date_year), "${tag}_year",
            sizes.year, sizes.row, sizes.row * 3, measurer, numberStyle, true, true, animateNumbers, tick,
        )
    }
}

private data class DateWheelSizes(val day: Dp, val month: Dp, val year: Dp, val row: Dp)

private fun cycleIndex(value: Int, count: Int) = CyclicDateWheelItems / 2 / count * count + value

private fun wrapCycleIndex(index: Int, count: Int) =
    if (index in 0 until CyclicDateWheelItems) index else cycleIndex(Math.floorMod(index, count), count)
