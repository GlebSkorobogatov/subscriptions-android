package com.glebskorobogatov.subscriptiontracker.ui.settings

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.settings.Settings
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.ui.assertClockTime
import com.glebskorobogatov.subscriptiontracker.ui.design.DarkTrackerColors
import com.glebskorobogatov.subscriptiontracker.ui.design.LightTrackerColors
import com.glebskorobogatov.subscriptiontracker.ui.design.ProvideTrackerMotion
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.performWheelAction
import java.io.File
import java.time.LocalTime
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SettingsReminderTimeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun slowGesturesWrapBothDirectionsIndependentlyAndSnap() {
        val fixture = showSettings(LocalTime.of(23, 59))
        open("23:59")
        assertCentered("hours", "23")
        assertCentered("minutes", "59")

        step("hours", forward = true)
        assertCentered("hours", "00")
        assertCentered("minutes", "59")
        step("minutes", forward = true)
        assertCentered("hours", "00")
        assertCentered("minutes", "00")
        step("hours", forward = false)
        assertCentered("hours", "23")
        assertCentered("minutes", "00")
        step("minutes", forward = false)
        assertCentered("minutes", "59")
        compose.runOnIdle { assertTrue(fixture.writes.isEmpty()) }
    }

    @Test fun fastSwipeFollowsTouchAndContinuesAfterReleaseBeforeSnapping() {
        showSettings(LocalTime.of(9, 20))
        open("09:20")
        val item = "20"
        val initialCenter = itemCenter("minutes", item)
        compose.mainClock.autoAdvance = false
        try {
            wheel("minutes").performTouchInput {
                down(center)
                moveBy(Offset(0f, -height / 5f), delayMillis = 24)
            }
            compose.mainClock.advanceTimeByFrame()
            val draggedCenter = itemCenter("minutes", item)
            assertTrue("The row must already move under a finger held down", draggedCenter < initialCenter - 2f)
            wheel("minutes").performTouchInput {
                moveBy(Offset(0f, -height / 7f), delayMillis = 16)
                moveBy(Offset(0f, -height / 7f), delayMillis = 16)
                up()
            }
            compose.mainClock.advanceTimeByFrame()
            val released = wheelValue("minutes").toInt()
            compose.mainClock.advanceTimeBy(130)
            val gliding = wheelValue("minutes").toInt()
            assertTrue("The wheel must cross more rows after release", released != gliding)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        val chosen = wheelValue("minutes")
        assertTrue("A quick swipe must traverse multiple values", (chosen.toInt() - 20 + 60) % 60 in 2..40)
        assertCentered("minutes", chosen)
        assertCentered("hours", "09")
    }

    @Test fun touchingDuringInertiaStopsItAndRapidReverseGesturesKeepOneCenteredValue() {
        showSettings(LocalTime.of(9, 20))
        open("09:20")
        compose.mainClock.autoAdvance = false
        try {
            wheel("minutes").performTouchInput {
                swipe(start = bottomCenter - Offset(0f, height * .08f), end = topCenter + Offset(0f, height * .08f),
                    durationMillis = 72)
            }
            compose.mainClock.advanceTimeBy(48)
            wheel("minutes").performTouchInput { down(center) }
            compose.mainClock.advanceTimeByFrame()
            val stopped = wheelValue("minutes")
            compose.mainClock.advanceTimeBy(160)
            assertEquals("A new touch must interrupt the previous fling", stopped, wheelValue("minutes"))
            wheel("minutes").performTouchInput {
                moveBy(Offset(0f, height * .27f), delayMillis = 100)
                up()
                advanceEventTime(32)
                down(center)
                moveBy(Offset(0f, -height * .45f), delayMillis = 72)
                up()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        assertCentered("minutes", wheelValue("minutes"))
        assertCentered("hours", "09")
    }

    @Test fun cancelSystemBackAndStateRestorationKeepChangesTemporary() {
        val restore = StateRestorationTester(compose)
        val fixture = showSettings(LocalTime.of(23, 59), restore = restore)
        open("23:59")
        step("hours", forward = true)
        restore.emulateSavedInstanceStateRestore()
        assertCentered("hours", "00")
        assertCentered("minutes", "59")
        compose.onNodeWithTag("settings_time_cancel").performClick()
        card().assertClockTime("23:59")

        open("23:59")
        step("minutes", forward = true)
        device.pressBack()
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        card().assertClockTime("23:59")
        open("23:59")
        assertCentered("hours", "23")
        assertCentered("minutes", "59")
        compose.runOnIdle { assertTrue(fixture.writes.isEmpty()) }
    }

    @Test fun confirmWaitsForSettingsWriteAndReopensAtSavedTimeWithAnimationsOff() {
        val fixture = showSettings(LocalTime.of(23, 59), motion = false, deferWrite = true)
        open("23:59")
        step("hours", forward = true)
        step("minutes", forward = true)
        assertCentered("hours", "00")
        assertCentered("minutes", "00")
        compose.onNodeWithTag("settings_time_confirm").performClick()
        compose.onNodeWithTag("settings_time_dialog").assertIsDisplayed()
        device.pressBack()
        compose.onNodeWithTag("settings_time_dialog").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(LocalTime.MIDNIGHT), fixture.writes)
            assertEquals(LocalTime.of(23, 59), fixture.settings.reminderLocalTime)
            fixture.finishWrite()
        }
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        card().assertClockTime("00:00")
        open("00:00")
        assertCentered("hours", "00")
        assertCentered("minutes", "00")
        compose.runOnIdle { assertEquals(setOf(7, 0), fixture.settings.renewalOffsets) }
    }

    @Test fun confirmationDuringFlingSubmitsOnlyTheFinalCenteredTime() {
        val fixture = showSettings(LocalTime.of(9, 20), deferWrite = true)
        open("09:20")
        compose.mainClock.autoAdvance = false
        try {
            wheel("minutes").performTouchInput {
                swipe(start = bottomCenter - Offset(0f, height * .08f), end = topCenter + Offset(0f, height * .08f),
                    durationMillis = 72)
            }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithTag("settings_time_confirm").performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { assertTrue(fixture.writes.isEmpty()) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        val minute = wheelValue("minutes")
        assertCentered("minutes", minute)
        compose.runOnIdle {
            assertEquals(listOf(LocalTime.of(9, minute.toInt())), fixture.writes)
            fixture.finishWrite()
        }
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
    }

    @Test fun saveErrorRemainsInDialogAndRetryPublishesOnlyAfterSuccess() {
        val fixture = showSettings(LocalTime.of(9, 0), deferWrite = true)
        open("09:00")
        step("minutes", forward = true)
        compose.onNodeWithTag("settings_time_confirm").performClick()
        compose.runOnIdle { fixture.failWrite() }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.settings_uncertain)).assertIsDisplayed()
        compose.onNodeWithTag("settings_time_dialog").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_retry_write)).performClick()
        compose.onNodeWithTag("settings_time_dialog").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, fixture.retries)
            assertEquals(1, fixture.writes.size)
            fixture.finishWrite()
        }
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        card().assertClockTime("09:01")
    }

    @Test fun rejectedSaveKeepsTheDraftEditableAndAllowsAnotherConfirmation() {
        val fixture = showSettings(LocalTime.of(9, 0))
        open("09:00")
        step("minutes", forward = true)
        compose.runOnIdle { fixture.accepting = false }
        compose.onNodeWithTag("settings_time_confirm").performClick().assertIsEnabled()
        assertCentered("minutes", "01")
        compose.runOnIdle {
            assertTrue(fixture.writes.isEmpty())
            fixture.accepting = true
        }
        compose.onNodeWithTag("settings_time_confirm").performClick()
        compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        card().assertClockTime("09:01")
    }

    @Test fun compactConfirmKeepsFullTouchAreaAndSharesTheCancelAxisInBothThemes() {
        val dark = mutableStateOf(false)
        val fixture = showSettings(LocalTime.of(9, 0), dark = { dark.value })
        for (isDark in listOf(false, true)) {
            compose.runOnIdle { dark.value = isDark }
            open("09:00")
            val confirm = assertAlignedActions()
            val bitmap = confirm.captureToImage().asAndroidBitmap()
            val background = (if (isDark) DarkTrackerColors else LightTrackerColors).primaryButtonBg.toArgb()
            val coloredRows = (0 until bitmap.height).count { y ->
                (bitmap.width / 4 until bitmap.width * 3 / 4).any { x -> bitmap.getPixel(x, y) == background }
            }
            val density = compose.density.density
            assertTrue("The capsule should measure 36–40 dp, got ${coloredRows / density}",
                coloredRows.toFloat() in (36f * density - 1f)..(40f * density + 1f))
            val node = confirm.fetchSemanticsNode()
            val touchPadding = node.boundsInRoot.top - node.touchBoundsInRoot.top
            assertTrue("The touch target should extend beyond the capsule", touchPadding > 1f)
            confirm.performTouchInput { click(Offset(center.x, -touchPadding / 2)) }
            compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(listOf(LocalTime.of(9, 0), LocalTime.of(9, 0)), fixture.writes) }
    }

    @Test fun largeFontInBothThemesKeepsWheelActionsAndButtonsAccessible() = withMaxFont {
        val dark = mutableStateOf(false)
        showSettings(LocalTime.of(23, 59), dark = { dark.value })
        for (isDark in listOf(false, true)) {
            compose.runOnIdle { dark.value = isDark }
            val theme = if (isDark) "dark" else "light"
            card().performScrollTo()
            capture(card(), "time-card-max-font-$theme")
            open("23:59")
            assertWheelActions("hours", "Часы", "23")
            assertWheelActions("minutes", "Минуты", "59")
            capture(compose.onNodeWithTag("settings_time_dialog"), "time-dialog-max-font-$theme")
            accessibilityStep("hours", "Увеличить")
            assertCentered("hours", "00")
            assertCentered("minutes", "59")
            accessibilityStep("minutes", "Уменьшить")
            assertCentered("minutes", "58")
            wheel("minutes").performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, 48f)) }
            assertCentered("minutes", "59")
            assertCentered("hours", "00")
            assertAlignedActions()
            compose.onNodeWithTag("settings_time_cancel").performClick()
        }
    }

    @Test fun landscapeWithLargeFontKeepsBothColumnsAndActionsReachable() {
        device.setOrientationLeft()
        try {
            compose.waitUntil(5_000) {
                compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            withMaxFont {
                showSettings(LocalTime.of(23, 59))
                card().performScrollTo()
                capture(card(), "time-card-landscape-max-font")
                open("23:59")
                assertWheelActions("hours", "Часы", "23")
                assertWheelActions("minutes", "Минуты", "59")
                capture(compose.onNodeWithTag("settings_time_dialog"), "time-dialog-landscape-max-font")
                wheel("hours").performScrollTo().assertIsDisplayed()
                wheel("minutes").assertIsDisplayed()
                assertCentered("hours", "23")
                assertCentered("minutes", "59")
                capture(compose.onNodeWithTag("settings_time_dialog"), "time-dialog-landscape-max-font-wheels")
                accessibilityStep("hours", "Увеличить")
                assertCentered("hours", "00")
                assertCentered("minutes", "59")
                accessibilityStep("minutes", "Уменьшить")
                assertCentered("minutes", "58")
                assertAlignedActions()
                compose.onNodeWithTag("settings_time_cancel").assertIsDisplayed().performClick()
                card().assertClockTime("23:59")
            }
        } finally {
            device.setOrientationNatural()
            device.unfreezeRotation()
        }
    }

    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun withMaxFont(block: () -> Unit) {
        val previous = device.executeShellCommand("settings get system font_scale").trim().toFloatOrNull()
        device.executeShellCommand("settings put system font_scale 2.0")
        try {
            compose.waitUntil(10_000) { observedFontScale(2f) }
            block()
        } finally {
            if (previous == null) device.executeShellCommand("settings delete system font_scale")
            else device.executeShellCommand("settings put system font_scale $previous")
            compose.waitUntil(10_000) { observedFontScale(previous ?: 1f) }
        }
    }

    private fun observedFontScale(expected: Float) = runCatching {
        abs(compose.activity.resources.configuration.fontScale - expected) < 0.01f
    }.getOrDefault(false)

    private fun capture(node: SemanticsNodeInteraction, name: String) {
        val path = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val file = File(path, "$name.png")
        file.parentFile?.mkdirs()
        val bitmap = node.captureToImage().asAndroidBitmap()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private class Fixture(initial: LocalTime, val deferWrite: Boolean) {
        var settings by mutableStateOf(Settings(renewalOffsets = setOf(7, 0), reminderLocalTime = initial))
        var phase by mutableStateOf(SettingsPhase.Content)
        var pending by mutableStateOf(false)
        var error by mutableStateOf<Int?>(null)
        val writes = mutableListOf<LocalTime>()
        var retries = 0
        var accepting = true

        fun submit(time: LocalTime): Boolean {
            if (!accepting) return false
            writes += time
            if (!deferWrite) finishWrite()
            return true
        }

        fun finishWrite() {
            settings = settings.copy(reminderLocalTime = writes.last())
            phase = SettingsPhase.Content
            pending = false
        }

        fun failWrite() {
            phase = SettingsPhase.Content
            pending = true
            error = R.string.settings_uncertain
        }

        fun retry() {
            retries++
            phase = SettingsPhase.Saving
            pending = true
            error = null
        }
    }

    private fun showSettings(
        initial: LocalTime,
        motion: Boolean = true,
        deferWrite: Boolean = false,
        dark: () -> Boolean = { false },
        restore: StateRestorationTester? = null,
    ): Fixture {
        val fixture = Fixture(initial, deferWrite)
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            Box(Modifier.widthIn(max = 320.dp).fillMaxSize()) {
                TrackerTheme(if (dark()) Theme.DARK else Theme.LIGHT) {
                    ProvideTrackerMotion(motion) {
                        SettingsPane(
                            SettingsUiState(fixture.phase, fixture.settings, fixture.error, fixture.pending),
                            "test", {}, { _, _ -> }, {}, fixture::retry, onReminderTime = fixture::submit,
                        )
                    }
                }
            }
        }
        if (restore == null) compose.setContent(content) else restore.setContent(content)
        return fixture
    }

    private fun open(time: String) {
        card().performScrollTo().assertClockTime(time).performClick()
        compose.onNodeWithTag("settings_time_dialog").assertIsDisplayed()
        compose.onNodeWithTag("settings_time_draft").assertClockTime(time)
    }

    private fun card() = compose.onNodeWithTag("settings_time")

    private fun assertAlignedActions(): SemanticsNodeInteraction {
        val confirm = compose.onNodeWithTag("settings_time_confirm").assertIsDisplayed().assertHasClickAction()
        val cancel = compose.onNodeWithTag("settings_time_cancel").assertIsDisplayed().assertHasClickAction()
        val confirmNode = confirm.fetchSemanticsNode()
        val cancelNode = cancel.fetchSemanticsNode()
        val minimum = 48f * compose.density.density - 0.5f // Pixel rounding in the native window.
        for (root in listOf(confirmNode, cancelNode)) {
            val touch = root.touchBoundsInRoot
            assertTrue("Both action touch targets must be at least 48 dp", touch.width >= minimum && touch.height >= minimum)
        }
        assertTrue("The action buttons should share a horizontal center line",
            abs(confirmNode.boundsInWindow.center.y - cancelNode.boundsInWindow.center.y) <= 1f)
        return confirm
    }
    private fun wheel(column: String) = compose.onNodeWithTag("settings_time_$column")
    private fun wheelValue(column: String) = wheel(column).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private fun itemCenter(column: String, value: String) =
        compose.onNodeWithTag("settings_time_${column}_item_$value", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInWindow.center.y

    private fun assertCentered(column: String, value: String) {
        assertEquals(value, wheelValue(column))
        val center = wheel(column).fetchSemanticsNode().boundsInWindow.center.y
        assertTrue("$column $value must settle in the middle", abs(itemCenter(column, value) - center) <= 2f)
    }

    private fun step(column: String, forward: Boolean) {
        wheel(column).performTouchInput {
            val delta = height * (if (forward) -.40f else .40f) / 10f
            down(center)
            repeat(10) { moveBy(Offset(0f, delta), delayMillis = 50) }
            advanceEventTime(125)
            up()
        }
        compose.waitForIdle()
    }

    private fun assertWheelActions(column: String, label: String, value: String) {
        wheel(column).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals(label)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.ValuePicker))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
    }

    private fun accessibilityStep(column: String, action: String) {
        compose.performWheelAction("settings_time_$column", action)
        compose.waitForIdle()
    }
}
