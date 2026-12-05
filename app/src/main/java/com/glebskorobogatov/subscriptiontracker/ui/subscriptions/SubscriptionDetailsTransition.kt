@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.glebskorobogatov.subscriptiontracker.ui.subscriptions

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDesign
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import java.util.UUID
import kotlin.math.roundToInt

internal enum class SubscriptionTransitionPart { Card, Logo, Title, Amount }

private data class SubscriptionTransitionKey(val id: UUID, val part: SubscriptionTransitionPart)

private class SubscriptionTransition(
    val id: UUID,
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val duration: Int,
    val source: Boolean,
) {
    val bounds = BoundsTransform { _, _ -> tween(duration) }
}

private val LocalSubscriptionTransition = compositionLocalOf<SubscriptionTransition?> { null }

@Composable
internal fun SubscriptionTransitionScope(
    id: UUID?,
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope?,
    duration: Int,
    source: Boolean,
    content: @Composable () -> Unit,
) {
    val transition = remember(id, shared, visibility, duration, source) {
        if (id == null || visibility == null || duration == 0) null
        else SubscriptionTransition(id, shared, visibility, duration, source)
    }
    CompositionLocalProvider(LocalSubscriptionTransition provides transition, content = content)
}

@Composable
internal fun Modifier.subscriptionTransitionSource(id: UUID, part: SubscriptionTransitionPart): Modifier =
    subscriptionTransitionPart(id, part, source = true)

@Composable
internal fun Modifier.subscriptionTransitionTarget(id: UUID, part: SubscriptionTransitionPart): Modifier =
    subscriptionTransitionPart(id, part, source = false)

@Composable
private fun Modifier.subscriptionTransitionPart(id: UUID, part: SubscriptionTransitionPart, source: Boolean): Modifier {
    val transition = LocalSubscriptionTransition.current ?: return this
    if (transition.id != id || transition.source != source) return this
    val key = SubscriptionTransitionKey(id, part)
    return with(transition.shared) {
        val state = rememberSharedContentState(key)
        when (part) {
            SubscriptionTransitionPart.Logo -> sharedElement(state, transition.visibility, transition.bounds,
                zIndexInOverlay = 2f)
            SubscriptionTransitionPart.Card -> sharedBounds(state, transition.visibility,
                enter = EnterTransition.None, exit = fadeOut(tween(transition.duration)),
                boundsTransform = transition.bounds, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds)
            SubscriptionTransitionPart.Title, SubscriptionTransitionPart.Amount -> sharedBounds(state, transition.visibility,
                enter = fadeIn(tween(transition.duration)), exit = fadeOut(tween(transition.duration)),
                boundsTransform = transition.bounds, resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Fit),
                zIndexInOverlay = 1f)
        }
    }
}

@Composable
internal fun BoxScope.SubscriptionTransitionOutline(id: UUID) {
    val transition = LocalSubscriptionTransition.current ?: return
    if (transition.source || transition.id != id) return
    val color = TrackerDesign.colors.divider
    val state = with(transition.shared) {
        rememberSharedContentState(SubscriptionTransitionKey(id, SubscriptionTransitionPart.Card))
    }
    val modifier = with(transition.shared) {
        Modifier.matchParentSize().sharedBounds(state, transition.visibility,
            enter = fadeIn(tween(transition.duration)), exit = fadeOut(tween(transition.duration)),
            boundsTransform = transition.bounds, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds)
    }
    Canvas(modifier) {
        if (state.isMatchFound && transition.shared.isTransitionActive) {
            drawRoundRect(color, cornerRadius = CornerRadius(TrackerDimensions.cardRadius.toPx()),
                style = Stroke(TrackerDimensions.outlineWidth.toPx()))
        }
    }
}

// Scale and translation also work when an update leaves no matching card in the saved list viewport.
internal fun subscriptionDetailsEnter(durationMillis: Int): EnterTransition {
    if (durationMillis == 0) return EnterTransition.None
    return fadeIn(tween(durationMillis)) + scaleIn(tween(durationMillis), initialScale = 0.96f) +
        slideInVertically(tween(durationMillis), initialOffsetY = ::detailsTravel)
}

internal fun subscriptionDetailsExit(durationMillis: Int): ExitTransition {
    if (durationMillis == 0) return ExitTransition.None
    return fadeOut(tween(durationMillis)) + scaleOut(tween(durationMillis), targetScale = 0.96f) +
        slideOutVertically(tween(durationMillis), targetOffsetY = ::detailsTravel)
}

private fun detailsTravel(height: Int): Int = (height * 0.04f).roundToInt()
