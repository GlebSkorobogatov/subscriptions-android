package com.glebskorobogatov.subscriptiontracker.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.io.FileInputStream

internal class NavigationDiagnostics(
    private val compose: ComposeContentTestRule,
    private val testName: String,
    private val probeTags: Set<String>,
    private val probeTexts: Set<String>,
    artifactGroup: String = "i01a-d5",
) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val directory = File(
        checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")),
        "$artifactGroup/$testName",
    ).apply { mkdirs() }
    private val preClickChecks = linkedMapOf<String, String>()

    fun awaitBeforeClick(condition: String, ready: () -> Boolean) {
        checkBeforeClick(condition) { compose.waitUntil(condition, 5_000, ready) }
    }

    fun checkBeforeClick(condition: String, check: () -> Unit) {
        preClickChecks[condition] = "started"
        check()
        preClickChecks[condition] = "passed"
    }

    fun awaitSaveFeedbackGone() {
        val feedback = compose.onAllNodesWithTag("editor_save_feedback", useUnmergedTree = true)
        preClickChecks["saveFeedbackCountAtFirstObservation"] = feedback.fetchSemanticsNodes().size.toString()
        awaitBeforeClick("saveFeedbackAbsent") { feedback.fetchSemanticsNodes().isEmpty() }
    }

    fun awaitDetailsPrimaryReady() {
        val detailsTag = Regex("details_[0-9a-f-]{36}")
        val details = SemanticsMatcher("Details screen") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.matches(detailsTag) == true
        }
        awaitBeforeClick("detailsOpened") { compose.onNode(details).isDisplayed() }
        awaitSaveFeedbackGone()
        val primaryAction = hasTestTag("details_primary") and hasAnyAncestor(details) and
            isEnabled() and hasClickAction()
        awaitBeforeClick("detailsPrimaryDisplayedEnabledAndClickable") {
            compose.onNode(details).isDisplayed() && compose.onNode(primaryAction).isDisplayed()
        }
        checkBeforeClick("composeIdle") { compose.waitForIdle() }
    }

    fun capture(phase: String, failure: Throwable? = null, notes: Map<String, String> = emptyMap()) {
        attempt(phase, "screenshot") { captureScreenshot(phase) }
        val roots = attempt(phase, "semantics-read") {
            compose.waitForIdle()
            compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        }
        attempt(phase, "semantics-tree") { captureSemantics(phase, roots) }
        attempt(phase, "uiautomator") {
            device.dumpWindowHierarchy(File(directory, "$phase-uiautomator.xml"))
        }
        attempt(phase, "summary") { captureSummary(phase, roots, failure, notes) }
    }

    fun runWithFailureCapture(phase: String, block: NavigationDiagnostics.() -> Unit) = try {
        block()
    } catch (failure: Throwable) {
        capture("$phase-failure", failure)
        captureLogcat("$phase-failure")
        throw failure
    }

    private fun captureLogcat(phase: String) {
        attempt(phase, "logcat") {
            instrumentation.uiAutomation.executeShellCommand("logcat -d -v threadtime -t 5000").use { parcel ->
                File(directory, "$phase-logcat.txt").outputStream().use { output ->
                    FileInputStream(parcel.fileDescriptor).use { it.copyTo(output) }
                }
            }
        }
    }

    private fun captureScreenshot(phase: String) {
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$phase.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }
    }

    private fun captureSemantics(phase: String, roots: List<SemanticsNode>?) {
        File(directory, "$phase-semantics-unmerged.txt").writeText(buildString {
            if (roots == null) {
                appendLine("Semantics unavailable. See $phase-capture-errors.txt.")
            } else if (roots.isEmpty()) {
                appendLine("No semantics roots were returned.")
            } else {
                roots.forEachIndexed { index, root ->
                    appendLine("Root[$index] id=${root.id} bounds=${root.boundsInRoot}")
                    appendNode(root, 1)
                }
            }
        })
    }

    private fun captureSummary(
        phase: String,
        roots: List<SemanticsNode>?,
        failure: Throwable?,
        notes: Map<String, String>,
    ) {
        val nodes = roots?.flatMap { it.flatten() }
        val screens = nodes?.mapNotNull { node ->
            val tag = node.tag()
            when {
                tag == "subscription_editor" || tag == "settings_screen" || tag == "archive_screen" ||
                    tag == "subscriptions_screen" || tag == "finance_screen" -> tag
                tag.matches(Regex("details_[0-9a-f-]{36}")) -> tag
                else -> null
            }
        }.orEmpty()
        File(directory, "$phase-summary.txt").writeText(buildString {
            appendLine("test=$testName")
            appendLine("phase=$phase")
            appendLine("wallTimeMillis=${System.currentTimeMillis()}")
            appendLine("rootCount=${roots?.size}")
            appendLine("visibleScreens=$screens")
            appendLine("selectedTabs=${nodes?.filter { it.tag().startsWith("tab_") && it.config.getOrNull(SemanticsProperties.Selected) == true }?.map { it.tag() }}")
            preClickChecks.forEach { (condition, result) -> appendLine("$condition=$result") }
            notes.forEach { (key, value) -> appendLine("$key=$value") }
            failure?.let {
                appendLine("originalFailure=${it.stackTraceToString()}")
            }
            probeTags.forEach { tag ->
                val matching = nodes?.filter { it.tag() == tag }.orEmpty()
                val displayed = if (matching.size == 1) {
                    attempt(phase, "displayed-$tag") {
                        compose.onNodeWithTag(tag).assertIsDisplayed()
                        true
                    }
                } else null
                appendLine("probeTag=$tag count=${matching.size} displayed=$displayed nodes=${matching.map { it.description() }}")
            }
            probeTexts.forEach { text ->
                val matching = nodes?.filter { node -> node.texts().any { it == text } }.orEmpty()
                appendLine("probeText=$text count=${matching.size} nodes=${matching.map { it.description() }}")
            }
            appendLine("scrollStates=${nodes?.filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }?.map { node ->
                val range = node.config[SemanticsProperties.VerticalScrollAxisRange]
                "tag=${node.tag()}, value=${runCatching { range.value() }.getOrNull()}, max=${runCatching { range.maxValue() }.getOrNull()}"
            }}")
            appendLine("capturedTexts=${nodes?.flatMap { it.texts() }?.filter { it.isNotBlank() }}")
        })
    }

    private fun SemanticsNode.description(): String {
        val verticalRange = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        return "id=$id, tag=${tag()}, boundsInRoot=$boundsInRoot, boundsInWindow=$boundsInWindow, " +
            "enabled=${!config.contains(SemanticsProperties.Disabled)}, clickable=${config.contains(SemanticsActions.OnClick)}, " +
            "selected=${config.getOrNull(SemanticsProperties.Selected)}, text=${texts()}, " +
            "scrollValue=${verticalRange?.let { runCatching { it.value() }.getOrNull() }}, " +
            "scrollMax=${verticalRange?.let { runCatching { it.maxValue() }.getOrNull() }}"
    }

    private fun <T> attempt(phase: String, operation: String, block: () -> T): T? = try {
        block()
    } catch (error: Throwable) {
        recordFailure(phase, operation, error)
        null
    }

    private fun recordFailure(phase: String, operation: String, error: Throwable) {
        Log.e("NavigationDiagnostics", "$testName $phase $operation failed", error)
        runCatching {
            File(directory, "$phase-capture-errors.txt").appendText(buildString {
                appendLine("wallTimeMillis=${System.currentTimeMillis()}")
                appendLine("operation=$operation")
                appendLine(error.stackTraceToString())
            })
        }
    }

    private fun StringBuilder.appendNode(node: SemanticsNode, depth: Int) {
        append("  ".repeat(depth))
        appendLine("Node id=${node.id} tag=${node.tag()} bounds=${node.boundsInRoot} text=${node.texts()} config=${node.config}")
        node.children.forEach { appendNode(it, depth + 1) }
    }

    private fun SemanticsNode.flatten(): List<SemanticsNode> = listOf(this) + children.flatMap { it.flatten() }

    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag).orEmpty()

    private fun SemanticsNode.texts(): List<String> = buildList {
        config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
        config.getOrNull(SemanticsProperties.EditableText)?.let { add(it.text) }
        config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { add(it) }
        config.getOrNull(SemanticsProperties.StateDescription)?.let { add(it) }
    }
}

internal fun ComposeContentTestRule.editNavigationDiagnostics(testName: String) = NavigationDiagnostics(
    this,
    testName,
    probeTags = setOf("details_primary", "subscription_editor", "editor_choose_catalog", "editor_save_feedback"),
    probeTexts = setOf("Редактировать", "Редактирование подписки"),
    artifactGroup = "i01a-d6",
)

internal fun ComposeContentTestRule.archiveNavigationDiagnostics(testName: String) = NavigationDiagnostics(
    this,
    testName,
    probeTags = setOf(
        "tab_settings", "settings_screen", "settings_archive", "bottom_navigation",
        "archive_screen", "editor_save_feedback", "details_primary",
    ),
    probeTexts = setOf("Архив", "Восстановить"),
    artifactGroup = "i01a-d6",
)
