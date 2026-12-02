package com.glebskorobogatov.subscriptiontracker.ui.subscriptions

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import kotlin.math.roundToInt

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
