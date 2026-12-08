package com.glebskorobogatov.subscriptiontracker.ui.editor

import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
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
    val configuration = LocalConfiguration.current
    val useWideDialog = configuration.fontScale >= 1.5f && configuration.screenWidthDp >= 480
    Dialog(
        onDismissRequest = onContinue,
        properties = DialogProperties(usePlatformDefaultWidth = !useWideDialog),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        // This modal has no text fields. Let it take focus above the editor's visible keyboard.
        SideEffect { window?.addFlags(FLAG_ALT_FOCUSABLE_IM) }
        val cardWidth = if (useWideDialog) {
            // The dialog window fits the system bars. Keep an additional visual margin in its viewport.
            Modifier.padding(horizontal = TrackerDimensions.screenPadding).widthIn(max = 560.dp)
        } else Modifier
        TrackerSurface(
            modifier = cardWidth.fillMaxWidth().testTag(tag).semantics { paneTitle = title },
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
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackerTextButton(stringResource(R.string.editor_discard), onDiscard)
                    TrackerPrimaryButton(
                        stringResource(R.string.editor_continue),
                        onContinue,
                        compact = true,
                    )
                }
            }
        }
    }
}
