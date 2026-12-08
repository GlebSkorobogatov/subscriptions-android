package com.glebskorobogatov.subscriptiontracker.ui.subscriptions

import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import com.glebskorobogatov.subscriptiontracker.ui.details.periodText
import java.util.UUID


@Composable internal fun SubscriptionRow(model: SubscriptionCardModel, onOpen: (UUID) -> Unit, animationsEnabled: Boolean) {
    val cancelled = model.status == SubscriptionState.CANCELLED
    val colors = TrackerDesign.colors
    val foreground = if (cancelled) colors.textSecondary else colors.textPrimary
    val hasIndicator = model.frequency != null &&
        periodTone(model.remainingFraction, model.remainingDays, model.status) != PeriodTone.HIDDEN
    val status = stringResource(if (cancelled) R.string.status_cancelled else R.string.details_active)
    val interaction = remember { MutableInteractionSource() }
    val liftModifier = if (animationsEnabled) {
        val pressed by interaction.collectIsPressedAsState()
        val lift by animateDpAsState(if (pressed) (-2).dp else 0.dp, tween(100), label = "subscription press lift")
        Modifier.offset { IntOffset(0, lift.roundToPx()) }
    } else Modifier
    val period = model.frequency?.let { periodText(it.unit, it.count) }
        ?: stringResource(R.string.payment_schedule_manual)
    val date = subscriptionCardDate(model)
    val shape = TrackerShapes.card

    CompositionLocalProvider(LocalContentColor provides foreground) {
        Box(
            Modifier.fillMaxWidth()
                .heightIn(min = TrackerDimensions.minimumTouchTarget)
                .testTag("subscription_${model.id}")
                .then(liftModifier)
                .clip(shape)
                .background(colors.surface)
                .then(if (!cancelled && !hasIndicator) Modifier.semantics { stateDescription = status } else Modifier)
                .clickable(
                    interactionSource = interaction, indication = LocalIndication.current, role = Role.Button,
                    onClickLabel = stringResource(R.string.open_subscription_details),
                ) { onOpen(model.id) },
        ) {
            Column(
                Modifier.padding(horizontal = TrackerDimensions.itemSpacing, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SubscriptionCardContent(model, date, period)
                if (hasIndicator) TrackerPeriodIndicator(
                    model.remainingFraction, model.remainingDays, model.status, stringResource(R.string.progress_status, status),
                    Modifier.testTag("subscription_progress_track_${model.id}"),
                    Modifier.testTag("subscription_progress_${model.id}"),
                )
            }
            Box(Modifier.matchParentSize().subscriptionTransitionSource(model.id, SubscriptionTransitionPart.Card)
                .border(TrackerDimensions.outlineWidth, colors.divider, shape))
        }
    }
}

@Composable
private fun SubscriptionCardContent(model: SubscriptionCardModel, date: String, period: String) {
    val title = MaterialTheme.typography.titleSmall
    val caption = MaterialTheme.typography.bodySmall
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val spacing = TrackerDimensions.itemSpacing
        val contentWidth = (maxWidth - TrackerDimensions.logoSize - spacing).coerceAtLeast(0.dp)
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val priceWidthPx = maxOf(
            measurer.measure(formatTrackerRub(model.price.amountMinor), title.copy(fontFeatureSettings = "tnum"),
                softWrap = false).size.width,
            measurer.measure(period, caption, softWrap = false).size.width,
        )
        val priceWidth = with(density) { priceWidthPx.toDp() }
        val identityWidth = contentWidth - spacing - priceWidth
        val stacked = priceWidth > contentWidth * 0.48f || identityWidth <= 0.dp ||
            measurer.measure(
                model.name, title, constraints = Constraints(maxWidth = with(density) { identityWidth.roundToPx() }),
            ).lineCount > 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                Box(Modifier.size(TrackerDimensions.logoSize).testTag("subscription_icon_${model.id}")) {
                    SubscriptionImage(model.name, model.logoAssetId, catalogId = model.catalogLogoId,
                        modifier = Modifier.subscriptionTransitionSource(model.id, SubscriptionTransitionPart.Logo))
                }
                Column(Modifier.weight(1f).testTag("subscription_text_${model.id}")) { IdentityAndDate(model, date) }
                if (!stacked) Price(model, period, Modifier.width(priceWidth), TextAlign.End)
            }
            if (stacked) Price(model, period, Modifier.fillMaxWidth(), TextAlign.Start)
        }
    }
}

@Composable private fun IdentityAndDate(model: SubscriptionCardModel, date: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(model.name, Modifier.subscriptionTransitionSource(model.id, SubscriptionTransitionPart.Title)
            .testTag("subscription_name_${model.id}"), style = MaterialTheme.typography.titleSmall)
        model.accountLabel?.takeIf(String::isNotBlank)?.let { Text(it,style = MaterialTheme.typography.bodySmall,color = TrackerDesign.colors.textSecondary) }
        if(model.status == SubscriptionState.CANCELLED) Surface(shape = TrackerShapes.capsule,color = TrackerDesign.colors.surfaceSubtle) {
            TrackerStatusLabel(stringResource(R.string.status_cancelled),Modifier.padding(horizontal = 8.dp,vertical = 3.dp),secondary = true,
                style = MaterialTheme.typography.labelMedium)
        }
        val days = model.remainingDays
        Text(date,Modifier.testTag("subscription_date_${model.id}"),style = MaterialTheme.typography.bodySmall,color = TrackerDesign.colors.textSecondary)
        if(model.status == SubscriptionState.CANCELLED && days != null) {
            if(days == 0L) Text(stringResource(R.string.event_today),style = MaterialTheme.typography.bodySmall)
            else if(days > 0) Text(stringResource(R.string.days_remaining,days),style = MaterialTheme.typography.bodySmall,color = TrackerDesign.colors.textSecondary)
        }
        if(model.calendarError) Text(stringResource(R.string.projection_calendar_error),Modifier.testTag("calendar_error_${model.id}"),color = TrackerDesign.colors.error)
    }
}

@Composable private fun subscriptionCardDate(model: SubscriptionCardModel): String {
    val date = model.eventDate
    val days = model.remainingDays
    return when {
        date == null && model.status == SubscriptionState.ACTIVE && model.frequency == null ->
            stringResource(R.string.manual_payment_update_due)
        date == null -> stringResource(if (model.status == SubscriptionState.CANCELLED) R.string.access_unknown else R.string.event_unknown)
        model.status == SubscriptionState.CANCELLED -> stringResource(R.string.access_until, date.formatCalendarDate())
        days == 0L -> stringResource(R.string.event_today)
        days != null && days > 0L -> stringResource(R.string.home_date_days, date.formatCalendarDate(), days)
        else -> date.formatCalendarDate()
    }
}

@Composable private fun Price(model: SubscriptionCardModel, period: String, modifier: Modifier, align: TextAlign) {
    Column(modifier) {
        TrackerMoney(
            model.price.amountMinor,
            Modifier.subscriptionTransitionSource(model.id, SubscriptionTransitionPart.Amount)
                .fillMaxWidth().testTag("subscription_price_${model.id}"),
            MaterialTheme.typography.titleSmall.copy(textAlign = align),
        )
        Text(period, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = TrackerDesign.colors.textSecondary,
            textAlign = align)
    }
}
