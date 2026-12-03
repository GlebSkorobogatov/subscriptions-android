package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.Assert.assertTrue

/** Follow the real UI-05 entry point before retaining the existing checkbox assertions. */
internal fun ComposeContentTestRule.openSettingsOffsets() {
    val dialog = "settings_offsets_dialog"
    if (onAllNodesWithTag(dialog).fetchSemanticsNodes().isNotEmpty()) return

    val row = onNodeWithTag("settings_payment_offsets").performScrollTo()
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
    assertTrue("The reminder row must clear the navigation island before tapping",
        navigation.fetchSemanticsNodes().none { !it.boundsInWindow.isEmpty && it.boundsInWindow.overlaps(target) })
    row.performTouchInput { click() }
    waitUntil(5_000) { onAllNodesWithTag(dialog).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag(dialog).assertIsDisplayed()
}
