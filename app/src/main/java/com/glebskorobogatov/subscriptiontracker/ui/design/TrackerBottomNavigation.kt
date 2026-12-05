package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import kotlin.math.roundToInt

enum class TrackerTab(@param:StringRes @get:StringRes val label: Int, val tag: String) {
    Subscriptions(R.string.subscriptions, "tab_subscriptions"),
    Finance(R.string.finance, "tab_finance"),
    Settings(R.string.settings, "tab_settings"),
}

internal object TrackerChrome {
    const val reducedMotionThresholdDp = 24f
    const val dragDistanceDp = 56f
    const val titleMotionMillis = 325
    val edgeFadeDepth = 20.dp
    val contentMaxWidth = 840.dp
}

@Composable
fun TrackerBottomNavigation(
    selected: TrackerTab,
    onSelect: (TrackerTab) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.navigationBars,
    enabled: Boolean = true,
    pagePosition: () -> Float = { selected.ordinal.toFloat() },
) {
    val colors = TrackerDesign.colors
    BoxWithConstraints(
        modifier.then(if (!enabled) Modifier.clearAndSetSemantics {} else Modifier)
            .fillMaxWidth()
            .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(vertical = TrackerDimensions.navigationGap),
        contentAlignment = Alignment.Center,
    ) {
        val inset = 5.dp
        val targetsWidth = TrackerDimensions.minimumTouchTarget * TrackerTab.entries.size
        val outerGap = ((maxWidth - targetsWidth) / 2 - inset)
            .coerceIn(0.dp, TrackerDimensions.compactScreenPadding)
        Surface(
            modifier = Modifier.padding(horizontal = outerGap)
                .widthIn(max = TrackerDimensions.navigationMaxWidth).fillMaxWidth()
                .height(TrackerDimensions.navigationHeight)
                .then(if (enabled) Modifier.testTag("bottom_navigation") else Modifier),
            shape = TrackerShapes.capsule,
            color = colors.surfaceRaised,
            border = BorderStroke(TrackerDimensions.outlineWidth, colors.divider),
        ) {
            BoxWithConstraints {
                val innerGap = ((maxWidth - targetsWidth) / 2).coerceIn(0.dp, inset)
                val tabWidth = (maxWidth - innerGap * 2) / TrackerTab.entries.size
                Box(Modifier.fillMaxSize().padding(horizontal = innerGap, vertical = inset)) {
                    Box(
                        Modifier.offset {
                            val page = pagePosition().coerceIn(0f, TrackerTab.entries.lastIndex.toFloat())
                            IntOffset((tabWidth.toPx() * page).roundToInt(), 0)
                        }.width(tabWidth).fillMaxHeight().clip(TrackerShapes.capsule)
                            .background(colors.selectedTabBg)
                            .then(if (enabled) Modifier.testTag("root_nav_indicator") else Modifier),
                    )
                    Row(Modifier.fillMaxSize().selectableGroup()) {
                        TrackerTab.entries.forEach { tab ->
                            val active = tab == selected
                            val icon = when (tab) {
                                TrackerTab.Subscriptions -> ImageVector.vectorResource(R.drawable.ic_subscription_stack)
                                TrackerTab.Finance -> ImageVector.vectorResource(R.drawable.ic_finance)
                                TrackerTab.Settings -> Icons.Outlined.Settings
                            }
                            val tabAction = if (enabled) {
                                Modifier.selectable(active, role = Role.Tab, onClick = { onSelect(tab) }).testTag(tab.tag)
                            } else Modifier
                            Box(
                                Modifier.weight(1f).fillMaxHeight().clip(TrackerShapes.capsule).then(tabAction),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(icon, if (enabled) stringResource(tab.label) else null,
                                    Modifier.size(TrackerDimensions.navigationIconSize),
                                    tint = if (active) colors.textPrimary else colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
