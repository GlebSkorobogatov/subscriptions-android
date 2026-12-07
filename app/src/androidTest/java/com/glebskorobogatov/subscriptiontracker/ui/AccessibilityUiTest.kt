package com.glebskorobogatov.subscriptiontracker.ui

import android.content.Context
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.data.integration.*
import com.glebskorobogatov.subscriptiontracker.data.room.*
import com.glebskorobogatov.subscriptiontracker.data.settings.*
import com.glebskorobogatov.subscriptiontracker.domain.calendar.*
import com.glebskorobogatov.subscriptiontracker.domain.integration.CurrentDate
import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import com.glebskorobogatov.subscriptiontracker.domain.lifecycle.*
import com.glebskorobogatov.subscriptiontracker.domain.model.*
import com.glebskorobogatov.subscriptiontracker.ui.archive.archiveRows
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.navigation.TrackerApp
import com.glebskorobogatov.subscriptiontracker.ui.settings.*
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.*
import java.io.File
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*

class AccessibilityUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dataset = UUID.randomUUID(); private val store = ViewModelStore()
    private lateinit var db: TrackerDatabase; private lateinit var lease: DatasetSettingsFactory.Lease; private lateinit var use: SubscriptionUseCases
    private lateinit var owner: SubscriptionsViewModel; private lateinit var preferences: SettingsViewModel
    private val day = LocalDate.of(2027,1,31); private val now = Instant.parse("2027-01-31T12:00:00Z")
    private val night = mutableStateOf(false)
    private var archiveOverride: Flow<List<SubscriptionEntity>>? = null
    private val settingsReadFails = MutableStateFlow(false)
    @Before fun open() = runBlocking {
        compose.activityRule.scenario.onActivity { activity ->
            activity.enableEdgeToEdge()
            activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        com.glebskorobogatov.subscriptiontracker.fixtures.authorizeFreshFixture(context, dataset); db = TrackerDatabaseFactory.open(context,dataset); lease = DatasetSettingsFactory.acquire(context,dataset)
        use = SubscriptionUseCases(db,lease.repository,CurrentDate(day))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            owner = SubscriptionsViewModel(object: SubscriptionsSource {
                override fun today() = day
                override fun observe(refreshes: Flow<Unit>) = subscriptionStates(use)
                override fun archive() = archiveOverride ?: archiveRows(use)
                override fun settings() = combine(use.settings,settingsReadFails) { value,bad -> check(!bad) { "Injected settings read error" }; value }
                override fun details(id: UUID) = use.details(id)
                override suspend fun <T> perform(block: suspend (SubscriptionUseCases) -> T): T = block(use)
            }); store.put("owner",owner)
            preferences = SettingsViewModel(SavedStateHandle(),owner); store.put("settings",preferences)
        }
    }
    @After fun close() = runBlocking {
        val job = owner.viewModelScope.coroutineContext[Job]!!
        InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }; job.join()
        db.close(); lease.close(); context.deleteDatabase("subscriptions-$dataset.db").also { _ -> com.glebskorobogatov.subscriptiontracker.fixtures.forgetFixtureInitialization(context, "subscriptions-$dataset.db") }; File(context.filesDir,"datastore/settings-$dataset.preferences_pb").delete(); Unit
    }
    private fun start(scale: Float = 1f,restoration: StateRestorationTester? = null) {
        val content: @Composable () -> Unit = {
            val state by owner.state.collectAsStateWithLifecycle(); val settings by preferences.state.collectAsStateWithLifecycle()
            val current = LocalConfiguration.current
            val configuration = remember(current,night.value) { Configuration(current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if(night.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            } }
            val density = LocalDensity.current
            val testDensity = if (density.fontScale == scale) density else Density(density.density, scale)
            CompositionLocalProvider(LocalConfiguration provides configuration,LocalDensity provides testDensity) {
                // The IME inset is relative to the Android window. Apply it before constraining the test viewport.
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime)) {
                    Box(Modifier.size(360.dp, 480.dp)) {
                        TrackerTheme(settings.data?.theme ?: Theme.SYSTEM) {
                            TrackerApp(state, owner::retry, owner, preferences)
                        }
                    }
                }
            }
        }
        if(restoration == null) compose.setContent(content) else restoration.setContent(content)
        compose.waitUntil(5000) { preferences.state.value.data != null && owner.state.value !is SubscriptionsUiState.Loading }
    }
    private fun settings() { compose.onNodeWithTag("tab_settings").performClick() }
    private fun theme(value: String) {
        compose.waitUntil(5000) { preferences.state.value.phase == SettingsPhase.Content && !preferences.state.value.pending }
        compose.onNodeWithTag("settings_theme_$value").performScrollTo().performClick()
        compose.waitUntil(5000) { preferences.state.value.data?.theme?.name == value && preferences.state.value.phase == SettingsPhase.Content }
    }
    private fun awaitStep(stage: String,condition: () -> Boolean) {
        try { compose.waitUntil(5000,condition) }
        catch(e: androidx.compose.ui.test.ComposeTimeoutException) {
            val nodes = compose.onAllNodes(SemanticsMatcher("diagnostic text or tag") {
                it.config.contains(SemanticsProperties.Text) || it.config.contains(SemanticsProperties.EditableText) || it.config.contains(SemanticsProperties.TestTag)
            },useUnmergedTree = true).fetchSemanticsNodes()
            val description = nodes.take(120).joinToString(" | ") { node ->
                val tag = node.config.getOrElse(SemanticsProperties.TestTag) { "" }
                val text = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text }
                val input = node.config.getOrElse(SemanticsProperties.EditableText) { androidx.compose.ui.text.AnnotatedString("") }.text
                "$tag text=$text input=$input"
            }.replace('\n',' ')
            throw AssertionError("D05 stage=$stage: $description",e)
        }
    }
    private fun saveAboveIme(): SemanticsNodeInteraction {
        val ime = WindowInsetsCompat.Type.ime()
        val activity = compose.activity
        val host = activity.window.decorView
        compose.waitUntil(5_000) {
            compose.runOnIdle { ViewCompat.getRootWindowInsets(host)?.isVisible(ime) == true }
        }
        val save = compose.onNodeWithText("Сохранить").performScrollToIfScrollable()
            .assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        val saveBounds = save.fetchSemanticsNode().boundsInWindow
        val (keyboardTop, systemScale) = compose.runOnIdle {
            val insets = checkNotNull(ViewCompat.getRootWindowInsets(host))
            Assert.assertTrue("The real IME must still be visible", insets.isVisible(ime))
            (activity.windowManager.currentWindowMetrics.bounds.height() - insets.getInsets(ime).bottom) to
                activity.resources.configuration.fontScale
        }
        android.util.Log.i("A55Accessibility", "fontScale=2 systemFontScale=$systemScale viewport=360x480dp save=$saveBounds imeTop=$keyboardTop")
        Assert.assertTrue("Save must be above the IME: $saveBounds, IME top=$keyboardTop", saveBounds.bottom <= keyboardTop + 1)
        return save
    }
    @Test fun systemThemeRespondsToConfigurationWhileExplicitChoicesRemainStable() {
        start(); compose.onNodeWithTag("theme_light").assertExists()
        compose.runOnIdle { night.value = true }; compose.onNodeWithTag("theme_dark").assertExists()
        settings(); theme("LIGHT"); compose.onNodeWithTag("theme_light").assertExists()
        compose.runOnIdle { night.value = false }; compose.runOnIdle { night.value = true }
        compose.onNodeWithTag("theme_light").assertExists()
        theme("SYSTEM"); compose.onNodeWithTag("theme_dark").assertExists()
        theme("DARK"); compose.runOnIdle { night.value = false }; compose.onNodeWithTag("theme_dark").assertExists()
    }
    @Test fun enlargedFontKeepsFormsDialogsHistoryArchiveAndReminderActionsReachable() {
        val row = runBlocking { use.createSubscription(SubscriptionDraft(id = UUID.randomUUID(), name = "Очень длинное учебное название подписки", accountLabel = "Учебный семейный аккаунт", price = RubPrice(999999999), schedule = ScheduleEdit(day, Frequency(FrequencyUnit.MONTH,1))),now) }
        val archived = runBlocking {
            val s = use.createSubscription(SubscriptionDraft(id = UUID.randomUUID(), name = "Архивная учебная запись", accountLabel = null, price = RubPrice(999), schedule = ScheduleEdit(day, Frequency(FrequencyUnit.MONTH,1))),now)
            use.changeLifecycle(s,LifecycleCommand.Archive,now)
        }
        val restoration = StateRestorationTester(compose); start(2f,restoration)
        settings()
        compose.openSettingsOffsets()
        compose.onNodeWithTag("settings_payment_0").performScrollTo().assertIsDisplayed().assertIsToggleable()
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithTag("settings_time").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings_time").assertHasClickAction()
        val settings = compose.onNodeWithTag("settings_screen")
        val offset = settings.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        if (offset > 1f) settings.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -offset) }
        compose.waitForIdle()
        compose.onNodeWithTag("tab_subscriptions").performClick()
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText(row.name))
        compose.onNodeWithText(row.name).performClick()
        compose.onNodeWithText("Редактировать").assertIsDisplayed().performClick()
        awaitStep("editor_initial_fields") { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        val newName = "Изменённое учебное название"
        val name = compose.onNodeWithTag("field_name")
        name.performScrollTo().performTextReplacement(newName)
        val editorActions = listOf("editor_choose_catalog", "frequency_month", "date_picker_date", "editor_extra")
        val diagnostics = NavigationDiagnostics(
            compose, "save-at-double-font",
            setOf("subscription_editor", "field_name", "field_amount", "field_date", "editor_save", "details_${row.id}") + editorActions,
            setOf("Сохранить", newName), "f8b",
        )
        diagnostics.runWithFailureCapture("save-with-ime") {
            saveAboveIme()
            listOf("field_label", "field_amount").forEach { tag ->
                compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertIsEnabled()
                    .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            }
            compose.onNodeWithTag("field_date").performScrollTo().assertIsDisplayed()
                .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetText))
            compose.onNodeWithTag("field_date_day").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
                .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollBy))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "31"))
            compose.onNodeWithTag("field_date_month").performScrollTo().assertIsDisplayed().assertIsEnabled()
                .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
            editorActions.forEach { tag ->
                compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertIsEnabled().assertHasClickAction()
            }
        }
        compose.onNodeWithContentDescription("Назад").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Продолжить редактирование").assertIsDisplayed().performClick()
        awaitStep("editor_restored_fields") { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        name.assertTextContains(newName)
        diagnostics.runWithFailureCapture("touch-save-with-ime") {
            name.performScrollTo().performTouchInput { click() }
            name.assertIsFocused()
            saveAboveIme()
            capture("ime-before-save")
            saveAboveIme().performTouchInput { click() }
            awaitStep("editor_save_completed") { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
            val saved = runBlocking { use.details(row.id).first()?.subscription }
            Assert.assertEquals(row.id, saved?.id)
            Assert.assertEquals(newName, saved?.name)
            compose.onNodeWithTag("details_${row.id}").assertIsDisplayed()
            capture("saved-details")
        }
        compose.onNodeWithText("История платежей и возвратов").assertDoesNotExist()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.openArchive()
        awaitStep("archive_loaded") { compose.onAllNodesWithTag("archive_${archived.id}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("archive_screen").performScrollToNode(hasTestTag("archive_${archived.id}"))
        compose.onNodeWithTag("archive_${archived.id}").assertHasClickAction().assertIsDisplayed()
    }
    @Test fun archiveLoadingAndReadErrorNeverRenderEmptyUntilSuccessfulRetry() {
        val gate = CompletableDeferred<Unit>(); var fail = true
        archiveOverride = flow { gate.await(); check(!fail) { "Injected Room read error" }; emitAll(archiveRows(use)) }
        start(); compose.openArchive()
        compose.onNodeWithText("Загружаем архив…").assertExists()
        compose.onNodeWithText("В архиве пока пусто").assertDoesNotExist()
        gate.complete(Unit)
        compose.waitUntil(5000) { compose.onAllNodesWithText("Не удалось загрузить архив. Данные не удалены.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("В архиве пока пусто").assertDoesNotExist()
        fail = false; compose.onNodeWithText("Повторить загрузку").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("В архиве пока пусто").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun settingsReadErrorRetainsThemeAndRetryUsesStoredData() {
        runBlocking { use.updateSettings { it.copy(theme = Theme.DARK) } }; start()
        compose.waitUntil(5000) { preferences.state.value.data?.theme == Theme.DARK }
        settings(); settingsReadFails.value = true
        compose.waitUntil(5000) { preferences.state.value.phase == SettingsPhase.Error }
        compose.onNodeWithTag("theme_dark").assertExists()
        compose.onNodeWithText("Повторить загрузку").assertExists()
        org.junit.Assert.assertEquals(Theme.DARK,runBlocking { use.settings.first().theme })
        settingsReadFails.value = false; compose.onNodeWithText("Повторить загрузку").performClick()
        compose.waitUntil(5000) { preferences.state.value.phase == SettingsPhase.Content }
        compose.onNodeWithTag("settings_theme_DARK").assertIsSelected()
    }

}
