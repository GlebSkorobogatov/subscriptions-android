package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerMotion
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerShapes
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration
import kotlin.math.roundToInt

@Composable
internal fun FinancePeriodSelector(
    labels: List<String>,
    selectedIndex: Int,
    tag: (Int) -> String,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val duration = trackerMotionDuration(animatedMillis = TrackerMotion.chartMillis)
    val position by animateFloatAsState(selectedIndex.toFloat(), tween(duration), label = "finance period")
    val colors = TrackerDesign.colors
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxWidth / labels.size
        val indicatorWidth = (cell - 16.dp).coerceIn(0.dp, 72.dp)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    Modifier.weight(1f)
                        .heightIn(min = TrackerDimensions.minimumTouchTarget)
                        .testTag(tag(index))
                        .selectable(selected, enabled = enabled, role = Role.Tab, onClick = { onSelect(index) })
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected && enabled) colors.textPrimary else colors.textSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomStart)
                .offset { IntOffset((cell.toPx() * position + (cell - indicatorWidth).toPx() / 2f).roundToInt(), 0) }
                .width(indicatorWidth)
                .height(2.dp)
                .clip(TrackerShapes.capsule)
                .background(if (enabled) colors.textPrimary else colors.textSecondary),
        )
    }
}
