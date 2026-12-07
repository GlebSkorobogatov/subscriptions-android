package com.glebskorobogatov.subscriptiontracker.notifications

import android.content.*
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.glebskorobogatov.subscriptiontracker.app.DetailsOperationPause
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.data.room.*
import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import com.glebskorobogatov.subscriptiontracker.domain.lifecycle.*
import com.glebskorobogatov.subscriptiontracker.domain.model.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

class NotificationNavigationUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataset: UUID
    private lateinit var sub: SubscriptionEntity
    @Before fun seed(): Unit = runBlocking(Dispatchers.IO) {
        dataset = UUID.randomUUID()
        val date = LocalDate.now().plusDays(3)
        sub = SubscriptionEntity(id = UUID.randomUUID(), name = "Целевая подписка", accountLabel = "Проверка UUID", priceMinor = 39900, intervalUnit = FrequencyUnit.MONTH, intervalCount = 1, state = SubscriptionState.ACTIVE, anchorYear = date.year, anchorMonth = date.monthValue, anchorDay = date.dayOfMonth, currentPeriodStartOverride = null, currentPeriodEnd = null, cancelledAccessEndExclusive = null, frozenCancelledPeriodStart = null, logoAssetId = null, catalogLogoId = null, createdAt = Instant.now(), updatedAt = Instant.now(), archivedAt = null)
        com.glebskorobogatov.subscriptiontracker.fixtures.authorizeFreshFixture(context, dataset); val db = TrackerDatabaseFactory.open(context,dataset)
        try { db.subscriptions().insert(sub) } finally { db.close() }
    }
    @After fun clean(): Unit {
        context.deleteDatabase("subscriptions-$dataset.db").also { _ -> com.glebskorobogatov.subscriptiontracker.fixtures.forgetFixtureInitialization(context, "subscriptions-$dataset.db") }
        java.io.File(context.filesDir,"datastore/settings-$dataset.preferences_pb").delete()
        context.deleteSharedPreferences("test-notification-offer-$dataset")
    }
    private fun intent(raw: String = NotificationRoute(dataset,sub.id).identity) = Intent(context,IsolatedMainActivity::class.java)
        .setAction(NotificationRoute.OPEN).setData(Uri.parse(raw)).putExtra("test_dataset",dataset.toString())
    private fun details() { compose.waitUntil(5_000) { compose.onAllNodesWithTag("details_${sub.id}").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithTag("details_primary").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithTag("details_primary").assertExists() }
    private fun home() { compose.waitUntil(5_000) { compose.onAllNodesWithTag("subscriptions_screen").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithTag("bottom_navigation").assertExists() }
    @Test fun coldActivityIntentOpensCorrectUuidAndBackReturnsHome() {
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive { scenario ->
            details(); scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; home()
        }
    }
    @Test fun recreationDoesNotReplayConsumedNavigation() {
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive { scenario ->
            details(); scenario.recreate(); details()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; home()
            scenario.recreate(); home(); compose.onNodeWithTag("details_primary").assertDoesNotExist()
        }
    }
    @Test fun duplicateWarmIntentDoesNotAddAnotherDetailsDestination() {
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive { scenario ->
            details(); scenario.onActivity { it.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }; compose.waitForIdle()
            details(); scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; home()
        }
    }
    @Test fun actualImmutablePendingIntentStartsColdActivityAndBackWorks() {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(IsolatedMainActivity::class.java.name,null,false)
        val pending = AndroidReminderPublisher(context).contentIntent(NotificationRoute(dataset,sub.id),
            Intent(context,IsolatedMainActivity::class.java).putExtra("test_dataset",dataset.toString()))
        var activity: android.app.Activity? = null
        try {
            pending.send()
            activity = instrumentation.waitForMonitorWithTimeout(monitor,5_000)
            assertNotNull("Actual PendingIntent must launch the isolated Activity",activity)
            details()
            instrumentation.runOnMainSync { (activity as IsolatedMainActivity).onBackPressedDispatcher.onBackPressed() }
            home()
        } finally {
            instrumentation.removeMonitor(monitor)
            activity?.let { opened -> instrumentation.runOnMainSync { opened.finish() } }
            pending.cancel()
        }
    }
    @Test fun malformedUuidHasSafeHomeFallback() {
        ActivityScenario.launch<IsolatedMainActivity>(intent("tracker-reminder://subscription/v1/$dataset/bad-id")).whileAlive { home() }
    }
    @Test fun oldGenerationHasSafeHomeFallback() {
        ActivityScenario.launch<IsolatedMainActivity>(intent(NotificationRoute(UUID.randomUUID(),sub.id).identity)).whileAlive { home() }
    }
    @Test fun deletedSubscriptionHasSafeHomeFallback() {
        runBlocking(Dispatchers.IO) { val db = TrackerDatabaseFactory.open(context,dataset); try { db.subscriptions().delete(sub.id) } finally { db.close() } }
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive {
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("details_primary").assertDoesNotExist()
        }
    }
    @Test fun archivedSubscriptionStillOpensItsExistingDetails() {
        runBlocking(Dispatchers.IO) { val db = TrackerDatabaseFactory.open(context,dataset); try { db.subscriptions().update(sub.copy(state=SubscriptionState.ARCHIVED)) } finally { db.close() } }
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive {
            details()
            compose.onNodeWithText("Восстановить").assertIsDisplayed()
        }
    }
    @Test fun unknownOldNotificationActionCannotMutateSubscriptionOnLaunchOrRecreation() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction("synthetic.retired.notification.action")).whileAlive { scenario ->
            home(); scenario.recreate(); home()
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context,dataset)
                try {
                    assertEquals(sub,db.subscriptions().find(sub.id))
                    assertTrue(db.deliveries().all().isEmpty())
                } finally { db.close() }
            }
            compose.onNodeWithTag("settings_time_dialog").assertDoesNotExist()
        }
    }


    private fun draft(scenario: ActivityScenario<IsolatedMainActivity>) {
        home(); compose.onNodeWithContentDescription("Добавить подписку").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field_name").performTextInput("Несохранённый учебный черновик")
        scenario.onActivity { it.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
        scenario.followActivityIntent()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Продолжить редактирование").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun cancellingAnOlderExitDoesNotDropANewerNotification() {
        val date = LocalDate.now().plusDays(4)
        val other = sub.copy(id = UUID.randomUUID(), name = "Вторая цель уведомления", accountLabel = null,
            anchorYear = date.year, anchorMonth = date.monthValue, anchorDay = date.dayOfMonth)
        runBlocking(Dispatchers.IO) {
            val db = TrackerDatabaseFactory.open(context, dataset)
            try { db.subscriptions().insert(other) } finally { db.close() }
        }
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            scenario.onActivity {
                it.startActivity(intent(NotificationRoute(dataset, other.id).identity)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            scenario.followActivityIntent()
            compose.waitForIdle()
            compose.onNodeWithText("Продолжить редактирование").performClick()
            leaveDirtyEditor()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("details_${other.id}").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }

    @Test fun olderExitDialogKeepsItsRequestIdWhenANewerNotificationIsPublished() {
        val date = LocalDate.now().plusDays(5)
        val other = sub.copy(id = UUID.randomUUID(), name = "Третья цель уведомления", accountLabel = null,
            anchorYear = date.year, anchorMonth = date.monthValue, anchorDay = date.dayOfMonth)
        runBlocking(Dispatchers.IO) {
            val db = TrackerDatabaseFactory.open(context, dataset)
            try { db.subscriptions().insert(other) } finally { db.close() }
        }
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            compose.waitUntil(5_000) { exitRequestTags().any { it.matches(Regex("editor_exit_\\d+_live_\\d+")) } }
            val bound = Regex("editor_exit_(\\d+)_live_\\d+").find(exitRequestTags().single())!!.groupValues[1]
            scenario.onActivity {
                it.startActivity(intent(NotificationRoute(dataset, other.id).identity)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            scenario.followActivityIntent()
            compose.waitUntil(5_000) {
                val tag = exitRequestTags().singleOrNull() ?: return@waitUntil false
                tag.startsWith("editor_exit_${bound}_live_") && !tag.endsWith("_live_$bound") && !tag.endsWith("_live_none")
            }
            compose.onNodeWithText("Продолжить редактирование").performClick()
            leaveDirtyEditor()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("details_${other.id}").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }

    private fun exitRequestTags(): List<String> = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("exit request tag") { node ->
        node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" }.startsWith("editor_exit_")
    }, useUnmergedTree = true).fetchSemanticsNodes().map {
        it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
    }

    @Test fun notificationDuringEditorRequiresDiscardAndKeepCancelsPendingNavigation() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            compose.onNodeWithText("Продолжить редактирование").performClick()
            compose.onNodeWithTag("field_name").assertTextContains("Несохранённый учебный черновик")
            compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            recreateForegroundActivity()
            compose.waitUntil(5000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("field_name").assertTextContains("Несохранённый учебный черновик")
            leaveDirtyEditor()
            home(); compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }
    @Test fun confirmedDiscardContinuesNotificationToCorrectDetailsWithoutSavingDraft() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            compose.onNodeWithText("Выйти без сохранения").performClick()
            details(); compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context,dataset)
                try { assertEquals(listOf(sub),db.subscriptions().all()) } finally { db.close() }
            }
        }
    }
    @Test fun deferredNotificationRechecksRecordAfterDeletionBeforeDiscard() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context,dataset)
                try { db.subscriptions().delete(sub.id) } finally { db.close() }
            }
            compose.onNodeWithText("Выйти без сохранения").performClick()
            home(); compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }
    @Test fun recreationDuringExitConfirmationKeepsThePendingNavigation() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            recreateForegroundActivity()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Выйти без сохранения").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("field_name").assertTextContains("Несохранённый учебный черновик")
            compose.onNodeWithText("Выйти без сохранения").performClick()
            details()
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context,dataset)
                try { assertEquals(listOf(sub),db.subscriptions().all()) } finally { db.close() }
            }
        }
    }
    @Test fun notificationDuringSaveKeepsTheRecordAndStillOpensTheRequest() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Сохранённая учебная")
            compose.onNodeWithTag("field_amount").performTextInput("150")
            val save = compose.onNodeWithTag("editor_save", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            val pause = DetailsOperationPause(dataset)
            DetailsOperationPause.current = pause
            try {
                save.assertIsEnabled().performClick()
                compose.waitUntil(5_000) { pause.entered.isCompleted }
                save.assertIsNotEnabled()
                deliver(scenario)
                compose.waitUntil(5_000) { pause.notificationRead.isCompleted }
                assertEquals(sub.id, runBlocking { pause.notificationRead.await() })
                save.assertIsNotEnabled()
                compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
                pause.release.complete(Unit)
                details()
                runBlocking(Dispatchers.IO) {
                    val db = TrackerDatabaseFactory.open(context, dataset)
                    try { assertEquals(setOf(sub.name, "Сохранённая учебная"), db.subscriptions().all().map { it.name }.toSet()) }
                    finally { db.close() }
                }
            } finally {
                pause.release.complete(Unit)
                DetailsOperationPause.current = null
            }
        }
    }

    @Test fun notificationWithOpenCalendarAsksBeforeLeavingAndCancelKeepsTheDraft() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Черновик над календарём")
            // Finish IME resizing before scrolling away from the focused name field.
            val ime = WindowInsetsCompat.Type.ime()
            scenario.onActivity { activity ->
                WindowCompat.getInsetsController(activity.window, activity.window.decorView).hide(ime)
            }
            compose.waitUntil(5_000) {
                var keyboardHidden = false
                scenario.onActivity { activity ->
                    keyboardHidden = ViewCompat.getRootWindowInsets(activity.window.decorView)
                        ?.isVisible(ime) == false
                }
                keyboardHidden
            }
            openCalendar()
            deliver(scenario)
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Продолжить редактирование").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
            compose.onNodeWithText("Продолжить редактирование").performClick()
            compose.onNodeWithTag("field_name").assertTextContains("Черновик над календарём")
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
            compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
        }
    }

    @Test fun notificationWithOpenCatalogContinuesToDetailsAfterDiscard() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Черновик над каталогом")
            compose.onNodeWithTag("editor_choose_catalog").performClick()
            compose.onNodeWithTag("catalog_sheet").assertIsDisplayed()
            deliver(scenario)
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Выйти без сохранения").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
            compose.onNodeWithText("Выйти без сохранения").performClick()
            details()
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context, dataset)
                try { assertEquals(listOf(sub), db.subscriptions().all()) } finally { db.close() }
            }
        }
    }

    @Test fun cleanEditorWithOpenCalendarFollowsTheNotificationWithoutConfirmation() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            openCalendar()
            deliver(scenario)
            details()
            compose.onNodeWithText("Выйти без сохранения").assertDoesNotExist()
        }
    }

    @Test fun openCatalogNotificationSurvivesRecreationAndDeletedTargetReturnsHome() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Черновик перед удалением")
            compose.onNodeWithTag("editor_choose_catalog").performClick()
            compose.onNodeWithTag("catalog_sheet").assertIsDisplayed()
            deliver(scenario)
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Выйти без сохранения").fetchSemanticsNodes().isNotEmpty() }
            recreateForegroundActivity()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Выйти без сохранения").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("field_name").assertTextContains("Черновик перед удалением")
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context, dataset)
                try { db.subscriptions().delete(sub.id) } finally { db.close() }
            }
            compose.onNodeWithText("Выйти без сохранения").performClick()
            home()
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }

    @Test fun recreationKeepsTheOlderExitIdAndCancelDoesNotConsumeTheNewerNotification() {
        val date = LocalDate.now().plusDays(6)
        val other = sub.copy(id = UUID.randomUUID(), name = "Четвёртая цель уведомления", accountLabel = null,
            anchorYear = date.year, anchorMonth = date.monthValue, anchorDay = date.dayOfMonth)
        runBlocking(Dispatchers.IO) {
            val db = TrackerDatabaseFactory.open(context, dataset)
            try { db.subscriptions().insert(other) } finally { db.close() }
        }
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            val bound = boundExitId()
            scenario.onActivity {
                it.startActivity(intent(NotificationRoute(dataset, other.id).identity)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            scenario.followActivityIntent()
            compose.waitUntil(5_000) {
                val tag = exitRequestTags().singleOrNull() ?: return@waitUntil false
                tag.startsWith("editor_exit_${bound}_live_") && !tag.endsWith("_live_$bound")
            }
            recreateForegroundActivity()
            compose.waitUntil(5_000) { exitRequestTags().singleOrNull()?.startsWith("editor_exit_${bound}_") == true }
            assertTrue(exitTag().startsWith("editor_exit_${bound}_"))
            compose.onNodeWithText("Продолжить редактирование").performClick()
            leaveDirtyEditor()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("details_${other.id}").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }

    @Test fun userBackDialogSurvivesRecreationWithoutAdoptingANotification() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Черновик без уведомления")
            clickEditorBack()
            compose.waitUntil(5_000) { exitRequestTags().singleOrNull()?.startsWith("editor_exit_unbound_") == true }
            recreateForegroundActivity()
            compose.waitUntil(5_000) { exitRequestTags().singleOrNull()?.startsWith("editor_exit_unbound_") == true }
            deliver(scenario)
            compose.waitUntil(5_000) {
                val tag = exitRequestTags().singleOrNull() ?: return@waitUntil false
                tag.startsWith("editor_exit_unbound_live_") && !tag.endsWith("_live_none")
            }
            compose.onNodeWithText("Продолжить редактирование").performClick()
            leaveDirtyEditor()
            details()
        }
    }

    @Test fun continuingTheOnlyNotificationAfterRecreationConsumesIt() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            draft(scenario)
            val bound = boundExitId()
            recreateForegroundActivity()
            compose.waitUntil(5_000) { exitRequestTags().singleOrNull()?.startsWith("editor_exit_${bound}_") == true }
            compose.onNodeWithText("Продолжить редактирование").performClick()
            leaveDirtyEditor()
            home()
            compose.onNodeWithTag("details_${sub.id}").assertDoesNotExist()
        }
    }

    @Test fun savingClearsTheExitBindingBeforeTheNextEditor() {
        ActivityScenario.launch<IsolatedMainActivity>(intent().setAction(Intent.ACTION_MAIN).setData(null)).whileAlive { scenario ->
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Сохраняемая привязка")
            compose.onNodeWithTag("field_amount").performTextInput("150")
            val save = compose.onNodeWithTag("editor_save", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            deliver(scenario)
            val bound = boundExitId()
            save.performClick()
            details()
            // A new eligible subscription can open the API 33 permission explanation.
            compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(context)
            runBlocking(Dispatchers.IO) {
                val db = TrackerDatabaseFactory.open(context, dataset)
                try { assertEquals(setOf(sub.name, "Сохраняемая привязка"), db.subscriptions().all().map { it.name }.toSet()) }
                finally { db.close() }
            }
            compose.onNodeWithContentDescription("Назад").performClick()
            home()
            openEditor()
            compose.onNodeWithTag("field_name").performTextInput("Следующий черновик")
            clickEditorBack()
            compose.waitUntil(5_000) { exitRequestTags().singleOrNull()?.startsWith("editor_exit_unbound_") == true }
            assertFalse(exitTag().startsWith("editor_exit_${bound}_"))
            deliver(scenario)
            compose.waitUntil(5_000) {
                val tag = exitRequestTags().singleOrNull() ?: return@waitUntil false
                tag.startsWith("editor_exit_unbound_live_") && !tag.endsWith("_live_none")
            }
        }
    }

    private fun boundExitId(): String {
        compose.waitUntil(5_000) { exitRequestTags().any { it.matches(Regex("editor_exit_\\d+_live_\\d+")) } }
        return Regex("editor_exit_(\\d+)_live_\\d+").find(exitTag())!!.groupValues[1]
    }

    private fun exitTag(): String = exitRequestTags().single()

    private fun leaveDirtyEditor() {
        val discard = compose.onNodeWithText("Выйти без сохранения")
        // A newer NotificationRoute can already have opened its own prompt.
        val back = compose.onNodeWithTag("editor_back")
        compose.waitUntil(5_000) { discard.isDisplayed() || back.isDisplayed() && editorWindowHasFocus() }
        if (!discard.isDisplayed()) back.performClick()
        compose.waitUntil(5_000) { discard.isDisplayed() }
        discard.performClick()
    }

    private fun clickEditorBack() {
        val back = compose.onNodeWithTag("editor_back")
        compose.waitUntil(5_000) { back.isDisplayed() && editorWindowHasFocus() }
        back.performClick()
    }

    private fun editorWindowHasFocus(): Boolean {
        var focused = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            focused = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<IsolatedMainActivity>().any { it.hasWindowFocus() }
        }
        return focused
    }

    private fun openEditor() {
        home()
        compose.onNodeWithContentDescription("Добавить подписку").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openCalendar() {
        val open = compose.onNode(hasTestTag("date_picker_date") and isEnabled() and hasClickAction())
        open.performScrollTo().assertIsDisplayed().performClick()
        val confirmation = compose.onNodeWithTag("editor_date_confirm")
        compose.waitUntil(5_000) { confirmation.isDisplayed() }
        compose.onNodeWithTag("editor_date_sheet").assertIsDisplayed()
    }

    private fun deliver(scenario: ActivityScenario<IsolatedMainActivity>) {
        scenario.onActivity { it.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
        scenario.followActivityIntent()
    }
}
