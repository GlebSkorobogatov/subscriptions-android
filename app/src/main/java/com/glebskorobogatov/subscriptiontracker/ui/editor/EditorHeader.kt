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

/** Preserve the status insets when the title collapses while editing a field. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorHeader(title: String, onBack: () -> Unit) {
    val imeVisible = WindowInsets.isImeVisible
    val duration = trackerMotionDuration(animatedMillis = 180)
    Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        AnimatedVisibility(
            visible = !imeVisible,
            enter = expandVertically(tween(duration), expandFrom = Alignment.Top) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) + fadeOut(tween(duration)),
        ) {
            Row(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = EditorPageMaxWidth).fillMaxWidth()
                .padding(horizontal = TrackerDimensions.screenPadding, vertical = TrackerDimensions.itemSpacing),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!imeVisible) EditorBackControl(onBack) else Spacer(Modifier.size(TrackerDimensions.minimumTouchTarget))
                Text(title, Modifier.weight(1f).semantics { heading() }.testTag("editor_title"),
                    style = MaterialTheme.typography.titleLarge.copy(
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
            }
        }
    }
}

@Composable
internal fun EditorBackControl(onBack: () -> Unit, modifier: Modifier = Modifier) {
    TrackerIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.navigate_back), onBack, modifier)
}
