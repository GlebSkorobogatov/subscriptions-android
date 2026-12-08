package com.glebskorobogatov.subscriptiontracker.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.notifications.dismissFirstSaveNotificationExplanationIfPermissionDenied
import com.glebskorobogatov.subscriptiontracker.ui.finance.revealForecastTouchTarget
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class UxOverlapF5Test {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val device = UiDevice.getInstance(instrumentation)
    private val baseline = arguments.getString("uxOverlapPhase") == "baseline"
    private val feedback = "editor_save_feedback"
    private val nextMonth = "finance_chart_next"
    private val previousMonth = "finance_chart_previous"
    private val island = "bottom_navigation"

    @Test fun coordinateTapOnResumeDuringAndAfterSaveFeedback() = audit("resume") {
        val name = "F5 — отмена подписки"
        createSubscription(name, "175", LocalDate.now().plusDays(1))
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.openDetailsManagement()
        compose.onNodeWithText("Отменить подписку").performClick()
        compose.onNodeWithText("Подтвердить отмену").performScrollToIfScrollable().assertIsDisplayed().performClick()
        compose.waitUntil(5_000) {
            compose.onNodeWithText("Возобновить").isDisplayed() && !exists("cancellation_screen")
        }
        compose.onNodeWithTag(feedback).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        )
        val first = tap("with-feedback", "details_primary", feedback)
        assertFalse("Save feedback must be visible at the first tap", first.cover.isEmpty)
        if (baseline) {
            assertTrue("Save feedback covers the Resume touch center", first.cover.contains(first.target.center))
            assertFalse("Resume form must stay closed in the baseline", exists("details_dialog"))
            compose.onNodeWithText("Отменена").assertIsDisplayed()
        } else {
            assertFalse("Save feedback must leave all of Resume clear", first.cover.overlaps(first.target))
            awaitResumeForm()
            compose.onNodeWithText("Отмена").assertIsDisplayed().performClick()
            compose.waitUntil(5_000) { !exists("details_dialog") }
        }
        compose.waitUntil(5_000) { !exists(feedback) }
        val second = tap("after-feedback", "details_primary", feedback)
        assertTrue(second.cover.isEmpty)
        assertEquals("Resume must stay in the same place when feedback ends", first.target, second.target)
        awaitResumeForm()
        capture("resume-form")
    }

    @Test fun coordinateTapOnForecastArrowAndWindowPersistsAfterRecreation() = audit("forecast") {
        createSubscription("F5 — прогноз продления", "499")
        compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(compose.activity)
        compose.onNodeWithTag("tab_finance").performClick()
        awaitFinance()
        compose.waitUntil(5_000) { !exists(feedback) }

        val currentMonth = YearMonth.now()
        val firstMonth = "finance_month_$currentMonth"
        val secondMonth = "finance_month_${currentMonth.plusMonths(1)}"
        compose.revealForecastTouchTarget(firstMonth).assertIsSelected()
        compose.revealForecastTouchTarget(nextMonth)
        compose.onNodeWithTag(previousMonth).assertIsNotEnabled()
        val tap = tap("forecast-next", nextMonth, island)
        assertFalse("The forecast arrow must be clear of the floating island", tap.cover.overlaps(tap.target))
        compose.onNodeWithTag(previousMonth).assertIsEnabled()
        compose.onNodeWithTag(firstMonth).assertDoesNotExist()
        compose.onNodeWithTag(secondMonth).assertIsSelected()
        capture("forecast-next")

        compose.activityRule.scenario.recreate()
        awaitFinance()
        compose.onNodeWithTag("root_page_tab_finance").assertIsDisplayed()
        compose.revealForecastTouchTarget(previousMonth).assertIsEnabled()
        compose.onNodeWithTag(firstMonth).assertDoesNotExist()
        val back = tap("forecast-previous", previousMonth, island)
        assertFalse("The forecast arrow must be clear of the floating island", back.cover.overlaps(back.target))
        compose.onNodeWithTag(firstMonth).assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithTag(secondMonth).assertIsSelected()
        capture("forecast-restored")
    }

    private fun awaitResumeForm() {
        compose.waitUntil(5_000) { exists("details_field_date") }
        compose.onNodeWithTag("details_dialog").assertIsDisplayed()
        compose.onNodeWithTag("details_field_date").performScrollTo().assertIsDisplayed()
    }

    private fun awaitFinance() = compose.waitUntil(5_000) {
        exists("finance_screen") && compose.onAllNodesWithText("Загружаем прогноз…").fetchSemanticsNodes().isEmpty()
    }

    private fun createSubscription(name: String, amount: String, date: LocalDate? = null) {
        compose.waitUntil(5_000) { compose.onNodeWithContentDescription("Добавить подписку").isDisplayed() }
        compose.onNodeWithContentDescription("Добавить подписку").performClick()
        compose.waitUntil(5_000) { exists("field_name") }
        compose.onNodeWithTag("field_name").performTextInput(name)
        compose.onNodeWithTag("field_amount").performTextInput(amount)
        if (date != null) compose.selectWheelDate("field_date", date)
        compose.onNodeWithTag("editor_save").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(8_000) { !exists("subscription_editor") }
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()

    private fun bounds(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true)
        .fetchSemanticsNodes().singleOrNull()?.boundsInWindow ?: Rect.Zero

    private fun fullyVisibleBounds(tag: String): Rect {
        val node = compose.onAllNodesWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNodes().singleOrNull() ?: return Rect.Zero
        val clipped = node.boundsInWindow
        val size = node.size
        return clipped.takeIf { it.width == size.width.toFloat() && it.height == size.height.toFloat() }
            ?: Rect.Zero
    }

    private fun audit(name: String, block: Audit.() -> Unit) {
        val output = arguments.getString("additionalTestOutputDir") ?: compose.activity.cacheDir.path
        val directory = File(output, "i01a-f5/$name").apply { mkdirs() }
        val audit = Audit(directory)
        try {
            audit.block()
        } catch (failure: Throwable) {
            runCatching { audit.capture("failure") }.onFailure(failure::addSuppressed)
            File(directory, "failure.txt").writeText(failure.stackTraceToString())
            throw failure
        }
    }

    private data class Geometry(val target: Rect, val cover: Rect)

    private inner class Audit(private val directory: File) {
        fun note(line: String) {
            File(directory, "trace.txt").appendText("$line\n")
        }

        fun tap(stage: String, target: String, overlay: String): Geometry {
            compose.onNodeWithTag(target).assertIsDisplayed().assertIsEnabled().assertHasClickAction()
            val geometry = Geometry(bounds(target), bounds(overlay))
            val tapAboveIsland = overlay == island && !baseline
            if (tapAboveIsland) {
                assertFalse("$stage target must have visible bounds", geometry.target.isEmpty)
                assertEquals("$stage target must be fully visible", geometry.target, fullyVisibleBounds(target))
            }
            val center = geometry.target.center
            val dispatched = mutableListOf<String>()
            val screenOffset = IntArray(2)
            val windowOffset = IntArray(2)
            val window = compose.activity.window
            val original = checkNotNull(window.callback)
            compose.runOnUiThread {
                window.decorView.getLocationOnScreen(screenOffset)
                window.decorView.getLocationInWindow(windowOffset)
                window.callback = object : Window.Callback by original {
                    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                        val handled = original.dispatchTouchEvent(event)
                        dispatched += "${MotionEvent.actionToString(event.action)}(${event.rawX},${event.rawY}) handled=$handled"
                        return handled
                    }
                }
            }
            val dx = screenOffset[0] - windowOffset[0]
            val dy = screenOffset[1] - windowOffset[1]
            val x = center.x.roundToInt() + dx
            val y = center.y.roundToInt() + dy
            val touchInWindow = Offset((x - dx).toFloat(), (y - dy).toFloat())
            val focusBefore = activeWindow()
            val before = instrumentation.uiAutomation.takeScreenshot()
            val inputStarted = SystemClock.uptimeMillis()
            val result = try {
                if (tapAboveIsland) assertTrue("$stage touch must be within the target", geometry.target.contains(touchInWindow))
                device.click(x, y)
            } finally {
                compose.runOnUiThread { window.callback = original }
                save(stage, before)
            }
            note("$stage target=$target bounds=${geometry.target} overlay=$overlay " +
                "bounds=${geometry.cover} tab_finance=${bounds("tab_finance")} " +
                "windowToScreen=($dx,$dy) screenTap=($x,$y) UiDevice.click=$result " +
                "elapsedMs=${SystemClock.uptimeMillis() - inputStarted}")
            note("  focusedBefore=$focusBefore activeAfter=${activeWindow()} dispatchTo=${compose.activity.localClassName} $dispatched")
            if (tapAboveIsland) {
                val expectedTouch = "(${x.toFloat()},${y.toFloat()}) handled=true"
                assertTrue("$stage coordinate tap must be injected", result)
                assertTrue("Activity must handle ACTION_DOWN at the target", "ACTION_DOWN$expectedTouch" in dispatched)
                assertTrue("Activity must handle ACTION_UP at the target", "ACTION_UP$expectedTouch" in dispatched)
            } else {
                assertTrue("Activity must receive ACTION_DOWN", dispatched.any { it.startsWith("ACTION_DOWN(") })
                assertTrue("Activity must receive ACTION_UP", dispatched.any { it.startsWith("ACTION_UP(") })
            }
            return geometry
        }

        fun capture(stage: String) {
            save(stage, instrumentation.uiAutomation.takeScreenshot())
            File(directory, "$stage-semantics.txt").writeText(
                compose.onAllNodes(isRoot(), useUnmergedTree = true).printToString(maxDepth = 30),
            )
            device.dumpWindowHierarchy(File(directory, "$stage-uiautomator.xml"))
        }

        private fun activeWindow(): String? = instrumentation.uiAutomation.rootInActiveWindow?.let {
            "package=${it.packageName} class=${it.className} windowId=${it.windowId}"
        }

        private fun save(stage: String, bitmap: Bitmap?) {
            checkNotNull(bitmap)
            try {
                File(directory, "$stage.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
