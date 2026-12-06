package com.glebskorobogatov.subscriptiontracker.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerCalendarSheet
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDateField
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerIconButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerPrimaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSecondaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurface
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurfaceRole
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerPageHorizontalPadding

@Composable
internal fun CancellationScreen(
    state: DetailsUiState,
    onChange: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val title = stringResource(R.string.details_cancellation_title)
    val busy = state.phase == DetailsPhase.OperationInProgress
    val locked = busy || state.frozen
    val enabled = state.phase == DetailsPhase.Content && !state.conflicted
    val end = state.fields["end"]?.let { runCatching { parseCancellationDate(it) }.getOrNull() }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    var dateMoving by remember { mutableStateOf(false) }
    val horizontal = trackerPageHorizontalPadding()

    Column(
        Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp).fillMaxWidth()
            .testTag("cancellation_screen").semantics { paneTitle = title },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = horizontal, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrackerIconButton(
                Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.navigate_back), onBack,
                Modifier.testTag("cancellation_back"), enabled = !locked,
            )
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = horizontal, end = horizontal, bottom = TrackerDimensions.contentSpacing)
                .testTag("details_action_form"),
            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.contentSpacing),
        ) {
            TrackerSurface(Modifier.fillMaxWidth(), TrackerSurfaceRole.SUBTLE) {
                Text(stringResource(R.string.details_cancellation_message), Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium)
            }
            state.error?.let {
                Text(stringResource(it), color = TrackerDesign.colors.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (state.frozen && state.error != R.string.details_retry_same) Text(stringResource(R.string.details_retry_same))
            if (state.phase == DetailsPhase.Error && !state.frozen && !state.conflicted) {
                TrackerSecondaryButton(stringResource(R.string.retry_loading), onRefresh)
            } else {
                DetailsReload(state, onRefresh)
            }
            TrackerDateField(
                end, state.today, R.string.editor_end, "details_field_end", "details_date_picker_end",
                enabled && !locked,
                onChange = { onChange("end", requireNotNull(it).toString()) },
                onOpenCalendar = { calendarOpen = true },
                onMotion = { dateMoving = it },
            )
        }
        TrackerPrimaryButton(
            stringResource(if (state.frozen && !busy) R.string.details_retry else R.string.details_confirm),
            onSubmit,
            Modifier.align(Alignment.CenterHorizontally)
                .padding(horizontal = horizontal, vertical = 8.dp).testTag("details_submit"),
            enabled = enabled && !dateMoving && end != null,
            loading = busy,
            compact = true,
        )
    }
    if (calendarOpen && !locked) {
        TrackerCalendarSheet(end, state.today, { calendarOpen = false }) { date -> onChange("end", date.toString()) }
    }
}
