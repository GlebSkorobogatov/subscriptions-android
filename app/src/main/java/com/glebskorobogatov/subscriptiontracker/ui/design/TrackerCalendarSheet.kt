package com.glebskorobogatov.subscriptiontracker.ui.design

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("AppBundleLocaleChanges")
@Composable
internal fun TrackerCalendarSheet(
    date: LocalDate?,
    fallback: LocalDate,
    onDismiss: () -> Unit,
    allowedDates: ClosedRange<LocalDate>? = null,
    onConfirm: (LocalDate) -> Unit,
) {
    // The sheet window replaces context and configuration locals. Apply Russian inside that content,
    // after the window locals, so Material strings and the date model both follow the app language.
    // The process and device locales stay unchanged. Russian resources are already in the base module.
    val base = LocalContext.current
    val current = LocalConfiguration.current
    val locale = Locale.forLanguageTag("ru")
    fun russianConfiguration() = Configuration(current).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    val russian = remember(base, current.fontScale, current.densityDpi, current.orientation, current.uiMode) {
        base.createConfigurationContext(russianConfiguration())
    }
    val configuration = remember(current.fontScale, current.densityDpi, current.orientation, current.uiMode) {
        russianConfiguration()
    }
    val colors = TrackerDesign.colors
    val pickerDates = calendarPickerDates(allowedDates)
    if (pickerDates.isEmpty()) return
    val initialDate = (date ?: fallback).takeIf { it in pickerDates } ?: fallback.coerceIn(pickerDates)
    val dateYears = pickerDates.start.year..pickerDates.endInclusive.year
    val selectable = remember(pickerDates) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = dateFromCalendarUtc(utcTimeMillis) in pickerDates
            override fun isSelectableYear(year: Int) = year in dateYears
        }
    }
    var pickerState by remember { mutableStateOf<DatePickerState?>(null) }
    TrackerBottomSheet(onDismiss, Modifier.testTag("editor_date_sheet"), skipPartiallyExpanded = true, bodyHorizontalPadding = 0.dp, footer = {
        TrackerPrimaryButton(stringResource(R.string.editor_choose), {
            pickerState?.selectedDateMillis?.let(::dateFromCalendarUtc)?.takeIf { it in pickerDates }?.let {
                onConfirm(it)
                onDismiss()
            }
        }, Modifier.fillMaxWidth().testTag("editor_date_confirm"),
            enabled = pickerState?.selectedDateMillis?.let(::dateFromCalendarUtc)?.let { it in pickerDates } == true)
    }) {
        CompositionLocalProvider(
            LocalContext provides russian,
            LocalResources provides russian.resources,
            LocalConfiguration provides configuration,
        ) {
            val dateState = key(pickerDates) {
                rememberDatePickerState(
                    initialSelectedDateMillis = initialDate.calendarUtcMillis(),
                    initialDisplayedMonthMillis = initialDate.calendarUtcMillis(),
                    yearRange = dateYears,
                    selectableDates = selectable,
                )
            }
            val currentSelection = dateState.selectedDateMillis?.let(::dateFromCalendarUtc)
            SideEffect { pickerState = dateState }
            Text(stringResource(R.string.editor_pick_date), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = TrackerDimensions.modalPadding).semantics { heading() })
            CalendarPickerWidth { headlinePadding ->
                DatePicker(
                    state = dateState,
                    title = null,
                    showModeToggle = false,
                    headline = {
                        currentSelection?.let {
                            Text(it.formatCalendarDate(), Modifier.padding(horizontal = headlinePadding, vertical = 8.dp),
                                style = MaterialTheme.typography.headlineSmall)
                        }
                    },
                    colors = DatePickerDefaults.colors(
                        containerColor = colors.surfaceRaised,
                        titleContentColor = colors.textPrimary,
                        headlineContentColor = colors.textPrimary,
                        weekdayContentColor = colors.textSecondary,
                        subheadContentColor = colors.textSecondary,
                        navigationContentColor = colors.textPrimary,
                        yearContentColor = colors.textPrimary,
                        disabledYearContentColor = colors.textSecondary,
                        currentYearContentColor = colors.textPrimary,
                        selectedYearContentColor = colors.primaryButtonText,
                        disabledSelectedYearContentColor = colors.textSecondary,
                        selectedYearContainerColor = colors.primaryButtonBg,
                        disabledSelectedYearContainerColor = colors.surfaceSubtle,
                        dayContentColor = colors.textPrimary,
                        disabledDayContentColor = colors.textSecondary,
                        selectedDayContentColor = colors.primaryButtonText,
                        disabledSelectedDayContentColor = colors.textSecondary,
                        selectedDayContainerColor = colors.primaryButtonBg,
                        disabledSelectedDayContainerColor = colors.surfaceSubtle,
                        todayContentColor = colors.textPrimary,
                        todayDateBorderColor = colors.textSecondary,
                        dayInSelectionRangeContentColor = colors.textPrimary,
                        dayInSelectionRangeContainerColor = colors.surfaceSubtle,
                        dividerColor = colors.divider,
                    ),
                )
            }
        }
    }
}

private const val CalendarWeekSize = 7
private val MaterialCalendarWidth = 360.dp
private val MaterialCalendarSideInset = 12.dp
private val MaterialCalendarDayWidth = 40.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarPickerWidth(content: @Composable (headlinePadding: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padding = ((maxWidth - MaterialCalendarWidth) / 2).coerceIn(0.dp, TrackerDimensions.modalPadding)
        val density = LocalDensity.current
        val available = with(density) { maxWidth.roundToPx() - 2 * padding.roundToPx() }
        // Material keeps seven cells at least 40 dp wide and adds 12 dp at each edge.
        // Reduce the outer spacing first, then fit the cell allocation on compact windows.
        val minimum = with(density) {
            CalendarWeekSize * MaterialCalendarDayWidth.roundToPx() + 2 * MaterialCalendarSideInset.roundToPx()
        }
        val pickerDensity = if (available < minimum) {
            // Reserve room for independently rounded cells and insets at the reduced density.
            val scale = (available - CalendarWeekSize).coerceAtLeast(1).toFloat() / minimum
            Density(density.density * scale, density.fontScale)
        } else density
        val daySize = with(pickerDensity) {
            ((available - 2 * MaterialCalendarSideInset.roundToPx()) / CalendarWeekSize).toDp()
                .coerceIn(MaterialCalendarDayWidth, TrackerDimensions.minimumTouchTarget)
        }
        Box(Modifier.padding(horizontal = padding)) {
            CompositionLocalProvider(
                LocalDensity provides pickerDensity,
                LocalMinimumInteractiveComponentSize provides daySize,
            ) {
                content(TrackerDimensions.modalPadding * 2 - padding)
            }
        }
    }
}

// Material DatePicker represents a calendar day as UTC milliseconds, regardless of the device zone.
private const val MillisPerDay = 86_400_000L

private fun LocalDate.calendarUtcMillis(): Long = toEpochDay() * MillisPerDay

private fun dateFromCalendarUtc(millis: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(millis, MillisPerDay))
