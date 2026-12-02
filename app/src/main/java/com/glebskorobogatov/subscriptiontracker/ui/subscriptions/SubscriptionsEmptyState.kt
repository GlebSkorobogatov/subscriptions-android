package com.glebskorobogatov.subscriptiontracker.ui.subscriptions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerOutlineButton

@Composable
internal fun SubscriptionsEmptyState(onAdd: () -> Unit, hasArchive: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth()
                .padding(vertical = TrackerDimensions.sectionSpacing).testTag("subscriptions_empty_content"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
        ) {
            SubscriptionCardsIllustration()
            Text(
                text = stringResource(R.string.subscriptions_empty),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.subscriptions_empty_explanation),
                color = TrackerDesign.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (hasArchive) {
                Text(
                    text = stringResource(R.string.subscriptions_only_archive),
                    style = MaterialTheme.typography.bodySmall,
                    color = TrackerDesign.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            TrackerOutlineButton(
                text = stringResource(R.string.add_first_subscription),
                onClick = onAdd,
                modifier = Modifier.testTag("subscriptions_empty_add"),
            )
        }
    }
}

@Composable
private fun SubscriptionCardsIllustration() {
    val colors = TrackerDesign.colors
    val outline = colors.textSecondary.copy(alpha = 0.34f)
    Canvas(Modifier.widthIn(max = 160.dp).fillMaxWidth().height(104.dp).testTag("subscriptions_empty_illustration")) {
        val cardSize = Size(size.width * 0.59f, size.height * 0.51f)
        drawSubscriptionCard(Offset(size.width * 0.10f, size.height * 0.18f), cardSize, -16f, colors.surfaceSubtle, outline)
        drawSubscriptionCard(Offset(size.width * 0.31f, size.height * 0.20f), cardSize, 15f, colors.surfaceSubtle, outline)
        val front = Offset(size.width * 0.205f, size.height * 0.40f)
        drawSubscriptionCard(front, cardSize, -5f, colors.surface, outline)
        rotate(-5f, pivot = front + Offset(cardSize.width / 2f, cardSize.height / 2f)) {
            val middle = front.y + cardSize.height / 2f
            drawCircle(colors.selectedTabBg, cardSize.height * 0.15f, Offset(front.x + cardSize.width * 0.23f, middle))
            val lineStart = front.x + cardSize.width * 0.45f
            val lineY = middle - 4.dp.toPx()
            drawLine(outline, Offset(lineStart, lineY), Offset(front.x + cardSize.width * 0.80f, lineY), 2.dp.toPx(), StrokeCap.Round)
            val secondLineY = middle + 4.dp.toPx()
            drawLine(outline, Offset(lineStart, secondLineY), Offset(front.x + cardSize.width * 0.65f, secondLineY), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawSubscriptionCard(topLeft: Offset, cardSize: Size, angle: Float, fill: Color, outline: Color) {
    rotate(angle, pivot = topLeft + Offset(cardSize.width / 2f, cardSize.height / 2f)) {
        val corner = CornerRadius(10.dp.toPx())
        drawRoundRect(fill, topLeft, cardSize, corner)
        drawRoundRect(outline, topLeft, cardSize, corner, style = Stroke(TrackerDimensions.outlineWidth.toPx()))
    }
}
