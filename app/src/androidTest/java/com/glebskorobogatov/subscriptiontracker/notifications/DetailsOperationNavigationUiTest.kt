package com.glebskorobogatov.subscriptiontracker.notifications

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.app.DetailsOperationPause
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.data.room.TrackerDatabase
import com.glebskorobogatov.subscriptiontracker.data.room.TrackerDatabaseFactory
import com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit
import com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState
import com.glebskorobogatov.subscriptiontracker.fixtures.authorizeFreshFixture
import com.glebskorobogatov.subscriptiontracker.fixtures.forgetFixtureInitialization
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Real DetailsViewModel and Room operations paused before their first write. */
class DetailsOperationNavigationUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dataset = UUID.randomUUID()
    private val a = row("Подписка А")
    private val b = row("Подписка Б")

    @Before fun seed() {
        authorizeFreshFixture(context, dataset)
        database { it.subscriptions().insert(a); it.subscriptions().insert(b) }
    }

    @After fun cleanup() {
        releaseGate()
        val name = "subscriptions-$dataset.db"
        context.deleteDatabase(name)
        forgetFixtureInitialization(context, name)
    }

    @Test fun archiveWaitsForItsOwnExitBeforeOpeningTheOtherDetails() = openA { scenario ->
        val pause = submit("archive")
        notify(scenario, b.id, pause)
        pause.release.complete(Unit)
        awaitTag("details_${b.id}")
        assertEquals(SubscriptionState.ARCHIVED, database { it.subscriptions().find(a.id)?.state })
        assertReturnsHome()
    }

    @Test fun pendingNotificationSurvivesRecreationDuringDelete() = openA { scenario ->
        val pause = submit("delete")
        notify(scenario, b.id, pause)
        recreateForegroundActivity()
        awaitTag("details_dialog")
        compose.onNodeWithTag("details_submit").assertIsNotEnabled()
        compose.onNodeWithTag("details_${b.id}").assertDoesNotExist()
        pause.release.complete(Unit)
        awaitTag("details_${b.id}")
        assertNull(database { it.subscriptions().find(a.id) })
        assertReturnsHome()
    }

    @Test fun notificationForTheSameArchiveShowsTheCurrentArchivedRecordOnce() = openA { scenario ->
        val pause = submit("archive")
        notify(scenario, a.id, pause)
        pause.release.complete(Unit)
        compose.waitUntil(15_000) { compose.onAllNodesWithText("В архиве").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("details_${a.id}").assertCountEquals(1)
        assertReturnsHome()
    }

    @Test fun notificationForTheDeletedRecordFallsBackToHome() = openA { scenario ->
        val pause = submit("delete")
        notify(scenario, a.id, pause)
        pause.release.complete(Unit)
        awaitTag("subscriptions_screen")
        compose.onNodeWithTag("details_${a.id}").assertDoesNotExist()
        assertNull(database { it.subscriptions().find(a.id) })
    }

    @Test fun conflictedDeleteKeepsItsErrorAfterTheOtherDetailsAndReloadsWithoutDeleting() = openA { scenario ->
        val pause = submit("delete")
        database { it.subscriptions().update(a.copy(name = "Свежая версия")) }
        notify(scenario, b.id, pause)
        pause.release.complete(Unit)
        awaitTag("details_${b.id}")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        awaitTag("details_reload")
        compose.onNodeWithTag("details_submit").assertIsNotEnabled()
        compose.onNodeWithTag("details_reload").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Свежая версия").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("details_dialog").assertDoesNotExist()
        assertEquals("Свежая версия", database { it.subscriptions().find(a.id)?.name })
    }

    @Test fun lostDeleteResponseReloadsToNotFoundWithASafeReturn() = openA {
        val pause = submit("delete", loseResponse = true)
        pause.release.complete(Unit)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("details_reload") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("details_reload").performScrollTo().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Вернуться к подпискам").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("details_dialog").assertDoesNotExist()
        compose.onNodeWithText("Вернуться к подпискам").performClick()
        awaitTag("subscriptions_screen")
        assertNull(database { it.subscriptions().find(a.id) })
        assertEquals(b, database { it.subscriptions().find(b.id) })
    }

    @Test fun cancellationScreenKeepsTheOperationLockedUntilReload() = openA {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val pause = submit("disable", loseResponse = true)
        fun tryToDismiss() {
            val back = compose.onNodeWithTag("cancellation_back").assertIsNotEnabled()
                .fetchSemanticsNode().boundsInWindow.center
            device.click(back.x.toInt(), back.y.toInt())
            device.pressBack()
            compose.onNodeWithTag("cancellation_screen").assertIsDisplayed()
            compose.onNodeWithTag("details_${a.id}").assertDoesNotExist()
        }
        tryToDismiss()
        pause.release.complete(Unit)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("details_reload") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        tryToDismiss()
        compose.onNodeWithTag("details_reload").performScrollTo().performClick()
        compose.onNodeWithTag("cancellation_screen").assertDoesNotExist()
        compose.onNodeWithTag("details_${a.id}").assertIsDisplayed()
        compose.onNodeWithText("Отменена").assertExists()
    }

    @Test fun popBackStackToExistingRouteKeepsUnresolvedFrozenDraft() = openA { scenario ->
        val pause = submit("archive", loseResponse = true)
        pause.release.complete(Unit)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("details_reload") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(unresolvedNodes().isNotEmpty())
        openNotification(scenario, b.id)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("details_${b.id}").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("details_dialog").fetchSemanticsNodes().isEmpty()
        }
        openNotification(scenario, a.id)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("details_${a.id}").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("details_dialog").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(hasTestTag("details_reload") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(unresolvedNodes().isNotEmpty())
        compose.onNodeWithTag("details_${b.id}").assertDoesNotExist()
        compose.onNodeWithTag("details_reload").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("details_dialog").fetchSemanticsNodes().isEmpty() }
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        awaitTag("subscriptions_screen")
        compose.onNodeWithTag("details_${a.id}").assertDoesNotExist()
        compose.onNodeWithTag("details_${b.id}").assertDoesNotExist()
        assertEquals(SubscriptionState.ARCHIVED, database { it.subscriptions().find(a.id)?.state })
    }

    private fun unresolvedNodes() = compose.onAllNodesWithText(
        "Результат действия не подтверждён. Повторите его с сохранёнными параметрами или обновите данные.",
    ).fetchSemanticsNodes()

    private fun openNotification(scenario: ActivityScenario<IsolatedMainActivity>, id: UUID) {
        val incoming = intent().setAction(NotificationRoute.OPEN).setData(Uri.parse(NotificationRoute(dataset, id).identity))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val resumed = CountDownLatch(1)
        val listener = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.RESUMED && activity is IsolatedMainActivity && activity.intent.data == incoming.data) {
                resumed.countDown()
            }
        }
        instrumentation.runOnMainSync { monitor.addLifecycleCallback(listener) }
        try {
            scenario.onActivity { it.startActivity(incoming) }
            check(resumed.await(15, TimeUnit.SECONDS)) { "Notification did not resume details for $id" }
            scenario.followActivityIntent()
        } finally {
            instrumentation.runOnMainSync { monitor.removeLifecycleCallback(listener) }
        }
    }

    private fun openA(block: (ActivityScenario<IsolatedMainActivity>) -> Unit) {
        ActivityScenario.launch<IsolatedMainActivity>(intent()).whileAlive { scenario ->
            try {
                awaitTag("subscription_${a.id}")
                compose.onNodeWithTag("subscription_${a.id}").performClick()
                awaitTag("details_menu")
                block(scenario)
            } finally {
                releaseGate()
            }
        }
    }

    private fun submit(action: String, loseResponse: Boolean = false): DetailsOperationPause {
        compose.onNodeWithTag("details_menu").performClick()
        compose.onNodeWithTag("details_action_$action").performClick()
        val pause = DetailsOperationPause(dataset, loseResponse)
        DetailsOperationPause.current = pause
        compose.onNodeWithTag("details_submit").performClick()
        compose.waitUntil(15_000) { pause.entered.isCompleted }
        compose.onNodeWithTag("details_submit").assertIsNotEnabled()
        compose.onNodeWithTag("details_reload").assertIsNotEnabled()
        return pause
    }

    private fun notify(scenario: ActivityScenario<IsolatedMainActivity>, id: UUID, pause: DetailsOperationPause) {
        val incoming = intent().setAction(NotificationRoute.OPEN).setData(Uri.parse(NotificationRoute(dataset, id).identity))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        scenario.onActivity { it.startActivity(incoming) }
        scenario.followActivityIntent()
        compose.waitUntil(15_000) { pause.notificationRead.isCompleted }
        assertEquals(id, runBlocking { pause.notificationRead.await() })
        compose.onNodeWithTag("details_${a.id}").assertExists()
        compose.onNodeWithTag("details_submit").assertIsNotEnabled()
        compose.onNodeWithTag("details_${b.id}").assertDoesNotExist()
    }

    private fun assertReturnsHome() {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        awaitTag("subscriptions_screen")
        compose.onNodeWithTag("details_${a.id}").assertDoesNotExist()
        compose.onNodeWithTag("details_${b.id}").assertDoesNotExist()
    }

    private fun releaseGate() {
        DetailsOperationPause.current?.release?.complete(Unit)
        DetailsOperationPause.current = null
    }

    private fun awaitTag(tag: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun intent() = Intent(context, IsolatedMainActivity::class.java).putExtra("test_dataset", dataset.toString())

    private fun <T> database(block: (TrackerDatabase) -> T): T = runBlocking(Dispatchers.IO) {
        val db = TrackerDatabaseFactory.open(context, dataset)
        try { block(db) } finally { db.close() }
    }

    private fun row(name: String): SubscriptionEntity {
        val date = LocalDate.now().plusDays(3)
        val now = Instant.EPOCH
        return SubscriptionEntity(UUID.randomUUID(), name, null, 39900, FrequencyUnit.MONTH, 1,
            SubscriptionState.ACTIVE, date.year, date.monthValue, date.dayOfMonth, null, null, null, null, null, null,
            now, now, null)
    }
}
