package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal val CalendarPickerYears = 1900..2100

private val defaultPickerDates = LocalDate.of(CalendarPickerYears.first, 1, 1)..
    LocalDate.of(CalendarPickerYears.last, 12, 31)

/** Payment ranges can extend past the old picker; wheel labels have room for four-digit years. */
internal fun calendarPickerDates(allowed: ClosedRange<LocalDate>?): ClosedRange<LocalDate> =
    allowed?.let { maxOf(it.start, LocalDate.of(1, 1, 1))..minOf(it.endInclusive, LocalDate.of(9999, 12, 31)) }
        ?: defaultPickerDates

internal fun LocalDate.coerceInCalendarPickerYears(): LocalDate =
    coerceIn(defaultPickerDates)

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
    allowedDates: ClosedRange<LocalDate>? = null,
    animateCorrection: Boolean = false,
    errorModifier: Modifier = Modifier,
) {
    val heading = stringResource(label)
    val focus = LocalFocusManager.current
    val pickerDates = calendarPickerDates(allowedDates)
    val inRange = value == null || value in pickerDates
    var editingLegacy by rememberSaveable { mutableStateOf(false) }
    var wheelsMoving by remember { mutableStateOf(false) }
    val canChoose = enabled && !pickerDates.isEmpty() && (inRange || editingLegacy)
    val wheelFallback = if (pickerDates.isEmpty()) fallback else fallback.coerceIn(pickerDates)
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
        if (enabled && !pickerDates.isEmpty() && !inRange && !editingLegacy) {
            TrackerSecondaryButton(stringResource(R.string.date_change), {
                if (allowedDates != null) onChange(wheelFallback) else editingLegacy = true
            })
        }
        if (canChoose && (!optional || value != null)) {
            DisposableEffect(Unit) { onDispose { motionCallback(false) } }
            val onWheelMotion: (Boolean) -> Unit = {
                wheelsMoving = it
                motionCallback(it)
            }
            if (allowedDates == null) {
                DateWheels(value.takeIf { inRange }, wheelFallback, tag, onChange, onWheelMotion)
            } else {
                BoundedDateWheels(value.takeIf { inRange } ?: wheelFallback, pickerDates, tag,
                    onChange, onWheelMotion, animateCorrection)
            }
            if (value == null || !inRange) {
                TrackerSecondaryButton(stringResource(R.string.date_use_suggested), { onChange(wheelFallback) },
                    enabled = !wheelsMoving)
            }
        }
        if (optional && value == null && canChoose) {
            TrackerSecondaryButton(stringResource(R.string.date_set), { onChange(wheelFallback) },
                Modifier.testTag("${tag}_set"))
        }
        if ((inRange || editingLegacy) && (!optional || value != null)) {
            val description = stringResource(R.string.editor_pick_date_for, heading)
            TrackerSecondaryButton(
                stringResource(R.string.date_open_calendar),
                { focus.clearFocus(); onOpenCalendar() },
                Modifier.testTag(calendarTag).semantics { contentDescription = description },
                enabled = enabled && !pickerDates.isEmpty() && !wheelsMoving,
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

    DateWheelRow(tag,
        DateWheel(days, 1..daysInMonth, cyclic = true),
        DateWheel(months, 1..monthNames.size, cyclic = true),
        DateWheel(years, CalendarPickerYears),
    )
}

@Composable
private fun BoundedDateWheels(
    selected: LocalDate,
    allowed: ClosedRange<LocalDate>,
    tag: String,
    onSelected: (LocalDate) -> Unit,
    onMotion: (Boolean) -> Unit,
    animateCorrection: Boolean,
) {
    val yearsRange = allowed.start.year..allowed.endInclusive.year
    val monthsRange = allowed.monthsIn(selected.year)
    val daysRange = allowed.daysIn(selected.year, selected.monthValue)
    val years = remember(yearsRange) { LazyListState(selected.year - yearsRange.first) }
    val months = remember(monthsRange) { LazyListState(selected.monthValue - monthsRange.first) }
    val days = remember(daysRange) { LazyListState(selected.dayOfMonth - daysRange.first) }
    val onSelection by rememberUpdatedState(onSelected)
    val motion by rememberUpdatedState(onMotion)
    val animate = trackerMotionDuration() != 0
    val correctionProgress = remember { Animatable(1f) }
    var previousSelection by remember { mutableStateOf(selected) }
    var departingSelection by remember { mutableStateOf<LocalDate?>(null) }
    var lastEmitted by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(allowed, selected, years, months, days) {
        fun moving() = years.isScrollInProgress || months.isScrollInProgress || days.isScrollInProgress
        fun selection(): LocalDate {
            val year = (yearsRange.first + years.centeredIndex()).coerceIn(yearsRange)
            val month = (monthsRange.first + months.centeredIndex()).coerceIn(allowed.monthsIn(year))
            val day = (daysRange.first + days.centeredIndex()).coerceIn(allowed.daysIn(year, month))
            return LocalDate.of(year, month, day)
        }

        if (selected != lastEmitted) {
            val targets = listOf(years to (selected.year - yearsRange.first),
                months to (selected.monthValue - monthsRange.first), days to (selected.dayOfMonth - daysRange.first))
            val toCenter = targets.filter { (state, index) -> state.centeredIndex() != index || state.isScrollInProgress }
            val correction = animate && animateCorrection && selected != previousSelection
            if (correction || toCenter.isNotEmpty()) {
                motion(true)
                coroutineScope {
                    if (correction) launch {
                        correctionProgress.snapTo(0f)
                        departingSelection = previousSelection
                        try {
                            correctionProgress.animateTo(1f, tween(180))
                        } finally {
                            departingSelection = null
                        }
                    }
                    toCenter.forEach { (state, index) -> launch {
                        if (animate) state.animateScrollToItem(index) else state.scrollToItem(index)
                    } }
                }
            }
            lastEmitted = null
        }
        previousSelection = selected

        snapshotFlow { moving() to selection() }.collect { (scrolling, candidate) ->
            if (scrolling) {
                motion(true)
            } else {
                withFrameNanos { }
                if (!moving() && candidate == selection()) {
                    if (candidate != selected && candidate != lastEmitted) {
                        lastEmitted = candidate
                        onSelection(candidate)
                    }
                    motion(false)
                }
            }
        }
    }

    DateWheelRow(tag, DateWheel(days, daysRange), DateWheel(months, monthsRange), DateWheel(years, yearsRange)) {
        departingSelection?.let { DateWheelCorrection(it, if (selected > it) 1 else -1, correctionProgress.value) }
    }
}

private fun ClosedRange<LocalDate>.monthsIn(year: Int): IntRange =
    (if (year == start.year) start.monthValue else 1)..(if (year == endInclusive.year) endInclusive.monthValue else 12)

private fun ClosedRange<LocalDate>.daysIn(year: Int, month: Int): IntRange {
    val target = YearMonth.of(year, month)
    return (if (target == YearMonth.from(start)) start.dayOfMonth else 1)..
        (if (target == YearMonth.from(endInclusive)) endInclusive.dayOfMonth else target.lengthOfMonth())
}

private data class DateWheel(val state: LazyListState, val values: IntRange, val cyclic: Boolean = false) {
    val itemCount = if (cyclic) CyclicDateWheelItems else values.count()
    val movable = values.count() > 1
    fun valueAt(index: Int): Int = values.first + if (cyclic) index % values.count() else index.coerceIn(0, itemCount - 1)
    fun stepTarget(index: Int): Int? =
        if (cyclic) wrapCycleIndex(index, values.count()) else index.takeIf { it in 0 until itemCount }
}

private data class DateWheelCorrection(val date: LocalDate, val direction: Int, val fraction: Float) {
    fun label(outgoing: (LocalDate) -> String) = WheelLabelTransition(outgoing(date), direction, fraction)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateWheelRow(tag: String, days: DateWheel, months: DateWheel, years: DateWheel,
    correction: () -> DateWheelCorrection? = { null }) {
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
            days.state, days.itemCount, { days.valueAt(it).toString() },
            stringResource(R.string.date_day), "${tag}_day",
            sizes.day, sizes.row, sizes.row * 3, measurer, numberStyle, days.movable, days.movable, animateNumbers, tick,
            stepTarget = days::stepTarget,
            labelTransition = { correction()?.label { it.dayOfMonth.toString() } },
            bounded = !days.cyclic,
        )
        TrackerWheel(
            months.state, months.itemCount, { monthNames[months.valueAt(it) - 1] },
            stringResource(R.string.date_month), "${tag}_month",
            sizes.month, sizes.row, sizes.row * 3, measurer, monthStyle, months.movable, months.movable, animateNumbers, tick,
            stepTarget = months::stepTarget,
            labelTransition = { correction()?.label { monthNames[it.monthValue - 1] } },
            bounded = !months.cyclic,
        )
        TrackerWheel(
            years.state, years.itemCount, { years.valueAt(it).toString() },
            stringResource(R.string.date_year), "${tag}_year",
            sizes.year, sizes.row, sizes.row * 3, measurer, numberStyle, years.movable, years.movable, animateNumbers, tick,
            labelTransition = { correction()?.label { it.year.toString() } },
            bounded = true,
        )
    }
}

private data class DateWheelSizes(val day: Dp, val month: Dp, val year: Dp, val row: Dp)

private fun cycleIndex(value: Int, count: Int) = CyclicDateWheelItems / 2 / count * count + value

private fun wrapCycleIndex(index: Int, count: Int) =
    if (index in 0 until CyclicDateWheelItems) index else cycleIndex(Math.floorMod(index, count), count)
