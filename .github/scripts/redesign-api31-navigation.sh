#!/usr/bin/env bash
set -euo pipefail

report_dir=app/build/reports/redesign-api31-navigation
app_id=com.glebskorobogatov.subscriptiontracker
notification_package="$app_id.notifications"
mkdir -p "$report_dir"

capture_platform() {
  adb logcat -d -s ActivityTaskManager ActivityManager AndroidRuntime ActivityScenario LifecycleMonitor TestRunner InputDispatcher OpenGLRenderer > "$report_dir/platform.log" || true
  adb logcat -b events -d -s am_anr am_activity_launch_time am_activity_fully_drawn_time > "$report_dir/events.log" || true
  adb shell dumpsys activity exit-info "$app_id" > "$report_dir/exit-info.txt" || true
  adb shell dumpsys activity activities > "$report_dir/activities.txt" || true
}
trap capture_platform EXIT

git rev-parse HEAD > "$report_dir/head.txt"
adb shell getprop ro.build.fingerprint > "$report_dir/device.txt"
classes="$notification_package.DetailsOperationNavigationUiTest,$notification_package.NotificationNavigationRaceUiTest"
classes+=",$notification_package.NotificationNavigationUiTest#coldActivityIntentOpensCorrectUuidAndBackReturnsHome"
classes+=",$notification_package.NotificationNavigationUiTest#actualImmutablePendingIntentStartsColdActivityAndBackWorks"
classes+=",$notification_package.NotificationNavigationUiTest#notificationDuringEditorRequiresDiscardAndKeepCancelsPendingNavigation"
classes+=",$notification_package.NotificationNavigationUiTest#cancellingAnOlderExitDoesNotDropANewerNotification"
classes+=",$notification_package.NotificationNavigationUiTest#olderExitDialogKeepsItsRequestIdWhenANewerNotificationIsPublished"
classes+=",$notification_package.NotificationNavigationUiTest#userBackDialogSurvivesRecreationWithoutAdoptingANotification"
classes+=",$notification_package.NotificationNavigationUiTest#savingClearsTheExitBindingBeforeTheNextEditor"
classes+=",$app_id.ui.settings.SettingsReminderTimeUiTest,$app_id.ui.review.R4bGalleryUiTest"
classes+=",$app_id.ui.ArchiveSettingsUiTest#defaultTimeCanBeChangedAndPersistsAcrossActivityRecreation"
classes+=",$app_id.ui.SubscriptionsUiTest#cleanLaunchAndFirstAddNavigateToRealEditor"
classes+=",$app_id.ui.SubscriptionsUiTest#largeFontKeepsPrimaryActionsReachableByScrolling"
classes+=",$app_id.ui.EditorUiTest#dirtyFormWarnsOnBackAndCanContinue"
classes+=",$app_id.ui.design.RootChromeUiTest#disabledAnimationsAndZeroScaleHideOnTheNextFrameWhileEnabledMotionStaysVisible"
classes+=",$app_id.ui.design.RootChromeUiTest#rowPlacesPriceRightOfNameAndProgressAcrossTheCardContent"
classes+=",$app_id.ui.review.R5aGalleryUiTest#captureEditorStates"
classes+=",$app_id.ui.R5bFontScaleUiTest#landscapeFontTwoShowsTheCalculatedDateAndBothActionsWithoutOpeningIme"
classes+=",$app_id.ui.RedesignPagerUiTest,$app_id.ui.navigation.RedesignPagerStateUiTest"
classes+=",$app_id.ui.design.CalendarDateWheelUiTest,$app_id.ui.R5bLifecycleUiTest"
classes+=",$app_id.ui.R5aEditorUiTest#createAndEditExistingSubscription"
classes+=",$app_id.ui.R5aEditorUiTest#presetsManualCalendarAndValidation"
classes+=",$app_id.ui.R5aEditorUiTest#manualDraftSurvivesRotationAndChangesToARegularPeriod"
classes+=",$app_id.ui.R5aEditorUiTest#saveFollowsContentWithImeFontAndLandscape"
classes+=",$app_id.ui.EditorUiTest#discardingEditPreservesSavedNameAndAccountLabel"
classes+=",$app_id.ui.SubscriptionsUiTest#manualPaymentTodayShowsNoProgressAndRequiresDateAfterPassing"
classes+=",$app_id.ui.SubscriptionsUiTest#savedLegacyIntervalStaysEditableAndIsConvertedOnlyAfterSave"
classes+=",$app_id.ui.editor.EditorScheduleIntegrationTest#legacyIntervalKeepsScheduleUntilConfirmedManualConversion"
classes+=",$app_id.background.ReminderInfrastructureTest#aZoneChangeArchivesThroughTheWorkerAndRefreshesBothForegroundReaders"
classes+=",$app_id.ui.details.DetailsOperationsIntegrationTest#tappingThePreviouslyRenderedDateAfterMidnightRequiresAnotherConfirmation"
classes+=",$app_id.data.lifecycle.LifecycleRepositoryTest"
classes+=",$app_id.ui.design.PeriodIndicatorUiTest,$app_id.ui.settings.SettingsRedesignUiTest"
classes+=",$app_id.ui.finance.MonthlyChartUiTest,$app_id.ui.finance.FinanceStatisticsUiTest"
classes+=",$app_id.ui.finance.FinanceNavigationTest,$app_id.ui.finance.LargeFontChartUiTest"
classes+=",$app_id.ui.finance.HorizontalChartBringIntoViewTest,$app_id.ui.finance.FinanceUiTest"
classes+=",$app_id.ui.UxOverlapF5Test"
./gradlew :app:connectedDebugAndroidTest --no-daemon --max-workers=2 --console=plain \
  "-Pandroid.testInstrumentationRunnerArguments.class=$classes" \
  -Pandroid.testInstrumentationRunnerArguments.timeout_msec=90000 |& tee "$report_dir/gradle.log"
