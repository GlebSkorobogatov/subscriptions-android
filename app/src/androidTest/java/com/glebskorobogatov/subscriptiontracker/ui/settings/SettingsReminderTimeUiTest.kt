package com.glebskorobogatov.subscriptiontracker.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.data.settings.Settings
import com.glebskorobogatov.subscriptiontracker.ui.assertClockTime
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsReminderTimeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun clockSwipeAndArrowsEditDraftCancelDiscardsAndRestoreKeepsDraft() {
        var settings by mutableStateOf(Settings(renewalOffsets = setOf(7, 0)))
        val writes = mutableListOf<LocalTime>()
        val restore = StateRestorationTester(compose)
        restore.setContent {
            TrackerTheme {
                SettingsPane(SettingsUiState(SettingsPhase.Content, settings), "test", {}, { _, _ -> }, {}, {},
                    onReminderTime = { time ->
                        writes += time
                        settings = settings.copy(reminderLocalTime = time)
                    })
            }
        }
        val card = compose.onNodeWithTag("settings_time")
        card.performScrollTo().assertClockTime("09:00").performClick()
        compose.onNodeWithTag("settings_time_increase_0").assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Увеличить десятки часов")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.onNodeWithTag("settings_time_edit_digit_3").performScrollTo().performTouchInput { swipeUp() }
        compose.onNodeWithTag("settings_time_draft").assertClockTime("19:01")
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("settings_time_draft").assertClockTime("19:01")
        compose.onNodeWithTag("settings_time_cancel").performClick()
        card.assertClockTime("09:00")
        compose.runOnIdle { assertEquals(emptyList<LocalTime>(), writes) }

        card.performClick()
        compose.onNodeWithTag("settings_time_decrease_1").performClick()
        compose.onNodeWithTag("settings_time_confirm").performClick()
        card.assertClockTime("08:00")
        compose.runOnIdle {
            assertEquals(listOf(LocalTime.of(8, 0)), writes)
            assertEquals(setOf(7, 0), settings.renewalOffsets)
        }
    }

    @Test fun narrowLargeFontClockKeepsAllDigitControlsAndButtonsUsable() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                Box(Modifier.widthIn(max = 320.dp).fillMaxSize()) {
                    TrackerTheme {
                        SettingsPane(SettingsUiState(SettingsPhase.Content, Settings(reminderLocalTime = LocalTime.of(23, 59))),
                            "test", {}, { _, _ -> }, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithTag("settings_time").performScrollTo().assertClockTime("23:59").performClick()
        compose.onNodeWithTag("settings_time_draft").assertClockTime("23:59")
        for (digit in 0..3) for (direction in listOf("increase", "decrease")) {
            compose.onNodeWithTag("settings_time_${direction}_$digit").performScrollTo()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertIsDisplayed()
        }
        compose.onNodeWithTag("settings_time_confirm").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("settings_time_cancel").assertIsDisplayed().performClick()
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
    }
}
