package com.glebskorobogatov.subscriptiontracker.ui.details

import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.integration.SubscriptionDetails
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.editor.EditorPeriodPreset
import com.glebskorobogatov.subscriptiontracker.ui.editor.editorFrequencySelection
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.SubscriptionTransitionPart
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.subscriptionTransitionTarget
import java.util.UUID

private val DetailsPageMaxWidth = 720.dp

@Composable
fun DetailsScreen(vm: DetailsViewModel, id: UUID, exitRequest: Int, onBack: () -> Unit, onEdit: () -> Unit,
    onDeleted: () -> Unit, onArchived: () -> Unit = {}, saveFeedback: String? = null, onFeedbackDismiss: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    var menu by rememberSaveable { mutableStateOf(false) }
    fun leave() { if (state.phase != DetailsPhase.OperationInProgress && !state.frozen) onBack() }
    BackHandler(enabled = menu || state.action != null || state.phase == DetailsPhase.OperationInProgress || state.frozen) {
        when {
            menu -> menu = false
            state.action != null -> vm.dismiss()
            else -> leave()
        }
    }
    LaunchedEffect(state.action, state.phase) {
        if (state.action != null || state.phase == DetailsPhase.OperationInProgress) menu = false
    }
    var lastExit by remember { mutableIntStateOf(exitRequest) }
    LaunchedEffect(exitRequest) { if (lastExit != exitRequest) { lastExit = exitRequest; leave() } }
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    LaunchedEffect(state.archived) { if (state.archived) onArchived() }
    val screenState = rememberSaveableStateHolder()
    if (state.action == DetailsAction.Disable) {
        CancellationScreen(state, vm::change, vm::submit, vm::dismiss, vm::refresh)
    } else {
        screenState.SaveableStateProvider("details") {
            Box(Modifier.fillMaxSize()) {
                DetailsPane(state, id, menu, { menu = it }, { leave() }, onEdit, { leave() }, vm::open, vm::refresh,
                    saveFeedback, onFeedbackDismiss)
                if (state.action != null) DetailsActionDialog(state, vm::change, vm::submit, vm::dismiss, vm::refresh,
                    vm::changeFrequency, vm::setFrequencyMode)
            }
        }
    }
}

/** Read-only presentation adapter; callbacks still enter the existing ViewModel commands. */
@Composable
internal fun DetailsPane(state: DetailsUiState, id: UUID, menu: Boolean, onMenu: (Boolean) -> Unit,
    onBack: () -> Unit, onEdit: () -> Unit, onMissingBack: () -> Unit, onAction: (DetailsAction) -> Unit, onRefresh: () -> Unit,
    saveFeedback: String? = null, onFeedbackDismiss: () -> Unit = {}) {
    val subscription = state.data?.subscription
    val operable = state.phase == DetailsPhase.Content && state.action == null && !state.frozen
    val backEnabled = state.action == null && state.phase != DetailsPhase.OperationInProgress && !state.frozen
    val feedbackStyle = LocalTextStyle.current
    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))) {
        Column(Modifier.fillMaxSize().wrapContentWidth().widthIn(max = DetailsPageMaxWidth).fillMaxWidth().testTag("details_$id")) {
            DetailsHeader(onBack, backEnabled)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = trackerPageHorizontalPadding())
                .padding(top = TrackerDimensions.itemSpacing, bottom = TrackerDimensions.sectionSpacing)
                .testTag("details_content"), verticalArrangement = Arrangement.spacedBy(TrackerDimensions.contentSpacing)) {
                state.error?.takeIf { state.action == null }?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                when (state.phase) {
                    DetailsPhase.Loading -> TrackerLoading(stringResource(R.string.details_loading))
                    DetailsPhase.Error -> TrackerPrimaryButton(stringResource(R.string.retry_loading), onRefresh, Modifier.fillMaxWidth())
                    DetailsPhase.NotFound -> {
                        Text(stringResource(R.string.subscription_not_found))
                        TrackerSecondaryButton(stringResource(R.string.return_to_subscriptions), onMissingBack, Modifier.fillMaxWidth(),
                            enabled = backEnabled)
                    }
                    else -> state.data?.let { detail -> DetailsBody(detail, state.phase == DetailsPhase.OperationInProgress,
                        showReload = state.action == null && (state.frozen || state.error != null), onRefresh = onRefresh) }
                }
            }
            if (saveFeedback != null) {
                CompositionLocalProvider(LocalTextStyle provides feedbackStyle) {
                    TrackerSuccessCapsule(
                        saveFeedback,
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(horizontal = TrackerDimensions.navigationGap)
                            .padding(bottom = TrackerDimensions.navigationGap)
                            .testTag("editor_save_feedback"),
                        onDismiss = onFeedbackDismiss,
                    )
                }
            }
            if (subscription != null && state.phase != DetailsPhase.NotFound && state.phase != DetailsPhase.Loading && state.phase != DetailsPhase.Error) {
                DetailsBottomActions(subscription.state, operable, menu, onMenu, onEdit, onAction)
            }
        }
    }
}

private fun primaryAction(status: SubscriptionState, onEdit: () -> Unit, onAction: (DetailsAction) -> Unit): Pair<Int, () -> Unit> =
    when (status) {
        SubscriptionState.ACTIVE -> R.string.details_primary_edit to onEdit
        SubscriptionState.CANCELLED -> R.string.details_primary_resume to { onAction(DetailsAction.Reactivate) }
        SubscriptionState.ARCHIVED -> R.string.details_primary_restore to { onAction(DetailsAction.Reactivate) }
    }

@Composable
private fun DetailsHeader(onBack: () -> Unit, backEnabled: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = trackerPageHorizontalPadding(), vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrackerIconButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.navigate_back), onBack, enabled = backEnabled)
        Text(stringResource(R.string.details_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun DetailsBottomActions(
    status: SubscriptionState,
    operable: Boolean,
    menu: Boolean,
    onMenu: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onAction: (DetailsAction) -> Unit,
) {
    val (label, run) = primaryAction(status, onEdit, onAction)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = trackerPageHorizontalPadding())
            .padding(bottom = TrackerDimensions.itemSpacing).testTag("details_actions"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
    ) {
        TrackerOutlineButton(stringResource(label), run, Modifier.weight(1f).testTag("details_primary"), enabled = operable)
        Box {
            Surface(
                shape = TrackerShapes.capsule,
                color = TrackerDesign.colors.surface,
                border = BorderStroke(TrackerDimensions.outlineWidth, TrackerDesign.colors.divider),
            ) {
                TrackerIconButton(
                    ImageVector.vectorResource(R.drawable.ic_more_vert),
                    stringResource(R.string.details_menu),
                    { onMenu(!menu) },
                    Modifier.testTag("details_menu"),
                    enabled = operable,
                )
            }
            DropdownMenu(menu && operable, { onMenu(false) }, Modifier.testTag("details_menu_sheet"),
                shape = RoundedCornerShape(24.dp), containerColor = TrackerDesign.colors.surfaceRaised, tonalElevation = 0.dp) {
                detailsMenu(status, onEdit, onAction).forEach { item ->
                    DropdownMenuItem(
                        text = { Text(stringResource(item.label)) },
                        onClick = { onMenu(false); item.run() },
                        leadingIcon = { Icon(ImageVector.vectorResource(item.icon), null) },
                        modifier = Modifier.testTag(item.tag).heightIn(min = TrackerDimensions.minimumTouchTarget),
                        colors = MenuDefaults.itemColors(
                            textColor = if (item.destructive) TrackerDesign.colors.error else TrackerDesign.colors.textPrimary,
                            leadingIconColor = if (item.destructive) TrackerDesign.colors.error else TrackerDesign.colors.textPrimary))
                }
            }
        }
    }
}

private data class DetailsMenuItem(val label: Int, val icon: Int, val tag: String, val destructive: Boolean, val run: () -> Unit)

private fun detailsMenu(status: SubscriptionState, onEdit: () -> Unit, onAction: (DetailsAction) -> Unit): List<DetailsMenuItem> {
    fun item(label: Int, icon: Int, tag: String, action: DetailsAction, destructive: Boolean = false) =
        DetailsMenuItem(label, icon, tag, destructive) { onAction(action) }
    val edit = DetailsMenuItem(R.string.details_primary_edit, R.drawable.ic_edit, "details_action_edit", false, onEdit)
    val cancel = item(R.string.details_mark_cancelled, R.drawable.ic_event, "details_action_disable", DetailsAction.Disable)
    val end = item(R.string.details_edit_end, R.drawable.ic_event, "details_action_edit_end", DetailsAction.EditEnd)
    val archive = item(R.string.details_archive, R.drawable.ic_archive, "details_action_archive", DetailsAction.Archive)
    val delete = item(R.string.details_delete, R.drawable.ic_delete, "details_action_delete", DetailsAction.Delete, destructive = true)
    return when (status) {
        SubscriptionState.ACTIVE -> listOf(cancel, archive, delete)
        SubscriptionState.CANCELLED -> listOf(edit, end, archive, delete)
        SubscriptionState.ARCHIVED -> listOf(edit, delete)
    }
}

@Composable
private fun DetailsBody(detail: SubscriptionDetails,
    busy: Boolean, showReload: Boolean, onRefresh: () -> Unit) {
    val subscription = detail.subscription
    val status = when (subscription.state) {
        SubscriptionState.ACTIVE -> R.string.details_active
        SubscriptionState.CANCELLED -> R.string.status_cancelled
        SubscriptionState.ARCHIVED -> R.string.status_archived
    }
    val statusText = stringResource(status)
    DetailsHero(subscription, statusText)
    if (subscription.state == SubscriptionState.ARCHIVED) {
        val storedEnd = subscription.cancelledAccessEndExclusive
        val archivedAt = subscription.archivedAt
        Text(
            when {
                storedEnd != null -> stringResource(R.string.access_until, storedEnd.formatCalendarDate())
                archivedAt != null -> stringResource(R.string.archived_on, archivedAt.formatCalendarDate())
                else -> stringResource(R.string.event_unknown)
            },
            color = TrackerDesign.colors.textSecondary,
        )
    } else {
        DetailsPaymentBento(detail, statusText)
    }
    if (detail.calendarError) Text(
        stringResource(R.string.projection_calendar_error),
        modifier = Modifier.testTag("details_calendar_error"),
        color = TrackerDesign.colors.error,
    )
    if (busy) CircularProgressIndicator()
    if (showReload && !busy) TrackerSecondaryButton(stringResource(R.string.editor_reload), onRefresh, Modifier.fillMaxWidth())
}

@Composable
private fun DetailsHero(subscription: SubscriptionEntity, status: String) {
    val typography = MaterialTheme.typography
    val amountStyle = typography.displaySmall.copy(fontFeatureSettings = "tnum")
    val period = periodText(subscription.intervalUnit.takeIf { subscription.manualPaymentDate == null }, subscription.intervalCount)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val spacing = TrackerDimensions.contentSpacing
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val amountWidth = with(density) { (maxWidth - TrackerDimensions.detailsLogoSize - spacing).roundToPx() }
            val amount = formatTrackerRub(subscription.priceMinor)
            val sideBySide = amountWidth > 0 && measurer.measure(
                amount, amountStyle, constraints = Constraints(maxWidth = amountWidth),
            ).lineCount <= 2
            if (sideBySide) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    DetailsMark(subscription)
                    DetailsPrice(subscription, period, Modifier.weight(1f), Alignment.End, TextAlign.End)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                    DetailsMark(subscription)
                    DetailsPrice(subscription, period, Modifier.fillMaxWidth(), Alignment.Start, TextAlign.Start)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                subscription.name,
                Modifier.subscriptionTransitionTarget(subscription.id, SubscriptionTransitionPart.Title).semantics { heading() }
                    .testTag("details_name"),
                style = typography.headlineSmall,
            )
            Surface(shape = TrackerShapes.capsule, color = TrackerDesign.colors.surfaceSubtle) {
                TrackerStatusLabel(
                    status,
                    Modifier.padding(horizontal = 10.dp, vertical = 3.dp).testTag("details_status_row"),
                    secondary = subscription.state != SubscriptionState.ACTIVE,
                    style = typography.labelMedium,
                )
            }
            subscription.accountLabel?.takeIf(String::isNotBlank)?.let { Text(it, color = TrackerDesign.colors.textSecondary) }
        }
    }
}

@Composable
private fun DetailsPaymentBento(detail: SubscriptionDetails, status: String) {
    val cancelled = detail.subscription.state == SubscriptionState.CANCELLED
    val date = detail.period.due ?: detail.subscription.cancelledAccessEndExclusive.takeIf { cancelled }
    val eventHeading = stringResource(if (cancelled) R.string.editor_end else R.string.details_next_payment_title)
    val manual = detail.subscription.manualPaymentDate != null
    val event = date?.formatCalendarDate() ?: stringResource(when {
        cancelled -> R.string.access_unknown
        manual -> R.string.manual_payment_update_due
        else -> R.string.event_unknown
    })
    val durationHeading = stringResource(if (cancelled) R.string.details_until_access_ends else R.string.details_until_payment)
    val days = detail.period.remainingDays.takeIf { detail.period.due != null }
    val duration = when {
        days == null && manual -> stringResource(R.string.manual_payment_duration_unknown)
        days == null -> stringResource(R.string.details_period_unknown)
        days < 0L -> stringResource(R.string.details_period_ended)
        else -> stringResource(R.string.details_days_compact, days)
    }
    val typography = MaterialTheme.typography
    val eventStyle = if (date != null) typography.displaySmall else typography.titleLarge
    val durationStyle = if (days != null && days >= 0L) typography.displaySmall else typography.titleLarge
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // Unknown dates and headings may wrap. Known dates and durations get measured room first.
    val eventMin = with(density) {
        measurer.measure(if (date != null) event else eventHeading, if (date != null) eventStyle else typography.labelLarge,
            softWrap = false).size.width.toDp()
    } + TrackerDimensions.contentSpacing * 2
    val durationMin = with(density) {
        measurer.measure(if (days != null && days >= 0L) duration else durationHeading,
            if (days != null && days >= 0L) durationStyle else typography.labelLarge, softWrap = false).size.width.toDp()
    } + TrackerDimensions.contentSpacing * 2
    val spokenDuration = days?.takeIf { it >= 0L }?.let { stringResource(R.string.days_remaining, it) }
    val graphite = TrackerDesign.graphite
    val progressDescription = stringResource(R.string.progress_status, status)
    TrackerBentoLayout(
        primaryMinWidth = eventMin,
        secondaryMinWidth = durationMin,
        primary = {
            Surface(
                Modifier.fillMaxWidth().testTag("details_next_payment"),
                shape = TrackerShapes.card, color = graphite.accent, contentColor = graphite.onAccent,
            ) {
                Column(Modifier.padding(TrackerDimensions.contentSpacing), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(eventHeading, color = graphite.onAccentSecondary, style = typography.labelLarge)
                    Text(event, style = eventStyle, modifier = Modifier.testTag("details_event_date"))
                }
            }
        },
        secondary = {
            Surface(
                Modifier.fillMaxWidth().testTag("details_subscription_period"),
                shape = TrackerShapes.card, color = TrackerDesign.colors.surface,
                border = BorderStroke(TrackerDimensions.outlineWidth, graphite.outline),
            ) {
                Column(Modifier.padding(TrackerDimensions.contentSpacing), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(durationHeading, color = TrackerDesign.colors.textSecondary, style = typography.labelLarge)
                    Text(duration, style = durationStyle, modifier = if (spokenDuration != null) {
                        Modifier.clearAndSetSemantics { contentDescription = spokenDuration }
                    } else Modifier)
                    if (!manual) TrackerPeriodIndicator(
                        detail.period.remainingFraction, detail.period.remainingDays, detail.subscription.state, progressDescription,
                        modifier = Modifier.testTag("details_progress_track"),
                        indicatorModifier = Modifier.testTag("details_progress"),
                    )
                }
            }
        }
    )
}

@Composable
private fun DetailsMark(subscription: SubscriptionEntity) {
    Box(Modifier.size(TrackerDimensions.detailsLogoSize).testTag("details_icon"), contentAlignment = Alignment.Center) {
        SubscriptionImage(subscription.name, subscription.logoAssetId, size = TrackerDimensions.detailsLogoSize,
            catalogId = subscription.catalogLogoId, modifier = Modifier.subscriptionTransitionTarget(subscription.id, SubscriptionTransitionPart.Logo))
    }
}

@Composable
private fun DetailsPrice(subscription: SubscriptionEntity, period: String, modifier: Modifier,
    alignment: Alignment.Horizontal, textAlign: TextAlign) {
    Column(modifier.testTag("details_price"), horizontalAlignment = alignment) {
        TrackerMoney(subscription.priceMinor,
            Modifier.subscriptionTransitionTarget(subscription.id, SubscriptionTransitionPart.Amount).testTag("details_amount"),
            MaterialTheme.typography.displaySmall.copy(textAlign = textAlign))
        Text(period, color = TrackerDesign.colors.textSecondary, textAlign = textAlign)
    }
}

@Composable
internal fun periodText(unit: FrequencyUnit?, count: Int): String {
    if (unit == null) return stringResource(R.string.payment_schedule_manual)
    val named = when {
        count == 1 && unit == FrequencyUnit.DAY -> R.string.home_period_day
        count == 1 && unit == FrequencyUnit.WEEK -> R.string.home_period_week
        count == 1 && unit == FrequencyUnit.MONTH -> R.string.home_period_month
        count == 1 && unit == FrequencyUnit.YEAR -> R.string.home_period_year
        unit == FrequencyUnit.MONTH && count == 3 -> R.string.home_period_quarter
        unit == FrequencyUnit.MONTH && count == 6 -> R.string.home_period_half_year
        else -> null
    }
    if (named != null) return stringResource(named)
    val pattern = when (unit) {
        FrequencyUnit.DAY -> R.string.frequency_days
        FrequencyUnit.WEEK -> R.string.frequency_weeks
        FrequencyUnit.MONTH -> R.string.frequency_months
        FrequencyUnit.YEAR -> R.string.frequency_years
    }
    return stringResource(pattern, count)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsActionDialog(state: DetailsUiState, onChange: (String, String) -> Unit,
    onSubmit: () -> Unit, onDismiss: () -> Unit, onRefresh: () -> Unit,
    onFrequency: (String, String) -> Unit = { unit, count -> onChange("unit", unit); onChange("count", count) },
    onFrequencyMode: (Boolean) -> Unit = {}) {
    val action = requireNotNull(state.action)
    val busy = state.phase == DetailsPhase.OperationInProgress
    val title = stringResource(when (action) {
        DetailsAction.EditEnd -> R.string.details_edit_end
        DetailsAction.Disable -> R.string.details_cancellation_title
        DetailsAction.Archive -> R.string.details_archive
        DetailsAction.Reactivate -> if (state.data?.subscription?.state == SubscriptionState.ARCHIVED) R.string.details_primary_restore else R.string.details_primary_resume
        DetailsAction.Delete -> R.string.details_delete
    })
    when (action) {
        DetailsAction.Delete -> AlertDialog(onDismissRequest = onDismiss, modifier = Modifier.testTag("details_dialog").semantics { paneTitle = title },
            shape = TrackerShapes.card, containerColor = TrackerDesign.colors.surfaceRaised, tonalElevation = 0.dp,
            title = { Text(title, modifier = Modifier.semantics { heading() }) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                Text(stringResource(R.string.details_delete_warning))
                if (state.frozen) Text(stringResource(R.string.details_retry_same))
                DetailsReload(state, onRefresh)
                if (busy) CircularProgressIndicator()
            } },
            confirmButton = { TrackerDestructiveButton(stringResource(if (state.frozen) R.string.details_retry else R.string.details_delete_confirm),
                onSubmit, Modifier.testTag("details_submit"), enabled = !busy && !state.conflicted) },
            dismissButton = { TextButton(onClick = onDismiss, enabled = !busy && !state.frozen, modifier = Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget)) {
                Text(stringResource(R.string.details_cancel))
            } })
        DetailsAction.Archive -> {
            val active = state.data?.subscription?.state == SubscriptionState.ACTIVE
            AlertDialog(onDismissRequest = onDismiss, modifier = Modifier.testTag("details_dialog").semantics { paneTitle = title },
                shape = TrackerShapes.card, containerColor = TrackerDesign.colors.surfaceRaised, tonalElevation = 0.dp,
                title = { Text(title, modifier = Modifier.semantics { heading() }) },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    Text(stringResource(if (active) R.string.details_archive_active else R.string.details_archive_cancelled))
                    if (state.frozen) Text(stringResource(R.string.details_retry_same))
                    DetailsReload(state, onRefresh)
                    if (busy) CircularProgressIndicator()
                } },
                confirmButton = { TrackerPrimaryButton(stringResource(if (state.frozen) R.string.details_retry else R.string.details_confirm),
                    onSubmit, Modifier.testTag("details_submit"), enabled = !busy && !state.conflicted) },
                dismissButton = { TextButton(onClick = onDismiss, enabled = !busy && !state.frozen, modifier = Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget)) {
                    Text(stringResource(R.string.details_cancel))
                } })
        }
        DetailsAction.Disable -> CancellationScreen(state, onChange, onSubmit, onDismiss, onRefresh)
        else -> DetailsForm(state, title, busy, onChange, onSubmit, onDismiss, onRefresh, onFrequency, onFrequencyMode)
    }
}

@Composable
internal fun DetailsReload(state: DetailsUiState, onRefresh: () -> Unit) {
    if (state.conflicted || state.frozen) {
        TextButton(onClick = onRefresh, enabled = state.phase != DetailsPhase.OperationInProgress,
            modifier = Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget).testTag("details_reload")) {
            Text(stringResource(R.string.editor_reload))
        }
    }
}

@Composable
private fun DetailsForm(state: DetailsUiState, title: String, busy: Boolean, onChange: (String, String) -> Unit,
    onSubmit: () -> Unit, onDismiss: () -> Unit, onRefresh: () -> Unit,
    onFrequency: (String, String) -> Unit, onFrequencyMode: (Boolean) -> Unit) {
    val action = requireNotNull(state.action)
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var dateMoving by remember { mutableStateOf(false) }
    val locked = busy || state.frozen
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        dismissOnBackPress = !locked, dismissOnClickOutside = false,
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val scroll = rememberScrollState()
        val openPicker: (String) -> Unit = { picker = it }
        val onMotion: (Boolean) -> Unit = { dateMoving = it }
        Box(Modifier.fillMaxSize().testTag("details_dialog").semantics { paneTitle = title }) {
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.32f))
                .clickable(enabled = !locked, interactionSource = remember { MutableInteractionSource() },
                    indication = null, onClick = onDismiss)
                .clearAndSetSemantics {})
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.92f),
                    color = TrackerDesign.colors.surfaceRaised, contentColor = TrackerDesign.colors.textPrimary,
                    shape = TrackerShapes.card, tonalElevation = 0.dp) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        // Leave the footer pinned where there is room. In a short IME viewport
                        // the fields and both actions share the same scroll container.
                        val compact = maxHeight < 220.dp
                        Column(Modifier.fillMaxSize().then(if (compact) Modifier.verticalScroll(scroll) else Modifier)) {
                            val form = if (compact) Modifier else Modifier.weight(1f).verticalScroll(scroll)
                            Column(form.fillMaxWidth().padding(TrackerDimensions.modalPadding).testTag("details_action_form"),
                                verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                                state.error?.takeUnless { it == R.string.details_anchor_invalid }?.let {
                                    Text(stringResource(it), color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                }
                                if (state.frozen && state.error != R.string.details_retry_same) Text(stringResource(R.string.details_retry_same))
                                DetailsReload(state, onRefresh)
                                when (action) {
                                    DetailsAction.EditEnd -> DateField("end", R.string.editor_end, state, locked, onChange, openPicker, onMotion)
                                    DetailsAction.Reactivate -> ReactivateFields(state, locked, onChange, onFrequency, onFrequencyMode, openPicker, onMotion)
                                    else -> Unit
                                }
                                if (busy) CircularProgressIndicator()
                            }
                            Column(Modifier.fillMaxWidth().padding(horizontal = TrackerDimensions.modalPadding)
                                .padding(top = TrackerDimensions.itemSpacing, bottom = TrackerDimensions.modalPadding),
                                verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                                val confirm = when {
                                    state.frozen -> R.string.details_retry
                                    action == DetailsAction.Reactivate -> R.string.editor_save
                                    else -> R.string.details_confirm
                                }
                                TrackerPrimaryButton(stringResource(confirm), onSubmit, Modifier.fillMaxWidth().testTag("details_submit"),
                                    enabled = !busy && !state.conflicted && !dateMoving)
                                TrackerSecondaryButton(stringResource(R.string.details_cancel), onDismiss, Modifier.fillMaxWidth(),
                                    enabled = !locked)
                            }
                        }
                    }
                }
            }
        }
        picker?.let { key ->
            TrackerCalendarSheet(readDraftDate(state.fields[key]), state.today, { picker = null }) { date ->
                onChange(key, date.toString())
            }
        }
    }
}

@Composable
private fun DateField(key: String, label: Int, state: DetailsUiState, locked: Boolean,
    onChange: (String, String) -> Unit, onPick: (String) -> Unit, onMotion: (Boolean) -> Unit) {
    TrackerDateField(
        readDraftDate(state.fields[key]), state.today, label, "details_field_$key", "details_date_picker_$key",
        enabled = !locked,
        onChange = { onChange(key, requireNotNull(it).toString()) },
        onOpenCalendar = { onPick(key) },
        onMotion = onMotion,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReactivateFields(state: DetailsUiState, locked: Boolean, onChange: (String, String) -> Unit,
    onFrequency: (String, String) -> Unit, onFrequencyMode: (Boolean) -> Unit, onPick: (String) -> Unit, onMotion: (Boolean) -> Unit) {
    TrackerTextField(state.fields["amount"].orEmpty(), { onChange("amount", it) }, stringResource(R.string.editor_amount),
        enabled = !locked, inputModifier = Modifier.testTag("details_field_amount"),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        suffix = { Text(stringResource(R.string.editor_ruble_suffix)) })
    Text(stringResource(R.string.editor_frequency), style = MaterialTheme.typography.labelLarge)
    val preset = editorFrequencySelection(state.fields["unit"], state.fields["count"], state.customFrequency)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
        verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
        EditorPeriodPreset.entries.forEach { choice ->
            TrackerSelectedCapsule(stringResource(choice.label), preset == choice, {
                if (choice == EditorPeriodPreset.CUSTOM) {
                    if (preset != EditorPeriodPreset.CUSTOM) {
                        onFrequencyMode(true)
                        onFrequency(choice.unit, choice.count)
                    }
                } else {
                    onFrequencyMode(false)
                    onFrequency(choice.unit, choice.count)
                }
            }, Modifier.testTag(choice.tag), enabled = !locked)
        }
    }
    if (preset == EditorPeriodPreset.CUSTOM) {
        TrackerTextField(state.fields["count"].orEmpty(), {
            onFrequencyMode(true)
            onChange("count", it)
        }, stringResource(R.string.editor_custom_count), enabled = !locked, inputModifier = Modifier.testTag("details_field_count"),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
            listOf("DAY" to R.string.editor_unit_day, "WEEK" to R.string.editor_unit_week,
                "MONTH" to R.string.editor_unit_month, "YEAR" to R.string.editor_unit_year).forEach { (unit, label) ->
                TrackerSelectedCapsule(stringResource(label), state.fields["unit"] == unit, {
                    onFrequencyMode(true)
                    onChange("unit", unit)
                }, Modifier.testTag("frequency_unit_$unit"), enabled = !locked)
            }
        }
    }
    DateField("date", R.string.details_next_renewal, state, locked, onChange, onPick, onMotion)
    Text(stringResource(R.string.editor_series), color = TrackerDesign.colors.textSecondary)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val anchorError = state.error == R.string.details_anchor_invalid
    val showAnchor = expanded || anchorError
    val expandedState = stringResource(if (showAnchor) R.string.ui_expanded else R.string.ui_collapsed)
    TrackerSecondaryButton(stringResource(R.string.editor_extra), { expanded = !showAnchor },
        Modifier.testTag("details_extra").semantics { stateDescription = expandedState }, enabled = !locked && !anchorError)
    if (showAnchor) {
        val requester = remember { BringIntoViewRequester() }
        LaunchedEffect(anchorError) {
            if (anchorError) {
                expanded = true
                requester.bringIntoView()
            }
        }
        TrackerTextField(state.fields["anchorDay"].orEmpty(), { onChange("anchorDay", it) },
            stringResource(R.string.editor_anchor_day), modifier = Modifier.bringIntoViewRequester(requester),
            errorMessage = if (anchorError) stringResource(R.string.details_anchor_invalid) else null,
            enabled = !locked, inputModifier = Modifier.testTag("details_field_anchorDay"),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    }
}
