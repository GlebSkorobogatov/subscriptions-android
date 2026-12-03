package com.glebskorobogatov.subscriptiontracker.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.settings.Settings
import com.glebskorobogatov.subscriptiontracker.notifications.NotificationAccess
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsNotificationRedesignUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun statusUsesCurrentPermissionAndAndroidSettingsActionDelegates() {
        var access by mutableStateOf<NotificationAccess?>(null)
        var opens = 0
        compose.setContent {
            TrackerTheme {
                SettingsPane(
                    state = SettingsUiState(SettingsPhase.Content, Settings()),
                    version = "0.1-test",
                    onTheme = {},
                    onOffset = { _, _ -> },
                    onRetryRead = {},
                    onRetryWrite = {},
                    notifications = access,
                    onNotificationSettings = { opens++ },
                )
            }
        }
        val status = compose.onNodeWithTag("settings_notification_status")
        val action = compose.onNodeWithTag("settings_android_notifications")
        status.assertDoesNotExist()
        action.assertDoesNotExist()

        val states = listOf(
            NotificationAccess(false, false, false) to R.string.notifications_permission_required,
            NotificationAccess(true, false, true) to R.string.notifications_system_disabled,
            NotificationAccess(true, true, true) to R.string.notifications_allowed,
        )
        for ((value, label) in states) {
            compose.runOnIdle { access = value }
            status.performScrollTo().assertTextContains(compose.activity.getString(label))
        }
        compose.runOnIdle { access = NotificationAccess(true, true, false) }
        status.assertTextContains(compose.activity.getString(R.string.notifications_payment_disabled))
        action.performScrollTo().assertHeightIsAtLeast(48.dp).assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, opens) }
    }
}
