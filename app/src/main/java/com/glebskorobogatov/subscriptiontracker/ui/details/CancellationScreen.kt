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
import com.glebskorobogatov.subscriptiontracker.domain.lifecycle.CancellationReview
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerIconButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerPrimaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSecondaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurface
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurfaceRole
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerPageHorizontalPadding
import java.time.temporal.ChronoUnit.DAYS

@Composable
internal fun CancellationScreen(
    state: DetailsUiState,
    onSubmit: (CancellationReview) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val title = stringResource(R.string.details_cancellation_title)
    val busy = state.phase == DetailsPhase.OperationInProgress
    val locked = busy || state.frozen
    val enabled = state.phase == DetailsPhase.Content && !state.conflicted
    val review = state.cancellationReview
    val end = review?.endExclusive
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
            Text(stringResource(R.string.details_cancellation_message), style = MaterialTheme.typography.bodyMedium)
            TrackerSurface(Modifier.fillMaxWidth().testTag("cancellation_access_card"), TrackerSurfaceRole.SUBTLE) {
                Column(Modifier.padding(TrackerDimensions.contentSpacing), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.editor_end), style = MaterialTheme.typography.labelLarge)
                    Text(end?.formatCalendarDate() ?: stringResource(R.string.access_unknown),
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("cancellation_end_date"))
                    if (end != null) {
                        val remaining = DAYS.between(state.today, end).coerceAtLeast(0L)
                        Text(stringResource(R.string.cancellation_days_remaining, remaining), Modifier.testTag("cancellation_remaining"),
                            style = MaterialTheme.typography.bodyMedium, color = TrackerDesign.colors.textSecondary)
                    }
                }
            }
            if (review != null && end == null) {
                Text(stringResource(R.string.cancellation_unknown_end), style = MaterialTheme.typography.bodyMedium)
            }
            if (state.data?.calendarError == true) {
                Text(stringResource(R.string.projection_calendar_error), color = TrackerDesign.colors.error)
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
            TrackerPrimaryButton(
                stringResource(if (state.frozen && !busy) R.string.details_retry else R.string.cancellation_confirm),
                { review?.let(onSubmit) },
                Modifier.align(Alignment.CenterHorizontally).testTag("details_submit"),
                enabled = enabled && review != null,
                loading = busy,
                compact = true,
            )
        }
    }
}
