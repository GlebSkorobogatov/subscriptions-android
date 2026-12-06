package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsPhase
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsViewModel
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FinanceMaxWidth = 720.dp
private val ForecastMonthCounts = listOf(3, 6, 12)

@Composable
fun FinanceScreen(model: FinanceViewModel, settingsModel: SettingsViewModel) {
    val financial by model.state.collectAsStateWithLifecycle()
    val settings by settingsModel.state.collectAsStateWithLifecycle()
    val state = when (settings.phase) {
        SettingsPhase.Loading -> FinanceUiState()
        SettingsPhase.Error -> FinanceUiState(phase = FinancePhase.Error)
        else -> financial
    }
    FinancePane(
        state = state,
        onMonth = model::selectMonth,
        onRetry = {
            if (settings.phase == SettingsPhase.Error) settingsModel.retryRead()
            model.retry()
        },
    )
}

@Composable
internal fun FinancePane(
    state: FinanceUiState,
    onMonth: (YearMonth) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val savedList = rememberLazyListState()
    val ready = state.phase != FinancePhase.Loading
    val list = if (ready) savedList else rememberLazyListState()
    val chart = rememberCalendarChartState()
    var monthCount by rememberSaveable { mutableIntStateOf(ForecastMonthCounts.last()) }
    val empty = state.phase == FinancePhase.Empty
    BindRootList(TrackerTab.Finance, list, canHide = state.phase == FinancePhase.Content || empty, ready = ready, allowEmptyGestures = empty)
    val chrome = LocalRootContentPadding.current
    val snapshot = state.snapshot
    val forecast = snapshot?.forecast
    val normalized = snapshot?.normalizedCosts
    val rowsById = remember(snapshot?.rows) { snapshot?.rows.orEmpty().associateBy { it.id } }
    val monthFormat = remember { DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru")) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")) }
    val colors = TrackerDesign.graphite
    Box(
        Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
            ProvideTextStyle(
                MaterialTheme.typography.bodyMedium.copy(
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
            ) {
                LazyColumn(
                    Modifier.widthIn(max = FinanceMaxWidth).fillMaxSize().testTag("finance_screen"),
                    state = list,
                    contentPadding = PaddingValues(
                        start = trackerPageHorizontalPadding(), end = trackerPageHorizontalPadding(),
                        top = chrome.calculateTopPadding() + 12.dp, bottom = chrome.calculateBottomPadding() + 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
                ) {
                    when (state.phase) {
                        FinancePhase.Loading -> item { TrackerLoading(stringResource(R.string.finance_loading)) }
                        FinancePhase.Error -> item {
                            TrackerError(stringResource(R.string.finance_error), stringResource(R.string.retry_loading), onRetry)
                        }
                        FinancePhase.Empty, FinancePhase.Content -> {
                            if (forecast != null && normalized != null) {
                                item(key = "finance_summary") {
                                    FinanceSummary(forecast.next30Days.totalMinor, normalized.total.annualMinor)
                                }
                            }
                            if (state.phase == FinancePhase.Empty) item(key = "active_empty") {
                                FinanceHeading(stringResource(R.string.finance_empty), Modifier.testTag("finance_empty"))
                                Text(stringResource(R.string.finance_empty_explanation), color = TrackerDesign.graphite.textSecondary)
                            }
                            if (forecast != null && normalized != null) {
                                val firstMonth = YearMonth.from(forecast.fromInclusive)
                                val selectedMonth = state.month?.let(forecast.months::get)
                                    ?: forecast.months.getValue(firstMonth)
                                val periodStart = chart.windowStart.coerceIn(0, (forecast.months.size - monthCount).coerceAtLeast(0))
                                val periodEmpty = forecast.months.values.drop(periodStart).take(monthCount)
                                    .none { it.charges.isNotEmpty() }
                                item(key = "calendar_heading") {
                                    FinanceHeading(stringResource(R.string.finance_months), Modifier.padding(top = 12.dp))
                                    if (state.phase == FinancePhase.Content && periodEmpty) {
                                        Text(stringResource(R.string.finance_calendar_empty_period), Modifier.testTag("finance_calendar_empty"),
                                            color = TrackerDesign.graphite.textSecondary)
                                    }
                                    FinancePeriodSelector(
                                        listOf(
                                            stringResource(R.string.finance_period_three_months),
                                            stringResource(R.string.finance_period_six_months),
                                            stringResource(R.string.finance_period_twelve_months),
                                        ),
                                        ForecastMonthCounts.indexOf(monthCount),
                                        tag = { "finance_horizon_${ForecastMonthCounts[it]}" },
                                        onSelect = { index ->
                                            val count = ForecastMonthCounts[index]
                                            if (monthCount != count) {
                                                chart.windowStart = 0
                                                monthCount = count
                                                if (selectedMonth.month >= firstMonth.plusMonths(count.toLong())) onMonth(firstMonth)
                                            }
                                        },
                                    )
                                }
                                val selectedMonthLabel = selectedMonth.month.format(monthFormat)
                                item(key = "month_selected_summary") {
                                    FinanceValueLine(
                                        selectedMonth.totalMinor,
                                        labelText = selectedMonthLabel,
                                        amountModifier = Modifier.testTag("finance_selected_total"),
                                    ) {
                                        Text(
                                            selectedMonthLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                }
                                item(key = "monthly_chart") {
                                    MonthlyForecastChart(
                                        forecast.months, selectedMonth.month, chart, monthCount, onMonth,
                                    )
                                }
                                item(key = "month_details_heading") {
                                    FinanceHeading(
                                        stringResource(R.string.finance_month_details, selectedMonthLabel),
                                        Modifier.testTag("finance_details_heading").padding(top = 12.dp),
                                    )
                                }
                                if (selectedMonth.charges.isEmpty()) item(key = "month_empty") {
                                    Text(stringResource(R.string.finance_month_empty), Modifier.testTag("finance_month_empty"),
                                        color = TrackerDesign.graphite.textSecondary)
                                }
                                itemsIndexed(
                                    selectedMonth.charges,
                                    key = { _, charge -> "charge_${charge.subscriptionId}_${charge.dueDate}" },
                                ) { index, charge ->
                                    FinanceTimelineRow(
                                        row = rowsById[charge.subscriptionId.value],
                                        amountMinor = charge.amountMinor,
                                        dueDate = charge.dueDate.format(dateFormat),
                                        previous = index > 0,
                                        next = index < selectedMonth.charges.lastIndex,
                                        modifier = Modifier.testTag("finance_charge_${charge.subscriptionId}_${charge.dueDate}"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceTimelineRow(
    row: SubscriptionEntity?,
    amountMinor: Long,
    dueDate: String,
    previous: Boolean,
    next: Boolean,
    modifier: Modifier = Modifier,
) {
    val lineColor = TrackerDesign.colors.divider
    val logoSize = 32.dp
    val verticalPadding = 4.dp
    Row(
        modifier.fillMaxWidth().drawBehind {
            val centerX = logoSize.toPx() / 2f
            val centerY = verticalPadding.toPx() + centerX
            val halfGap = TrackerDimensions.itemSpacing.toPx() / 2f
            val from = if (previous) -halfGap else centerY
            val to = if (next) size.height + halfGap else centerY
            if (from != to) drawLine(
                color = lineColor,
                start = Offset(centerX, from),
                end = Offset(centerX, to),
                strokeWidth = TrackerDimensions.outlineWidth.toPx(),
            )
        }.padding(vertical = verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        FinanceSubscriptionLogo(row, logoSize)
        Box(Modifier.weight(1f)) {
            val expectedDate = stringResource(R.string.finance_expected_date, dueDate)
            FinanceValueLine(amountMinor, labelText = row?.name ?: expectedDate) {
                Text(
                    expectedDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = TrackerDesign.graphite.textSecondary,
                )
                FinanceSubscriptionLabel(row)
            }
        }
    }
}

@Composable
internal fun FinanceSubscriptionLogo(row: SubscriptionEntity?, size: Dp) {
    SubscriptionImage(
        row?.name ?: stringResource(R.string.finance_missing_name),
        row?.logoAssetId,
        size = size,
        catalogId = row?.catalogLogoId,
    )
}

@Composable
internal fun FinanceSubscriptionLabel(row: SubscriptionEntity?) {
    Text(row?.name ?: stringResource(R.string.finance_missing_name), style = MaterialTheme.typography.titleSmall)
    row?.accountLabel?.takeIf(String::isNotBlank)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = TrackerDesign.graphite.textSecondary)
    }
}

@Composable
internal fun FinanceHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** Align short values at the trailing edge. Long sums and larger fonts get the full row width. */
@Composable
internal fun FinanceValueLine(
    amountMinor: Long,
    labelText: String,
    modifier: Modifier = Modifier,
    amountModifier: Modifier = Modifier,
    label: @Composable ColumnScope.() -> Unit,
) {
    val measure = rememberTextMeasurer()
    val amountStyle = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
    val density = LocalDensity.current
    val amountWidth = with(density) {
        measure.measure(formatTrackerRub(amountMinor), style = amountStyle, softWrap = false).size.width.toDp()
    }
    val labelStyle = MaterialTheme.typography.titleSmall
    val labelWidth = with(density) {
        measure.measure(labelText, style = labelStyle, softWrap = false).size.width.toDp()
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val labelSpace = labelWidth.coerceAtMost(maxWidth * 0.55f)
        if (amountWidth + labelSpace + 12.dp > maxWidth) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                label()
                TrackerMoney(
                    amountMinor,
                    amountModifier.fillMaxWidth(),
                    style = amountStyle.copy(textAlign = TextAlign.End),
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp), content = label)
                TrackerMoney(amountMinor, amountModifier, style = amountStyle)
            }
        }
    }
}
