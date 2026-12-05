package com.glebskorobogatov.subscriptiontracker.ui.design

import android.app.UiModeManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.glebskorobogatov.subscriptiontracker.app.applicationNightMode
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeRevealGeometryTest {
    @Test fun revealFromThumbnailReachesEveryCornerInPortraitAndLandscape() {
        for (size in listOf(Size(1080f, 2340f), Size(2340f, 1080f))) {
            val center = Offset(size.width * 0.83f, size.height * 0.32f)
            val farthest = Offset(0f, size.height)
            val radius = revealRadius(center, size)
            assertEquals((center - farthest).getDistance(), radius, 0.001f)
            val corners = listOf(Offset.Zero, Offset(size.width, 0f), farthest, Offset(size.width, size.height))
            assertTrue(corners.all { (center - it).getDistance() <= radius + 0.001f })
        }
    }

    @Test fun explicitThemesPersistOverridesAndSystemClearsTheOverride() {
        assertEquals(UiModeManager.MODE_NIGHT_NO, applicationNightMode(Theme.LIGHT))
        assertEquals(UiModeManager.MODE_NIGHT_YES, applicationNightMode(Theme.DARK))
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, applicationNightMode(Theme.SYSTEM))
        for (systemDark in listOf(false, true)) {
            assertEquals(false, resolveDarkTheme(Theme.LIGHT, systemDark))
            assertEquals(true, resolveDarkTheme(Theme.DARK, systemDark))
            assertEquals(systemDark, resolveDarkTheme(Theme.SYSTEM, systemDark))
        }
    }
}
