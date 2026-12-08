package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*

@Composable
internal fun FinanceSummary(nextThirtyDays: Long, annualEstimate: Long?, hasManualPayments: Boolean) {
    var showCalculation by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.finance_calculation_details)
    val expenses = stringResource(R.string.finance_expected_expenses)
    val annual = stringResource(R.string.finance_annual_estimate)
    val cardPadding = 16.dp
    val graphite = TrackerDesign.graphite
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titleStyle = MaterialTheme.typography.titleSmall
    val annualMoneyStyle = MaterialTheme.typography.titleLarge
    val noRegularPayments = stringResource(R.string.finance_no_recurring_payments)
    val onlyRegularPayments = stringResource(R.string.finance_recurring_payments_only)
    val primaryMinWidth = with(density) {
        val label = expenses.split(' ').maxOf { textMeasurer.measure(it, style = titleStyle).size.width.toDp() }
        val value = textMeasurer.measure(formatTrackerRub(nextThirtyDays), style = TrackerMoneyStyle).size.width.toDp()
        maxOf(label + TrackerDimensions.minimumTouchTarget, value) + cardPadding * 2
    }
    val secondaryMinWidth = with(density) {
        val label = annual.split(' ').maxOf { textMeasurer.measure(it, style = titleStyle).size.width.toDp() }
        val value = if (annualEstimate == null) {
            noRegularPayments.split(' ').maxOf { textMeasurer.measure(it, style = titleStyle).size.width.toDp() }
        } else {
            textMeasurer.measure(formatTrackerRub(annualEstimate), style = annualMoneyStyle).size.width.toDp()
        }
        maxOf(label, value) + cardPadding * 2
    }
    TrackerBentoLayout(
        modifier = Modifier.fillMaxWidth().testTag("finance_summary"),
        primaryMinWidth = primaryMinWidth,
        secondaryMinWidth = secondaryMinWidth,
        primary = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TrackerShapes.card,
                color = graphite.accent,
                contentColor = graphite.onAccent,
            ) {
                Column(
                    Modifier.padding(cardPadding),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            expenses,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        IconButton(
                            onClick = { showCalculation = true },
                            modifier = Modifier.size(TrackerDimensions.minimumTouchTarget)
                                .testTag("finance_calculation_details"),
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = title, modifier = Modifier.size(22.dp))
                        }
                    }
                    TrackerMoney(nextThirtyDays, Modifier.testTag("finance_30_total"))
                    Text(
                        stringResource(R.string.forecast_30_days),
                        style = MaterialTheme.typography.bodySmall,
                        color = graphite.onAccentSecondary,
                    )
                }
            }
        },
        secondary = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TrackerShapes.card,
                color = graphite.background,
                contentColor = graphite.textPrimary,
                border = BorderStroke(TrackerDimensions.outlineWidth, graphite.outline),
            ) {
                Column(Modifier.padding(cardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        annual,
                        style = titleStyle,
                        color = graphite.textSecondary,
                    )
                    if (annualEstimate == null) {
                        Text(noRegularPayments, style = titleStyle, modifier = Modifier.testTag("finance_no_recurring"))
                    } else {
                        TrackerMoney(
                            annualEstimate,
                            Modifier.testTag("finance_total"),
                            style = annualMoneyStyle,
                        )
                        if (hasManualPayments) {
                            Text(
                                onlyRegularPayments,
                                style = MaterialTheme.typography.bodySmall,
                                color = graphite.textSecondary,
                            )
                        }
                    }
                }
            }
        },
    )
    if (showCalculation) {
        val scrollTitle = scrollDialogHeading()
        AlertDialog(
            onDismissRequest = { showCalculation = false },
            title = if (scrollTitle) null else ({ TrackerDialogHeading(title) }),
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (scrollTitle) TrackerDialogHeading(title)
                    Text(stringResource(R.string.finance_calculation_window))
                    Text(stringResource(R.string.finance_calculation_year))
                    if (hasManualPayments) Text(stringResource(R.string.finance_calculation_manual))
                }
            },
            confirmButton = {
                TrackerTextButton(stringResource(R.string.settings_done), { showCalculation = false })
            },
            shape = TrackerShapes.card,
            containerColor = TrackerDesign.colors.surfaceRaised,
            tonalElevation = 0.dp,
        )
    }
}
