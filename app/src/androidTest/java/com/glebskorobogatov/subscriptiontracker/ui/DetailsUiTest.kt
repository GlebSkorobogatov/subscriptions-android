package com.glebskorobogatov.subscriptiontracker.ui

import android.view.KeyEvent
import androidx.activity.BackEventCompat
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.notifications.dismissFirstSaveNotificationExplanationIfPermissionDenied
import org.junit.Rule
import org.junit.Test

class DetailsUiTest {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()
    private fun createAndOpen(periodStart: Boolean = false, diagnosticName: String? = null, doubleTap: Boolean = false) {
        compose.waitUntil(5000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Добавить подписку").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field_name").performTextInput("Сервис D03")
        compose.onNodeWithTag("field_amount").performTextInput("499,00")
        if (periodStart) {
            compose.onNodeWithText("Дополнительно").performScrollTo().performClick()
            compose.onNodeWithTag("field_start").performScrollTo().performTextInput(java.time.LocalDate.now().minusDays(1).toString())
        }
        val save = compose.onNodeWithText("Сохранить").performScrollToIfScrollable()
        if (diagnosticName == null) {
            save.performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        } else {
            compose.saveWithDiagnostics(diagnosticName, "Сервис D03", 5000, save)
        }
        compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(compose.activity)
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText("Сервис D03"))
        val subscription = compose.onNodeWithText("Сервис D03")
        if (doubleTap) subscription.performTouchInput { doubleClick() } else subscription.performClick()
        compose.openDetailsManagement()
    }
    private fun confirm() {
        compose.onNodeWithText("Подтвердить").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Подтвердить").fetchSemanticsNodes().isEmpty() }
    }
    @Test fun detailsShowRealFieldsWithEditAndWithoutPaymentOrHistoryActions() {
        createAndOpen(diagnosticName = "DetailsUiTest.detailsShowRealFieldsWithEditAndWithoutPaymentOrHistoryActions")
        compose.onNodeWithText("Подтвердить оплату").assertDoesNotExist()
        compose.onNodeWithText("История платежей и возвратов").assertDoesNotExist()
        compose.onNodeWithText("499 ₽").assertExists()
        compose.onNodeWithText("Редактировать").assertHasClickAction()
        compose.openDetailsManagement()
        compose.onNodeWithText("Проблема с оплатой").assertDoesNotExist()
    }
    @Test fun rapidCardTapsOpenOneDetailsScreenAndBackDismissesTheActionMenuFirst() {
        createAndOpen(doubleTap = true)
        compose.onNodeWithTag("details_action_archive").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("details_action_delete").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("details_menu_sheet").assertDoesNotExist()
        compose.onNodeWithTag("details_content").assertIsDisplayed()
        compose.onNodeWithTag("details_next_payment").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("details_subscription_period").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("details_primary").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("details_menu").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("details_content").assertDoesNotExist()
        compose.onNodeWithTag("tab_subscriptions").assertIsSelected()
        compose.onNodeWithText("Сервис D03").assertIsDisplayed()
    }
    @Test fun cancelledDeleteKeepsSubscriptionAndConfirmedDeleteReturnsHome() {
        createAndOpen()
        compose.onNodeWithText("Удалить подписку").performClick()
        compose.onNodeWithText("Отмена").performClick()
        compose.onNodeWithText("Сервис D03").assertExists()
        compose.openDetailsManagement()
        compose.onNodeWithText("Удалить подписку").performClick()
        compose.onNodeWithText("Удалить").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Удалить").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("tab_subscriptions").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("tab_subscriptions").assertIsSelected()
        compose.onNodeWithText("Подписок пока нет").assertIsDisplayed()
        compose.onNodeWithText("Подписка удалена").assertIsDisplayed()
    }
    @Test fun archiveProvidesMinimalPathBackToDetailsAndReactivation() = compose.archiveNavigationDiagnostics(
        "DetailsUiTest.archiveProvidesMinimalPathBackToDetailsAndReactivation",
    ).runWithFailureCapture("archive") {
        createAndOpen()
        compose.onNodeWithText("Архивировать").performClick()
        confirm()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("subscriptions_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Сервис D03").assertDoesNotExist()
        compose.onNodeWithText("Подписка архивирована").assertIsDisplayed()
        compose.openArchive(this)
        compose.waitUntil(5000) { compose.onAllNodesWithText("Сервис D03").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Сервис D03").performScrollTo().performClick()
        compose.onNodeWithText("Восстановить").assertHasClickAction().performClick()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Активна").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Редактировать").assertHasClickAction()
        compose.onNodeWithText("Подписка восстановлена").assertIsDisplayed()
    }

    @Test fun cancellingPredictiveBackKeepsDetailsAndCompletingReturnsToSource() {
        createAndOpen()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("details_content").assertIsDisplayed()
        fun backEvent(progress: Float) = BackEventCompat(0f, 124f, progress, BackEventCompat.EDGE_LEFT)
        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.dispatchOnBackStarted(backEvent(0f))
        }
        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.dispatchOnBackProgressed(backEvent(0.55f))
        }
        compose.activityRule.scenario.onActivity { activity -> activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithTag("details_content").assertIsDisplayed()
        compose.onNodeWithTag("subscriptions_screen").assertDoesNotExist()
        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.dispatchOnBackStarted(backEvent(0f))
        }
        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.dispatchOnBackProgressed(backEvent(0.7f))
            activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithTag("details_content").assertDoesNotExist()
        compose.onNodeWithText("Сервис D03").assertIsDisplayed()
    }
    @Test fun cancellationDefaultsToNearestExclusiveEndAndHidesProgressOnEndDay() {
        createAndOpen()
        compose.onNodeWithText("Отметить отмену").performClick()
        compose.onNodeWithText("Отмена подписки").assertIsDisplayed()
        compose.onNodeWithText("Отмени подписку у поставщика. Будущие платежи и напоминания будут исключены из учёта.").assertIsDisplayed()
        compose.onNodeWithTag("details_field_end").assertTextContains(java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy")))
        compose.onNodeWithTag("details_date_picker_end").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        confirm()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Отменена").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("details_progress").assertDoesNotExist()
        compose.openDetailsManagement()
        compose.onNodeWithText("Изменить окончание доступа").assertHasClickAction()
    }
    @Test fun knownAccessUsesDomainRemainingFraction() {
        createAndOpen(periodStart = true)
        compose.onNodeWithText("Отметить отмену").performClick()
        val end = java.time.LocalDate.now().plusDays(3).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy"))
        compose.onNodeWithTag("details_field_end").performTextReplacement(end)
        confirm()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("details_progress").fetchSemanticsNodes().any {
            it.config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current == 0.75f
        } }
        compose.onNodeWithTag("details_progress").assertRangeInfoEquals(androidx.compose.ui.semantics.ProgressBarRangeInfo(0.75f,0f..1f))
    }

}
