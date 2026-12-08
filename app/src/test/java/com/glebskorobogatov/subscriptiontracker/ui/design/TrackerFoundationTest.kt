package com.glebskorobogatov.subscriptiontracker.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glebskorobogatov.subscriptiontracker.domain.model.Frequency
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.domain.model.SubscriptionId
import com.glebskorobogatov.subscriptiontracker.domain.subscription.RubPrice
import com.glebskorobogatov.subscriptiontracker.domain.subscription.ScheduleEdit
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionDomain
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class TrackerFoundationTest {
    private val active = SubscriptionState.ACTIVE
    @Test fun approvedBackgroundsAreExactAndSurfacesAreNeutral() {
        assertEquals(Color.White,LightTrackerColors.background)
        assertEquals(Color.White,LightTrackerColors.surface)
        assertEquals(Color(0xFF202020),DarkTrackerColors.background)
        assertEquals(Color(0xFF212121),DarkTrackerColors.surface)
        assertEquals(Color(0xFFF0F0EE),LightTrackerColors.surfaceSubtle)
        assertEquals(Color(0xFF303030),DarkTrackerColors.surfaceSubtle)
        assertEquals(Color(0xFF303030),DarkTrackerColors.surfaceRaised)
        assertEquals(Color(0xFF505050),DarkTrackerColors.selectedTabBg)
    }
    @Test fun materialThemeUsesCentralRolesForBothPalettes() {
        for((c,dark) in listOf(LightTrackerColors to false,DarkTrackerColors to true)) {
            val scheme = trackerColorScheme(c,dark)
            assertEquals(c.background,scheme.background); assertEquals(c.surface,scheme.surface)
            assertEquals(c.textPrimary,scheme.onSurface); assertEquals(c.textSecondary,scheme.onSurfaceVariant)
            assertEquals(c.surfaceSubtle,scheme.surfaceContainer); assertEquals(c.surfaceRaised,scheme.surfaceContainerHigh)
            assertEquals(c.primaryButtonBg,scheme.primary); assertEquals(c.primaryButtonText,scheme.onPrimary)
            assertEquals(c.selectedTabBg,scheme.secondaryContainer); assertEquals(c.error,scheme.error)
            assertEquals(c.onError,scheme.onError); assertEquals(Color.Transparent,scheme.surfaceTint)
        }
    }
    @Test fun semanticColorsRetainApprovedFunctionalRoles() {
        assertEquals(Color(0xFF54816B),LightTrackerColors.statusCalm)
        assertEquals(Color(0xFFA97732),LightTrackerColors.statusSoon)
        assertEquals(Color(0xFFB42318),LightTrackerColors.error)
        assertEquals(Color(0xFF86B59A),DarkTrackerColors.statusCalm)
        assertEquals(Color(0xFFD7AD6A),DarkTrackerColors.statusSoon)
        assertEquals(Color(0xFFFFB4AB),DarkTrackerColors.error)
        assertEquals(Color(0xFFBFC2C8),DarkTrackerColors.textSecondary)
    }
    @Test fun typographyUsesSystemSansAndApprovedScales() {
        assertEquals(28.sp,TrackerTypography.headlineLarge.fontSize)
        assertEquals(FontWeight.SemiBold,TrackerTypography.headlineLarge.fontWeight)
        assertEquals(20.sp,TrackerTypography.titleLarge.fontSize)
        assertEquals(16.sp,TrackerTypography.titleSmall.fontSize)
        assertEquals(FontWeight.Medium,TrackerTypography.titleSmall.fontWeight)
        assertEquals(13.sp,TrackerTypography.bodySmall.fontSize)
        assertEquals("tnum",TrackerMoneyStyle.fontFeatureSettings)
        assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif,TrackerMoneyStyle.fontFamily)
    }
    @Test fun dimensionsAreMinimumsNotFixedTextOrRowHeights() {
        assertEquals(54.dp,TrackerDimensions.logoSize); assertEquals(15.dp,TrackerDimensions.logoRadius)
        assertEquals(22.dp,TrackerDimensions.cardRadius); assertEquals(16.dp,TrackerDimensions.fieldRadius)
        assertEquals(52.dp,TrackerDimensions.buttonHeight); assertEquals(48.dp,TrackerDimensions.minimumTouchTarget)
        assertEquals(4.dp,TrackerDimensions.progressHeight)
        assertEquals(16.dp,TrackerDimensions.horizontalPadding(320.dp))
        assertEquals(20.dp,TrackerDimensions.horizontalPadding(390.dp))
    }
    @Test fun redRequiresBothBoundsExceptOnTheRenewalDate() {
        assertEquals(PeriodTone.IMMINENT, periodTone(0.10, 3, active))
        assertEquals(PeriodTone.SOON, periodTone(Math.nextUp(0.10), 3, active))
        assertEquals(PeriodTone.SOON, periodTone(0.09, 4, active))
        assertEquals(PeriodTone.IMMINENT, periodTone(0.0, 0, active))
        assertEquals(PeriodTone.IMMINENT, periodTone(null, 0, active))
    }
    @Test fun amberRequiresBothBoundsAndRedTakesPriority() {
        assertEquals(PeriodTone.SOON, periodTone(0.30, 7, active))
        assertEquals(PeriodTone.CALM, periodTone(Math.nextUp(0.30), 7, active))
        assertEquals(PeriodTone.CALM, periodTone(0.29, 8, active))
        assertEquals(PeriodTone.IMMINENT, periodTone(0.05, 2, active))
    }
    @Test fun unknownOrInvalidPeriodNeverInventsProgress() {
        for(value in listOf(null,Double.NaN,Double.POSITIVE_INFINITY,-0.1,1.1))
            assertEquals(PeriodTone.HIDDEN,periodTone(value,2,active))
    }
    @Test fun unknownDaysAndNegativeDaysDoNotInventUrgency() {
        assertEquals(PeriodTone.NEUTRAL,periodTone(0.1,null,active))
        assertEquals(PeriodTone.NEUTRAL,periodTone(0.1,-1,active))
    }
    @Test fun cancelledUsesSecondaryAndArchivedHasNoIndicator() {
        assertEquals(PeriodTone.NEUTRAL, periodTone(0.1, 1, SubscriptionState.CANCELLED))
        assertEquals(PeriodTone.HIDDEN, periodTone(0.0, 0, SubscriptionState.ARCHIVED))
        assertEquals(PeriodTone.HIDDEN, periodTone(null, 0, SubscriptionState.CANCELLED))
    }

    @Test fun weeklyCalendarIsAmberFromTwoDaysAndRedOnlyOnRenewal() {
        val due = LocalDate.of(2028, 2, 29)
        assertCalendarTone(due, FrequencyUnit.WEEK, 7, 3, PeriodTone.CALM)
        assertCalendarTone(due, FrequencyUnit.WEEK, 7, 2, PeriodTone.SOON)
        assertCalendarTone(due, FrequencyUnit.WEEK, 7, 1, PeriodTone.SOON)
        assertCalendarTone(due, FrequencyUnit.WEEK, 7, 0, PeriodTone.IMMINENT)
    }

    @Test fun monthLengthAndLeapDayBothAffectTheThreeDayBoundary() {
        val months = listOf(
            LocalDate.of(2027, 2, 28) to 28,
            LocalDate.of(2028, 2, 29) to 29,
            LocalDate.of(2028, 4, 30) to 30,
            LocalDate.of(2028, 3, 31) to 31,
        )
        for ((due, length) in months) {
            assertCalendarTone(due, FrequencyUnit.MONTH, length, 8, PeriodTone.CALM, anchorDay = 31)
            assertCalendarTone(due, FrequencyUnit.MONTH, length, 7, PeriodTone.SOON, anchorDay = 31)
            assertCalendarTone(due, FrequencyUnit.MONTH, length, 4, PeriodTone.SOON, anchorDay = 31)
            val threeDays = if (length >= 30) PeriodTone.IMMINENT else PeriodTone.SOON
            assertCalendarTone(due, FrequencyUnit.MONTH, length, 3, threeDays, anchorDay = 31)
            assertCalendarTone(due, FrequencyUnit.MONTH, length, 2, PeriodTone.IMMINENT, anchorDay = 31)
        }
    }

    @Test fun calendarYearDayCapsApplyDuringCommonAndLeapYears() {
        for ((due, length) in listOf(LocalDate.of(2027, 3, 1) to 365, LocalDate.of(2028, 3, 1) to 366)) {
            assertCalendarTone(due, FrequencyUnit.YEAR, length, 8, PeriodTone.CALM)
            assertCalendarTone(due, FrequencyUnit.YEAR, length, 7, PeriodTone.SOON)
            assertCalendarTone(due, FrequencyUnit.YEAR, length, 4, PeriodTone.SOON)
            assertCalendarTone(due, FrequencyUnit.YEAR, length, 3, PeriodTone.IMMINENT)
        }
    }

    private fun assertCalendarTone(
        due: LocalDate, unit: FrequencyUnit, length: Int, days: Long, expected: PeriodTone, anchorDay: Int? = null,
    ) {
        val domain = SubscriptionDomain()
        val today = due.minusDays(days)
        val subscription = domain.create(
            SubscriptionId(UUID(0, 1)), "Тестовая подписка", RubPrice(19_900),
            ScheduleEdit(due, Frequency(unit, 1), anchorDay), today,
        )
        val period = domain.period(subscription, today)
        assertEquals(days, period.remainingDays)
        assertEquals(days.toDouble() / length, checkNotNull(period.remainingFraction), 0.0)
        assertEquals("$unit $due, $days дней до продления", expected,
            periodTone(period.remainingFraction, period.remainingDays, subscription.state))
    }
    @Test fun moneyUsesExactExistingFormatterAndRussianPresentation() {
        assertEquals("1 990 ₽",formatTrackerRub(199000))
        assertEquals("299,50 ₽",formatTrackerRub(29950))
        assertEquals("0,01 ₽",formatTrackerRub(1)); assertEquals("0,10 ₽",formatTrackerRub(10))
    }
    @Test fun zeroAndLargestAmountDoNotRoundOrOverflow() {
        assertEquals("0 ₽",formatTrackerRub(0))
        assertEquals("92 233 720 368 547 758,07 ₽",formatTrackerRub(Long.MAX_VALUE))
    }
    @Test fun negativeAmountIsRejectedByExistingMoneyContract() { assertThrows(IllegalArgumentException::class.java) { formatTrackerRub(-1) } }
    @Test fun reducedMotionAndFuturePreferenceUseSameNominalDuration() {
        assertEquals(220,TrackerMotion.durationMillis(true,1f))
        assertEquals(0,TrackerMotion.durationMillis(false,1f))
        assertEquals(0,TrackerMotion.durationMillis(true,0f))
        assertEquals(0,TrackerMotion.durationMillis(true,Float.NaN))
    }
}
