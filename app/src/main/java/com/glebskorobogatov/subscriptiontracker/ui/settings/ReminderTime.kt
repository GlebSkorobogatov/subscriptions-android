package com.glebskorobogatov.subscriptiontracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerPrimaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTextButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerWheel
import com.glebskorobogatov.subscriptiontracker.ui.design.centeredIndex
import com.glebskorobogatov.subscriptiontracker.ui.design.rememberWheelTick
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration
import java.time.LocalTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val wheelItemCount = 1_000_000
private const val hourCount = 24
private const val minuteCount = 60
private val timeCardShape = RoundedCornerShape(24.dp)
private val paddedWheelValues = List(minuteCount) { it.toString().padStart(2, '0') }

@Composable
internal fun ReminderTimeRow(time: LocalTime, enabled: Boolean, onEdit: () -> Unit) {
    val colors = TrackerDesign.colors
    val title = stringResource(R.string.settings_notification_time)
    val subtitle = stringResource(R.string.settings_time_subtitle)
    val value = "${twoDigits(time.hour)}:${twoDigits(time.minute)}"
    val spokenValue = stringResource(R.string.settings_time, value)
    val timeStyle = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 52.sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    Surface(
        modifier = Modifier.fillMaxWidth()
            .clip(timeCardShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onEdit)
            .semantics { stateDescription = spokenValue }
            .testTag("settings_time"),
        shape = timeCardShape,
        color = colors.surfaceSubtle,
        contentColor = colors.textPrimary,
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            val arrowSize = 22.dp
            val gutter = 26.dp
            val timeWidth = with(density) { measurer.measure("00:00", timeStyle, maxLines = 1).size.width.toDp() }
            val arrowInMiddle = maxWidth >= timeWidth + gutter * 2
            val numberStyle = if (maxWidth >= timeWidth) timeStyle else timeStyle.copy(fontSize = 36.sp, lineHeight = 44.sp)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (arrowInMiddle) gutter else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    title,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = if (arrowInMiddle) 0.dp else gutter)
                        .testTag("settings_time_label"),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    value,
                    modifier = Modifier.testTag("settings_time_value").clearAndSetSemantics {},
                    style = numberStyle,
                    softWrap = false,
                )
                Text(
                    subtitle,
                    modifier = Modifier.fillMaxWidth().testTag("settings_time_subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = colors.textSecondary,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.align(if (arrowInMiddle) Alignment.CenterEnd else Alignment.TopEnd).size(arrowSize),
                tint = colors.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderTimeDialog(
    time: LocalTime,
    enabled: Boolean,
    saving: Boolean,
    error: Int?,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
    onRetry: () -> Unit,
) {
    val hours = rememberLazyListState(initialWheelIndex(time.hour, hourCount))
    val minutes = rememberLazyListState(initialWheelIndex(time.minute, minuteCount))
    val scope = rememberCoroutineScope()
    val confirm by rememberUpdatedState(onConfirm)
    val canCommit by rememberUpdatedState(enabled)
    var confirmation by remember { mutableStateOf<Job?>(null) }
    val waitingForIdle = confirmation != null

    val dismiss: () -> Unit = {
        if (!saving) {
            confirmation?.cancel()
            onDismiss()
        }
    }
    val title = stringResource(R.string.settings_notification_time)
    val selectedTime by remember(hours, minutes) {
        derivedStateOf { "${twoDigits(hours.centeredIndex() % hourCount)}:${twoDigits(minutes.centeredIndex() % minuteCount)}" }
    }
    val spokenValue = stringResource(R.string.settings_time, selectedTime)
    val cancel = stringResource(R.string.settings_time_cancel)
    val done = stringResource(R.string.settings_done)
    val retry = stringResource(R.string.settings_retry_write)
    val colors = TrackerDesign.colors
    val animateNumbers = trackerMotionDuration() > 0

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(
            dismissOnBackPress = !saving,
            dismissOnClickOutside = !saving,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val tick = rememberWheelTick()
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                .widthIn(max = 344.dp).fillMaxWidth()
                .semantics { paneTitle = title }
                .testTag("settings_time_dialog"),
            shape = timeCardShape,
            color = colors.surface,
            contentColor = colors.textPrimary,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    val availableHeight = maxHeight
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                title,
                                modifier = Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                stringResource(R.string.settings_time_subtitle),
                                modifier = Modifier.testTag("settings_time_draft").semantics { stateDescription = spokenValue },
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = colors.textSecondary,
                            )
                        }
                        ReminderTimeWheels(
                            hours = hours,
                            minutes = minutes,
                            availableHeight = availableHeight,
                            interactive = enabled && !saving && error == null,
                            stepEnabled = !waitingForIdle,
                            animateNumbers = animateNumbers,
                            onTick = tick,
                        )
                        if (error != null) {
                            Text(
                                stringResource(error),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = colors.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TrackerTextButton(cancel, dismiss,
                        Modifier.align(Alignment.CenterVertically).testTag("settings_time_cancel"), enabled = !saving)
                    TrackerPrimaryButton(
                        text = if (error == null) done else retry,
                        onClick = {
                            if (error != null) {
                                onRetry()
                            } else if (confirmation == null && canCommit) {
                                confirmation = scope.launch {
                                    try {
                                        val selected = settledTime(hours, minutes)
                                        if (canCommit) confirm(selected)
                                    } finally {
                                        confirmation = null
                                    }
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterVertically).testTag("settings_time_confirm"),
                        enabled = !waitingForIdle && (enabled || error != null),
                        loading = saving,
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReminderTimeWheels(
    hours: LazyListState,
    minutes: LazyListState,
    availableHeight: Dp,
    interactive: Boolean,
    stepEnabled: Boolean,
    animateNumbers: Boolean,
    onTick: () -> Unit,
) {
    val style = MaterialTheme.typography.displayMedium.copy(fontSize = 37.sp, lineHeight = 44.sp)
    val textMeasurer = rememberTextMeasurer(cacheSize = minuteCount + 1)
    val density = LocalDensity.current
    val numberSize = textMeasurer.measure("00", style, maxLines = 1).size
    val colonSize = textMeasurer.measure(":", style, maxLines = 1).size
    val wheelWidth = with(density) { maxOf(72.dp, numberSize.width.toDp() + 26.dp) }
    val rowHeight = with(density) { maxOf(48.dp, numberSize.height.toDp() + 10.dp).roundToPx().toDp() }
    val viewportHeight = minOf(rowHeight * 3, maxOf(rowHeight + 20.dp, availableHeight - 8.dp))
    val colonWidth = with(density) { colonSize.width.toDp() }
    val gap = 8.dp
    val hoursLabel = stringResource(R.string.settings_time_hours)
    val minutesLabel = stringResource(R.string.settings_time_minutes)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val stacked = maxWidth < wheelWidth * 2 + colonWidth + gap * 2
        val wheel: @Composable (LazyListState, Int, String, String) -> Unit = { state, count, label, tag ->
            TrackerWheel(
                state, wheelItemCount, { twoDigits(it % count) }, label, tag, wheelWidth,
                rowHeight, viewportHeight, textMeasurer, style, interactive, stepEnabled,
                animateNumbers, onTick,
                stepTarget = { target ->
                    if (target in 0 until wheelItemCount) target
                    else initialWheelIndex(Math.floorMod(target, count), count)
                },
            )
        }
        val colon: @Composable () -> Unit = {
            Text(":", Modifier.clearAndSetSemantics {}, style = style)
        }
        if (stacked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(hoursLabel, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
                wheel(hours, hourCount, hoursLabel, "settings_time_hours")
                colon()
                Text(minutesLabel, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
                wheel(minutes, minuteCount, minutesLabel, "settings_time_minutes")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                wheel(hours, hourCount, hoursLabel, "settings_time_hours")
                colon()
                wheel(minutes, minuteCount, minutesLabel, "settings_time_minutes")
            }
        }
    }
}

private suspend fun settledTime(hours: LazyListState, minutes: LazyListState): LocalTime {
    fun isSettled() = !hours.isScrollInProgress && !minutes.isScrollInProgress &&
        hours.layoutInfo.visibleItemsInfo.isNotEmpty() && minutes.layoutInfo.visibleItemsInfo.isNotEmpty()
    // Observe both columns together and allow a drag's fling to start before taking the snapshot.
    do {
        snapshotFlow { isSettled() }.first { it }
        withFrameNanos { }
    } while (!isSettled())
    return LocalTime.of(hours.centeredIndex() % hourCount, minutes.centeredIndex() % minuteCount)
}

private fun initialWheelIndex(value: Int, values: Int) = wheelItemCount / 2 / values * values + value

private fun twoDigits(value: Int) = paddedWheelValues[value]
