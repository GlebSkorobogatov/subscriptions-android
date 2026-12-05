package com.glebskorobogatov.subscriptiontracker.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.editor.EditorDateSheet
import com.glebskorobogatov.subscriptiontracker.ui.editor.epochDayDate
import com.glebskorobogatov.subscriptiontracker.ui.editor.initialDateMillis

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsCancellationDialog(
    state: DetailsUiState,
    title: String,
    busy: Boolean,
    onChange: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val locked = busy || state.frozen
    val end = state.fields["end"].orEmpty()
    var picker by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        dismissOnBackPress = !locked, dismissOnClickOutside = false,
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.32f))
                .clickable(interactionSource = null, indication = null, enabled = !locked, onClick = onDismiss)
                .clearAndSetSemantics {})
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                .padding(horizontal = TrackerDimensions.compactScreenPadding, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                Surface(
                    Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag("details_dialog").semantics { paneTitle = title },
                    shape = TrackerShapes.card, color = TrackerDesign.colors.surfaceRaised, contentColor = TrackerDesign.colors.textPrimary,
                ) {
                    val scroll = rememberScrollState()
                    val tight = maxHeight < 220.dp
                    Column(
                        Modifier.then(if (tight) Modifier.verticalScroll(scroll) else Modifier)
                            .padding(TrackerDimensions.compactScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
                    ) {
                        val form = if (tight) Modifier else Modifier.weight(1f, fill = false).verticalScroll(scroll)
                        Column(form.fillMaxWidth().testTag("details_action_form"),
                            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            Text(stringResource(R.string.details_cancellation_message))
                            state.error?.let {
                                Text(stringResource(it), color = TrackerDesign.colors.error,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            if (state.frozen && state.error != R.string.details_retry_same) Text(stringResource(R.string.details_retry_same))
                            DetailsReload(state, onRefresh)
                            val label = stringResource(R.string.editor_end)
                            val focus = LocalFocusManager.current
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clearAndSetSemantics {})
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // The date and calendar stay independent, accessible touch targets.
                                    OutlinedCancellationDateField(end, label, locked, Modifier.weight(1f)) { onChange("end", it) }
                                    TrackerIconButton(
                                        ImageVector.vectorResource(R.drawable.ic_event),
                                        stringResource(R.string.editor_pick_date_for, label),
                                        { focus.clearFocus(); picker = true },
                                        Modifier.testTag("details_date_picker_end"), enabled = !locked,
                                    )
                                }
                                Text(stringResource(R.string.details_cancellation_date_format),
                                    style = MaterialTheme.typography.bodySmall, color = TrackerDesign.colors.textSecondary)
                            }
                            if (busy) CircularProgressIndicator()
                        }
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(onClick = onDismiss, enabled = !locked,
                                modifier = Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget)) {
                                Text(stringResource(R.string.navigate_back))
                            }
                            TrackerPrimaryButton(stringResource(if (state.frozen) R.string.details_retry else R.string.details_confirm),
                                onSubmit, Modifier.testTag("details_submit"), enabled = !busy && !state.conflicted)
                        }
                    }
                }
            }
        }
        if (picker) {
            val iso = runCatching { parseCancellationDate(end).toString() }.getOrNull()
            EditorDateSheet(initialDateMillis(iso), { picker = false }) { millis ->
                onChange("end", epochDayDate(millis).cancellationDateInput())
            }
        }
    }
}

@Composable
private fun OutlinedCancellationDateField(date: String, label: String, locked: Boolean, modifier: Modifier,
    onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        date, onChange, modifier.testTag("details_field_end").semantics { contentDescription = label },
        enabled = !locked, shape = TrackerShapes.field, maxLines = 3,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TrackerDesign.colors.surfaceSubtle,
            unfocusedContainerColor = TrackerDesign.colors.surfaceSubtle,
            unfocusedBorderColor = Color.Transparent,
        ),
    )
}
