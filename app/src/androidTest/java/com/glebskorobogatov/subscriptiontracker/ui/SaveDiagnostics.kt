package com.glebskorobogatov.subscriptiontracker.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileInputStream

internal fun ComposeContentTestRule.saveWithDiagnostics(
    testName: String,
    expectedName: String,
    timeoutMillis: Long,
    saveButton: SemanticsNodeInteraction,
) {
    val diagnostics = SaveDiagnostics(this, testName, expectedName)
    diagnostics.capture("before-save", saveButton)
    saveButton.performClick()
    try {
        waitUntil(timeoutMillis) {
            onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty()
        }
        diagnostics.capture("after-save-pass", saveButton)
    } catch (failure: Throwable) {
        diagnostics.capture("after-save-timeout", saveButton)
        diagnostics.captureLogcat("after-save-timeout")
        throw failure
    }
}

private class SaveDiagnostics(
    private val compose: ComposeContentTestRule,
    private val testName: String,
    private val expectedName: String,
) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val directory = File(
        checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")),
        "i01a-d1b/$testName",
    ).apply { mkdirs() }

    fun capture(phase: String, saveButton: SemanticsNodeInteraction) {
        attempt(phase, "screenshot") { captureScreenshot(phase) }
        val roots = attempt(phase, "semantics-read") {
            compose.waitForIdle()
            compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        }
        attempt(phase, "semantics-tree") { captureSemantics(phase, roots) }
        attempt(phase, "summary") { captureSummary(phase, saveButton, roots) }
    }

    fun captureLogcat(phase: String) {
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
        saveButton: SemanticsNodeInteraction,
        roots: List<SemanticsNode>?,
    ) {
        val nodes = roots?.flatMap { it.flatten() }
        val saveNodes = nodes?.filter { it.tag() == "editor_save" }.orEmpty()
        val saveEnabled = saveNodes.map { !it.config.contains(SemanticsProperties.Disabled) }
        val saveDisplayed = attempt(phase, "save-displayed") {
            saveButton.assertIsDisplayed()
            true
        }
        val editorExists = nodes?.any { it.tag() == "subscription_editor" }
        val validationErrors = nodes?.filter { it.config.contains(SemanticsProperties.Error) }?.map { node ->
            "id=${node.id}, tag=${node.tag()}, text=${node.texts()}, error=${node.config[SemanticsProperties.Error]}"
        }
        val fields = listOf("field_name", "field_label", "field_amount", "field_count", "field_date", "field_anchorDay")
            .associateWith { tag -> nodes?.filter { it.tag() == tag }?.map { it.texts() } }
        val texts = nodes?.flatMap { it.texts() }.orEmpty()
        val state = when {
            nodes == null -> "SEMANTICS_UNAVAILABLE"
            roots?.isEmpty() == true -> "NO_SEMANTICS_ROOTS"
            editorExists == false && nodes.any { expectedName in it.texts().joinToString(" ") } ->
                "EDITOR_NOT_PRESENT_AND_EXPECTED_RECORD_VISIBLE"
            editorExists == false -> "EDITOR_NOT_PRESENT_IN_CAPTURED_ROOTS"
            texts.any { "Данные изменились. Перезагрузите актуальную запись" in it } -> "CONFLICT"
            texts.any { "Не удалось сохранить." in it } -> "SAVE_ERROR"
            validationErrors?.isNotEmpty() == true -> "VALIDATION_ERROR"
            texts.any { it == "Сохраняем…" } -> "SAVING"
            saveEnabled.any { !it } ->
                "EDITOR_PRESENT_SAVE_DISABLED_NO_ERROR_CONSISTENT_WITH_DONE_AND_PENDING_NAVIGATION"
            saveEnabled.any { it } ->
                "EDITOR_PRESENT_SAVE_ENABLED_NO_ERROR_CONSISTENT_WITH_UNRECEIVED_OR_IGNORED_CLICK"
            else -> "EDITOR_PRESENT_SAVE_BUTTON_ABSENT"
        }
        File(directory, "$phase-summary.txt").writeText(buildString {
            appendLine("test=$testName")
            appendLine("phase=$phase")
            appendLine("wallTimeMillis=${System.currentTimeMillis()}")
            appendLine("observedState=$state")
            appendLine("rootCount=${roots?.size}")
            appendLine("roots=${roots?.joinToString { "id=${it.id}, bounds=${it.boundsInRoot}" }}")
            appendLine("systemAnrDialog=${texts.any { "System UI isn't responding" in it || "Application Not Responding" in it }}")
            appendLine("editorExists=$editorExists")
            appendLine("saveEnabled=$saveEnabled")
            appendLine("saveDisplayed=$saveDisplayed")
            appendLine("saveButtonCount=${saveNodes.size}")
            appendLine("expectedName=$expectedName")
            appendLine("matchingNameNodes=${nodes?.count { node -> node.texts().any { expectedName in it } }}")
            appendLine("fields=$fields")
            appendLine("validationErrors=$validationErrors")
            appendLine("capturedTexts=${texts.filter { it.isNotBlank() }}")
        })
    }

    private fun <T> attempt(phase: String, operation: String, block: () -> T): T? = try {
        block()
    } catch (error: Throwable) {
        recordFailure(phase, operation, error)
        null
    }

    private fun recordFailure(phase: String, operation: String, error: Throwable) {
        Log.e("SaveDiagnostics", "$testName $phase $operation failed", error)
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
