package com.glebskorobogatov.subscriptiontracker.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDialogHeading
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerPrimaryButton
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurface
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSurfaceRole
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTextButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorUnsavedDialog(onDiscard: () -> Unit, onContinue: () -> Unit, tag: String = "editor_unsaved_dialog") {
    val title = stringResource(R.string.editor_unsaved)
    Dialog(onDismissRequest = onContinue) {
        TrackerSurface(
            modifier = Modifier.fillMaxWidth().testTag(tag).semantics { paneTitle = title },
            role = TrackerSurfaceRole.MODAL,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(TrackerDimensions.screenPadding),
                verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
            ) {
                TrackerDialogHeading(title)
                Text(
                    stringResource(R.string.editor_unsaved_explanation),
                    color = TrackerDesign.colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing, Alignment.End),
                ) {
                    TrackerPrimaryButton(
                        stringResource(R.string.editor_continue),
                        onContinue,
                        Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget),
                        compact = true,
                    )
                    TrackerTextButton(stringResource(R.string.editor_discard), onDiscard)
                }
            }
        }
    }
}
