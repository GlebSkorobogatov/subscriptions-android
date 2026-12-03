package com.glebskorobogatov.subscriptiontracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.notifications.NotificationAccess
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val reminderTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/** Explicit saver for the whole state: the old nullable Boolean MutableState must never be
 * restored by the new non-null MutableState saver (which could retain a null value). */
internal val renewalOffsetsDialogSaver = Saver<MutableState<Boolean>,Any>(
    save = { if(it.value) "renewal-offsets" else "closed" },
    restore = { mutableStateOf(it == "renewal-offsets") },
)

@Composable
fun SettingsScreen(vm: SettingsViewModel, notifications: NotificationAccess? = null,
    onNotificationSettings: () -> Unit = {},onArchive: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName,0).versionName.orEmpty()
    }
    SettingsPane(state,version,vm::setTheme,vm::setOffset,vm::retryRead,vm::retryWrite,notifications,onNotificationSettings,onArchive,vm::setAnimations)
}

/** UI-only dialog selection. Preference writes and retry identity still belong to SettingsViewModel. */
@Composable
internal fun SettingsPane(state: SettingsUiState,version: String,onTheme: (Theme) -> Unit,
    onOffset: (Int,Boolean) -> Unit,onRetryRead: () -> Unit,onRetryWrite: () -> Unit,
    notifications: NotificationAccess? = null,
    onNotificationSettings: () -> Unit = {},onArchive: () -> Unit = {},onAnimations: (Boolean) -> Unit = {}) {
    val scroll = rememberScrollState()
    BindRootScroll(TrackerTab.Settings,scroll,canHide = state.phase == SettingsPhase.Content)
    val chrome = LocalRootContentPadding.current
    var offsetsOpen by rememberSaveable(saver = renewalOffsetsDialogSaver) { mutableStateOf(false) }
    val enabled = state.phase == SettingsPhase.Content && !state.pending
    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center,LineHeightStyle.Trim.None))) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding().verticalScroll(scroll)
            .padding(top = chrome.calculateTopPadding(),bottom = chrome.calculateBottomPadding())
            .padding(horizontal = trackerPageHorizontalPadding())
            .testTag("settings_screen")) {
            if(!offsetsOpen) SettingsFeedback(state,onRetryRead,onRetryWrite)
            state.data?.let { settings ->
                SettingsCard(R.string.settings_appearance) {
                    ThemeChoices(settings.theme,enabled,onTheme)
                    AnimationSwitch(settings.animationsEnabled,enabled,onAnimations)
                }
                NotificationSettings(
                    time = settings.reminderLocalTime.format(reminderTimeFormatter),
                    offsets = settings.renewalOffsets,
                    offsetsEnabled = enabled,
                    onOffsets = { offsetsOpen = true },
                    access = notifications,
                    onNotificationSettings = onNotificationSettings,
                )
                HorizontalDivider(Modifier.padding(top = TrackerDimensions.sectionSpacing), color = TrackerDesign.colors.divider)
                TrackerListRow(
                    title = stringResource(R.string.archive),
                    modifier = Modifier.testTag("settings_archive").semantics {
                        heading()
                        role = Role.Button
                    },
                    leading = { Icon(ImageVector.vectorResource(R.drawable.ic_archive), null, tint = TrackerDesign.colors.textSecondary) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = TrackerDesign.colors.textSecondary) },
                    onClick = onArchive,
                )
                HorizontalDivider(color = TrackerDesign.colors.divider)
                SettingsAbout(version)
                Spacer(Modifier.height(32.dp))
            }
        }
        if (offsetsOpen) {
            val selected = state.data?.renewalOffsets.orEmpty()
            val title = stringResource(R.string.settings_payment_offsets)
            val scrollTitle = scrollDialogHeading()
            AlertDialog(onDismissRequest = { offsetsOpen = false },modifier = Modifier.imePadding().testTag("settings_offsets_dialog").semantics { paneTitle = title },
                shape = TrackerShapes.card,containerColor = TrackerDesign.colors.surfaceRaised,tonalElevation = 0.dp,
                title = if(scrollTitle) null else ({ Text(title) }),text = {
                    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if(scrollTitle) TrackerDialogHeading(title)
                        SettingsFeedback(state,onRetryRead,onRetryWrite)
                        Text(stringResource(R.string.settings_offsets_immediate),color = TrackerDesign.colors.textSecondary)
                        listOf(7,3,1,0).forEach { day ->
                            val text = offsetText(day)
                            val description = stringResource(R.string.settings_offset_description,stringResource(R.string.settings_payment_offsets),text)
                            Row(Modifier.fillMaxWidth().heightIn(min = TrackerDimensions.minimumTouchTarget)
                                .toggleable(day in selected,enabled = enabled,role = Role.Checkbox,onValueChange = { onOffset(day,it) })
                                .semantics { contentDescription = description }.testTag("settings_payment_$day"),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(day in selected,onCheckedChange = null,enabled = enabled)
                                Text(text,Modifier.weight(1f).padding(vertical = 12.dp))
                            }
                        }
                        if(selected.isEmpty() && state.data != null) Text(stringResource(R.string.settings_offsets_empty))
                    }
                },confirmButton = { TrackerSecondaryButton(stringResource(R.string.settings_done),{ offsetsOpen = false }) })
        }
    }
}

@Composable
private fun NotificationSettings(
    time: String,
    offsets: Set<Int>,
    offsetsEnabled: Boolean,
    onOffsets: () -> Unit,
    access: NotificationAccess?,
    onNotificationSettings: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(top = TrackerDimensions.sectionSpacing),
        verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
    ) {
        Text(
            stringResource(R.string.settings_section_notifications),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        ReminderTimeRow(time)
        Row(
            Modifier.fillMaxWidth().heightIn(min = TrackerDimensions.minimumTouchTarget)
                .clickable(enabled = offsetsEnabled, role = Role.Button, onClick = onOffsets)
                .testTag("settings_payment_offsets").padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_payment_offsets), style = MaterialTheme.typography.titleSmall)
                Text(offsetSummary(offsets), color = TrackerDesign.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = TrackerDesign.colors.textSecondary)
        }
        if (access != null) {
            NotificationAccessCard(access)
            TrackerOutlineButton(
                stringResource(R.string.notifications_settings),
                onNotificationSettings,
                Modifier.testTag("settings_android_notifications"),
            )
        }
        Text(
            stringResource(R.string.notifications_best_effort),
            color = TrackerDesign.colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun NotificationAccessCard(access: NotificationAccess) {
    val allowedByAndroid = access.runtimeGranted && access.appEnabled
    val status = when {
        !access.runtimeGranted -> R.string.notifications_permission_required
        !access.appEnabled -> R.string.notifications_system_disabled
        else -> R.string.notifications_allowed
    }
    Surface(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("settings_notification_status"),
        shape = TrackerShapes.field,
        color = TrackerDesign.colors.surfaceSubtle,
    ) {
        Row(
            Modifier.padding(TrackerDimensions.contentSpacing),
            horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                if (allowedByAndroid) Icons.Outlined.Check else Icons.Outlined.Close,
                contentDescription = null,
                tint = if (allowedByAndroid) TrackerDesign.colors.textPrimary else TrackerDesign.colors.error,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.notifications_heading), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(status),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = TrackerDesign.colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!access.renewalsEnabled) {
                    Text(
                        stringResource(R.string.notifications_payment_disabled),
                        color = TrackerDesign.colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsAbout(version: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = TrackerDimensions.sectionSpacing),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.settings_about),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            if (version.isBlank()) stringResource(R.string.settings_version_unknown) else stringResource(R.string.settings_version, version),
            Modifier.testTag("settings_version"),
            color = TrackerDesign.colors.textSecondary,
        )
        Text(stringResource(R.string.settings_data), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.settings_data_note), color = TrackerDesign.colors.textSecondary)
        Text(stringResource(R.string.settings_local_note), color = TrackerDesign.colors.textSecondary)
    }
}

@Composable private fun SettingsCard(title: Int,content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title),Modifier.semantics { heading() },style = MaterialTheme.typography.titleSmall)
        Surface(shape = TrackerShapes.card,color = TrackerDesign.colors.surfaceSubtle,tonalElevation = 0.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp),content = content)
        }
    }
}

@Composable private fun ThemeChoices(selected: Theme,enabled: Boolean,onTheme: (Theme) -> Unit) {
    val options = listOf(Theme.LIGHT to R.string.settings_theme_light,Theme.DARK to R.string.settings_theme_dark,Theme.SYSTEM to R.string.settings_theme_system)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        // 360 dp is the window breakpoint. Card padding makes the row itself narrower, so the
        // switch to a column uses the space three captions still need, or a large font.
        val stacked = maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.5f
        if(stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (theme,label) -> ThemeChoice(theme,label,selected == theme,enabled,stacked = true,onTheme) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            options.forEach { (theme,label) -> ThemeChoice(theme,label,selected == theme,enabled,stacked = false,onTheme,Modifier.weight(1f)) }
        }
    }
}

@Composable private fun ThemeChoice(theme: Theme,label: Int,selected: Boolean,enabled: Boolean,stacked: Boolean,
    onTheme: (Theme) -> Unit,modifier: Modifier = Modifier) {
    val description = stringResource(if(selected) R.string.tracker_selected else R.string.tracker_not_selected)
    val choice = modifier.fillMaxWidth().heightIn(min = TrackerDimensions.minimumTouchTarget)
        .selectable(selected,enabled = enabled,role = Role.RadioButton,onClick = { onTheme(theme) })
        .semantics { stateDescription = description }.testTag("settings_theme_${theme.name}")
    if(stacked) Row(choice,horizontalArrangement = Arrangement.spacedBy(12.dp),verticalAlignment = Alignment.CenterVertically) {
        ThemeThumbnail(theme,selected,Modifier.size(width = 72.dp,height = 84.dp))
        Text(stringResource(label),Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
    } else Column(choice,horizontalAlignment = Alignment.CenterHorizontally) {
        ThemeThumbnail(theme,selected,Modifier.fillMaxWidth().height(84.dp))
        Text(stringResource(label),Modifier.fillMaxWidth().padding(top = 8.dp),style = MaterialTheme.typography.bodyMedium,textAlign = TextAlign.Center)
    }
}

@Composable private fun ThemeThumbnail(theme: Theme,selected: Boolean,modifier: Modifier) {
    Box(modifier.then(if(selected) Modifier.border(2.dp,TrackerDesign.colors.textPrimary,TrackerShapes.field) else Modifier).clip(TrackerShapes.field)) {
        ThemePreview(theme,Modifier.fillMaxSize())
        if(selected) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).testTag("settings_theme_check")) {
            Box(Modifier.size(20.dp).background(TrackerDesign.colors.surface,CircleShape).clearAndSetSemantics {},
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Check,null,Modifier.size(14.dp),tint = TrackerDesign.colors.textPrimary)
            }
        }
    }
}

@Composable private fun ThemePreview(theme: Theme,modifier: Modifier) {
    if(theme == Theme.SYSTEM) Row(modifier) {
        ThemePreviewFace(LightTrackerColors,Modifier.weight(1f).fillMaxHeight())
        ThemePreviewFace(DarkTrackerColors,Modifier.weight(1f).fillMaxHeight())
    } else ThemePreviewFace(if(theme == Theme.DARK) DarkTrackerColors else LightTrackerColors,modifier)
}

@Composable private fun ThemePreviewFace(colors: TrackerColors,modifier: Modifier) {
    Column(modifier.background(colors.background).padding(horizontal = 6.dp,vertical = 8.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth(0.7f).height(6.dp).background(colors.textPrimary,CircleShape))
        Box(Modifier.fillMaxWidth().height(5.dp).background(colors.surfaceSubtle,CircleShape))
        Box(Modifier.fillMaxWidth(0.62f).height(5.dp).background(colors.textSecondary.copy(alpha = 0.55f),CircleShape))
        Spacer(Modifier.weight(1f))
        Box(Modifier.align(Alignment.CenterHorizontally).width(26.dp).height(8.dp).background(colors.surfaceRaised,CircleShape))
    }
}

@Composable private fun AnimationSwitch(enabledValue: Boolean,enabled: Boolean,onChange: (Boolean) -> Unit) {
    val value = stringResource(if(enabledValue) R.string.settings_animations_on else R.string.settings_animations_off)
    Row(Modifier.fillMaxWidth().heightIn(min = TrackerDimensions.minimumTouchTarget)
        .toggleable(enabledValue,enabled = enabled,role = Role.Switch,onValueChange = onChange)
        .testTag("settings_animations"),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.settings_animations),style = MaterialTheme.typography.titleSmall)
            Text(value,color = TrackerDesign.colors.textSecondary,style = MaterialTheme.typography.bodySmall)
        }
        Switch(enabledValue,onCheckedChange = null,enabled = enabled,modifier = Modifier.clearAndSetSemantics {},
            colors = SwitchDefaults.colors(checkedThumbColor = TrackerDesign.colors.primaryButtonText,checkedTrackColor = TrackerDesign.colors.primaryButtonBg,
                uncheckedThumbColor = TrackerDesign.colors.surface,uncheckedTrackColor = TrackerDesign.colors.divider,uncheckedBorderColor = TrackerDesign.colors.textSecondary))
    }
}

@Composable private fun offsetText(day: Int) = stringResource(
    if(day == 0) R.string.settings_payment_day else R.string.settings_days_before,day)

@Composable private fun offsetSummary(offsets: Set<Int>): String =
    if(offsets.isEmpty()) stringResource(R.string.settings_offsets_empty)
    else offsets.sortedDescending().map { offsetText(it) }.joinToString(", ")

@Composable
internal fun ReminderTimeRow(value: String) {
    val description = stringResource(R.string.settings_time, value)
    val title = stringResource(R.string.settings_notification_time)
    val subtitle = stringResource(R.string.settings_time_subtitle)
    val titleStyle = MaterialTheme.typography.titleSmall.copy(lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val captionStyle = MaterialTheme.typography.bodySmall.copy(lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val valueStyle = MaterialTheme.typography.displaySmall
    val spacing = TrackerDimensions.itemSpacing
    val iconSize = 24.dp
    val measurer = rememberTextMeasurer()
    val clockWidthPx = measurer.measure(value, valueStyle, maxLines = 1).size.width

    Surface(
        Modifier.fillMaxWidth().semantics { stateDescription = description }.testTag("settings_time"),
        shape = TrackerShapes.card,
        color = TrackerDesign.colors.surfaceSubtle,
    ) {
        BoxWithConstraints(Modifier.padding(TrackerDimensions.contentSpacing)) {
            val density = LocalDensity.current
            val clockWidth = with(density) { clockWidthPx.toDp() }
            val labelMaxPx = with(density) { (maxWidth - iconSize - spacing - spacing).roundToPx() } - clockWidthPx
            val sideBySide = if (density.fontScale < 1.5f && labelMaxPx > 0) {
                val constraints = Constraints(maxWidth = labelMaxPx)
                val titleFit = measurer.measure(title, titleStyle, constraints = constraints)
                val subtitleFit = measurer.measure(subtitle, captionStyle, constraints = constraints)
                titleFit.lineCount <= 2 && !titleFit.hasVisualOverflow && !subtitleFit.hasVisualOverflow
            } else {
                false
            }

            val label: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_clock), null, Modifier.size(iconSize), tint = TrackerDesign.colors.textSecondary)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, Modifier.fillMaxWidth().testTag("settings_time_label"), style = titleStyle)
                        Text(subtitle, Modifier.fillMaxWidth().testTag("settings_time_subtitle"), color = TrackerDesign.colors.textSecondary, style = captionStyle)
                    }
                }
            }
            val clock: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    value,
                    modifier.width(clockWidth).testTag("settings_time_value"),
                    style = valueStyle,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
            if (sideBySide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    label(Modifier.weight(1f))
                    clock(Modifier)
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
                    label(Modifier.fillMaxWidth())
                    clock(Modifier.align(Alignment.End))
                }
            }
        }
    }
}

@Composable private fun SettingsFeedback(state: SettingsUiState,onRetryRead: () -> Unit,onRetryWrite: () -> Unit) {
    if(state.phase == SettingsPhase.Loading || state.phase == SettingsPhase.Saving) {
        CircularProgressIndicator(Modifier.padding(top = 12.dp)); Text(stringResource(if(state.phase == SettingsPhase.Loading) R.string.settings_loading else R.string.settings_saving))
    }
    state.error?.let { Text(stringResource(it),color = TrackerDesign.colors.error,modifier = Modifier.padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    if(state.phase == SettingsPhase.Error || state.pending && state.phase != SettingsPhase.Saving) {
        TrackerSecondaryButton(stringResource(R.string.retry_loading),onRetryRead)
        if(state.pending && state.phase == SettingsPhase.Content) TrackerSecondaryButton(stringResource(R.string.settings_retry_write),onRetryWrite)
    }
}
