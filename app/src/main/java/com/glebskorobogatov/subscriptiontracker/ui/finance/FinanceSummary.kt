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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*

@Composable
internal fun FinanceSummary(nextThirtyDays: Long, annualEstimate: Long) {
    var showCalculation by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.finance_calculation_details)
    TrackerBentoLayout(
        modifier = Modifier.fillMaxWidth().testTag("finance_summary"),
        primary = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TrackerShapes.card,
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.finance_expected_expenses),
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
                    Text(stringResource(R.string.forecast_30_days), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        secondary = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TrackerShapes.card,
                color = TrackerDesign.colors.surface,
                contentColor = TrackerDesign.colors.textPrimary,
                border = BorderStroke(TrackerDimensions.outlineWidth, TrackerDesign.colors.divider),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.finance_annual_estimate),
                        style = MaterialTheme.typography.titleSmall,
                        color = TrackerDesign.colors.textSecondary,
                    )
                    TrackerMoney(
                        annualEstimate,
                        Modifier.testTag("finance_total"),
                        style = MaterialTheme.typography.titleLarge,
                    )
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
