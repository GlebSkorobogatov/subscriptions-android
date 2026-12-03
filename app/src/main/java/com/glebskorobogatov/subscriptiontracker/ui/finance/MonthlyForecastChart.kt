package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.domain.forecast.MonthlyForecast
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerDimensions.minimumTouchTarget
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

internal class CalendarChartState(
    val scroll: ScrollState = ScrollState(0),
    var stridePx: Int = 0,
    var revealedSelection: String? = null,
    var viewportPx: Int = 0,
    var visibleMonthCount: Int = 0,
)

@Composable
internal fun rememberCalendarChartState() = rememberSaveable(saver = listSaver(
    save = { state: CalendarChartState ->
        listOf(state.scroll.value, state.stridePx, state.revealedSelection.orEmpty(), state.viewportPx, state.visibleMonthCount)
    },
    restore = {
        CalendarChartState(
            scroll = ScrollState(it[0] as Int),
            stridePx = it[1] as Int,
            revealedSelection = (it[2] as String).ifEmpty { null },
            viewportPx = it.getOrNull(3) as? Int ?: 0,
            visibleMonthCount = it.getOrNull(4) as? Int ?: 0,
        )
    },
)) { CalendarChartState() }

/** A horizontal gesture within the chart stops at its edges instead of carrying into Pager. */
private object ChartScrollBoundary : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(available.x, 0f)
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
    val displayed = remember(entries, visibleMonthCount) { entries.take(visibleMonthCount) }
    val maximum = displayed.maxOfOrNull { it.totalMinor } ?: 0L
    val fullMonth = remember { DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru")) }
    val shortMonth = remember { DateTimeFormatter.ofPattern("LLL", Locale.forLanguageTag("ru")) }
    val shortLabels = remember(entries, shortMonth) { entries.map { it.month.format(shortMonth) } }
    val scroll = chart.scroll
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium
    val minimumWidth = remember(entries, shortLabels, density, labelStyle, textMeasurer) {
        val widestLabel = (shortLabels + entries.map { it.month.year.toString() }).distinct().maxOfOrNull { label ->
            textMeasurer.measure(label, style = labelStyle, softWrap = false).size.width
        } ?: 0
        maxOf(minimumTouchTarget, with(density) { widestLabel.toDp() } + 8.dp)
    }
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val plotHeight = if (windowHeight > 0.dp && windowHeight < 480.dp) 96.dp else 128.dp
    val duration = trackerMotionDuration(animatedMillis = TrackerMotion.chartMillis)
    val selectionIndex = displayed.indexOfFirst { it.month == selectedMonth }
    val selected = displayed.getOrNull(selectionIndex)
    WithoutVerticalSafeBringIntoView {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val viewportPx = constraints.maxWidth
            val viewportWidth = maxWidth
            val gap = 4.dp
            val slots = ((maxWidth + gap) / (minimumWidth + gap)).toInt().coerceIn(1, months.size.coerceAtLeast(1))
            val width = maxOf(minimumWidth, (maxWidth - gap * (slots - 1)) / slots)
            val widthPx = with(density) { width.roundToPx() }
            val stride = widthPx + with(density) { gap.roundToPx() }
            val selection = selected?.let { "${entries.firstOrNull()?.month}/${it.month}" }
            LaunchedEffect(selection, stride, viewportPx, visibleMonthCount) {
                if (viewportPx <= 0) return@LaunchedEffect
                // Wait for the scroll viewport that belongs to the new width before applying saved geometry.
                snapshotFlow { scroll.viewportSize to scroll.maxValue }
                    .first { (measuredViewport, maxScroll) -> measuredViewport == viewportPx && maxScroll != Int.MAX_VALUE }
                val strideChanged = chart.stridePx > 0 && chart.stridePx != stride
                val viewportChanged = chart.viewportPx > 0 && chart.viewportPx != viewportPx
                val periodChanged = chart.visibleMonthCount != 0 && chart.visibleMonthCount != visibleMonthCount
                if (strideChanged) {
                    val position = scroll.value.toDouble() / chart.stridePx
                    scroll.scrollTo((position * stride).roundToInt().coerceIn(0, scroll.maxValue))
                }
                if (selectionIndex >= 0 && (selection != chart.revealedSelection || strideChanged || viewportChanged || periodChanged)) {
                    val left = selectionIndex * stride
                    val right = left + widthPx
                    val target = when {
                        left < scroll.value -> left
                        right > scroll.value + viewportPx -> right - viewportPx
                        else -> scroll.value
                    }
                    scroll.scrollTo(target.coerceIn(0, scroll.maxValue))
                }
                chart.revealedSelection = selection
                chart.stridePx = stride
                chart.viewportPx = viewportPx
                chart.visibleMonthCount = visibleMonthCount
            }
            SubcomposeLayout(Modifier.fillMaxWidth()) { bounds ->
                val margin = 4.dp.roundToPx()
                val tooltip = selected?.let {
                    subcompose(ChartSlot.Tooltip) { ForecastTooltip(it.totalMinor) }.single().measure(
                        bounds.copy(minWidth = 0, minHeight = 0, maxWidth = (bounds.maxWidth - 2 * margin).coerceAtLeast(0)),
                    )
                }
                val laneHeight = if (tooltip == null) 0.dp else tooltip.height.toDp() + 8.dp
                val bars = subcompose(ChartSlot.Bars) {
                    Row(
                        Modifier.fillMaxWidth().nestedScroll(ChartScrollBoundary).horizontalScroll(scroll)
                            .testTag("finance_month_chart").selectableGroup().semantics { isTraversalGroup = true }
                            .widthIn(min = viewportWidth).padding(top = laneHeight),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        entries.forEachIndexed { index, data ->
                            key(data.month) {
                                val visible = index < visibleMonthCount
                                AnimatedVisibility(
                                    visible = visible,
                                    enter = if (duration > 0) fadeIn(tween(duration)) else EnterTransition.None,
                                    exit = if (duration > 0) fadeOut(tween(duration)) else ExitTransition.None,
                                ) {
                                    MonthlyForecastBar(
                                        data = data,
                                        maximum = maximum,
                                        plotHeight = plotHeight,
                                        width = width,
                                        active = data.month == selectedMonth,
                                        visible = visible,
                                        shortLabel = shortLabels[index],
                                        fullLabel = data.month.format(fullMonth),
                                        duration = duration,
                                        onSelect = { onMonth(data.month) },
                                    )
                                }
                            }
                        }
                    }
                }.single().measure(bounds)
                layout(bars.width, bars.height) {
                    bars.placeRelative(0, 0)
                    if (tooltip != null) {
                        val center = selectionIndex * stride + widthPx / 2 - scroll.value
                        if (center in 0 until bars.width) {
                            val x = (center - tooltip.width / 2).coerceIn(margin, (bars.width - tooltip.width - margin).coerceAtLeast(margin))
                            tooltip.placeRelative(x, 0, zIndex = 1f)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastTooltip(amountMinor: Long) {
    val colors = TrackerDesign.colors
    // Keep the layer purely visual so horizontal drags reach the chart beneath it.
    Box(
        Modifier.clip(TrackerShapes.field).background(colors.selectedTabBg)
            .testTag("finance_chart_tooltip").clearAndSetSemantics {},
    ) {
        TrackerMoney(
            amountMinor,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium.copy(color = colors.textPrimary),
        )
    }
}

@Composable
private fun MonthlyForecastBar(
    data: MonthlyForecast,
    maximum: Long,
    plotHeight: Dp,
    width: Dp,
    active: Boolean,
    visible: Boolean,
    shortLabel: String,
    fullLabel: String,
    duration: Int,
    onSelect: () -> Unit,
) {
    val month = data.month
    val colors = TrackerDesign.colors
    val barColor by animateColorAsState(
        if (active) colors.textPrimary else colors.textSecondary,
        tween(duration), label = "forecast column color",
    )
    val underline by animateColorAsState(
        if (active) colors.textPrimary else Color.Transparent,
        tween(duration), label = "forecast month selection",
    )
    val maxHeight = with(LocalDensity.current) { plotHeight.roundToPx() }
    val height = remember(data.totalMinor, maximum, maxHeight) {
        chartHeightPx(data.totalMinor, maxOf(maximum, data.totalMinor), maxHeight)
    }
    var lastVisibleHeight by remember { mutableIntStateOf(height) }
    if (visible) SideEffect { lastVisibleHeight = height }
    val heightFrame by animateIntAsState(
        if (visible) height else lastVisibleHeight, tween(duration), label = "forecast column height",
    )
    val interaction = if (visible) {
        val description = stringResource(R.string.finance_chart_column, fullLabel, formatTrackerRub(data.totalMinor))
        val action = stringResource(R.string.finance_choose_month)
        Modifier.testTag("finance_month_$month").clickable(role = Role.Button, onClickLabel = action, onClick = onSelect)
            .semantics(mergeDescendants = true) { contentDescription = description; selected = active }
    } else Modifier.clearAndSetSemantics {}
    Column(
        Modifier.width(width).heightIn(min = minimumTouchTarget).then(interaction),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Layout(
            content = {
                Box(Modifier.testTag("finance_bar_$month").clip(TrackerShapes.capsule).background(barColor))
            },
            modifier = Modifier.fillMaxWidth().height(plotHeight).testTag("finance_plot_$month"),
        ) { children, constraints ->
            val barWidth = minOf(24.dp.roundToPx(), constraints.maxWidth)
            val barHeight = if (data.totalMinor == 0L) 0 else heightFrame.coerceIn(0, constraints.maxHeight)
            val bar = children.single().measure(Constraints.fixed(barWidth, barHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                bar.placeRelative((constraints.maxWidth - barWidth) / 2, constraints.maxHeight - barHeight)
            }
        }
        val labelStyle = MaterialTheme.typography.labelMedium
        Text(shortLabel, style = labelStyle, color = barColor, modifier = Modifier.clearAndSetSemantics {})
        Text(month.year.toString(), style = labelStyle, color = colors.textSecondary, modifier = Modifier.clearAndSetSemantics {})
        Box(Modifier.width(20.dp).height(2.dp).clip(TrackerShapes.capsule).background(underline))
    }
}
