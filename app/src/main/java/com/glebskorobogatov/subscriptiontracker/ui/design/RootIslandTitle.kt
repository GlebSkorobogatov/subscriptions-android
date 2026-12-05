package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.floor
import kotlin.math.sign

internal data class RootTitlePosition(val from: Int, val to: Int, val fraction: Float)

/** One adjacent interval, expressed in increasing page order even during a reverse drag. */
internal fun rootTitlePosition(page: Float): RootTitlePosition {
    val bounded = page.coerceIn(0f, TrackerTab.entries.lastIndex.toFloat())
    val from = floor(bounded).toInt()
    val fraction = bounded - from
    return RootTitlePosition(from, if (fraction == 0f) from else from + 1, fraction)
}

@Composable
internal fun RootIslandTitle(
    selected: TrackerTab,
    moving: Boolean,
    interactive: Boolean,
    position: () -> RootTitlePosition,
) {
    val selectedLabel = stringResource(selected.label)
    if (!moving) {
        Box(
            Modifier.heightIn(min = TrackerDimensions.minimumTouchTarget)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                selectedLabel,
                if (interactive) Modifier.semantics { heading() } else Modifier,
                style = MaterialTheme.typography.titleLarge,
            )
        }
        return
    }

    // Measure real title bounds at the current font scale. Inactive text is visual only.
    val semantics = if (interactive) Modifier.semantics {
        heading()
        text = AnnotatedString(selectedLabel)
    } else Modifier
    Layout(
        modifier = Modifier.then(semantics).clipToBounds(),
        content = {
            TrackerTab.entries.forEach { tab ->
                Text(
                    stringResource(tab.label),
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
    ) { measurables, constraints ->
        val titles = measurables.map { it.measure(constraints.copy(minHeight = 0, minWidth = 0)) }
        val (fromIndex, toIndex, fraction) = position()
        val from = titles[fromIndex]
        val to = titles[toIndex]
        // Make room for a wider label before it enters, or until a wider label has rolled away.
        val widthFraction = if (to.width >= from.width) (fraction / 0.18f).coerceAtMost(1f)
            else ((fraction - 0.82f) / 0.18f).coerceAtLeast(0f)
        val width = constraints.constrainWidth(lerp(from.width, to.width, widthFraction))
        val height = constraints.constrainHeight(
            maxOf(TrackerDimensions.minimumTouchTarget.roundToPx(), lerp(from.height, to.height, fraction)),
        )
        val direction = (toIndex - fromIndex).sign
        layout(width, height) {
            val distance = (maxOf(height, from.height, to.height) * 1.18f).toInt()
            if (fraction < 1f || fromIndex == toIndex) {
                from.placeRelative(0, (height - from.height) / 2 - lerp(0, direction * distance, fraction))
            }
            if (fraction > 0f && fromIndex != toIndex) {
                to.placeRelative(0, (height - to.height) / 2 + lerp(direction * distance, 0, fraction))
            }
        }
    }
}
