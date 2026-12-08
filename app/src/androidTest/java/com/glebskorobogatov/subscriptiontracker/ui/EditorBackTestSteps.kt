package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.junit.Assert.assertTrue

internal class EditorBackTestSteps(
    private val compose: ComposeContentTestRule,
    private val device: UiDevice,
    private val imeVisible: () -> Boolean,
    private val warningTitle: String,
    testName: String,
) {
    private val diagnostics = NavigationDiagnostics(
        compose, testName,
        probeTags = setOf("subscription_editor", "catalog_sheet", "editor_date_sheet", "subscriptions_screen"),
        probeTexts = setOf(warningTitle),
        artifactGroup = "i01a-f3",
    )
    private val trace = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?.let { File(it, "i01a-f3/$testName/back-steps.txt") }

    fun runWithFailureCapture(block: () -> Unit) = diagnostics.runWithFailureCapture("back") { block() }

    fun hasTag(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    fun hasWarning() = compose.onAllNodesWithText(warningTitle).fetchSemanticsNodes().isNotEmpty()

    fun record(phase: String) {
        runCatching {
            trace?.appendText(
                "$phase ime=${imeVisible()} calendar=${hasTag("editor_date_sheet")} " +
                    "catalog=${hasTag("catalog_sheet")} warning=${hasWarning()} " +
                    "editor=${hasTag("subscription_editor")} home=${hasTag("subscriptions_screen")}\n"
            )
        }
    }

    fun await(phase: String, ready: () -> Boolean) {
        compose.waitUntil(phase, 5_000, ready)
        record(phase)
    }

    fun pressBack(phase: String, ready: () -> Boolean) {
        record("$phase.before")
        val result = device.pressBack()
        await("$phase.after (pressBack=$result)", ready)
    }

    fun dismissIme(phase: String) {
        assertTrue("IME must be visible before $phase", imeVisible())
        pressBack(phase) { !imeVisible() }
        compose.onNodeWithTag("subscription_editor").assertExists()
        compose.onNodeWithText(warningTitle).assertDoesNotExist()
    }

    fun dismissCalendar() {
        await("calendar ready") { hasTag("editor_date_sheet") }
        compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed()
        val hadIme = imeVisible()
        pressBack("calendar Back") { !hasTag("editor_date_sheet") || (hadIme && !imeVisible()) }
        compose.onNodeWithText(warningTitle).assertDoesNotExist()
        // A second Back is allowed only if the first dismissed the visible keyboard.
        if (hasTag("editor_date_sheet")) {
            assertTrue("Only IME dismissal can leave the calendar open", hadIme && !imeVisible())
            pressBack("calendar Back after IME") { !hasTag("editor_date_sheet") }
        }
        compose.onNodeWithTag("subscription_editor").assertExists()
        compose.onNodeWithText(warningTitle).assertDoesNotExist()
        if (imeVisible()) dismissIme("IME after calendar")
    }
}
