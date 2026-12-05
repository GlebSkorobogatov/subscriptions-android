package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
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

internal class CalendarChartState(initialStart: Int = 0, initialAlignment: String? = null) {
    var windowStart by mutableIntStateOf(initialStart)
    var alignment by mutableStateOf(initialAlignment)
}

@Composable
internal fun rememberCalendarChartState() = rememberSaveable(saver = listSaver(
    save = { state: CalendarChartState -> listOf(state.windowStart, state.alignment.orEmpty()) },
    restore = { saved ->
        if (saved.size == 2) {
            CalendarChartState(saved[0] as Int, (saved[1] as String).ifEmpty { null })
        } else {
            // Previous builds saved a pixel offset and stride for the draggable chart.
            val offset = saved[0] as Int
            val stride = (saved[1] as Int).coerceAtLeast(1)
            CalendarChartState(offset / stride)
        }
    },
)) { CalendarChartState() }

/** Reveal a newly selected month using the shortest shift of the existing window. */
internal fun chartStartWithSelection(start: Int, visible: Int, total: Int, selected: Int): Int {
    val end = (total - visible).coerceAtLeast(0)
    val current = start.coerceIn(0, end)
    return when {
        selected !in 0 until total -> current
        selected < current -> selected
        selected >= current + visible -> (selected - visible + 1).coerceAtMost(end)
        else -> current
    }
}

private enum class ChartSlot { Tooltip, Bars }

@Composable
internal fun MonthlyForecastChart(
    months: Map<YearMonth, MonthlyForecast>,
    selectedMonth: YearMonth?,
    chart: CalendarChartState = rememberCalendarChartState(),
    visibleMonthCount: Int = months.size,
    onMonth: (YearMonth) -> Unit,
) {
    val entries = remember(months) { months.values.toList() }
    if (entries.isEmpty()) return
    val horizon = visibleMonthCount.coerceIn(1, entries.size)
    val monthNames = remember(entries) {
        val locale = Locale.forLanguageTag("ru")
        val full = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        val short = DateTimeFormatter.ofPattern("LLL", locale)
        entries.map { it.month.format(short) to it.month.format(full) }
    }
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium
    val minimumWidth = remember(entries, monthNames, density, labelStyle, measure) {
        val widest = (monthNames.map { it.first } + entries.map { it.month.year.toString() })
            .distinct().maxOf { measure.measure(it, style = labelStyle, softWrap = false).size.width }
        maxOf(minimumTouchTarget, with(density) { widest.toDp() } + 8.dp)
    }
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val plotHeight = if (windowHeight in 1.dp..<480.dp) 96.dp else 128.dp
    val duration = trackerMotionDuration(animatedMillis = TrackerMotion.chartMillis)
    val selectionIndex = entries.indexOfFirst { it.month == selectedMonth }
    val selection = entries.getOrNull(selectionIndex)

    // The center only handles column selection. Horizontal drags belong to the parent Pager.
    BoxWithConstraints(
        Modifier.fillMaxWidth().testTag("finance_month_chart").semantics { isTraversalGroup = true },
    ) {
        // Arrow state is derived from the same measured center as the bars.
        val viewport = (maxWidth - minimumTouchTarget * 2 - 8.dp).coerceAtLeast(0.dp)
        val gap = 4.dp
        val slots = ((viewport + gap) / (minimumWidth + gap)).toInt().coerceIn(1, minOf(horizon, 8))
        val maximumWidth = maxOf(minimumWidth, if (horizon == 3) 76.dp else 60.dp)
        val cellWidth = ((viewport - gap * (slots - 1)) / slots).coerceIn(0.dp, maximumWidth)
        val lastStart = entries.size - slots
        val alignment = "${entries.first().month}/$selectedMonth/$horizon/$slots"
        val start = if (chart.alignment == alignment) chart.windowStart.coerceIn(0, lastStart)
        else chartStartWithSelection(chart.windowStart, slots, entries.size, selectionIndex)
        SideEffect {
            if (chart.alignment != alignment) {
                chart.windowStart = start
                chart.alignment = alignment
            }
        }
        val periodStart = start.coerceAtMost(entries.size - horizon)
        val periodEnd = periodStart + horizon
        val maximum = remember(entries, periodStart, periodEnd) {
            entries.subList(periodStart, periodEnd).maxOf { it.totalMinor }
        }

        val movingStart by animateFloatAsState(start.toFloat(), tween(duration), label = "forecast window")
        val movingCell by animateDpAsState(cellWidth, tween(duration), label = "forecast column width")
        val groupWidth by animateDpAsState(
            cellWidth * slots + gap * (slots - 1), tween(duration), label = "forecast plot width",
        )
        val targetBarWidth = (cellWidth * 0.46f).coerceAtMost(if (horizon == 3) 34.dp else 26.dp)
        val barWidth by animateDpAsState(targetBarWidth, tween(duration), label = "forecast bar width")

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChartArrow(previous = true, enabled = start > 0, height = plotHeight) {
                chart.windowStart = (chart.windowStart - 1).coerceAtLeast(0)
            }
            SubcomposeLayout(Modifier.weight(1f)) { bounds ->
                val margin = 4.dp.roundToPx()
                val tooltip = selection?.let {
                    subcompose(ChartSlot.Tooltip) { ForecastTooltip(it.totalMinor) }.single().measure(
                        bounds.copy(minWidth = 0, minHeight = 0, maxWidth = (bounds.maxWidth - 2 * margin).coerceAtLeast(0)),
                    )
                }
                val group = subcompose(ChartSlot.Bars) {
                    Layout(
                        modifier = Modifier.width(groupWidth).clipToBounds().selectableGroup(),
                        content = {
                            entries.forEachIndexed { index, month ->
                                key(month.month) {
                                    val inHorizon = index in periodStart until periodEnd
                                    val inWindow = index in start until start + slots
                                    val opacity by animateFloatAsState(
                                        if (inHorizon) 1f else 0f, tween(duration), label = "forecast column visibility",
                                    )
                                    MonthlyForecastBar(
                                        data = month,
                                        maximum = maximum,
                                        plotHeight = plotHeight,
                                        barWidth = barWidth,
                                        active = index == selectionIndex,
                                        interaction = inWindow,
                                        shortLabel = monthNames[index].first,
                                        fullLabel = monthNames[index].second,
                                        duration = duration,
                                        modifier = Modifier.alpha(opacity),
                                        onSelect = { onMonth(month.month) },
                                    )
                                }
                            }
                        },
                    ) { children, constraints ->
                        val cell = movingCell.roundToPx().coerceAtMost(constraints.maxWidth)
                        val stride = (movingCell + gap).toPx()
                        val positions = children.mapIndexedNotNull { index, child ->
                            val x = (stride * (index - movingStart)).roundToInt()
                            if (x + cell <= 0 || x >= constraints.maxWidth) null
                            else child.measure(Constraints.fixedWidth(cell).copy(maxHeight = constraints.maxHeight)) to x
                        }
                        val height = positions.maxOfOrNull { (column, _) -> column.height } ?: 0
                        layout(constraints.maxWidth, height) {
                            positions.forEach { (column, x) -> column.placeRelative(x, 0) }
                        }
                    }
                }.single().measure(bounds.copy(minWidth = 0, minHeight = 0))
                val groupLeft = (bounds.maxWidth - group.width) / 2
                val laneHeight = if (tooltip == null) 0 else tooltip.height + 8.dp.roundToPx()
                layout(bounds.maxWidth, bounds.constrainHeight(group.height + laneHeight)) {
                    group.placeRelative(groupLeft, laneHeight)
                    if (tooltip != null) {
                        val cell = movingCell.roundToPx().coerceAtMost(group.width)
                        val stride = (movingCell + gap).toPx()
                        val center = (stride * (selectionIndex - movingStart) + cell / 2f).roundToInt()
                        if (center in 0 until group.width && selectionIndex in start until start + slots) {
                            val x = (groupLeft + center - tooltip.width / 2)
                                .coerceIn(margin, (bounds.maxWidth - tooltip.width - margin).coerceAtLeast(margin))
                            tooltip.placeRelative(x, 0)
                        }
                    }
                }
            }
            ChartArrow(previous = false, enabled = start < lastStart, height = plotHeight) {
                chart.windowStart = (chart.windowStart + 1).coerceAtMost(lastStart)
            }
        }
    }
}

@Composable
private fun ChartArrow(previous: Boolean, enabled: Boolean, height: Dp, onClick: () -> Unit) {
    val colors = TrackerDesign.colors
    val name = stringResource(if (previous) R.string.finance_chart_previous else R.string.finance_chart_next)
    Box(
        Modifier.width(minimumTouchTarget).height(height)
            .testTag(if (previous) "finance_chart_previous" else "finance_chart_next")
            .clip(TrackerShapes.capsule)
            .background(colors.surfaceSubtle)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (previous) Icons.AutoMirrored.Outlined.ArrowBack else Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(30.dp),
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
    barWidth: Dp,
    active: Boolean,
    interaction: Boolean,
    shortLabel: String,
    fullLabel: String,
    duration: Int,
    modifier: Modifier,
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
        chartHeightPx(data.totalMinor, maxOf(maximum, data.totalMinor), maxHeight)
    }
    val heightFrame by animateIntAsState(height, tween(duration), label = "forecast column height")
    val semantics = if (interaction) {
        val description = stringResource(R.string.finance_chart_column, fullLabel, formatTrackerRub(data.totalMinor))
        val action = stringResource(R.string.finance_choose_month)
        Modifier.testTag("finance_month_$month").clickable(role = Role.Button, onClickLabel = action, onClick = onSelect)
            .semantics(mergeDescendants = true) { contentDescription = description; selected = active }
    } else Modifier.clearAndSetSemantics { hideFromAccessibility() }
    Column(
        modifier.heightIn(min = minimumTouchTarget).then(semantics),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Layout(
            content = {
                Box(Modifier.testTag("finance_bar_$month").clip(TrackerShapes.capsule).background(barColor))
            },
            modifier = Modifier.fillMaxWidth().height(plotHeight).testTag("finance_plot_$month"),
        ) { children, constraints ->
            val width = minOf(barWidth.roundToPx(), constraints.maxWidth)
            val heightPx = if (data.totalMinor == 0L) 0 else heightFrame.coerceIn(0, constraints.maxHeight)
            val bar = children.single().measure(Constraints.fixed(width, heightPx))
            layout(constraints.maxWidth, constraints.maxHeight) {
                bar.placeRelative((constraints.maxWidth - width) / 2, constraints.maxHeight - heightPx)
            }
        }
        val labelStyle = MaterialTheme.typography.labelMedium
        Text(shortLabel, style = labelStyle, color = labelColor, textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {})
        Text(month.year.toString(), style = labelStyle, color = colors.textSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {})
        Box(
            Modifier.width(20.dp).height(2.dp).clip(TrackerShapes.capsule)
                .background(lerp(Color.Transparent, colors.selectedBar, selectedFraction)),
        )
    }
}
