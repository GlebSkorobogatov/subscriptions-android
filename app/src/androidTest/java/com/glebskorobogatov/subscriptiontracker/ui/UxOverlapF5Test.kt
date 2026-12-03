package com.glebskorobogatov.subscriptiontracker.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.notifications.dismissFirstSaveNotificationExplanationIfPermissionDenied
import com.glebskorobogatov.subscriptiontracker.ui.finance.revealForecastTouchTarget
import java.io.File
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
    private val monthPeriod = "finance_ranking_period_MONTH"
    private val year = "finance_ranking_period_YEAR"
    private val island = "bottom_navigation"

    @Test fun coordinateTapOnResumeDuringAndAfterSaveFeedback() = audit("resume") {
        val name = "F5 — отмена подписки"
        createSubscription(name, "175")
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.openDetailsManagement()
        compose.onNodeWithText("Отметить отмену").performClick()
        compose.onNodeWithText("Подтвердить").performClick()
        compose.waitUntil(5_000) {
            compose.onNodeWithText("Возобновить").isDisplayed() && !exists("details_dialog")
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

    @Test fun coordinateTapOnYearAndPersistenceAfterActivityRecreation() = audit("year") {
        val name = "F5 — годовой рейтинг"
        createSubscription(name, "499")
        compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(compose.activity)
        if (!baseline) {
            // Keep the forecast long enough to exercise both chrome states on taller viewports.
            createSubscription("F5 — второй сервис", "199")
            createSubscription("F5 — третий сервис", "99")
        }
        compose.onNodeWithTag("tab_finance").performClick()
        awaitFinance()
        val month = YearMonth.now().plusMonths(1)
        val monthTag = "finance_month_$month"
        val monthTarget = if (baseline) {
            reveal(monthTag)
            compose.onNodeWithTag(monthTag)
        } else compose.revealForecastTouchTarget(monthTag)
        monthTarget.performClick().assertIsSelected()
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasText(name))
        compose.waitUntil(5_000) { !exists(feedback) }
        reveal(year)
        val viewport = bounds("finance_screen")
        val x = viewport.left + viewport.width * 0.75f
        val y = viewport.top + viewport.height * 0.74f
        if (!baseline) {
            // Scroll until there is room above the island, then reverse without losing that clearance.
            assertTrue(device.swipe(x.roundToInt(), y.roundToInt(), x.roundToInt(),
                (y - viewport.height * 0.22f).roundToInt(), 30))
            compose.waitUntil(5_000) { bounds(island).isEmpty }
            note("island hidden after scroll toward the end")
            val financeList = compose.onNodeWithTag("finance_screen")
            val scrollBeforeReverse = financeList.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            financeList.performTouchInput {
                val listMargin = width * 0.05f
                val distance = maxOf(height * 0.075f, 80.dp.toPx())
                swipe(Offset(listMargin, height * 0.40f), Offset(listMargin, height * 0.40f + distance), durationMillis = 600)
            }
            val scrollAfterReverse = financeList.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            note("vertical scroll after reverse gesture: $scrollBeforeReverse -> $scrollAfterReverse")
            reveal(year)
            compose.waitUntil("YEAR and the navigation island are fully visible without overlap", 5_000) {
                val yearBounds = fullyVisibleBounds(year)
                val islandBounds = fullyVisibleBounds(island)
                !yearBounds.isEmpty && !islandBounds.isEmpty && yearBounds.bottom <= islandBounds.top
            }
            note("positioned visible YEAR=${bounds(year)} island=${bounds(island)}")
            if (!selected(monthPeriod)) {
                tap("select-month-before-year", monthPeriod, island, requireVisibleIsland = true)
                compose.waitUntil(5_000) { selected(monthPeriod) }
            }
        }
        compose.onNodeWithTag(monthPeriod).assertIsSelected()
        compose.onNodeWithTag(year).assertIsNotSelected()
        ranking("before first YEAR tap")
        val first = tap("year-at-first-position", year, island, requireVisibleIsland = !baseline)
        if (baseline) {
            assertTrue("First position is fully covered", first.cover.intersect(first.target) == first.target)
            compose.onNodeWithTag(monthPeriod).assertIsSelected()
            ranking("after covered YEAR tap")
        } else {
            assertFalse("The island stays visible at rest", first.cover.isEmpty)
            assertFalse("YEAR must be fully outside the island at rest", first.cover.overlaps(first.target))
            awaitYear()
            ranking("after clear YEAR tap", "YEAR")
            val monthTarget = tap("reset-month", monthPeriod, island, requireVisibleIsland = true)
            assertFalse(monthTarget.cover.overlaps(monthTarget.target))
            compose.waitUntil(5_000) { selected(monthPeriod) }
            ranking("after reset to MONTH", "MONTH")
        }
        val end = y - viewport.height * 0.14f
        note("UiDevice.swipe x=${x.roundToInt()} y=${y.roundToInt()}->${end.roundToInt()} steps=30")
        assertTrue(device.swipe(x.roundToInt(), y.roundToInt(), x.roundToInt(), end.roundToInt(), 30))
        compose.waitUntil(5_000) {
            compose.onNodeWithTag(year).isDisplayed() && !bounds(year).overlaps(bounds(island))
        }
        compose.onNodeWithTag(monthPeriod).assertIsSelected()
        compose.onNodeWithTag(year).assertIsNotSelected()
        val safe = tap("year-after-swipe", year, island)
        assertFalse("All of YEAR must be clear after the finger swipe", safe.cover.overlaps(safe.target))
        awaitYear()
        ranking("after coordinate YEAR tap", "YEAR")
        capture("year-selected")

        val islandBeforeRecreation = bounds(island)
        compose.activityRule.scenario.recreate()
        awaitFinance()
        if (islandBeforeRecreation.isEmpty && !baseline) {
            compose.onNodeWithTag("root_page_tab_finance").assertIsDisplayed()
            compose.onNodeWithTag(island).assertDoesNotExist()
        } else {
            compose.onNodeWithTag("tab_finance").assertIsSelected()
        }
        reveal(year)
        awaitYear()
        ranking("after Activity recreation", "YEAR")
        capture("year-restored")
    }

    private fun awaitResumeForm() {
        compose.waitUntil(5_000) { compose.onNodeWithTag("details_field_date").isDisplayed() }
        compose.onNodeWithTag("details_dialog").assertIsDisplayed()
    }

    private fun awaitFinance() = compose.waitUntil(5_000) {
        exists("finance_screen") && compose.onAllNodesWithText("Загружаем прогноз…").fetchSemanticsNodes().isEmpty()
    }

    private fun awaitYear() = compose.waitUntil(5_000) { selected(year) }

    private fun selected(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
        it.config.getOrNull(SemanticsProperties.Selected) == true
    }

    private fun reveal(tag: String) =
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag(tag))

    private fun createSubscription(name: String, amount: String) {
        compose.waitUntil(5_000) { compose.onNodeWithContentDescription("Добавить подписку").isDisplayed() }
        compose.onNodeWithContentDescription("Добавить подписку").performClick()
        compose.waitUntil(5_000) { exists("field_name") }
        compose.onNodeWithTag("field_name").performTextInput(name)
        compose.onNodeWithTag("field_amount").performTextInput(amount)
        compose.onNodeWithTag("editor_save").performClick()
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
        private val rankingEvidence = F4Evidence(compose, directory.name, artifactGroup = "i01a-f5")

        fun ranking(stage: String, expected: String? = null) =
            rankingEvidence.ranking(compose.activity, stage, expected)

        fun note(line: String) {
            File(directory, "trace.txt").appendText("$line\n")
        }

        fun tap(stage: String, target: String, overlay: String, requireVisibleIsland: Boolean = false): Geometry {
            compose.onNodeWithTag(target).assertIsDisplayed().assertIsEnabled().assertHasClickAction()
            val geometry = Geometry(bounds(target), bounds(overlay))
            val rankingTap = overlay == island && !baseline
            if (rankingTap) {
                assertFalse("$stage target must have visible bounds", geometry.target.isEmpty)
                assertEquals("$stage target must be fully visible", geometry.target, fullyVisibleBounds(target))
            }
            if (requireVisibleIsland) {
                compose.onNodeWithTag(island).assertIsDisplayed()
                assertFalse("$stage island must have visible bounds", geometry.cover.isEmpty)
                assertEquals("$stage island must be fully visible", geometry.cover, fullyVisibleBounds(island))
                assertTrue("$stage target must be above the island", geometry.target.bottom <= geometry.cover.top)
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
                if (rankingTap) assertTrue("$stage touch must be within the target", geometry.target.contains(touchInWindow))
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
            if (rankingTap) {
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
