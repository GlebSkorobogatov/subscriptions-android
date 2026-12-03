package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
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
import com.glebskorobogatov.subscriptiontracker.data.settings.CostRankingPeriod
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsPhase
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsViewModel
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val RankingHeadingKey = "ranking_heading"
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
        period = settings.data?.costRankingPeriod ?: CostRankingPeriod.MONTH,
        onPeriod = settingsModel::setCostRankingPeriod,
        periodEnabled = settings.phase == SettingsPhase.Content && !settings.pending,
        periodWriteError = settings.phase == SettingsPhase.Content && settings.rankingPending,
        onRetryPeriod = settingsModel::retryWrite,
        onReloadPeriod = settingsModel::retryRead,
    )
}

@Composable
internal fun FinancePane(
    state: FinanceUiState,
    onMonth: (YearMonth) -> Unit = {},
    onRetry: () -> Unit = {},
    period: CostRankingPeriod = CostRankingPeriod.MONTH,
    onPeriod: (CostRankingPeriod) -> Unit = {},
    periodEnabled: Boolean = true,
    periodWriteError: Boolean = false,
    onRetryPeriod: () -> Unit = {},
    onReloadPeriod: () -> Unit = {},
) {
    val savedList = rememberLazyListState()
    val ready = state.phase != FinancePhase.Loading
    val list = if (ready) savedList else rememberLazyListState()
    val chart = rememberCalendarChartState()
    var monthCount by rememberSaveable { mutableIntStateOf(ForecastMonthCounts.last()) }
    BindRootList(TrackerTab.Finance, list, canHide = state.phase == FinancePhase.Content, ready = ready)
    KeepRankingHeadingAboveIsland(list)
    val chrome = LocalRootContentPadding.current
    val snapshot = state.snapshot
    val forecast = snapshot?.forecast
    val normalized = snapshot?.normalizedCosts
    val rowsById = remember(snapshot?.rows) { snapshot?.rows.orEmpty().associateBy { it.id } }
    val monthFormat = remember { DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru")) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")) }
    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(lineHeightStyle =
        LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))) {
        LazyColumn(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .testTag("finance_screen"),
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
                        Text(stringResource(R.string.finance_empty_explanation), color = TrackerDesign.colors.textSecondary)
                    }
                    if (forecast != null && normalized != null) {
                        val firstMonth = YearMonth.from(forecast.fromInclusive)
                        val untilMonth = firstMonth.plusMonths(monthCount.toLong())
                        val selectedMonth = (state.month?.takeIf { it < untilMonth }
                            ?.let(forecast.months::get)) ?: forecast.months.getValue(firstMonth)
                        val periodEmpty = forecast.months.values.take(monthCount).none { it.charges.isNotEmpty() }
                        item(key = "calendar_heading") {
                            FinanceHeading(stringResource(R.string.finance_months), Modifier.padding(top = 12.dp))
                            if (state.phase == FinancePhase.Content && periodEmpty) {
                                Text(stringResource(R.string.finance_calendar_empty_period), Modifier.testTag("finance_calendar_empty"),
                                    color = TrackerDesign.colors.textSecondary)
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
                                    monthCount = count
                                    if (selectedMonth.month >= firstMonth.plusMonths(count.toLong())) onMonth(firstMonth)
                                },
                            )
                        }
                        item(key = "month_selected_summary") {
                            FinanceValueLine(
                                selectedMonth.totalMinor,
                                amountModifier = Modifier.testTag("finance_selected_total"),
                            ) {
                                Text(
                                    selectedMonth.month.format(monthFormat),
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
                                stringResource(R.string.finance_month_details, selectedMonth.month.format(monthFormat)),
                                Modifier.testTag("finance_details_heading").padding(top = 12.dp),
                            )
                        }
                        if (selectedMonth.charges.isEmpty()) item(key = "month_empty") {
                            Text(stringResource(R.string.finance_month_empty), Modifier.testTag("finance_month_empty"),
                                color = TrackerDesign.colors.textSecondary)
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
                        item(key = RankingHeadingKey) {
                            CostRankingHeading(period, onPeriod, periodEnabled, periodWriteError, onRetryPeriod, onReloadPeriod)
                        }
                        val ranking = normalized.ranked
                        if (ranking.isEmpty()) item(key = "ranking_empty") {
                            Text(stringResource(R.string.finance_ranking_empty), Modifier.testTag("finance_ranking_empty"),
                                color = TrackerDesign.colors.textSecondary)
                        } else items(ranking, key = { "ranking_${it.subscriptionId}" }) { entry ->
                            val row = rowsById[entry.subscriptionId.value]
                            CostRankingRow(entry, normalized.total, row, period)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeepRankingHeadingAboveIsland(list: LazyListState) {
    val panels = LocalRootPanels.current?.takeIf { it.tab == TrackerTab.Finance } ?: return
    LaunchedEffect(list, panels) {
        snapshotFlow {
            if (list.isScrollInProgress || panels.hidden || !list.canScrollForward) return@snapshotFlow 0
            val viewport = list.layoutInfo
            val heading = viewport.visibleItemsInfo.firstOrNull { it.key == RankingHeadingKey }
                ?: return@snapshotFlow 0
            // These offsets exclude the leading content padding. The trailing padding
            // reserves the island at its resting position and a gap above it.
            val safeBottom = viewport.viewportEndOffset - viewport.afterContentPadding
            if (heading.offset >= safeBottom || heading.size > safeBottom) return@snapshotFlow 0
            (heading.offset + heading.size - safeBottom).coerceAtLeast(0)
        }.collect { overlap ->
            if (overlap > 0 && !list.isScrollInProgress && !panels.hidden) {
                list.requestScrollToItem(
                    list.firstVisibleItemIndex,
                    list.firstVisibleItemScrollOffset + overlap,
                )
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
            FinanceValueLine(amountMinor) {
                Text(
                    stringResource(R.string.finance_expected_date, dueDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = TrackerDesign.colors.textSecondary,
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
        Text(it, style = MaterialTheme.typography.bodySmall, color = TrackerDesign.colors.textSecondary)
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
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth < 240.dp || density.fontScale >= 1.5f || amountWidth > maxWidth * 0.45f) {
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
