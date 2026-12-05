package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

internal fun Modifier.rootScrollEdges(
    background: Color,
    topInset: Dp,
    scrolledPastTop: () -> Boolean,
    bottomFade: () -> Float,
) = drawWithCache {
    val bottomDepth = TrackerChrome.edgeFadeDepth.toPx().coerceAtMost(size.height / 2f)
    val depth = (topInset + TrackerDimensions.navigationGap + TrackerChrome.edgeFadeDepth)
        .toPx().coerceAtMost(size.height / 2f)
    if (depth <= 0f || size.width == 0f) return@drawWithCache onDrawWithContent { drawContent() }

    val radius = 11.dp.toPx()
    val renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
    val frame = obtainGraphicsLayer()
    val blur = obtainGraphicsLayer().apply { this.renderEffect = renderEffect }
    val glass = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
    val width = size.width.roundToInt()
    val glassSize = IntSize(width, ceil(depth).toInt())
    val sample = IntSize(width, ceil(depth + 2 * radius).toInt().coerceAtMost(size.height.roundToInt()))
    val mask = Brush.verticalGradient(
        0f to Color.White,
        (topInset.toPx() / depth).coerceIn(0f, 0.72f) to Color.White,
        1f to Color.Transparent,
        endY = depth,
    )
    val tint = Brush.verticalGradient(
        listOf(background.copy(alpha = 0.72f), background.copy(alpha = 0.16f)), endY = depth,
    )
    val fallback = Brush.verticalGradient(listOf(background.copy(alpha = 0.84f), Color.Transparent), endY = depth)
    val bottom = Brush.verticalGradient(
        listOf(background.copy(alpha = 0f), background),
        startY = size.height - bottomDepth, endY = size.height,
    )
    val topStrip = Size(size.width, depth)
    onDrawWithContent {
        val pastTop = scrolledPastTop()
        if (pastTop && renderEffect.isSupported() && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            // The unfiltered display list is recorded once. Only the top strip is rasterized
            // into effects layers, with extra sample pixels below it to avoid a blur seam.
            frame.record { this@onDrawWithContent.drawContent() }
            drawLayer(frame)
            blur.record(size = sample) { drawLayer(frame) }
            glass.record(size = glassSize) {
                drawLayer(blur)
                drawRect(tint, size = topStrip)
                drawRect(mask, size = Size(size.width, ceil(depth)), blendMode = BlendMode.DstIn)
            }
            drawLayer(glass)
        } else {
            drawContent()
            if (pastTop) drawRect(fallback, size = topStrip)
        }
        val fade = bottomFade()
        if (fade > 0f) {
            drawRect(
                bottom, topLeft = Offset(0f, size.height - bottomDepth),
                size = Size(size.width, bottomDepth), alpha = fade,
            )
        }
    }
}
