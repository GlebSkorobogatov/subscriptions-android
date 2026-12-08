package com.glebskorobogatov.subscriptiontracker.ui.design

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext

internal val LocalTrackerAnimations = staticCompositionLocalOf { true }
private val LocalTrackerSystemScale = compositionLocalOf<Float?> { null }

@Composable
internal fun ProvideTrackerMotion(animationsEnabled: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTrackerAnimations provides animationsEnabled,
        LocalTrackerSystemScale provides rememberSystemAnimatorScale(),
        content = content,
    )
}

@Composable
internal fun trackerMotionDuration(
    animationsEnabled: Boolean = LocalTrackerAnimations.current,
    animatedMillis: Int = TrackerMotion.transitionMillis,
): Int {
    if (!animationsEnabled) return 0
    val scale = LocalTrackerSystemScale.current ?: rememberSystemAnimatorScale()
    return TrackerMotion.durationMillis(animationsEnabled, scale, animatedMillis)
}

@Composable
private fun rememberSystemAnimatorScale(): Float {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    // The window recomposer publishes this scale. A test recomposer omits it, and a positive
    // value must not hide animator_duration_scale = 0, so the global setting is read as well.
    val composed = scope.coroutineContext[MotionDurationScale]?.scaleFactor
    var stored by remember(resolver) { mutableFloatStateOf(animatorDurationScale(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { stored = animatorDurationScale(resolver) }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),false,observer)
        stored = animatorDurationScale(resolver)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return if (!stored.isFinite() || stored <= 0f) stored else composed ?: stored
}
private fun animatorDurationScale(resolver: ContentResolver): Float =
    Settings.Global.getFloat(resolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)
