package com.glebskorobogatov.subscriptiontracker.ui.design

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.VectorDrawable
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.glebskorobogatov.subscriptiontracker.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ThemeLaunchResourcesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun startingWindowAndComposeAgreeForLightAndDarkConfigurations() {
        for (dark in listOf(false, true)) {
            val resources = themedContext(dark).obtainStyledAttributes(intArrayOf(
                android.R.attr.windowBackground,
                android.R.attr.windowLightStatusBar,
                android.R.attr.windowLightNavigationBar,
                android.R.attr.windowSplashScreenBackground,
                android.R.attr.windowSplashScreenAnimatedIcon,
            ))
            try {
                val expected = (if (dark) DarkTrackerColors else LightTrackerColors).background.toArgb()
                assertEquals(expected, resources.getColor(0, Color.MAGENTA))
                assertEquals(expected, resources.getColor(3, Color.MAGENTA))
                val logo = resources.getDrawable(4)
                assertTrue(logo is VectorDrawable)
                assertEquals(!dark, resources.getBoolean(1, dark))
                assertEquals(!dark, resources.getBoolean(2, dark))
                assertFitsAdaptiveSafeZone(logo as VectorDrawable)
            } finally {
                resources.recycle()
            }
        }
    }

    @Test fun launcherUsesVectorForegroundWithinTheAdaptiveSafeZone() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val foreground = icon.foreground
        assertTrue(foreground is VectorDrawable)
        assertFitsAdaptiveSafeZone(foreground as VectorDrawable)
    }

    private fun themedContext(dark: Boolean): Context {
        val configuration = Configuration().apply {
            uiMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return ContextThemeWrapper(context.createConfigurationContext(configuration), R.style.Theme_SubscriptionTracker)
    }

    private fun assertFitsAdaptiveSafeZone(logo: VectorDrawable) {
        for (size in listOf(108, 432, 864)) {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            logo.setBounds(0, 0, size, size)
            logo.draw(Canvas(bitmap))
            val pixels = IntArray(size * size)
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
            bitmap.recycle()

            val safeRadius = size * (33f / 108f)
            var painted = 0
            pixels.forEachIndexed { index, color ->
                if (Color.alpha(color) >= 128) {
                    val dx = index % size + 0.5f - size / 2f
                    val dy = index / size + 0.5f - size / 2f
                    assertTrue(hypot(dx, dy) <= safeRadius)
                    painted++
                }
            }
            assertTrue(painted > pixels.size / 10)
        }
    }
}
