package com.glebskorobogatov.subscriptiontracker.app

import android.app.UiModeManager
import android.content.Context
import android.util.Log
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme

/** Persists the DataStore choice with Android so the next starting window can use it. */
internal class PlatformAppNightMode(context: Context) {
    private val manager: UiModeManager? = context.getSystemService(UiModeManager::class.java)
    private var applied: Theme? = null

    fun apply(theme: Theme) {
        val service = manager ?: return
        if (theme == applied) return
        try {
            service.setApplicationNightMode(applicationNightMode(theme))
            applied = theme
        } catch (_: RuntimeException) {
            // DataStore remains authoritative and Compose can still present the selected palette.
            Log.w("PlatformAppNightMode", "Unable to synchronize the Android starting window")
        }
    }
}

internal fun applicationNightMode(theme: Theme): Int = when (theme) {
    Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
    Theme.DARK -> UiModeManager.MODE_NIGHT_YES
    // The per-app API maps AUTO to UI_MODE_NIGHT_UNDEFINED, removing the package override.
    Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
}
