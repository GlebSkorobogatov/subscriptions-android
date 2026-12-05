package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.roundToInt

class RootScrollEdgesUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun topEffectDiffusesNeighboringPixelsWhileUntreatedContentStaysSharp() {
        compose.setContent {
            TrackerTheme {
                Canvas(
                    Modifier.fillMaxSize().testTag("test_glass")
                        .rootScrollEdges(Color.White, 24.dp, scrolledPastTop = { true }, bottomFade = { 0f }),
                ) {
                    val stripe = 4.dp.toPx().roundToInt().coerceAtLeast(1)
                    for (left in 0 until size.width.roundToInt() step stripe) {
                        drawRect(
                            if ((left / stripe) % 2 == 0) Color.Black else Color.White,
                            topLeft = Offset(left.toFloat(), 0f), size = Size(stripe.toFloat(), size.height),
                        )
                    }
                }
            }
        }
        val pixels = compose.onNodeWithTag("test_glass").captureToImage().toPixelMap()
        val stripe = with(compose.density) { 4.dp.roundToPx() }.coerceAtLeast(1)
        val center = (pixels.width / 2 / stripe) * stripe
        val neighbors = listOf(center - stripe / 2, center + stripe / 2, center + stripe + stripe / 2)
        fun contrastAt(y: Int): Float {
            val values = neighbors.map { pixels[it, y].red }
            return values.max() - values.min()
        }
        val nearStatusBar = with(compose.density) { 5.dp.roundToPx() }
        assertTrue("The blur must mix neighboring pixels beyond the effect of a tint", contrastAt(nearStatusBar) < 0.09f)
        assertTrue("Content below the strip must stay sharp", contrastAt(pixels.height / 2) > 0.9f)
    }
}
