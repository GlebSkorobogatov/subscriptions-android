package com.glebskorobogatov.subscriptiontracker.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerSelectedCapsule

/** Options for new schedules. Previously saved custom intervals have their own fields. */
internal enum class EditorPeriodPreset(val unit: String, val count: String, val label: Int, val tag: String) {
    WEEK("WEEK", "1", R.string.editor_week, "frequency_week"),
    MONTH("MONTH", "1", R.string.editor_month, "frequency_month"),
    QUARTER("MONTH", "3", R.string.editor_quarter, "frequency_quarter"),
    YEAR("YEAR", "1", R.string.editor_unit_year, "frequency_year"),
    MANUAL("MANUAL", "", R.string.payment_schedule_manual, "frequency_manual"),
}

/**
 * A saved interval outside the standard presets has no selected capsule.
 * Its editable fields stay visible while the user changes its parameters, even for a preset match.
 */
internal fun editorFrequencySelection(unit: String?, count: String?, customMode: Boolean?, manual: Boolean = false): EditorPeriodPreset? = when {
    manual -> EditorPeriodPreset.MANUAL
    customMode == true -> null
    else -> EditorPeriodPreset.entries.firstOrNull { it != EditorPeriodPreset.MANUAL && it.unit == unit && it.count == count }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorFrequencyOptions(selected: EditorPeriodPreset?, enabled: Boolean, onSelect: (EditorPeriodPreset) -> Unit) {
    FlowRow(
        modifier = Modifier.testTag("frequency_choices"),
        horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
        verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
    ) {
        EditorPeriodPreset.entries.forEach { choice ->
            TrackerSelectedCapsule(stringResource(choice.label), selected == choice, { onSelect(choice) },
                Modifier.testTag(choice.tag), enabled = enabled)
        }
    }
}

/** A hidden anchor or period-start error stays reachable without an extra tap. */
internal fun editorExtraVisible(expanded: Boolean, errors: Map<String, *>): Boolean =
    expanded || "anchorDay" in errors || "start" in errors
