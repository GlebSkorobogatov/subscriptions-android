package com.glebskorobogatov.subscriptiontracker.ui.design

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val REVEAL_MILLIS = 450
private const val CAPTURE_TIMEOUT_MILLIS = 120L
private const val CLICK_VALID_MILLIS = 1_000L
private const val MAX_CAPTURE_PIXELS = 3_000_000
private val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealController?> { null }

@Composable
internal fun TrackerThemeReveal(
    theme: Theme,
    window: Window,
    animationsEnabled: Boolean,
    content: @Composable () -> Unit,
) {
    val targetDark = resolveDarkTheme(theme, isSystemInDarkTheme())
    val controller = remember(window) { ThemeRevealController(window) }
    val duration = trackerMotionDuration(animationsEnabled, REVEAL_MILLIS)
    var displayedDark by remember { mutableStateOf(targetDark) }
    var transition by remember { mutableStateOf<ThemeRevealFrame?>(null) }

    LaunchedEffect(targetDark, duration) {
        if (duration == 0 || targetDark == displayedDark) {
            transition = null
            displayedDark = targetDark
            return@LaunchedEffect
        }

        // Keep the old palette drawn until a single copy of that frame is available. The visible
        // navigation and editor composition stay mounted beneath the animation.
        val frame = withTimeoutOrNull(CAPTURE_TIMEOUT_MILLIS) { controller.captureFrame(theme, displayedDark) }
        transition = frame
        displayedDark = targetDark
        if (frame != null) {
            frame.progress.animateTo(1f, tween(duration, easing = FastOutSlowInEasing))
            transition = null
        }
    }

    val barPalettes by remember {
        derivedStateOf { transition?.barPalettes(displayedDark) ?: (displayedDark to displayedDark) }
    }
    val (statusDark, navigationDark) = barPalettes
    SideEffect {
        controller.syncWindow(displayedDark, statusDark, navigationDark)
    }
    CompositionLocalProvider(LocalThemeReveal provides controller) {
        Box(Modifier.fillMaxSize().onGloballyPositioned(controller::positionContent)
            .drawWithContent {
                drawContent()
                transition?.let { drawPreviousPalette(it) }
            }) {
            TrackerThemePalette(displayedDark, content)
        }
    }
}

@Composable
internal fun rememberThemeRevealClick(theme: Theme, onTheme: (Theme) -> Unit): ThemeRevealClick {
    val controller = LocalThemeReveal.current
    val callback by rememberUpdatedState(onTheme)
    return remember(theme, controller) { ThemeRevealClick { position ->
        controller?.noteSelection(theme, position)
        callback(theme)
    } }
}

internal class ThemeRevealClick(private val onClick: (Offset?) -> Unit) {
    private var thumbnail: LayoutCoordinates? = null

    fun positionThumbnail(coordinates: LayoutCoordinates) {
        thumbnail = coordinates
    }

    fun select() {
        val coordinates = thumbnail?.takeIf { it.isAttached }
        val center = coordinates?.localToWindow(Offset(coordinates.size.width / 2f, coordinates.size.height / 2f))
        onClick(center)
    }
}

private class ThemeRevealController(private val window: Window) {
    private data class Selection(val theme: Theme, val center: Offset, val atMillis: Long)

    private val handler = Handler(Looper.getMainLooper())
    private var selection: Selection? = null
    private var content: LayoutCoordinates? = null
    private var windowDark: Boolean? = null
    private var bars: Pair<Boolean, Boolean>? = null
    private var captureInProgress = false

    fun positionContent(coordinates: LayoutCoordinates) {
        content = coordinates
    }

    fun noteSelection(theme: Theme, center: Offset?) {
        // The process configuration can still carry the explicit override until Android clears it.
        val couldChangePalette = theme == Theme.SYSTEM || (theme == Theme.DARK) != windowDark
        selection = center?.takeIf { it.x.isFinite() && it.y.isFinite() && couldChangePalette }
            ?.let { Selection(theme, it, SystemClock.uptimeMillis()) }
    }

    fun syncWindow(dark: Boolean, statusDark: Boolean, navigationDark: Boolean) {
        if (windowDark != dark) {
            val background = if (dark) DarkTrackerColors.background else LightTrackerColors.background
            window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
            windowDark = dark
        }
        if (bars != (statusDark to navigationDark)) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !statusDark
                isAppearanceLightNavigationBars = !navigationDark
            }
            bars = statusDark to navigationDark
        }
    }

    suspend fun captureFrame(theme: Theme, previousDark: Boolean): ThemeRevealFrame? {
        val selection = selection.also { selection = null }
        val coordinates = content?.takeIf { it.isAttached } ?: return null
        val size = coordinates.size
        if (size.width <= 0 || size.height <= 0 || captureInProgress) return null
        val position = coordinates.positionInWindow()
        val left = position.x.roundToInt()
        val top = position.y.roundToInt()
        val bounds = Rect(left, top, left + size.width, top + size.height)
        val center = selection?.takeIf {
            it.theme == theme && SystemClock.uptimeMillis() - it.atMillis <= CLICK_VALID_MILLIS
        }?.let { it.center - position }
        val pixels = size.width.toDouble() * size.height
        val scale = if (pixels > MAX_CAPTURE_PIXELS) sqrt(MAX_CAPTURE_PIXELS / pixels) else 1.0
        val bitmap = Bitmap.createBitmap(
            (size.width * scale).roundToInt().coerceAtLeast(1),
            (size.height * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        captureInProgress = true
        return suspendCancellableCoroutine { continuation ->
            fun complete(result: Int) {
                captureInProgress = false
                if (result == PixelCopy.SUCCESS && continuation.isActive) {
                    continuation.resume(ThemeRevealFrame(bitmap.asImageBitmap(), size, center, previousDark))
                } else {
                    bitmap.recycle()
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            // Android 12 can wait for the GPU readback inside request(), before notifying the listener.
            Dispatchers.IO.dispatch(continuation.context, Runnable {
                try {
                    PixelCopy.request(window, bounds, bitmap, ::complete, handler)
                } catch (_: IllegalArgumentException) {
                    handler.post { complete(PixelCopy.ERROR_SOURCE_INVALID) }
                }
            })
        }
    }
}

private class ThemeRevealFrame(
    val image: ImageBitmap,
    val size: IntSize,
    val center: Offset?,
    private val previousDark: Boolean,
) {
    val progress = Animatable(0f)
    val path = Path()
    val farthestCorner = center?.let { revealRadius(it, Size(size.width.toFloat(), size.height.toFloat())) } ?: 0f

    fun barPalettes(dark: Boolean): Pair<Boolean, Boolean> {
        if (center == null) {
            val visiblePalette = if (progress.value < 0.5f) previousDark else dark
            return visiblePalette to visiblePalette
        }
        val radius = progress.value * farthestCorner
        val statusDark = if ((Offset(size.width * 0.17f, 0f) - center).getDistance() <= radius) dark else previousDark
        val navigationDark = if ((Offset(size.width / 2f, size.height.toFloat()) - center).getDistance() <= radius) dark else previousDark
        return statusDark to navigationDark
    }
}

internal fun revealRadius(center: Offset, size: Size): Float =
    hypot(max(center.x, size.width - center.x), max(center.y, size.height - center.y))

private fun DrawScope.drawPreviousPalette(frame: ThemeRevealFrame) {
    if (frame.size != IntSize(size.width.roundToInt(), size.height.roundToInt())) return
    val fraction = frame.progress.value
    val center = frame.center
    if (center == null) {
        drawImage(frame.image, dstSize = frame.size, alpha = 1f - fraction)
    } else {
        frame.path.rewind()
        frame.path.addOval(ComposeRect(center, frame.farthestCorner * fraction))
        clipPath(frame.path, ClipOp.Difference) { drawImage(frame.image, dstSize = frame.size) }
    }
}
