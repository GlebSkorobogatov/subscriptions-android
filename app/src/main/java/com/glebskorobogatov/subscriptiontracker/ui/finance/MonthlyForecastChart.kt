package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.domain.forecast.MonthlyForecast
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions.minimumTouchTarget
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private const val DefaultVisibleMonths = 6
private val RussianLocale = Locale.forLanguageTag("ru")
private val ShortMonthLabel = DateTimeFormatter.ofPattern("LLL", RussianLocale)
private val FullMonthLabel = DateTimeFormatter.ofPattern("LLLL yyyy", RussianLocale)

@Composable
internal fun forecastVisibleMonths(width: Dp, months: Set<YearMonth>): Int {
    if (months.isEmpty()) return 0
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    val minimumWidth = remember(months, density, style, measure) {
        val labels = months.map { it.format(ShortMonthLabel) } + months.map { it.year.toString() }
        val widest = labels.distinct().maxOf { measure.measure(it, style = style, softWrap = false).size.width }
        maxOf(minimumTouchTarget, with(density) { widest.toDp() } + 8.dp)
    }
    return (width / minimumWidth).toInt().coerceIn(1, minOf(DefaultVisibleMonths, months.size))
}

@Composable
internal fun MonthlyForecastChart(
    months: Map<YearMonth, MonthlyForecast>,
    window: ForecastChartWindow,
    onMove: (Int) -> Unit,
    onMonth: (YearMonth) -> Unit,
) {
    val entries = remember(months) { months.values.toList() }
    val maximum = remember(entries) { entries.maxOf { it.totalMinor } }
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val plotHeight = if (windowHeight in 1.dp..<480.dp) 96.dp else 128.dp
    val duration = trackerMotionDuration(animatedMillis = TrackerMotion.chartMillis)
    val movingStart = key(window.firstMonth, window.visibleCount) {
        if (duration > 0) {
            animateFloatAsState(window.start.toFloat(), tween(duration), label = "forecast window")
        } else null
    }

    Column(
        Modifier.fillMaxWidth().testTag("finance_month_chart").semantics { isTraversalGroup = true },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Placement moves the entire column, including its labels. No horizontal scroll modifier
        // participates in gesture dispatch, so drags over the plot reach the root Pager.
        Layout(
            modifier = Modifier.fillMaxWidth().clipToBounds().selectableGroup(),
            content = {
                ForecastTooltip(entries[window.selected].totalMinor)
                entries.forEachIndexed { index, month ->
                    key(month.month) {
                        MonthlyForecastBar(
                            data = month,
                            maximum = maximum,
                            plotHeight = plotHeight,
                            active = index == window.selected,
                            interaction = index in window.visibleIndices,
                            duration = duration,
                            onSelect = { onMonth(month.month) },
                        )
                    }
                }
            },
        ) { children, bounds ->
            val margin = 4.dp.roundToPx()
            val tooltip = children.first().measure(
                bounds.copy(minWidth = 0, minHeight = 0, maxWidth = (bounds.maxWidth - 2 * margin).coerceAtLeast(0)),
            )
            val laneHeight = tooltip.height + 8.dp.roundToPx()
            val stride = bounds.maxWidth.toFloat() / window.visibleCount
            val offset = (stride * (movingStart?.value ?: window.start.toFloat())).roundToInt()
            val columns = children.drop(1).mapIndexedNotNull { index, child ->
                val left = (stride * index).roundToInt() - offset
                val right = (stride * (index + 1)).roundToInt() - offset
                if (right <= 0 || left >= bounds.maxWidth) null else {
                    child.measure(Constraints.fixedWidth(right - left).copy(maxHeight = bounds.maxHeight)) to left
                }
            }
            val columnHeight = columns.maxOfOrNull { (column, _) -> column.height } ?: 0
            layout(bounds.maxWidth, bounds.constrainHeight(columnHeight + laneHeight)) {
                columns.forEach { (column, left) -> column.placeRelative(left, laneHeight) }
                val center = (stride * (window.selected + 0.5f)).roundToInt() - offset
                if (center in 0 until bounds.maxWidth) {
                    val left = (center - tooltip.width / 2)
                        .coerceIn(margin, (bounds.maxWidth - tooltip.width - margin).coerceAtLeast(margin))
                    tooltip.placeRelative(left, 0)
                }
            }
        }
        ChartArrows(
            canMoveBack = window.start > 0,
            canMoveForward = window.start < window.lastStart,
            onMove = onMove,
        )
    }
}

@Composable
private fun ChartArrows(canMoveBack: Boolean, canMoveForward: Boolean, onMove: (Int) -> Unit) {
    val colors = TrackerDesign.colors
    Row(
        Modifier.fillMaxWidth().testTag("finance_chart_controls"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChartArrow(previous = true, enabled = canMoveBack) { onMove(-1) }
        ChartArrow(previous = false, enabled = canMoveForward) { onMove(1) }
    }
}

@Composable
private fun ChartArrow(previous: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = TrackerDesign.colors
    val name = stringResource(if (previous) R.string.finance_chart_previous else R.string.finance_chart_next)
    Box(
        Modifier.size(minimumTouchTarget)
            .testTag(if (previous) "finance_chart_previous" else "finance_chart_next")
            .clip(TrackerShapes.capsule).background(colors.surfaceSubtle)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(24.dp).rotate(if (previous) 180f else 0f),
            tint = if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun ForecastTooltip(amountMinor: Long) {
    Box(
        Modifier.clip(TrackerShapes.field).background(TrackerDesign.colors.surfaceSubtle)
            .testTag("finance_chart_tooltip").clearAndSetSemantics {},
    ) {
        TrackerMoney(
            amountMinor,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium.copy(color = TrackerDesign.graphite.textPrimary),
        )
    }
}

@Composable
private fun MonthlyForecastBar(
    data: MonthlyForecast,
    maximum: Long,
    plotHeight: Dp,
    active: Boolean,
    interaction: Boolean,
    duration: Int,
    onSelect: () -> Unit,
) {
    val month = data.month
    val colors = TrackerDesign.graphite
    val selectedFraction by animateFloatAsState(
        if (active) 1f else 0f, tween(duration), label = "forecast selection",
    )
    val barColor = lerp(colors.inactiveBar, colors.selectedBar, selectedFraction)
    val labelColor = lerp(colors.textSecondary, colors.textPrimary, selectedFraction)
    val maxHeight = with(LocalDensity.current) { plotHeight.roundToPx() }
    val height = remember(data.totalMinor, maximum, maxHeight) {
        chartHeightPx(data.totalMinor, maximum, maxHeight)
    }
    val heightFrame by animateIntAsState(height, tween(duration), label = "forecast column height")
    val semantics = if (interaction) {
        val description = stringResource(R.string.finance_chart_column, month.format(FullMonthLabel), formatTrackerRub(data.totalMinor))
        val action = stringResource(R.string.finance_choose_month)
        Modifier.testTag("finance_month_$month").clickable(role = Role.Button, onClickLabel = action, onClick = onSelect)
            .semantics(mergeDescendants = true) { contentDescription = description; selected = active }
    } else Modifier.clearAndSetSemantics { hideFromAccessibility() }
    Column(
        Modifier.heightIn(min = minimumTouchTarget).then(semantics),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Layout(
            content = {
                Box(Modifier.testTag("finance_bar_$month").clip(TrackerShapes.capsule).background(barColor))
            },
            modifier = Modifier.fillMaxWidth().height(plotHeight).testTag("finance_plot_$month"),
        ) { children, constraints ->
            val width = minOf((constraints.maxWidth * 0.46f).roundToInt(), 30.dp.roundToPx())
            val heightPx = if (data.totalMinor == 0L) 0 else heightFrame.coerceIn(0, constraints.maxHeight)
            val bar = children.single().measure(Constraints.fixed(width, heightPx))
            layout(constraints.maxWidth, constraints.maxHeight) {
                bar.placeRelative((constraints.maxWidth - width) / 2, constraints.maxHeight - heightPx)
            }
        }
        val labelStyle = MaterialTheme.typography.labelMedium
        Text(month.format(ShortMonthLabel), style = labelStyle, color = labelColor, textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {})
        Text(month.year.toString(), style = labelStyle, color = colors.textSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {})
        Box(
            Modifier.width(20.dp).height(2.dp).clip(TrackerShapes.capsule)
                .background(lerp(Color.Transparent, colors.selectedBar, selectedFraction)),
        )
    }
}
