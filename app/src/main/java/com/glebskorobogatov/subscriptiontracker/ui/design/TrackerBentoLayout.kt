package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Prefer adjacent panels when the secondary column can accommodate scaled text. */
@Composable
internal fun TrackerBentoLayout(
    modifier: Modifier = Modifier,
    primary: @Composable () -> Unit,
    secondary: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth < 320.dp * fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                Box(Modifier.fillMaxWidth()) { primary() }
                Box(Modifier.fillMaxWidth()) { secondary() }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                Box(Modifier.weight(1.25f)) { primary() }
                Box(Modifier.weight(1f)) { secondary() }
            }
        }
    }
}
