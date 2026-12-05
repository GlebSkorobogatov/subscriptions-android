package com.glebskorobogatov.subscriptiontracker.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.SubscriptionsViewModel
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

internal class F4Evidence(
    private val compose: ComposeContentTestRule,
    testName: String,
    artifactGroup: String = "i01a-f4-fixed",
) {
    private val tags = setOf(
        "details_primary", "details_dialog", "details_field_date", "details_submit",
        "editor_save_feedback", "bottom_navigation", "root_header", "finance_screen",
        "finance_horizon_3", "finance_horizon_6", "finance_horizon_12", "finance_chart_previous", "finance_chart_next",
    )
    private val overlays = setOf("editor_save_feedback", "bottom_navigation", "root_header")
    private val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
    private val diagnostics = output?.let {
        NavigationDiagnostics(
            compose, testName, tags, setOf("Возобновить", "Отменена", "Активна", "12 месяцев"),
            artifactGroup = artifactGroup,
        )
    }
    private val trace = output?.let { File(it, "$artifactGroup/$testName/trace.txt") }

    fun run(block: F4Evidence.() -> Unit) {
        if (diagnostics == null) block()
        else diagnostics.runWithFailureCapture("f4") { this@F4Evidence.block() }
    }

    fun note(line: String) {
        trace?.appendText("$line\n")
    }

    fun awaitSaveFeedbackGone() {
        val feedback = compose.onAllNodesWithTag("editor_save_feedback", useUnmergedTree = true)
        compose.waitUntil("Save feedback no longer covers the controls", 5_000) {
            feedback.fetchSemanticsNodes().isEmpty()
        }
    }

    fun tapSnapshot(phase: String, target: SemanticsNodeInteraction): String {
        val node = target.fetchSemanticsNode()
        val bounds = node.boundsInWindow
        val center = bounds.center
        val nodes = compose.onAllNodes(SemanticsMatcher("F4 probe tags") {
            it.config.getOrNull(SemanticsProperties.TestTag) in tags
        }, useUnmergedTree = true).fetchSemanticsNodes()
        return buildString {
            appendLine("$phase tapBounds=$bounds tapCenter=$center displayed=${target.isDisplayed()} " +
                "enabled=${!node.config.contains(SemanticsProperties.Disabled)} " +
                "clickable=${node.config.contains(SemanticsActions.OnClick)} selected=${node.config.getOrNull(SemanticsProperties.Selected)}")
            for (probe in nodes) {
                val tag = probe.config[SemanticsProperties.TestTag]
                val area = probe.boundsInWindow
                appendLine("  $tag bounds=$area enabled=${!probe.config.contains(SemanticsProperties.Disabled)} " +
                    "clickable=${probe.config.contains(SemanticsActions.OnClick)} selected=${probe.config.getOrNull(SemanticsProperties.Selected)}")
                if (tag in overlays && !area.isEmpty) {
                    appendLine("  $tag overlapsTarget=${area.overlaps(bounds)} coversTapCenter=${area.contains(center)}")
                }
            }
        }.trimEnd()
    }

    fun ui(phase: String) {
        val present = tags.filter { compose.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        note("$phase present=$present")
    }

    fun forecast(activity: IsolatedMainActivity, phase: String, id: String, expected: SubscriptionState, next: LocalDate? = null) {
        val owner = owner(activity)
        val result = runBlocking { withTimeout(5_000) { owner.finance().first() } }
        val row = result.rows.singleOrNull { it.name == "Календарная опора" }
        val charges = result.forecast?.charges?.filter { it.subscriptionId.value == UUID.fromString(id) }
        val actualCharge = charges?.firstOrNull { it.dueDate == next }
        note("$phase idBefore=$id idInStorage=${row?.id} state=${row?.state} priceMinor=${row?.priceMinor} " +
            "accessEnd=${row?.cancelledAccessEndExclusive} forecastState=${result.state.javaClass.simpleName} " +
            "chargeCount=${charges?.size} expectedCharge=$actualCharge")
        assertEquals(id, row?.id.toString())
        assertEquals(expected, row?.state)
        assertNotNull(charges)
        if (next == null) {
            assertEquals(0, charges?.size)
        } else {
            assertEquals(17500L, actualCharge?.amountMinor)
            assertEquals(null, row?.cancelledAccessEndExclusive)
        }
    }

    private fun owner(activity: IsolatedMainActivity) = compose.runOnUiThread {
        ViewModelProvider(activity)[SubscriptionsViewModel::class.java]
    }
}
