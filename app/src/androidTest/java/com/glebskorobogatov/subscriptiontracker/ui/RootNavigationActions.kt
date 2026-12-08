package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import kotlin.math.roundToInt

/** Same public UI route a user takes; no direct NavController or database mutation.
 * A restored scroll can leave the row's center on the middle tab. Scroll it clear first:
 * the list is allowed to draw behind the island, and the row stays reachable beside or above it. */
internal fun ComposeContentTestRule.openArchive(diagnostics: NavigationDiagnostics? = null) {
    val settingsTab = onNode(hasTestTag("tab_settings") and isEnabled() and hasClickAction())
    waitUntil(8_000) { settingsTab.isDisplayed() }
    settingsTab.performClick()
    val settings = onNodeWithTag("settings_screen")
    val selectedSettings = hasTestTag("tab_settings") and isSelected()
    diagnostics?.awaitBeforeClick("settingsOpenedAndSelected") {
        settings.isDisplayed() && onAllNodes(selectedSettings).fetchSemanticsNodes().size == 1
    }
    diagnostics?.awaitSaveFeedbackGone()
    settings.performScrollToNode(hasTestTag("settings_archive"))
    val navigation = onAllNodesWithTag("bottom_navigation")
    val archive = onNodeWithTag("settings_archive")
    val island = navigation.fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    val row = archive.fetchSemanticsNode().boundsInRoot
    val additionalScroll = if(island != null && row.bottom > island.top) row.bottom - island.top + 8f else 0f
    if(additionalScroll > 0f) {
        settings.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, additionalScroll) }
        waitForIdle()
    }
    if (diagnostics != null) {
        val archiveAction = hasTestTag("settings_archive") and isEnabled() and hasClickAction()
        diagnostics.awaitBeforeClick("archiveDisplayedEnabledAndClickable") {
            onNode(archiveAction).isDisplayed()
        }
        diagnostics.awaitBeforeClick("archiveFullyVisibleAndClearOfBottomNavigation") {
            val node = archive.fetchSemanticsNode()
            val bounds = node.boundsInRoot
            !bounds.isEmpty && bounds.width.roundToInt() == node.size.width &&
                bounds.height.roundToInt() == node.size.height &&
                navigation.fetchSemanticsNodes().none { !it.boundsInRoot.isEmpty && it.boundsInRoot.overlaps(bounds) }
        }
        diagnostics.checkBeforeClick("composeIdle") { waitForIdle() }
        diagnostics.checkBeforeClick("settingsStillSelected") {
            settings.assertIsDisplayed()
            // A scroll can hide the entire island while Settings remains selected.
            onNodeWithTag("tab_settings", useUnmergedTree = true).assertIsSelected()
        }
        diagnostics.capture("archive-before-click", notes = mapOf("additionalScrollPx" to additionalScroll.toString()))
    }
    archive.performClick()
    diagnostics?.capture("archive-after-click")
    onNodeWithTag("archive_screen").assertExists()
    onNodeWithTag("bottom_navigation").assertDoesNotExist()
}
