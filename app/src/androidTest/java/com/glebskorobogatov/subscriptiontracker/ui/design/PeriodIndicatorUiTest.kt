package com.glebskorobogatov.subscriptiontracker.ui.design

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.SubscriptionsPreviewData
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.SubscriptionsShowcase
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PeriodIndicatorUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun activeCardsShowAllThreeColorsAndTheAccuratePeriodInLightTheme() =
        checkCards(Theme.LIGHT, LightTrackerColors, "light")

    @Test fun activeCardsShowAllThreeColorsAndTheAccuratePeriodInDarkTheme() =
        checkCards(Theme.DARK, DarkTrackerColors, "dark")

    private fun checkCards(theme: Theme, colors: TrackerColors, suffix: String) {
        val today = LocalDate.of(2028, 6, 8)
        val sample = SubscriptionsPreviewData.video
        val rows = listOf(
            sample.copy(id = UUID(0, 21), name = "Музыка", eventDate = today, remainingDays = 0, remainingFraction = 0.0),
            sample.copy(id = UUID(0, 22), name = "Книги", eventDate = today.plusDays(7), remainingDays = 7, remainingFraction = 7.0 / 30),
            sample.copy(id = UUID(0, 23), name = "Видео", eventDate = today.plusDays(9), remainingDays = 9, remainingFraction = 9.0 / 30),
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                SubscriptionsShowcase(SubscriptionsPreviewData.content(active = rows, cancelledRows = emptyList()), theme)
            }
        }
        saveScreenshot(suffix)
        val fills = listOf(colors.statusRenewalImminent, colors.statusSoon, colors.statusCalm)
        rows.zip(fills).forEach { (row, fill) ->
            compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasTestTag("subscription_${row.id}"))
            val days = row.remainingDays
            compose.onNodeWithTag("subscription_${row.id}").assertTextContains(
                if (days == 0L) "Сегодня" else "$days дн.", substring = true,
            )
            val progress = compose.onNodeWithTag("subscription_progress_${row.id}", useUnmergedTree = true)
            progress.assertRangeInfoEquals(ProgressBarRangeInfo(checkNotNull(row.remainingFraction).toFloat(), 0f..1f))
            val pixels = progress.captureToImage().toPixelMap()
            assertEquals("Visible period fill for ${row.name}", fill.toArgb(), pixels[pixels.height / 2, pixels.height / 2].toArgb())
            assertEquals(colors.divider.toArgb(), pixels[pixels.width / 2, pixels.height / 2].toArgb())
        }
    }

    private fun saveScreenshot(suffix: String) {
        val directory = checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
        val file = File(directory, "r2-period-indicators-$suffix.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { output ->
            assertTrue(compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output))
        }
    }
}
