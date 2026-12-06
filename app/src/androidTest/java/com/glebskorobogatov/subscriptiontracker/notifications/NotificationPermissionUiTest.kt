package com.glebskorobogatov.subscriptiontracker.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.data.room.DeliveryState
import com.glebskorobogatov.subscriptiontracker.ui.performScrollToIfScrollable
import java.io.File
import com.glebskorobogatov.subscriptiontracker.ui.selectWheelDate
import java.time.LocalDate
import org.junit.*
import org.junit.Assert.*

internal fun ComposeContentTestRule.dismissFirstSaveNotificationExplanationIfPermissionDenied(context: Context) {
    if (Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    ) return
    val later = onNodeWithText(context.getString(R.string.notifications_later))
    waitUntil(5_000) { later.isDisplayed() }
    later.performClick().assertDoesNotExist()
}

class NotificationPermissionUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val permission = Manifest.permission.POST_NOTIFICATIONS
    private val permissionController = "(?:com\\.google\\.android|com\\.android)\\.permissioncontroller"
    private var restorePermission: (() -> Unit)? = null

    private data class PermissionState(val granted: Boolean, val promptFlags: List<String>)

    @Before fun preparePermission() {
        if (Build.VERSION.SDK_INT < 33) return
        val context = instrumentation.targetContext
        val packageName = context.packageName
        check(packageName == "com.glebskorobogatov.subscriptiontracker.f04test") {
            "Runtime permission fixtures require the isolated APK (-Pf04DeviceTest=true)"
        }
        val automation = instrumentation.uiAutomation
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }
        val user = shell("am get-current-user").toInt()
        val userSection = Regex("User \\d+:.*")
        val permissionRecord = Regex("${Regex.escape(permission)}: granted=(true|false), flags=\\[([^\\]]*)\\]")
        fun readState(): PermissionState {
            val record = shell("dumpsys package $packageName").lineSequence().map(String::trim)
                .dropWhile { !it.startsWith("User $user:") }.drop(1)
                .takeWhile { !userSection.matches(it) }
                .mapNotNull { permissionRecord.matchEntire(it) }
                .singleOrNull() ?: error("Expected one notification permission record for Android user $user")
            val granted = record.groupValues[1].toBooleanStrict()
            val flags = record.groupValues[2].split('|').map(String::trim)
            val promptFlags = listOf("USER_SET" to "user-set", "USER_FIXED" to "user-fixed")
                .filter { (name, _) -> name in flags }.map { (_, argument) -> argument }
            assertEquals("Package Manager and the app must agree on notification permission", granted,
                context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
            return PermissionState(granted, promptFlags)
        }
        val original = readState()
        // Android's CTS uses this TestApi to revoke POST_NOTIFICATIONS without killing the runner.
        val permissionManager = checkNotNull(context.getSystemService("permission"))
        val revoke = permissionManager.javaClass.getMethod(
            "revokePostNotificationPermissionWithoutKillForTest", String::class.java, Int::class.javaPrimitiveType
        )
        fun revokeWithoutKillingRunner() {
            automation.adoptShellPermissionIdentity(
                "android.permission.REVOKE_POST_NOTIFICATIONS_WITHOUT_KILL",
                "android.permission.REVOKE_RUNTIME_PERMISSIONS",
            )
            try { revoke.invoke(permissionManager, packageName, user) }
            finally { automation.dropShellPermissionIdentity() }
        }
        fun restorePromptFlags(flags: List<String>) {
            val output = shell("pm clear-permission-flags --user $user $packageName $permission user-set user-fixed")
            check(output.isEmpty()) { output }
            if (flags.isNotEmpty()) {
                val set = shell("pm set-permission-flags --user $user $packageName $permission ${flags.joinToString(" ")}")
                check(set.isEmpty()) { set }
            }
        }
        restorePermission = {
            val current = readState()
            if (original.granted != current.granted) {
                if (original.granted) automation.grantRuntimePermission(packageName, permission)
                else revokeWithoutKillingRunner()
            }
            if (readState().promptFlags != original.promptFlags) restorePromptFlags(original.promptFlags)
            assertEquals("Restore the incoming notification permission state", original, readState())
            Log.i("F8aPermission", "Restored notification permission: $original")
        }
        if (original.granted) revokeWithoutKillingRunner()
        if (readState().promptFlags.isNotEmpty()) restorePromptFlags(emptyList())
        val ready = readState()
        assertEquals("Start denied with the Android permission dialog requestable",
            PermissionState(granted = false, promptFlags = emptyList()), ready)
        Log.i("F8aPermission", "Prepared notification permission: $original -> $ready")
    }

    @After fun restorePermissionState() { restorePermission?.invoke() }

    private fun permissionButton(action: String) = By.res(java.util.regex.Pattern.compile("$permissionController:id/permission_${action}_button"))

    private fun saveEligibleSubscription(name: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("field_name").performTextInput(name)
        compose.onNodeWithTag("field_amount").performTextInput("399")
        compose.selectWheelDate("field_date", LocalDate.now().plusDays(3))
        compose.onNodeWithText("Сохранить").performScrollToIfScrollable().performClick()
    }

    private fun capture(device: UiDevice, phase: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val screenshot = File(output, "f8a/notification-permission/$phase.png")
        check(screenshot.parentFile!!.isDirectory || screenshot.parentFile!!.mkdirs())
        assertTrue("Capture $phase", device.takeScreenshot(screenshot))
    }

    @Test fun firstSaveExplainsBeforeRuntimeRequestDenialDoesNotBlockOrRepeat() {
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val explanation = compose.onNodeWithText(context.getString(R.string.notifications_explanation))
        val explanationTitle = compose.onNodeWithText(context.getString(R.string.notifications_explanation_title))
        val continueButton = compose.onNodeWithText(context.getString(R.string.notifications_continue), useUnmergedTree = true)
        val allow = permissionButton("allow")
        val deny = permissionButton("deny")
        val firstName = "Проверка разрешения"
        val secondName = "Проверка после отказа"
        ActivityScenario.launch<IsolatedMainActivity>(Intent(context,IsolatedMainActivity::class.java)).use { scenario ->
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
            explanation.assertDoesNotExist()
            assertNull(device.findObject(allow))
            assertNull(device.findObject(deny))
            compose.onNodeWithText("Добавить подписку").performClick()
            saveEligibleSubscription(firstName)
            if (Build.VERSION.SDK_INT >= 33) {
                assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(permission))
                compose.waitUntil(5_000) { explanation.isDisplayed() }
                explanationTitle.assertIsDisplayed()
                assertNull(device.findObject(allow))
                assertNull(device.findObject(deny))
                capture(device, "app-explanation")
                scenario.recreate()
                explanation.assertIsDisplayed()
                assertNull(device.findObject(allow))
                assertNull(device.findObject(deny))
                continueButton.assertIsDisplayed().performClick()
                val denyButton = device.wait(Until.findObject(deny), 5_000)
                assertNotNull("Actual Android runtime dialog must be shown", denyButton)
                capture(device, "android-permission-dialog")
                denyButton.click()
                assertTrue("Android dismissed its prompt after denial", device.wait(Until.gone(deny), 5_000))
                assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(permission))
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
            scenario.recreate()
            explanation.assertDoesNotExist()
            if (Build.VERSION.SDK_INT >= 33) {
                compose.onNodeWithContentDescription(context.getString(R.string.add_subscription)).assertIsDisplayed().performClick()
                saveEligibleSubscription(secondName)
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
                compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText(secondName))
                compose.onNodeWithText(secondName).assertIsDisplayed()
                explanation.assertDoesNotExist()
            }
            compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText(firstName))
            compose.onNodeWithText(firstName).assertIsDisplayed()
            compose.onNodeWithTag("tab_settings").performClick()
            val settingsAction = compose.onNodeWithTag("settings_android_notifications")
            val enabled = context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
            if (Build.VERSION.SDK_INT < 33 && enabled) {
                settingsAction.performScrollTo().assertIsDisplayed().assertHasClickAction()
                    .assertTextContains(context.getString(R.string.settings_notifications_allowed))
                capture(device, "settings-allowed")
            } else {
                compose.onNodeWithTag("settings_notification_status").performScrollTo().assertIsDisplayed()
                    .assertTextContains(context.getString(R.string.settings_notifications_denied))
                settingsAction.performScrollTo().assertIsDisplayed().assertHasClickAction()
                    .assertTextContains(context.getString(R.string.settings_notifications_allow))
                capture(device, "settings-denied")
            }
            explanation.assertDoesNotExist()
            assertNull(device.findObject(allow))
            assertNull(device.findObject(deny))
        }
    }
    /** API31 changes the actual Settings preference; API33+ uses the per-method permission fixture. */
    @Test fun zSystemBlockRetainsPendingReasonsAndGrantReconciles(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val publisher = AndroidReminderPublisher(context)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val dataset = java.util.UUID.randomUUID()
        com.glebskorobogatov.subscriptiontracker.fixtures.authorizeFreshFixture(context, dataset); val db = com.glebskorobogatov.subscriptiontracker.data.room.TrackerDatabaseFactory.open(context,dataset)
        val lease = com.glebskorobogatov.subscriptiontracker.data.settings.DatasetSettingsFactory.acquire(context,dataset)
        val scheduler = com.glebskorobogatov.subscriptiontracker.background.ReminderInfrastructureTest.RecordingScheduler()
        val generation = com.glebskorobogatov.subscriptiontracker.background.ReminderInfrastructureTest.TestGeneration(dataset)
        var instant = java.time.Instant.parse("2027-01-01T00:00:00Z")
        val sub = com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity(id = java.util.UUID.randomUUID(), name = "Проверка отказа", accountLabel = null, priceMinor = 39900, intervalUnit = com.glebskorobogatov.subscriptiontracker.domain.model.FrequencyUnit.MONTH, intervalCount = 1, state = com.glebskorobogatov.subscriptiontracker.domain.subscription.SubscriptionState.ACTIVE, anchorYear = 2027, anchorMonth = 1, anchorDay = 5, currentPeriodStartOverride = null, currentPeriodEnd = null, cancelledAccessEndExclusive = null, frozenCancelledPeriodStart = null, logoAssetId = null, catalogLogoId = null, createdAt = instant, updatedAt = instant, archivedAt = null)
        val runtime = com.glebskorobogatov.subscriptiontracker.background.ReminderRuntime(context,scheduler,generation,publisher,
            { instant },{ java.time.ZoneOffset.UTC })
        val selector = By.res(java.util.regex.Pattern.compile("(android|com.android.settings):id/switch_widget"))
        suspend fun await(label: String, predicate: () -> Boolean) {
            try { kotlinx.coroutines.withTimeout(5_000) { while (!predicate()) kotlinx.coroutines.delay(25) } }
            catch (e: kotlinx.coroutines.TimeoutCancellationException) { throw AssertionError("$label: ${publisher.access()}",e) }
        }
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.subscriptions().insert(sub) }
            publisher.createChannels()
            if (Build.VERSION.SDK_INT >= 33) {
                assertEquals("The per-method fixture must leave the OS permission denied",
                    PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
            } else {
                context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val toggle = device.wait(Until.findObject(selector),5_000)
                assertNotNull("Actual app notification control",toggle); toggle.click()
            }
            await("System block must be observable") { !publisher.access().appEnabled }
            runtime.reconcile(); val task = scheduler.tasks.single()
            instant = java.time.Instant.parse("2027-01-04T10:00:00Z")
            assertEquals(com.glebskorobogatov.subscriptiontracker.data.reminders.PublicationResult.UNAVAILABLE,
                runtime.process(dataset,sub.id,task.fingerprint))
            val pending = db.deliveries().all()
            assertTrue("Reconciliation must retain at least one reason", pending.isNotEmpty())
            assertTrue(pending.all { it.state == DeliveryState.PENDING && it.deliveredAt == null })
            assertTrue(manager.activeNotifications.none { it.tag?.contains(dataset.toString()) == true })
            if (Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
            else { device.wait(Until.findObject(selector),5_000)!!.click(); device.pressBack() }
            await("Grant must be observable") { publisher.access().usable }
            runtime.reconcile(); val recovered = scheduler.tasks.single()
            assertEquals(com.glebskorobogatov.subscriptiontracker.data.reminders.PublicationResult.PUBLISHED,
                runtime.process(dataset,sub.id,recovered.fingerprint))
            await("Actual system notification after grant") { manager.activeNotifications.any { it.tag?.contains(dataset.toString()) == true } }
            val delivered = db.deliveries().all()
            assertEquals(pending.map { it.id }.toSet(), delivered.map { it.id }.toSet())
            assertTrue(delivered.all { it.state == DeliveryState.DELIVERED && it.deliveredAt != null })
        } finally {
            if (Build.VERSION.SDK_INT < 33 && !publisher.access().appEnabled) { device.wait(Until.findObject(selector),5_000)?.click(); device.pressBack() }
            manager.activeNotifications.filter { it.tag?.contains(dataset.toString()) == true }.forEach { manager.cancel(it.tag,it.id) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.close() }; lease.close()
            context.deleteDatabase("subscriptions-$dataset.db").also { _ -> com.glebskorobogatov.subscriptiontracker.fixtures.forgetFixtureInitialization(context, "subscriptions-$dataset.db") }
            java.io.File(context.filesDir,"datastore/settings-$dataset.preferences_pb").delete()
        }
    }

}
