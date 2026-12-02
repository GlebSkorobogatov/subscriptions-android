package com.glebskorobogatov.subscriptiontracker.ui.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.data.settings.CostRankingPeriod
import com.glebskorobogatov.subscriptiontracker.domain.forecast.ExactKopecks
import com.glebskorobogatov.subscriptiontracker.domain.forecast.NormalizedAmounts
import com.glebskorobogatov.subscriptiontracker.domain.forecast.NormalizedSubscriptionCost
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** Divide the exact amounts before converting the resulting share for rendering. */
internal fun rankingShare(amount: ExactKopecks, total: ExactKopecks): BigDecimal? {
    if (total.numerator.signum() == 0) return null
    val numerator = amount.numerator * total.denominator
    val denominator = total.numerator * amount.denominator
    return BigDecimal(numerator).divide(BigDecimal(denominator), MathContext.DECIMAL128)
}

@Composable
internal fun CostRankingHeading(
    period: CostRankingPeriod,
    onPeriod: (CostRankingPeriod) -> Unit,
    enabled: Boolean,
    writeError: Boolean,
    onRetry: () -> Unit,
    onReload: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FinanceHeading(stringResource(R.string.finance_ranking_title), Modifier.testTag("finance_ranking_heading"))
        val options = CostRankingPeriod.entries
        FinancePeriodSelector(
            labels = options.map { option ->
                stringResource(if (option == CostRankingPeriod.MONTH) R.string.finance_ranking_month else R.string.finance_ranking_year)
            },
            selectedIndex = options.indexOf(period),
            tag = { "finance_ranking_period_${options[it].name}" },
            onSelect = { onPeriod(options[it]) },
            enabled = enabled,
        )
        if (writeError) {
            TrackerError(
                stringResource(R.string.finance_ranking_write_error),
                stringResource(R.string.settings_retry_write),
                onRetry,
                Modifier.testTag("finance_ranking_write_error"),
            )
            TrackerTextButton(stringResource(R.string.finance_ranking_reload), onReload,
                Modifier.testTag("finance_ranking_reload"))
        }
    }
}

@Composable
internal fun CostRankingRow(
    entry: NormalizedSubscriptionCost,
    total: NormalizedAmounts,
    row: SubscriptionEntity?,
    period: CostRankingPeriod,
) {
    val amount = entry.amounts
    val monthly = period == CostRankingPeriod.MONTH
    val share = remember(amount, total, monthly) {
        if (monthly) rankingShare(amount.exactMonthly, total.exactMonthly)
        else rankingShare(amount.exactAnnual, total.exactAnnual)
    }
    val fraction = share?.toFloat()?.coerceIn(0f, 1f) ?: 0f
    val formatter = remember {
        NumberFormat.getPercentInstance(Locale.forLanguageTag("ru")).apply {
            maximumFractionDigits = 1
            roundingMode = RoundingMode.HALF_UP
        }
    }
    val minimumDisplayedShare = remember { BigDecimal("0.001") }
    val percent = when {
        share == null -> stringResource(R.string.finance_ranking_share_unavailable)
        share.signum() > 0 && share < minimumDisplayedShare -> stringResource(
            R.string.finance_ranking_less_than, formatter.format(minimumDisplayedShare),
        )
        else -> formatter.format(share)
    }
    Column(
        Modifier.fillMaxWidth().testTag("finance_ranking_${entry.subscriptionId}").padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FinanceSubscriptionLogo(row, 32.dp)
            Box(Modifier.weight(1f)) {
                FinanceValueLine(
                    if (monthly) amount.monthlyMinor else amount.annualMinor,
                    amountModifier = Modifier.testTag("finance_ranking_amount_${entry.subscriptionId}"),
                ) {
                    FinanceSubscriptionLabel(row)
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).height(6.dp).clip(TrackerShapes.capsule).background(TrackerDesign.colors.surfaceSubtle)) {
                Box(
                    Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(TrackerShapes.capsule)
                        .background(TrackerDesign.colors.textSecondary)
                        .testTag("finance_ranking_bar_${entry.subscriptionId}"),
                )
            }
            Text(
                percent,
                Modifier.width(58.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
                    .testTag("finance_ranking_percent_${entry.subscriptionId}"),
                style = MaterialTheme.typography.labelMedium,
                color = TrackerDesign.colors.textSecondary,
                textAlign = TextAlign.End,
            )
        }
    }
}
