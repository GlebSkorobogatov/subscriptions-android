package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import kotlin.math.roundToInt

internal enum class PeriodTone { HIDDEN, NEUTRAL, CALM, SOON, IMMINENT }

/** Use the calendar projection at its original precision for both thresholds. */
internal fun periodTone(fraction: Double?, days: Long?, state: SubscriptionState): PeriodTone = when {
    state == SubscriptionState.ARCHIVED -> PeriodTone.HIDDEN
    state == SubscriptionState.ACTIVE && days == 0L -> PeriodTone.IMMINENT
    fraction == null || fraction !in 0.0..1.0 -> PeriodTone.HIDDEN
    state == SubscriptionState.CANCELLED || days == null || days < 0L -> PeriodTone.NEUTRAL
    fraction <= 0.10 && days <= 3L -> PeriodTone.IMMINENT
    fraction <= 0.30 && days <= 7L -> PeriodTone.SOON
    else -> PeriodTone.CALM
}

@Composable
fun TrackerPeriodIndicator(fraction: Double?, days: Long?, state: SubscriptionState,
    description: String, modifier: Modifier = Modifier, indicatorModifier: Modifier = Modifier) {
    val colors = TrackerDesign.colors
    val tone = periodTone(fraction, days, state)
    val fill = when (tone) {
        PeriodTone.HIDDEN -> return
        PeriodTone.NEUTRAL -> colors.textSecondary
        PeriodTone.CALM -> colors.statusCalm
        PeriodTone.SOON -> colors.statusSoon
        PeriodTone.IMMINENT -> colors.statusRenewalImminent
    }
    val value = if (state == SubscriptionState.ACTIVE && days == 0L) 0.0 else requireNotNull(fraction)
    val label = stringResource(R.string.tracker_period_remaining,(value*100).roundToInt())
    Box(modifier.fillMaxWidth().height(TrackerDimensions.progressHeight)) {
        Canvas(Modifier.fillMaxSize().then(indicatorModifier).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(),0f..1f)
            stateDescription = "$description. $label"
        }) {
            val radius = CornerRadius(size.height/2)
            drawRoundRect(colors.divider,cornerRadius = radius)
            if (value > 0.0 || tone == PeriodTone.IMMINENT) {
                // A dot keeps today's renewal and sub-pixel color fills visible at the leading edge.
                val minimumWidth = if (tone == PeriodTone.NEUTRAL) 0f else minOf(size.width, size.height)
                val width = maxOf((size.width * value).toFloat(), minimumWidth)
                drawRoundRect(fill, size = Size(width, size.height), cornerRadius = radius)
            }
        }
    }
}

/** Short feedback supplied only by a caller which has received a successful commit.
 * No timers, navigation, mutation or speculative success is owned by this component. */
@Composable
fun TrackerSuccessCapsule(message: String, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    Box(
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .shadow(2.dp, TrackerShapes.capsule)
            .background(TrackerDesign.colors.surfaceRaised, TrackerShapes.capsule),
    ) {
        Row(Modifier.padding(start = 16.dp, end = if (onDismiss == null) 16.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Check,null,tint = TrackerDesign.colors.statusCalm)
            Text(message, Modifier.weight(1f, fill = false).padding(vertical = 12.dp), color = TrackerDesign.colors.textPrimary)
            if (onDismiss != null) {
                IconButton(onDismiss, Modifier.size(TrackerDimensions.minimumTouchTarget)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.dismiss_operation_feedback),
                        tint = TrackerDesign.colors.textPrimary)
                }
            }
        }
    }
}

@Composable
fun TrackerLoading(message: String, modifier: Modifier = Modifier) {
    Column(modifier,verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
        CircularProgressIndicator(color = TrackerDesign.colors.textSecondary)
        Text(message)
    }
}

@Composable
fun TrackerEmpty(title: String, message: String, modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null) {
    Column(modifier,verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
        Text(title,style = MaterialTheme.typography.titleLarge,modifier = Modifier.semantics { heading() })
        Text(message,color = TrackerDesign.colors.textSecondary)
        action?.invoke()
    }
}

/** Caller chooses the specific forecast/calendar/storage copy and retry; these states never merge. */
@Composable
fun TrackerError(message: String, retryLabel: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    TrackerSummaryCard(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Warning,null,tint = TrackerDesign.colors.error)
            Text(message,Modifier.weight(1f).semantics { error(message); liveRegion = LiveRegionMode.Polite },
                color = TrackerDesign.colors.textPrimary)
        }
        TrackerTextButton(retryLabel,onRetry)
    }
}

@Composable
fun TrackerStatusLabel(text: String, modifier: Modifier = Modifier, secondary: Boolean = false,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text,modifier,style = style,color = if(secondary) TrackerDesign.colors.textSecondary else TrackerDesign.colors.textPrimary)
}
