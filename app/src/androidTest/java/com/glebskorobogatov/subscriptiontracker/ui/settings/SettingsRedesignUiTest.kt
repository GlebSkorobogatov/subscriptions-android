package com.glebskorobogatov.subscriptiontracker.ui.settings

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.ui.assertClockTime
import com.glebskorobogatov.subscriptiontracker.ui.openSettingsOffsets
import com.glebskorobogatov.subscriptiontracker.ui.revealSettingsTouchTarget
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real activity, DataStore and window on API 31. TalkBack itself is not claimed here. */
class SettingsRedesignUiTest {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @Before fun ready() {
        shell("settings put global animator_duration_scale 1")
        shell("settings put system font_scale 1")
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("bottom_navigation").fetchSemanticsNodes().isNotEmpty() }
    }
    @After fun restore() {
        shell("settings put global animator_duration_scale 1")
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        shell("settings put system font_scale 1")
        awaitWindowConfiguration(1f, Configuration.ORIENTATION_PORTRAIT)
    }
    private fun awaitWindowConfiguration(fontScale: Float, orientation: Int) {
        compose.waitUntil(10_000) {
            var matches = false
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<IsolatedMainActivity>().singleOrNull()
                matches = activity?.resources?.configuration?.let {
                    it.orientation == orientation && it.fontScale == fontScale
                } == true
            }
            matches
        }
        compose.waitForIdle()
    }
    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { parcel ->
            java.io.FileInputStream(parcel.fileDescriptor).bufferedReader().use { it.readText() }
        }
    }
    private fun openSettings() {
        val settingsTab = compose.onNodeWithTag("tab_settings")
        compose.waitUntil(5_000) { settingsTab.isDisplayed() }
        settingsTab.performClick()
        compose.onNodeWithTag("settings_screen").assertExists()
    }
    private fun assertOneTheme(selected: String) {
        for(name in listOf("LIGHT","DARK","SYSTEM")) {
            val node = compose.onNodeWithTag("settings_theme_$name")
            if(name == selected) node.assertIsSelected() else node.assertIsNotSelected()
            node.assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.RadioButton))
            node.assertHeightIsAtLeast(48.dp)
        }
        compose.onAllNodesWithTag("settings_theme_check",useUnmergedTree = true).assertCountEquals(1)
    }
    private fun revealSettings() {
        val screen = compose.onNodeWithTag("settings_screen")
        val offset = screen.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        if(offset > 1f) screen.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f,-offset) }
        compose.waitForIdle()
    }
    private fun choose(theme: String) {
        compose.onNodeWithTag("settings_theme_$theme").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings_theme_$theme").fetchSemanticsNodes().any {
            it.config.getOrElse(SemanticsProperties.Selected) { false } && !it.config.contains(SemanticsProperties.Disabled)
        } }
        assertOneTheme(theme)
    }
    @Test fun thumbnailsSelectExactlyOneThemeAndUpdateBarsWithoutRestart() {
        openSettings()
        assertOneTheme("SYSTEM")
        choose("LIGHT")
        compose.onNodeWithTag("theme_light").assertExists()
        compose.activityRule.scenario.onActivity {
            assertTrue(WindowCompat.getInsetsController(it.window,it.window.decorView).isAppearanceLightStatusBars)
            assertTrue(WindowCompat.getInsetsController(it.window,it.window.decorView).isAppearanceLightNavigationBars)
        }
        choose("DARK")
        compose.onNodeWithTag("theme_dark").assertExists()
        compose.activityRule.scenario.onActivity {
            assertFalse(WindowCompat.getInsetsController(it.window,it.window.decorView).isAppearanceLightStatusBars)
            assertFalse(WindowCompat.getInsetsController(it.window,it.window.decorView).isAppearanceLightNavigationBars)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("settings_theme_DARK").assertIsSelected()
        compose.onNodeWithTag("theme_dark").assertExists()
        val systemDark = compose.activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        choose("SYSTEM")
        compose.onNodeWithTag(if(systemDark) "theme_dark" else "theme_light").assertExists()
        compose.onNodeWithTag("tab_settings").assertIsSelected()
    }
    @Test fun animationSwitchPersistsAndDoesNotResetRouteOrScroll() {
        openSettings()
        compose.onNodeWithTag("settings_animations").assertIsOn()
        compose.onNodeWithText("Включены").assertIsDisplayed()
        val scroll = {
            compose.onNodeWithTag("settings_screen").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        }
        val appearanceBounds = {
            listOf("settings_theme_LIGHT", "settings_theme_DARK", "settings_theme_SYSTEM", "settings_animations").map { tag ->
                compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            }
        }
        val before = scroll()
        val beforeBounds = appearanceBounds()
        compose.onNodeWithTag("settings_animations").performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings_animations").fetchSemanticsNodes().any {
            it.config.getOrElse(SemanticsProperties.ToggleableState) { androidx.compose.ui.state.ToggleableState.Indeterminate } ==
                androidx.compose.ui.state.ToggleableState.Off && !it.config.contains(SemanticsProperties.Disabled)
        } }
        compose.onNodeWithText("Выключены").assertIsDisplayed()
        compose.onNodeWithText("Сохраняем настройку…").assertDoesNotExist()
        assertEquals(before,scroll(),1f)
        assertEquals("Saving the setting must preserve appearance geometry", beforeBounds, appearanceBounds())
        compose.onNodeWithTag("tab_settings").assertIsSelected()
        val version = compose.onNodeWithTag("settings_version").performScrollTo().assertIsDisplayed()
        val offsetBeforeRecreation = scroll()
        assertTrue("The version test must save a scrolled viewport", offsetBeforeRecreation > before)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings_version").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("settings_screen").assertExists()
        compose.onNodeWithTag("tab_settings").assertIsSelected()
        assertEquals("Settings must restore the exact scroll offset", offsetBeforeRecreation, scroll(), 1f)
        version.assertIsDisplayed()
        compose.revealSettingsTouchTarget("settings_animations").assertIsOff().performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings_animations").fetchSemanticsNodes().any {
            it.config.getOrElse(SemanticsProperties.ToggleableState) { androidx.compose.ui.state.ToggleableState.Indeterminate } ==
                androidx.compose.ui.state.ToggleableState.On && !it.config.contains(SemanticsProperties.Disabled)
        } }
    }
    @Test fun offsetsStayGlobalAndArchiveReturns() {
        openSettings()
        compose.onNodeWithTag("settings_time").performScrollTo().assertHasClickAction()
        compose.onNodeWithTag("settings_time").assertClockTime("09:00")
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        compose.openSettingsOffsets()
        compose.onNodeWithText("Для всех активных подписок").assertExists()
        compose.onNodeWithText("Изменения сохраняются сразу.").assertExists()
        compose.onAllNodes(hasText("Индивидуальные",substring = true)).assertCountEquals(0)
        compose.onNodeWithTag("settings_payment_7").performScrollTo().performClick()
        compose.waitUntil(5_000) { offsetReady("settings_payment_7",true) }
        for(day in listOf(7,3,1)) {
            compose.onNodeWithTag("settings_payment_$day").performScrollTo().performClick()
            compose.waitUntil(5_000) { offsetReady("settings_payment_$day",false) }
        }
        compose.onNodeWithTag("settings_payment_0").assertIsOff()
        compose.onNode(hasText("Напоминания отключены.") and hasAnyAncestor(hasTestTag("settings_offsets_dialog"))).assertExists()
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithTag("settings_payment_offsets").performScrollTo().assert(hasText("Напоминания отключены."))
        compose.activityRule.scenario.recreate()
        compose.openSettingsOffsets()
        for(day in listOf(7,3,1,0)) compose.onNodeWithTag("settings_payment_$day").assertIsOff()
        compose.onNodeWithText("Готово").performClick()
        compose.revealSettingsTouchTarget("settings_archive").performTouchInput { click() }
        compose.onNodeWithTag("archive_screen").assertExists()
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithTag("settings_screen").assertExists()
        compose.onNodeWithTag("tab_settings").assertIsSelected()
    }
    @Test fun aboutShowsInstalledVersionAndLocalDataWithoutBackup() {
        openSettings()
        val activity = compose.activity
        val installedVersion = requireNotNull(activity.packageManager.getPackageInfo(activity.packageName, 0).versionName)
        assertTrue("The installed package must have a version name", installedVersion.isNotBlank())
        compose.onNodeWithTag("settings_version").performScrollTo().assertTextEquals("Версия $installedVersion")
        compose.onNodeWithText("Подписки, настройки и изображения хранятся на этом устройстве.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Локальный трекер подписок. Без аккаунта, банковских подключений и синхронизации с сервером.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Данные").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(hasText("Резерв",substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("Экспорт",substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("backup",substring = true,ignoreCase = true)).assertCountEquals(0)
    }
    @Test fun notificationSettingsOpensSystemScreenAndReflectsCurrentAccess() {
        openSettings()
        val manager = compose.activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val disabled = !manager.areNotificationsEnabled()
        val expected = if(disabled) "Запрещены" else "Разрешены"
        compose.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
        compose.revealSettingsTouchTarget("settings_android_notifications")
            .assert(hasText(if (disabled) "Разрешить уведомления" else "Системные уведомления")).performTouchInput { click() }
        val device = UiDevice.getInstance(instrumentation)
        assertNotNull("Tapping the app's notification settings must open Android Settings",
            device.wait(Until.findObject(By.pkg("com.android.settings")), 8_000))
        device.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Android может задерживать напоминания. Время задаётся по текущему местному времени устройства.").performScrollTo().assertIsDisplayed()
    }
    @Test fun largeFontAndLandscapeKeepLabelsAndTheLastSection() {
        shell("settings put system font_scale 2")
        // Android relaunches the activity for the font change. Wait for the new window.
        awaitWindowConfiguration(2f, Configuration.ORIENTATION_PORTRAIT)
        openSettings()
        compose.onNodeWithText("Светлая").assertIsDisplayed()
        compose.onNodeWithText("Тёмная").assertIsDisplayed()
        saveAppearanceScreenshot("font200-portrait")
        compose.onNodeWithText("Как в системе").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings_animations").performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("settings_version").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        awaitWindowConfiguration(2f, Configuration.ORIENTATION_LANDSCAPE)
        compose.onNodeWithText("Светлая").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings_version").performScrollTo().assertIsDisplayed()
        revealSettings()
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        saveAppearanceScreenshot("font200-landscape")
    }

    private fun saveAppearanceScreenshot(configuration: String) {
        val directory = checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
        val file = File(directory, "r2-settings-$configuration.png")
        file.parentFile?.mkdirs()
        val frame = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            file.outputStream().use { assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            frame.recycle()
        }
    }

    private fun offsetReady(tag: String,enabled: Boolean) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
        it.config.getOrElse(SemanticsProperties.ToggleableState) { androidx.compose.ui.state.ToggleableState.Indeterminate } ==
            (if(enabled) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off) &&
            !it.config.contains(SemanticsProperties.Disabled)
    }
    @Test fun systemAnimatorScaleZeroIsReadAsInstantMotion() {
        shell("settings put global animator_duration_scale 0")
        val scale = Settings.Global.getFloat(compose.activity.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE)
        assertEquals(0f,scale,0.001f)
        assertEquals(0,com.glebskorobogatov.subscriptiontracker.ui.design.TrackerMotion.durationMillis(true,scale))
        assertEquals(0,com.glebskorobogatov.subscriptiontracker.ui.design.TrackerMotion.durationMillis(false,scale))
    }
    @Test fun enabledDataStoreAnimationsHideAndCrossfadeInstantlyWhenSystemScaleIsZero() {
        try {
            shell("settings put global animator_duration_scale 0")
            val scale = Settings.Global.getFloat(compose.activity.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE)
            assertEquals(0f,scale,0.001f)
            compose.activityRule.scenario.recreate()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("bottom_navigation").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            compose.onNodeWithTag("tab_settings").performClick()
            compose.onNodeWithTag("settings_animations").assertIsOn()
            compose.onNodeWithText("Включены").assertIsDisplayed()
            compose.onNodeWithTag("tab_subscriptions").performClick()
            compose.onNodeWithTag("tab_subscriptions").assertIsSelected()
            compose.mainClock.autoAdvance = false
            val content = compose.onNodeWithText("Добавить подписку").fetchSemanticsNode().boundsInRoot
            val home = pixelsIn(content)
            compose.onNodeWithTag("tab_settings").performTouchInput {
                down(center)
                advanceEventTime(16)
                up()
            }
            var elapsed = 0
            while(compose.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isEmpty()) {
                compose.mainClock.advanceTimeByFrame()
                elapsed += 16
                if(elapsed > 1_000) fail("settings did not open after ${elapsed}ms")
            }
            // The new screen is composed before its first painted frame. Two frames is the draw,
            // not a 220 ms fade: a real fade would still be far from the settled pixels.
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            val entering = pixelsIn(content)
            compose.mainClock.advanceTimeBy(400)
            val entered = pixelsIn(content)
            assertInstant("root crossfade at ${elapsed}ms",home,entering,entered)
            compose.onNodeWithTag("settings_animations").assertIsOn()
            val range = compose.onNodeWithTag("settings_screen").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            assertTrue("settings content scrolls",range.maxValue() > range.value())
            val island = compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot
            val header = compose.onNodeWithTag("root_header").fetchSemanticsNode().boundsInRoot
            val islandShown = pixelsIn(island)
            val headerShown = pixelsIn(header)
            val settings = compose.onNodeWithTag("settings_screen")
            settings.performTouchInput {
                down(Offset(centerX, height * 0.75f))
                moveTo(Offset(centerX, height * 0.55f), delayMillis = 64)
                moveTo(Offset(centerX, height * 0.22f), delayMillis = 64)
            }
            try {
                // Keep the pointer down while sampling the chrome. Content would otherwise
                // keep moving under the former island bounds during scroll deceleration.
                repeat(2) { compose.mainClock.advanceTimeByFrame() }
                compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
                compose.onNodeWithTag("root_header").assertDoesNotExist()
                val islandHiding = pixelsIn(island)
                val headerHiding = pixelsIn(header)
                compose.mainClock.advanceTimeBy(280)
                val islandHidden = pixelsIn(island)
                val headerHidden = pixelsIn(header)
                // Light chrome can have almost the same brightness as its background.
                // Geometry above proves hide/show, while the pixels check for visual lag.
                assertInstant("island hide", islandShown, islandHiding, islandHidden, minChange = 0.005f)
                assertInstant("header hide", headerShown, headerHiding, headerHidden, minChange = 0.005f)
                settings.performTouchInput {
                    moveTo(Offset(centerX, height * 0.45f), delayMillis = 64)
                    moveTo(Offset(centerX, height * 0.75f), delayMillis = 64)
                }
                repeat(2) { compose.mainClock.advanceTimeByFrame() }
                assertEquals(island, compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot)
                assertEquals(header, compose.onNodeWithTag("root_header").fetchSemanticsNode().boundsInRoot)
                val islandShowing = pixelsIn(island)
                val headerShowing = pixelsIn(header)
                compose.mainClock.advanceTimeBy(280)
                assertInstant("island show", islandHidden, islandShowing, pixelsIn(island), minChange = 0.005f)
                assertInstant("header show", headerHidden, headerShowing, pixelsIn(header), minChange = 0.005f)
            } finally {
                settings.performTouchInput { cancel() }
            }
        } finally {
            compose.mainClock.autoAdvance = true
            shell("settings put global animator_duration_scale 1")
            try {
                if(compose.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty()) revealSettings()
            } catch(_: Throwable) {
                // Cleanup must not replace the assertion that already failed.
            }
        }
    }
    private fun pixelsIn(bounds: Rect): FloatArray {
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val x0 = bounds.left.toInt().coerceIn(0,pixels.width - 1)
        val x1 = (bounds.right.toInt() - 1).coerceIn(0,pixels.width - 1)
        val y0 = bounds.top.toInt().coerceIn(0,pixels.height - 1)
        val y1 = (bounds.bottom.toInt() - 1).coerceIn(0,pixels.height - 1)
        val columns = (x1 - x0) / 3 + 1
        val rows = (y1 - y0) / 3 + 1
        return FloatArray(columns * rows) { index ->
            val x = x0 + index % columns * 3
            val y = y0 + index / columns * 3
            val color = pixels[x,y]
            (color.red + color.green + color.blue) / 3f
        }
    }

    private fun assertInstant(name: String, before: FloatArray, early: FloatArray, late: FloatArray, minChange: Float = 0.02f) {
        assertTrue("$name samples must cover the same region", late.isNotEmpty() && before.size == late.size && early.size == late.size)
        // Compare corresponding positions so darker and lighter pixels cannot cancel.
        val moved = late.indices.map { kotlin.math.abs(before[it] - late[it]) }.average()
        val residual = late.indices.map { kotlin.math.abs(early[it] - late[it]) }.average()
        assertTrue("$name pixels did not change enough: delta=$moved", moved > minChange)
        assertTrue("$name was still moving after the first frames: delta=$moved residual=$residual", residual <= 0.012 && residual <= moved * 0.25)
    }
}
