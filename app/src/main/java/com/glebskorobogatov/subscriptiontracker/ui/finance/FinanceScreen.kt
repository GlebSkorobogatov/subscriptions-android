package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsPhase
import com.glebskorobogatov.subscriptiontracker.ui.settings.SettingsViewModel
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FinanceMaxWidth = 720.dp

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
        onMove = model::moveChartWindow,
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
    onMove: (shift: Int, visibleCount: Int) -> Unit = { _, _ -> },
    onRetry: () -> Unit = {},
) {
    val savedList = rememberLazyListState()
    val ready = state.phase != FinancePhase.Loading
    val list = if (ready) savedList else rememberLazyListState()
    val empty = state.phase == FinancePhase.Empty
    BindRootList(TrackerTab.Finance, list, canHide = state.phase == FinancePhase.Content || empty, ready = ready, allowEmptyGestures = empty)
    val chrome = LocalRootContentPadding.current
    val snapshot = state.snapshot
    val forecast = snapshot?.forecast
    val normalized = snapshot?.normalizedCosts
    val rowsById = remember(snapshot?.rows) { snapshot?.rows.orEmpty().associateBy { it.id } }
    val activeCount = remember(snapshot?.rows) {
        snapshot?.rows.orEmpty().count { it.state == SubscriptionState.ACTIVE }
    }
    val monthFormat = remember { DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru")) }
    val colors = TrackerDesign.graphite
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        val horizontalPadding = trackerPageHorizontalPadding()
        val chartWidth = (maxWidth.coerceAtMost(FinanceMaxWidth) - horizontalPadding * 2).coerceAtLeast(0.dp)
        val monthCount = forecastVisibleMonths(chartWidth, forecast?.months?.keys.orEmpty())
        val window = state.chartWindow(monthCount)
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
                        start = horizontalPadding, end = horizontalPadding,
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
                                    val hasManualPayments = activeCount > normalized.ranked.size
                                    FinanceSummary(
                                        forecast.next30Days.totalMinor,
                                        annualEstimate = normalized.total.annualMinor.takeUnless {
                                            hasManualPayments && normalized.ranked.isEmpty()
                                        },
                                        hasManualPayments = hasManualPayments,
                                    )
                                }
                            }
                            if (state.phase == FinancePhase.Empty) item(key = "active_empty") {
                                FinanceHeading(stringResource(R.string.finance_empty), Modifier.testTag("finance_empty"))
                                Text(stringResource(R.string.finance_empty_explanation), color = TrackerDesign.graphite.textSecondary)
                            }
                            if (forecast != null && normalized != null && window != null) {
                                val selectedMonth = forecast.months.getValue(window.selectedMonth)
                                val horizonEmpty = forecast.charges.isEmpty()
                                item(key = "calendar_heading") {
                                    FinanceHeading(stringResource(R.string.finance_months), Modifier.padding(top = 12.dp))
                                    if (state.phase == FinancePhase.Content && horizonEmpty) {
                                        Text(stringResource(R.string.finance_calendar_empty_period), Modifier.testTag("finance_calendar_empty"),
                                            color = TrackerDesign.graphite.textSecondary)
                                    }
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
                                        months = forecast.months,
                                        window = window,
                                        onMove = { onMove(it, window.visibleCount) },
                                        onMonth = onMonth,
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
                                        dueDate = charge.dueDate.formatCalendarDate(),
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
