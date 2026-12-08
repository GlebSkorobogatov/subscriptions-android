package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.Assert.assertTrue

/** Follow the real UI-05 entry point before retaining the existing checkbox assertions. */
internal fun ComposeContentTestRule.openSettingsOffsets() {
    val dialog = "settings_offsets_dialog"
    if (onAllNodesWithTag(dialog).fetchSemanticsNodes().isNotEmpty()) return

    revealSettingsTouchTarget("settings_payment_offsets").performTouchInput { click() }
    waitUntil(5_000) { onAllNodesWithTag(dialog).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag(dialog).assertIsDisplayed()
}

internal fun SemanticsNodeInteraction.assertClockTime(time: String): SemanticsNodeInteraction =
    assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Общее время: $time"))

/** Deliver the action on the main thread, like the platform accessibility delegate. */
internal fun ComposeContentTestRule.performWheelAction(tag: String, label: String) {
    val action = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
    runOnIdle { assertTrue(action.action()) }
}

/** Leave enough room for a physical tap when the Settings viewport extends under the island. */
internal fun ComposeContentTestRule.revealSettingsTouchTarget(tag: String): SemanticsNodeInteraction {
    val row = onNodeWithTag(tag).performScrollTo()
    val navigation = onAllNodesWithTag("bottom_navigation")
    val bounds = row.fetchSemanticsNode().boundsInWindow
    val overlappingIsland = navigation.fetchSemanticsNodes().map { it.boundsInWindow }
        .firstOrNull { !it.isEmpty && it.overlaps(bounds) }
    if (overlappingIsland != null) {
        val distance = bounds.bottom - overlappingIsland.top + 2f
        onNodeWithTag("settings_screen").performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            scroll(0f, distance)
        }
        waitForIdle()
    }

    val target = row.assertIsDisplayed().assertIsEnabled().assertHasClickAction().fetchSemanticsNode().boundsInWindow
    assertTrue("$tag must clear the navigation island before tapping",
        navigation.fetchSemanticsNodes().none { !it.boundsInWindow.isEmpty && it.boundsInWindow.overlaps(target) })
    return row
}
