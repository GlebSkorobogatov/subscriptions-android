package com.glebskorobogatov.subscriptiontracker.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.time.LocalTime
import kotlin.math.abs

private val clockGap = 4.dp
private val digitPadding = 12.dp
private val digitVerticalPadding = 10.dp

internal enum class ReminderClockDigit(val label: Int) {
    HourTens(R.string.settings_time_hour_tens),
    HourUnits(R.string.settings_time_hour_units),
    MinuteTens(R.string.settings_time_minute_tens),
    MinuteUnits(R.string.settings_time_minute_units);

    fun read(time: LocalTime): Int = when (this) {
        HourTens -> time.hour / 10
        HourUnits -> time.hour % 10
        MinuteTens -> time.minute / 10
        MinuteUnits -> time.minute % 10
    }
}

/** Each column wraps within its legal values. Moving to the 20s clamps the units to 3. */
internal fun changeReminderTimeDigit(time: LocalTime, digit: ReminderClockDigit, direction: Int): LocalTime {
    require(direction == -1 || direction == 1)
    fun step(count: Int) = Math.floorMod(digit.read(time) + direction, count)
    return when (digit) {
        ReminderClockDigit.HourTens -> time.withHour((step(3) * 10 + time.hour % 10).coerceAtMost(23))
        ReminderClockDigit.HourUnits -> time.withHour(time.hour / 10 * 10 + step(if (time.hour >= 20) 4 else 10))
        ReminderClockDigit.MinuteTens -> time.withMinute(step(6) * 10 + time.minute % 10)
        ReminderClockDigit.MinuteUnits -> time.withMinute(time.minute / 10 * 10 + step(10))
    }
}

@Composable
internal fun ReminderTimeRow(time: LocalTime, enabled: Boolean, onEdit: () -> Unit) {
    val title = stringResource(R.string.settings_notification_time)
    val subtitle = stringResource(R.string.settings_time_subtitle)
    val spokenTime = stringResource(R.string.settings_time, time.toString())
    val titleStyle = MaterialTheme.typography.titleSmall
    val captionStyle = MaterialTheme.typography.bodySmall
    val metrics = clockMetrics(editable = false)
    val spacing = TrackerDimensions.itemSpacing
    val iconSize = 24.dp
    val measurer = rememberTextMeasurer()
    val duration = trackerMotionDuration()

    Surface(
        Modifier.fillMaxWidth().heightIn(min = TrackerDimensions.minimumTouchTarget)
            .clip(TrackerShapes.card).clickable(enabled = enabled, role = Role.Button, onClick = onEdit)
            .semantics { stateDescription = spokenTime }.testTag("settings_time"),
        shape = TrackerShapes.card,
        color = TrackerDesign.colors.surfaceSubtle,
    ) {
        BoxWithConstraints(Modifier.padding(TrackerDimensions.contentSpacing)) {
            val labelSpace = maxWidth - metrics.totalWidth - iconSize - spacing * 2
            val labelWidth = with(LocalDensity.current) { labelSpace.roundToPx() }
            val sideBySide = labelWidth > 0 && listOf(title to titleStyle, subtitle to captionStyle).all { (text, style) ->
                val layout = measurer.measure(text, style, constraints = Constraints(maxWidth = labelWidth))
                layout.lineCount <= 2 && !layout.hasVisualOverflow
            }
            val label: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_clock), null, Modifier.size(iconSize), tint = TrackerDesign.colors.textSecondary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, Modifier.fillMaxWidth().testTag("settings_time_label"), style = titleStyle)
                        Text(subtitle, Modifier.fillMaxWidth().testTag("settings_time_subtitle"), color = TrackerDesign.colors.textSecondary, style = captionStyle)
                    }
                }
            }
            val clock: @Composable (Modifier, Boolean) -> Unit = { modifier, split ->
                ClockDigits(metrics, split, modifier.testTag("settings_time_value").clearAndSetSemantics {}) { digit ->
                    FlipDigit(digit.read(time), metrics.digitWidth, duration,
                        Modifier.testTag("settings_time_digit_${digit.ordinal}"))
                }
            }
            if (sideBySide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    label(Modifier.weight(1f))
                    clock(Modifier, false)
                }
            } else {
                val stackedClock = maxWidth < metrics.totalWidth
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
                    label(Modifier.fillMaxWidth())
                    clock(Modifier.align(Alignment.CenterHorizontally), stackedClock)
                }
            }
        }
    }
}

@Composable
internal fun ReminderTimeDialog(
    time: LocalTime,
    enabled: Boolean,
    onStep: (ReminderClockDigit, Int) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val title = stringResource(R.string.settings_notification_time)
    val spokenTime = stringResource(R.string.settings_time, time.toString())
    val scrollTitle = scrollDialogHeading()
    val duration = trackerMotionDuration()
    var flipDirection by remember { mutableIntStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("settings_time_dialog").semantics { paneTitle = title },
        shape = TrackerShapes.card,
        containerColor = TrackerDesign.colors.surfaceRaised,
        tonalElevation = 0.dp,
        title = if (scrollTitle) null else ({ TrackerDialogHeading(title) }),
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                if (scrollTitle) TrackerDialogHeading(title)
                Text(
                    stringResource(R.string.settings_time_subtitle),
                    Modifier.testTag("settings_time_draft").semantics {
                        stateDescription = spokenTime
                        liveRegion = LiveRegionMode.Polite
                    },
                    color = TrackerDesign.colors.textSecondary,
                )
                val metrics = clockMetrics(editable = true)
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ClockDigits(metrics, maxWidth < metrics.totalWidth) { digit ->
                        EditableDigit(digit, digit.read(time), metrics.digitWidth, duration, flipDirection, enabled) { direction ->
                            flipDirection = direction
                            onStep(digit, direction)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TrackerTextButton(stringResource(R.string.settings_time_cancel), onDismiss, Modifier.testTag("settings_time_cancel"))
        },
        confirmButton = {
            TrackerSecondaryButton(stringResource(R.string.settings_done), onConfirm,
                Modifier.testTag("settings_time_confirm"), enabled)
        },
    )
}

private data class ClockMetrics(val digitWidth: Dp, val colonWidth: Dp) {
    val totalWidth = digitWidth * 4 + colonWidth + clockGap * 4
}

@Composable
private fun clockMetrics(editable: Boolean): ClockMetrics {
    val measurer = rememberTextMeasurer(cacheSize = 11)
    val style = MaterialTheme.typography.displaySmall
    val digitWidth = with(LocalDensity.current) {
        (0..9).maxOf { measurer.measure(it.toString(), style, maxLines = 1).size.width }.toDp() + digitPadding
    }
    val colonWidth = with(LocalDensity.current) { measurer.measure(":", style, maxLines = 1).size.width.toDp() }
    return ClockMetrics(maxOf(digitWidth, if (editable) TrackerDimensions.minimumTouchTarget else 36.dp), colonWidth)
}

@Composable
private fun ClockDigits(
    metrics: ClockMetrics,
    split: Boolean,
    modifier: Modifier = Modifier,
    digit: @Composable (ReminderClockDigit) -> Unit,
) {
    val hours: @Composable RowScope.() -> Unit = {
        digit(ReminderClockDigit.HourTens)
        digit(ReminderClockDigit.HourUnits)
        Text(":", Modifier.width(metrics.colonWidth).clearAndSetSemantics {}, style = MaterialTheme.typography.displaySmall)
    }
    val minutes: @Composable RowScope.() -> Unit = {
        digit(ReminderClockDigit.MinuteTens)
        digit(ReminderClockDigit.MinuteUnits)
    }
    if (split) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(clockGap), verticalAlignment = Alignment.CenterVertically, content = hours)
            Row(horizontalArrangement = Arrangement.spacedBy(clockGap), verticalAlignment = Alignment.CenterVertically, content = minutes)
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(clockGap), verticalAlignment = Alignment.CenterVertically) {
            hours()
            minutes()
        }
    }
}

@Composable
private fun FlipDigit(value: Int, width: Dp, duration: Int, modifier: Modifier = Modifier, direction: Int = 1) {
    val colors = TrackerDesign.graphite
    Box(
        modifier.width(width).clip(TrackerShapes.logo).background(colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        val text: @Composable (Int) -> Unit = { digit ->
            Text(
                digit.toString(),
                Modifier.padding(vertical = digitVerticalPadding).clearAndSetSemantics {},
                style = MaterialTheme.typography.displaySmall,
                color = colors.onAccent,
                maxLines = 1,
            )
        }
        if (duration == 0) text(value) else AnimatedContent(
            targetState = value,
            transitionSpec = {
                slideInVertically(tween(duration)) { it * direction } togetherWith
                    slideOutVertically(tween(duration)) { -it * direction }
            },
            label = "Reminder clock digit",
        ) { text(it) }
        val seam = colors.onAccent.copy(alpha = 0.28f)
        Canvas(Modifier.matchParentSize()) {
            drawLine(seam, Offset(0f, center.y), Offset(size.width, center.y), strokeWidth = 1.dp.toPx())
        }
    }
}

@Composable
private fun EditableDigit(
    digit: ReminderClockDigit,
    value: Int,
    width: Dp,
    duration: Int,
    direction: Int,
    enabled: Boolean,
    onStep: (Int) -> Unit,
) {
    val latestStep by rememberUpdatedState(onStep)
    val name = stringResource(digit.label)
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        DigitArrow(digit, value, name, increasing = true, enabled = enabled, onClick = { onStep(1) })
        val swipe = if (enabled) Modifier.pointerInput(digit) {
            val threshold = 26.dp.toPx()
            var distance = 0f
            detectVerticalDragGestures(onDragStart = { distance = 0f }) { change, amount ->
                change.consume()
                distance += amount
                while (abs(distance) >= threshold) {
                    val direction = if (distance < 0f) 1 else -1
                    latestStep(direction)
                    distance += direction * threshold
                }
            }
        } else Modifier
        FlipDigit(value, width, duration, swipe.testTag("settings_time_edit_digit_${digit.ordinal}"), direction)
        DigitArrow(digit, value, name, increasing = false, enabled = enabled, onClick = { onStep(-1) })
    }
}

@Composable
private fun DigitArrow(digit: ReminderClockDigit, value: Int, name: String, increasing: Boolean,
    enabled: Boolean, onClick: () -> Unit) {
    val action = stringResource(if (increasing) R.string.settings_time_increase else R.string.settings_time_decrease, name)
    val suffix = if (increasing) "increase" else "decrease"
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(TrackerDimensions.minimumTouchTarget)
            .testTag("settings_time_${suffix}_${digit.ordinal}").semantics { stateDescription = value.toString() },
        enabled = enabled,
    ) {
        Box(Modifier.size(36.dp).background(TrackerDesign.colors.surfaceSubtle, TrackerShapes.logo),
            contentAlignment = Alignment.Center) {
            Icon(
                if (increasing) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = action,
                modifier = Modifier.size(32.dp),
                tint = TrackerDesign.colors.textPrimary,
            )
        }
    }
}
