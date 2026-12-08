package com.glebskorobogatov.subscriptiontracker.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerIconButton
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration

internal val EditorPageMaxWidth = 640.dp

/** Keep Back available while the editor title collapses for the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorHeader(title: String, onBack: () -> Unit) {
    val imeVisible = WindowInsets.isImeVisible
    val duration = trackerMotionDuration(animatedMillis = 180)
    Row(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .wrapContentWidth().widthIn(max = EditorPageMaxWidth).fillMaxWidth()
            .padding(horizontal = TrackerDimensions.screenPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackerIconButton(
            Icons.AutoMirrored.Filled.ArrowBack,
            stringResource(R.string.navigate_back),
            onBack,
            Modifier.testTag("editor_back"),
        )
        AnimatedVisibility(
            visible = !imeVisible,
            modifier = Modifier.weight(1f),
            enter = expandVertically(tween(duration), expandFrom = Alignment.Top) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) + fadeOut(tween(duration)),
        ) {
            Text(
                title,
                Modifier.padding(vertical = TrackerDimensions.itemSpacing)
                    .heightIn(min = TrackerDimensions.minimumTouchTarget).wrapContentHeight()
                    .semantics { heading() }.testTag("editor_title"),
                style = MaterialTheme.typography.titleLarge.copy(
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
            )
        }
    }
}
