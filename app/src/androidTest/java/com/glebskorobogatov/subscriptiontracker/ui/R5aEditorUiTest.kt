package com.glebskorobogatov.subscriptiontracker.ui

import android.content.ContentValues
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.app.IsolatedMainActivity
import com.glebskorobogatov.subscriptiontracker.notifications.dismissFirstSaveNotificationExplanationIfPermissionDenied
import com.glebskorobogatov.subscriptiontracker.ui.design.LocalTrackerAnimations
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerBottomSheet
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.editor.EditorForm
import com.glebskorobogatov.subscriptiontracker.ui.preview.DetailsEditorPreviewData
import com.glebskorobogatov.subscriptiontracker.ui.preview.EditorDemo
import java.io.File
import com.glebskorobogatov.subscriptiontracker.presentation.formatCalendarDate
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real editor path on API 31. TalkBack itself is not claimed from Compose semantics. */
class R5aEditorUiTest {
    @get:Rule val compose = createAndroidComposeRule<IsolatedMainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Before fun ready() {
        shell("settings put system font_scale 1")
        shell("settings put global animator_duration_scale 1")
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("bottom_navigation").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun restore() {
        shell("settings put system font_scale 1")
        shell("settings put global animator_duration_scale 1")
        runCatching { compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT } }
    }

    @Test fun createAndEditExistingSubscription() = compose.editNavigationDiagnostics(
        "R5aEditorUiTest.createAndEditExistingSubscription",
    ).runWithFailureCapture("edit") {
        fun captureDateWheels(name: String) {
            val wheels = listOf("day", "month", "year").associateWith { compose.onNodeWithTag("field_date_$it") }
            // In a narrow viewport the year can wrap onto the next line. Scroll to the last wheel
            // so the capture includes both lines when the available height allows it.
            wheels.getValue("year").performScrollTo().assertIsDisplayed()
            if (wheels.values.all { it.isDisplayed() }) {
                shot(name)
            } else {
                for ((part, wheel) in wheels) {
                    wheel.performScrollTo().assertIsDisplayed()
                    shot("$name-$part")
                }
            }
        }
        open()
        shot("create-empty")
        compose.onNodeWithTag("editor_icon").assertIsDisplayed()
        compose.onNodeWithText("Изменить значок").assertIsDisplayed()
        captureDateWheels("create-date-wheels")
        compose.onNodeWithTag("field_name").performScrollTo().performTextInput("Учебный R5a")
        compose.onNodeWithTag("field_label").performTextInput("Личный")
        compose.onNodeWithTag("field_amount").performTextInput("299,50")
        compose.onNodeWithTag("frequency_month").assertIsSelected()
        shot("create-filled")
        save()
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText("Учебный R5a"))
        compose.onNodeWithText("Учебный R5a").performClick()
        compose.onNodeWithText("299,50 ₽").assertExists()
        awaitDetailsPrimaryReady()
        capture("edit-before-click")
        compose.onNodeWithText("Редактировать").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Редактирование подписки").fetchSemanticsNodes().isNotEmpty() }
        capture("edit-after-click")
        shot("edit-existing")
        captureDateWheels("edit-date-wheels")
        compose.onNodeWithTag("field_name").performScrollTo().performTextReplacement("Учебный R5a изменён")
        compose.onNodeWithTag("field_amount").assertTextContains("299,50")
        save()
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Учебный R5a изменён").assertExists()
        compose.onAllNodesWithText("Учебный R5a").assertCountEquals(0)
    }

    @Test fun iconIsCenteredAndCatalogCloseKeepsOtherFields() {
        open()
        val editor = compose.onNodeWithTag("subscription_editor").fetchSemanticsNode().boundsInRoot
        val icon = compose.onNodeWithTag("editor_icon").fetchSemanticsNode().boundsInRoot
        val name = compose.onNodeWithTag("field_name").fetchSemanticsNode().boundsInRoot
        assertEquals(editor.center.x, icon.center.x, 2f)
        assertTrue("Icon sits above the name field", icon.bottom <= name.top)
        compose.onNodeWithTag("field_name").performTextInput("Не менять")
        compose.onNodeWithTag("editor_choose_catalog").performClick()
        compose.onNodeWithTag("catalog_sheet").assertIsDisplayed()
        compose.onNodeWithTag("catalog_pick_image").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("catalog_generic-other").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Закрыть каталог").assertIsDisplayed().performClick()
        compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
        compose.onNodeWithTag("field_name").assertTextContains("Не менять")
        compose.onNodeWithText("Убрать оформление").assertDoesNotExist()
        compose.onNodeWithTag("editor_choose_catalog").performClick()
        compose.onNodeWithTag("catalog_generic-video").performScrollTo().performClick()
        compose.onNodeWithTag("field_name").assertTextContains("Не менять")
        compose.onNodeWithText("Убрать оформление").assertIsDisplayed()
        compose.onNodeWithTag("editor_choose_catalog").performClick()
        compose.onNodeWithTag("catalog_generic-video").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("catalog_selected_mark", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("catalog_generic-other").performScrollTo().assertIsNotSelected()
    }

    @Test fun presetsManualCalendarAndValidation() {
        open()
        compose.onNodeWithTag("frequency_month").assertIsSelected()
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        compose.onNodeWithTag("frequency_quarter").performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        compose.onNodeWithTag("frequency_week").performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        val pickerStart = LocalDate.now().plusDays(3)
        compose.selectWheelDate("field_date", pickerStart)
        compose.onNodeWithTag("frequency_manual").performScrollTo().assertIsDisplayed().performClick()
            .assertIsSelected().assertTextEquals("Другая")
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        compose.onNodeWithTag("frequency_unit_DAY").assertDoesNotExist()
        compose.onNodeWithTag("editor_extra").assertDoesNotExist()
        compose.onNodeWithText("Следующая дата платежа устанавливается вручную.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("field_date").assertTextContains(pickerStart.formatCalendarDate())
        shot("r4-manual-date")
        val next = pickerStart.plusMonths(3).withDayOfMonth(2)
            .with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val russian = Locale.forLanguageTag("ru")
        val monthNames = listOf(TextStyle.FULL, TextStyle.FULL_STANDALONE).map { next.month.getDisplayName(it, russian) }
        fun openCalendar() {
            compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
            compose.onNodeWithTag("editor_date_sheet").assertIsDisplayed()
            compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed().assertHasClickAction()
            compose.onNode(hasText(pickerStart.formatCalendarDate()) and hasAnyAncestor(hasTestTag("editor_date_sheet")))
                .assertIsDisplayed()
        }
        fun pickMonthThreeMonthsAhead() {
            repeat(3) {
                compose.onNode(hasContentDescription("Перейти к следующему месяцу", substring = true)).assertExists().performClick()
            }
            compose.onAllNodes(hasContentDescription("Change to next month", substring = true)).assertCountEquals(0)
            fun calendarCell(number: Int): SemanticsNodeInteraction {
                val matcher = calendarDay(number, monthNames)
                val merged = compose.onAllNodes(matcher)
                val cells = if (merged.fetchSemanticsNodes().isEmpty()) compose.onAllNodes(matcher, useUnmergedTree = true) else merged
                return cells.assertCountEquals(1).onFirst().assertIsDisplayed().assertIsEnabled()
            }
            val sunday = calendarCell(next.dayOfMonth)
            val saturday = calendarCell(next.dayOfMonth - 1).fetchSemanticsNode().boundsInRoot
            val sundayBounds = sunday.fetchSemanticsNode().boundsInRoot
            assertTrue("The Sunday column must remain as wide as Saturday", sundayBounds.width + 1f >= saturday.width)
            assertTrue("Adjacent calendar cells must not overlap", sundayBounds.left + 1f >= saturday.right)
            sunday.performTouchInput { click() }
            compose.onNode(hasText(next.formatCalendarDate()) and hasAnyAncestor(hasTestTag("editor_date_sheet")))
                .assertIsDisplayed()
        }
        openCalendar()
        pickMonthThreeMonthsAhead()
        shot("r4-manual-calendar")
        back()
        compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
        compose.onNodeWithTag("field_date").assertTextContains(pickerStart.formatCalendarDate())
        openCalendar()
        pickMonthThreeMonthsAhead()
        compose.onNodeWithTag("editor_date_confirm").performClick()
        compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
        compose.onNodeWithTag("field_date").assertTextContains(next.formatCalendarDate())
        val wheelValues = mapOf("day" to next.dayOfMonth.toString(), "month" to monthNames.last().replaceFirstChar(Char::uppercase), "year" to next.year.toString())
        wheelValues.forEach { (wheel, value) ->
            compose.onNodeWithTag("field_date_$wheel").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value))
        }
        save()
        compose.onNodeWithTag("field_name").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.onNodeWithTag("subscription_editor").assertExists()
        compose.onNodeWithTag("field_name").performTextInput("Проверка")
        compose.onNodeWithTag("field_amount").performTextInput("нет")
        save()
        compose.onNodeWithTag("field_amount").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        shot("validation")
        compose.onNodeWithTag("field_amount").performTextReplacement("299,50")
        compose.onNodeWithTag("frequency_year").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("field_date").assertTextContains(next.formatCalendarDate())
        compose.onNodeWithTag("editor_extra").performScrollTo().performClick()
        compose.onNodeWithTag("field_anchorDay").performScrollTo().performTextInput("32")
        compose.onNodeWithTag("editor_extra").performScrollTo().performClick()
        compose.onNodeWithTag("field_anchorDay").assertDoesNotExist()
        save()
        compose.onNodeWithTag("field_anchorDay").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    }

    @Test fun manualDraftSurvivesRotationAndChangesToARegularPeriod() {
        open()
        val today = LocalDate.now()
        val selected = today.plusMonths(4)
        compose.onNodeWithTag("field_name").performTextInput("Учебный ручной платёж")
        compose.onNodeWithTag("field_amount").performTextInput("199,50")
        compose.onNodeWithTag("frequency_manual").performScrollTo().performClick().assertIsSelected()
        compose.selectWheelDate("field_date", selected)
        orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("frequency_manual").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("frequency_manual").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("field_date").performScrollTo().assertTextContains(selected.formatCalendarDate())
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("frequency_manual").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("frequency_manual").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("field_name").assertTextContains("Учебный ручной платёж")
        compose.onNodeWithTag("field_amount").assertTextContains("199,50")
        compose.onNodeWithTag("field_date").performScrollTo().assertTextContains(selected.formatCalendarDate())
        compose.onNodeWithTag("field_count").assertDoesNotExist()
        compose.onNodeWithTag("frequency_week").performScrollTo().performClick().assertIsSelected()
        val corrected = today.plusWeeks(1)
        compose.onNodeWithTag("field_date").performScrollTo().assertTextContains(corrected.formatCalendarDate())
        compose.onNodeWithTag("frequency_manual").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("field_date").performScrollTo().assertTextContains(corrected.formatCalendarDate())
        compose.selectWheelDate("field_date", selected)
        save()
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("subscriptions_screen").performScrollToNode(hasText("Учебный ручной платёж"))
        compose.onNodeWithText("Учебный ручной платёж").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("details_event_date") and hasText(selected.formatCalendarDate()))
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("details_event_date").assertTextEquals(selected.formatCalendarDate())
        compose.onNodeWithTag("details_progress").assertDoesNotExist()
    }

    @Test fun calendarStaysRussianWhenAnimatorScaleIsZero() {
        shell("settings put global animator_duration_scale 0")
        try {
            open()
            compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
            compose.onNodeWithTag("editor_date_sheet").assertIsDisplayed()
            compose.onNode(hasContentDescription("Перейти к следующему месяцу", substring = true)).assertExists()
            compose.onAllNodes(hasContentDescription("Change to next month", substring = true)).assertCountEquals(0)
        } finally {
            shell("settings put global animator_duration_scale 1")
        }
    }

    @Test fun sheetsStayUsableWhenMotionIsZeroAndWhenItIsEnabled() {
        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithTag("settings_animations").performScrollTo().performClick()
        compose.onNodeWithTag("settings_animations").assertIsOff()
        compose.onNodeWithTag("tab_subscriptions").performClick()
        exerciseSheets()
        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithTag("settings_animations").performScrollTo().performClick()
        compose.onNodeWithTag("settings_animations").assertIsOn()
        shell("settings put global animator_duration_scale 0")
        try {
            compose.onNodeWithTag("tab_subscriptions").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
            exerciseSheets()
            shell("settings put system font_scale 2")
            compose.waitUntil(8_000) {
                var ready = false
                runCatching {
                    compose.activityRule.scenario.onActivity { activity ->
                        ready = activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                            kotlin.math.abs(activity.resources.configuration.fontScale - 2f) < 0.05f
                    }
                }
                ready
            }
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            compose.waitUntil(8_000) { compose.onAllNodesWithText("Добавить подписку").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Добавить подписку").performScrollTo()
            open()
            compose.onNodeWithTag("editor_choose_catalog").performScrollTo().performClick()
            val pick = compose.onNodeWithTag("catalog_pick_image").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
            assertTrue("Catalog action stays inside the landscape window: $pick vs $root", pick.top >= root.top && pick.bottom <= root.bottom + 1f)
            back()
            compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
            compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
            val confirm = compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Date confirmation stays inside the landscape window: $confirm vs $root", confirm.top >= root.top && confirm.bottom <= root.bottom + 1f)
        } finally {
            shell("settings put global animator_duration_scale 1")
            shell("settings put system font_scale 1")
            orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        }
    }

    private fun exerciseSheets() {
        open()
        compose.onNodeWithTag("field_name").performTextInput("Черновик листа")
        compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
        compose.onNodeWithTag("editor_date_sheet").assertIsDisplayed()
        compose.onNode(hasContentDescription("Перейти к следующему месяцу", substring = true)).assertExists()
        compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed()
        val covered = runCatching { compose.onNodeWithTag("field_name").performClick() }
        compose.onNodeWithTag("field_name").assertTextContains("Черновик листа")
        if(covered.isSuccess) compose.onNodeWithTag("subscription_editor").assertExists()
        if(compose.onAllNodesWithTag("editor_date_sheet").fetchSemanticsNodes().isNotEmpty()) back()
        compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
        compose.onNodeWithTag("field_name").assertTextContains("Черновик листа")
        compose.onNodeWithTag("editor_choose_catalog").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_sheet").assertIsDisplayed()
        compose.onNodeWithTag("catalog_generic-other").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
        compose.onNodeWithTag("field_name").assertTextContains("Черновик листа")
        compose.onNodeWithTag("editor_choose_catalog").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_sheet").assertIsDisplayed()
        back()
        compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
        compose.onNodeWithText("Выйти без сохранения?").assertDoesNotExist()
        compose.onNodeWithTag("field_name").assertTextContains("Черновик листа")
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Выйти").performClick()
        compose.onNodeWithTag("bottom_navigation").assertExists()
    }

    @Test fun saveFollowsContentWithImeFontAndLandscape() {
        open()
        val save = compose.onNodeWithTag("editor_save")
        val editorTitle = compose.onNodeWithTag("editor_title")
        val editorBack = compose.onNodeWithTag("editor_back")
        editorTitle.assertIsDisplayed()
        editorBack.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onAllNodesWithTag("editor_save").assertCountEquals(1)
        save.assertIsNotDisplayed()
        shot("r3-editor-ime-off")
        compose.onNodeWithTag("field_name").performClick().performTextInput("Клавиатура")
        showIme()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("editor_title").fetchSemanticsNodes().isEmpty() }
        save.assertIsNotDisplayed()
        editorBack.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("field_name").assertIsDisplayed().assertIsFocused().assertTextContains("Клавиатура")
        editorAboveIme()
        shot("r3-editor-ime-on")
        assertTrue("The keyboard is open before the toolbar Back tap", imeVisible())
        editorBack.performTouchInput { click() }
        val warning = compose.onNodeWithText("Выйти без сохранения?")
        val proceed = compose.onNodeWithText("Продолжить")
        val discard = compose.onNodeWithText("Выйти")
        compose.waitUntil(5_000) { warning.isDisplayed() }
        assertDialogAction(discard)
        assertDialogAction(proceed)
        shot("r4-unsaved-with-ime")
        assertTrue("The keyboard remains open behind the dialog", imeVisible())
        proceed.performTouchInput { click() }
        warning.assertDoesNotExist()
        compose.onNodeWithTag("field_name").assertTextContains("Клавиатура")
        val account = compose.onNodeWithTag("field_label")
        account.performScrollTo().performTouchInput { click() }
        showIme()
        account.assertIsFocused().performTextInput("Семейный")
        account.assertIsDisplayed().assertTextContains("Семейный")
        val amount = compose.onNodeWithTag("field_amount")
        amount.performScrollTo().performTouchInput { click() }
        showIme()
        amount.assertIsFocused().performTextInput("350")
        amount.assertIsDisplayed().assertTextContains("350")
        save.performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        editorBack.assertIsDisplayed()
        editorAboveIme()
        back()
        compose.waitUntil(5_000) { !imeVisible() && editorTitle.isDisplayed() }
        editorBack.assertIsDisplayed()
        compose.onNodeWithTag("editor_extra").performScrollTo().performClick()
        val lastField = compose.onNodeWithTag("field_start")
        lastField.performScrollTo().assertIsDisplayed()
        save.performScrollTo().assertIsDisplayed()
        assertTrue("Save follows the last field", lastField.fetchSemanticsNode().positionInRoot.y < save.fetchSemanticsNode().positionInRoot.y)
        orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        try {
            compose.onNodeWithTag("frequency_year").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            save.performScrollTo().assertIsDisplayed()
            shot("r3-editor-landscape-save")
        } finally { orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT) }
        shell("settings put system font_scale 2")
        // The system recreates the activity for the new font scale. Wait until that instance is
        // resumed, then recreate once more so restoration is not racing the configuration change.
        compose.waitUntil(8_000) {
            var ready = false
            runCatching {
                compose.activityRule.scenario.onActivity { activity ->
                    ready = activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                        kotlin.math.abs(activity.resources.configuration.fontScale - 2f) < 0.05f
                }
            }
            ready
        }
        compose.activityRule.scenario.recreate()
        try {
            compose.waitUntil(8_000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("field_name").assertTextContains("Клавиатура")
            account.assertTextContains("Семейный")
            compose.onNodeWithTag("frequency_manual").performScrollTo().assertIsDisplayed()
            save.performScrollTo().assertIsDisplayed()
            shot("r3-editor-font-2-save")
            compose.waitUntil(5_000) { !imeVisible() && editorBack.isDisplayed() }
            editorBack.performTouchInput { click() }
            compose.waitUntil(5_000) { warning.isDisplayed() }
            assertLargeDialogFont(warning)
            assertDialogAction(discard.performScrollTo())
            assertDialogAction(proceed.performScrollTo())
            shot("r4-unsaved-portrait-font-2")
            back()
            warning.assertDoesNotExist()
            account.assertTextContains("Семейный")
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            try {
                compose.waitUntil(5_000) { !imeVisible() && editorBack.isDisplayed() }
                back()
                val title = compose.onNodeWithText("Выйти без сохранения?")
                val message = compose.onNodeWithText("Внесённые изменения будут потеряны.")
                compose.waitUntil(5_000) { title.isDisplayed() }
                assertFullyVisible(title.performScrollTo(), "Dialog heading")
                assertLargeDialogFont(title)
                assertFullyVisible(message, "Dialog explanation")
                shot("r4-unsaved-landscape-font-2-top")
                discard.performScrollTo()
                assertDialogAction(proceed)
                assertDialogAction(discard)
                shot("r4-unsaved-landscape-font-2")
                proceed.performTouchInput { click() }
                title.assertDoesNotExist()
                account.assertTextContains("Семейный")
            } finally { orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT) }
        } finally { shell("settings put system font_scale 1") }
    }

    @Test fun backClosesTheSheetBeforeTheDraftAndRecreationKeepsIt() {
        val steps = EditorBackTestSteps(
            compose, device, ::imeVisible, compose.activity.getString(R.string.editor_unsaved),
            "R5aEditorUiTest.backClosesTheSheetBeforeTheDraftAndRecreationKeepsIt",
        )
        steps.runWithFailureCapture {
            open()
            compose.onNodeWithTag("field_name").performTextInput("Черновик R5a")
            compose.onNodeWithTag("editor_choose_catalog").performClick()
            steps.await("catalog ready") { steps.hasTag("catalog_sheet") }
            compose.onNodeWithContentDescription("Назад").performClick()
            steps.await("catalog toolbar Back.after") { !steps.hasTag("catalog_sheet") }
            compose.onNodeWithTag("catalog_sheet").assertDoesNotExist()
            compose.onNodeWithText("Выйти без сохранения?").assertDoesNotExist()
            compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
            steps.dismissCalendar()
            compose.onNodeWithTag("editor_date_sheet").assertDoesNotExist()
            compose.onNodeWithText("Выйти без сохранения?").assertDoesNotExist()
            compose.onNodeWithContentDescription("Назад").performClick()
            steps.await("editor toolbar Back.after", steps::hasWarning)
            compose.onNodeWithText("Выйти без сохранения?").assertIsDisplayed()
            shot("unsaved")
            compose.onNodeWithText("Продолжить").performClick()
            steps.await("continue editing.after") { !steps.hasWarning() }
            compose.onNodeWithTag("field_name").assertTextContains("Черновик R5a")
            val draftDate = LocalDate.now().plusDays(4)
            compose.selectWheelDate("field_date", draftDate)
            compose.onNodeWithTag("editor_extra").performScrollTo().performClick()
            val anchorDay = compose.onNodeWithTag("field_anchorDay")
            anchorDay.performScrollTo().assertIsDisplayed().performTouchInput { click() }
            steps.await("anchor day keyboard ready", ::imeVisible)
            anchorDay.assertIsFocused().performTextInput("31")
            anchorDay.assertTextEquals("31")
            steps.record("anchor day entered before recreation")
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("field_name").assertTextContains("Черновик R5a")
            anchorDay.performScrollTo().assertTextEquals("31")
            compose.onNodeWithTag("field_date").performScrollTo().assertTextContains(draftDate.formatCalendarDate())
            compose.onNodeWithTag("field_date_day").assert(SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription, draftDate.dayOfMonth.toString()))
            steps.record("draft restored")
            saveAction().performTouchInput { doubleClick() }
            compose.onNodeWithTag("subscription_editor").assertExists()
            compose.onNodeWithTag("field_amount").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        }
    }

    @Test fun cancelledEditDoesNotReactivateTheSeries() {
        open()
        compose.onNodeWithTag("field_name").performTextInput("Отменённая R5a")
        compose.onNodeWithTag("field_amount").performTextInput("100")
        compose.selectWheelDate("field_date", LocalDate.now().plusDays(1))
        save()
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Отменённая R5a").performClick()
        compose.openDetailsManagement()
        compose.onNodeWithText("Отменить подписку").performClick()
        compose.onNodeWithText("Подтвердить отмену").performScrollToIfScrollable().assertIsDisplayed().performClick()
        compose.waitUntil(8_000) { compose.onAllNodesWithText("Отменена").fetchSemanticsNodes().isNotEmpty() }
        compose.openDetailsManagement()
        compose.onNodeWithTag("details_action_edit").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("frequency_month").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("frequency_month").assertIsNotEnabled()
        compose.onNodeWithTag("frequency_manual").assertIsNotEnabled()
        compose.onNodeWithTag("field_date").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("field_name").assertIsEnabled().performTextReplacement("Отменённая R5a имя")
        compose.onNodeWithTag("field_amount").assertIsEnabled()
        save()
        compose.waitUntil(8_000) { compose.onAllNodesWithText("Отменена").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Отменённая R5a имя").assertExists()
        compose.onNodeWithText("Отменена").assertIsDisplayed()
        compose.onNodeWithText("Активна").assertDoesNotExist()
    }

    @Test fun repeatedSaveCreatesOneCard() {
        open()
        compose.onNodeWithTag("field_name").performTextInput("Одна R5a")
        compose.onNodeWithTag("field_amount").performTextInput("100")
        saveAction().performTouchInput { doubleClick() }
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithText("Одна R5a").assertCountEquals(1)
    }

    @Test fun photoPickerSelectsSyntheticImageWhenAvailable() {
        val activity = compose.activity
        val resolver = activity.contentResolver
        val own = activity.packageName
        val fixture = SyntheticPickerImage()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let { File(it).apply { mkdirs() } }
        fun record(line: String) {
            runCatching { output?.let { File(it, "r5a-picker-selection.txt").appendText("$line\n") } }
        }
        fun captureIcon(bitmap: Bitmap, filename: String) {
            runCatching {
                output?.let { File(it, filename) }?.outputStream()?.use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }.onFailure { record("captureError=$filename ${it.javaClass.simpleName}") }
        }
        fun captureSemantics(phase: String) {
            if (output == null) return
            runCatching {
                File(output, "r5a-picker-$phase-semantics.txt").writeText(
                    compose.onAllNodes(isRoot(), useUnmergedTree = true).printToString(maxDepth = 30)
                )
            }.onFailure { record("semanticsError=$phase ${it.javaClass.simpleName}") }
        }
        fun captureHierarchy(picker: String, phase: String, confirmationBounds: Rect? = null) {
            if (output == null) return
            runCatching {
                File(output, "r5a-picker-$phase-hierarchy.txt").writeText(pickerHierarchy(picker, confirmationBounds))
            }.onFailure { record("hierarchyError=$phase ${it.javaClass.simpleName}") }
        }
        val uri = try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fixture.displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        } catch (error: Exception) {
            record("fixtureInsertError=${error.javaClass.simpleName}")
            assumeTrue("MediaStore insert is unavailable: ${error.javaClass.simpleName}", false)
            throw error
        }
        var pickerPackage: String? = null
        var fixtureRemoved = false
        try {
            checkNotNull(resolver.openOutputStream(uri)).use(fixture::writeTo)
            val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            assertEquals("Publish the synthetic image", 1, resolver.update(uri, publish, null, null))
            record("fixturePublished=true")
            open()
            compose.onNodeWithTag("editor_choose_catalog").performClick()
            val bounds = compose.onNodeWithTag("catalog_pick_image").assertIsDisplayed()
                .assertHasClickAction().fetchSemanticsNode().boundsInWindow
            assertTrue(device.click(bounds.center.x.roundToInt(), bounds.center.y.roundToInt()))
            val opened = waitForPackageChange(own)
            record("pickerOpened=$opened")
            assumeTrue("System Photo Picker did not open", opened)
            val picker = checkNotNull(device.currentPackageName)
            pickerPackage = picker
            record("pickerPackage=$picker")
            captureHierarchy(picker, "opened")
            fixture.pick(device, instrumentation.uiAutomation, picker, ::record)
            assertTrue("Photo picker did not return the selected image", finishPickerSelection(own, picker, ::record) { buttonBounds ->
                captureHierarchy(picker, "confirmation", buttonBounds)
            })
            record("returnedToEditor=true")
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("Убрать оформление").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Не удалось прочитать изображение. Выберите другой файл.").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Убрать оформление").assertIsDisplayed()
            val icon = compose.onNodeWithTag("editor_icon").assertIsDisplayed()
            compose.waitUntil("Editor shows the selected synthetic image", 8_000) {
                val bitmap = icon.captureToImage().asAndroidBitmap()
                try {
                    fixture.matches(bitmap).also { matches ->
                        if (matches) captureIcon(bitmap, "r5a-picker-verified-icon.png")
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            record("editorIconMatches=true")
            captureSemantics("editor")
            val name = "Синтетическое оформление"
            compose.onNodeWithTag("field_name").performScrollTo().performTextInput(name)
            compose.onNodeWithTag("field_amount").performScrollTo().performTextInput("399")
            compose.selectWheelDate("field_date", LocalDate.now().plusDays(3))
            save()
            compose.waitUntil(8_000) { compose.onAllNodesWithTag("subscription_editor").fetchSemanticsNodes().isEmpty() }
            compose.dismissFirstSaveNotificationExplanationIfPermissionDenied(activity)
            assertEquals("Remove only the test's source image", 1, resolver.delete(uri, null, null))
            fixtureRemoved = true
            compose.activityRule.scenario.recreate()
            compose.waitUntil(5_000) { compose.onNodeWithText(name).isDisplayed() }
            compose.onNodeWithText(name).performClick()
            val savedIcon = compose.onNodeWithTag("details_icon").assertIsDisplayed()
            compose.waitUntil("Saved private copy still matches after source removal", 8_000) {
                val bitmap = savedIcon.captureToImage().asAndroidBitmap()
                try {
                    fixture.matches(bitmap).also { matches ->
                        if (matches) captureIcon(bitmap, "r5a-picker-reopened-icon.png")
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            record("savedPrivateIconMatches=true")
            captureSemantics("reopened")
        } finally {
            val removed = fixtureRemoved || runCatching { resolver.delete(uri, null, null) == 1 }.getOrDefault(false)
            record("fixtureRemoved=$removed")
            if (pickerPackage != null && device.currentPackageName == pickerPackage) device.pressBack()
        }
    }

    private val pickerConfirmationLabel =
        Pattern.compile("(?:Добавить|Готово|Add|Done)(?:\\s*\\(1\\))?", Pattern.CASE_INSENSITIVE)

    private fun pickerHierarchy(picker: String, confirmationBounds: Rect?): String {
        val root = checkNotNull(instrumentation.uiAutomation.rootInActiveWindow)
        check(root.packageName?.toString() == picker) { "Photo Picker accessibility window is not active" }
        return buildString {
            appendLine("package=$picker")
            fun appendNode(node: AccessibilityNodeInfo, depth: Int) {
                if (node.packageName?.toString() != picker) return
                val bounds = Rect().also(node::getBoundsInScreen)
                repeat(depth) { append("  ") }
                append("${node.className} resource=${node.viewIdResourceName.orEmpty()} bounds=$bounds")
                append(" visible=${node.isVisibleToUser} enabled=${node.isEnabled} clickable=${node.isClickable}")
                // Only retain built-in confirmation labels. Media text and descriptions are private.
                if (!bounds.isEmpty && confirmationBounds?.contains(bounds) == true) {
                    node.text?.toString()?.takeIf { pickerConfirmationLabel.matcher(it).matches() }?.let {
                        append(" confirmation=$it")
                    }
                }
                appendLine()
                repeat(node.childCount) { index -> node.getChild(index)?.let { appendNode(it, depth + 1) } }
            }
            appendNode(root, 0)
        }
    }

    private fun finishPickerSelection(
        own: String,
        picker: String,
        record: (String) -> Unit,
        beforeConfirmation: (Rect) -> Unit,
    ): Boolean {
        val deadline = android.os.SystemClock.uptimeMillis() + 8_000
        val confirmation = By.pkg(picker).text(pickerConfirmationLabel)
        var confirmed = false
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            val current = device.currentPackageName
            if (current == own) return true
            if (current == picker && !confirmed) {
                val buttons = device.findObjects(confirmation).mapNotNull { label ->
                    generateSequence(label) { it.parent }.takeWhile { it.applicationPackage == picker }
                        .firstOrNull { it.isEnabled && it.isClickable }
                }.distinctBy { it.visibleBounds }
                buttons.singleOrNull()?.let {
                    val bounds = it.visibleBounds
                    beforeConfirmation(bounds)
                    record("confirmedInPicker=true bounds=$bounds")
                    it.click()
                    confirmed = true
                }
            }
            android.os.SystemClock.sleep(200)
        }
        record("returnTimedOut=true confirmationTapped=$confirmed")
        return false
    }

    private fun calendarDay(day: Int, months: List<String> = emptyList()) = SemanticsMatcher("calendar day $day") { node ->
        if (!node.config.contains(SemanticsActions.OnClick)) return@SemanticsMatcher false
        val label = buildString {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { append(it.text).append(' ') }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { append(it).append(' ') }
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { append(it) }
        }
        Regex("\\b$day\\b").containsMatchIn(label) &&
            (months.isEmpty() || months.any { name -> label.contains(name, ignoreCase = true) || name.length > 3 && label.contains(name.dropLast(1), ignoreCase = true) })
    }

    private fun waitForPackageChange(own: String): Boolean {
        val start = android.os.SystemClock.uptimeMillis()
        while (android.os.SystemClock.uptimeMillis() - start < 8_000) {
            if (device.currentPackageName != own) return true
            android.os.SystemClock.sleep(200)
        }
        return false
    }

    private fun open() {
        compose.onNodeWithText("Добавить подписку").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("field_name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Добавление подписки").assertIsDisplayed()
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
    }

    private fun saveAction() = compose.onNodeWithTag("editor_save").performScrollTo().assertIsDisplayed()

    private fun save() { saveAction().performClick() }

    private fun back() { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); compose.waitForIdle() }

    private fun imeVisible(): Boolean {
        var visible = false
        compose.activityRule.scenario.onActivity { activity ->
            activity.window.decorView.rootWindowInsets?.let {
                visible = WindowInsetsCompat.toWindowInsetsCompat(it, activity.window.decorView).isVisible(WindowInsetsCompat.Type.ime())
            }
        }
        return visible
    }

    private fun showIme() {
        compose.activityRule.scenario.onActivity { WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.ime()) }
        compose.waitUntil(5_000) { imeVisible() }
    }

    private fun editorAboveIme() {
        var imeTop = 0
        compose.activityRule.scenario.onActivity { activity ->
            val inset = WindowInsetsCompat.toWindowInsetsCompat(activity.window.decorView.rootWindowInsets!!, activity.window.decorView)
                .getInsets(WindowInsetsCompat.Type.ime()).bottom
            imeTop = activity.windowManager.currentWindowMetrics.bounds.height() - inset
        }
        val editor = compose.onNodeWithTag("subscription_editor").fetchSemanticsNode().boundsInWindow
        assertTrue("Editor must end above the IME: $editor vs $imeTop", editor.bottom <= imeTop + 1)
        val save = compose.onNodeWithTag("editor_save")
        if (save.isDisplayed()) assertTrue("Visible save is above the IME", save.fetchSemanticsNode().boundsInWindow.bottom <= imeTop + 1)
    }

    private fun orient(request: Int, expected: Int) {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = request }
        compose.waitUntil(10_000) {
            var matches = false
            compose.activityRule.scenario.onActivity { matches = it.resources.configuration.orientation == expected }
            matches
        }
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { parcel ->
            java.io.FileInputStream(parcel.fileDescriptor).bufferedReader().use { it.readText() }
        }
    }

    private fun assertFullyVisible(target: SemanticsNodeInteraction, label: String) {
        val node = target.assertIsDisplayed().fetchSemanticsNode()
        val visible = node.boundsInRoot
        assertTrue("$label is clipped: $visible, layout ${node.size}",
            visible.width >= node.size.width - 1 && visible.height >= node.size.height - 1)
    }

    private fun assertDialogAction(action: SemanticsNodeInteraction) {
        assertFullyVisible(action.assertHasClickAction(), "Dialog action")
        val touch = action.fetchSemanticsNode().touchBoundsInRoot
        val minTarget = 48 * compose.activity.resources.displayMetrics.density - 1
        assertTrue("Dialog action must have a 48 dp touch target: $touch", touch.width >= minTarget && touch.height >= minTarget)
    }

    private fun assertLargeDialogFont(title: SemanticsNodeInteraction) {
        val layouts = mutableListOf<TextLayoutResult>()
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("The native dialog uses the system font scale", 2f, layouts.single().layoutInput.density.fontScale, 0.05f)
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val file = File(checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")), "r5a-device-$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        assertTrue(file.length() > 0)
    }
}

/** Compose-only editor states. IsolatedMainActivity already owns its content. */
class R5aEditorStateUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun blockedAndFailedStatesKeepTheirActions() {
        val data = DetailsEditorPreviewData.editor
        val state = androidx.compose.runtime.mutableStateOf(data.copy(loadFailure = true, error = R.string.editor_load_error))
        var retries = 0
        var reloads = 0
        var saves = 0
        compose.setContent {
            TrackerTheme {
                EditorForm(state.value, { _, _ -> }, { saves++ }, { retries++ }, { reloads++ }, {}, {})
            }
        }
        compose.onNodeWithText("Не удалось загрузить подписку.").assertIsDisplayed()
        compose.onNodeWithText("Повторить загрузку").performClick()
        compose.runOnIdle { assertEquals(1, retries); state.value = data.copy(conflict = true, error = R.string.editor_conflict) }
        compose.onNodeWithText("Перезагрузить данные").performClick()
        compose.onNodeWithTag("editor_save").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, reloads); assertEquals(0, saves); state.value = data.copy(notFound = true) }
        compose.onNodeWithText("Подписка не найдена").assertIsDisplayed()
        compose.onNodeWithTag("editor_save").assertDoesNotExist()
        compose.runOnIdle { state.value = data.copy(saving = true) }
        compose.onNodeWithText("Сохраняем…").assertIsNotEnabled()
        compose.runOnIdle { state.value = data.copy(importingImage = true) }
        compose.onNodeWithTag("editor_save").assertIsNotEnabled()
        compose.onNodeWithTag("field_name").assertIsNotEnabled()
    }

    @Test fun hiddenAnchorErrorOpensWithoutAnotherTap() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                EditorDemo(DetailsEditorPreviewData.editor.copy(errors = mapOf("anchorDay" to R.string.editor_invalid)))
            }
        }
        compose.onNodeWithTag("field_anchorDay").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.onNodeWithTag("editor_save").performScrollTo().assertIsDisplayed()
    }

    @Test fun disabledAnimationsStillShowTheSheet() {
        compose.setContent {
            CompositionLocalProvider(LocalTrackerAnimations provides false) {
                TrackerTheme {
                    TrackerBottomSheet({}, Modifier.testTag("motion_sheet")) { Text("Лист без анимации") }
                }
            }
        }
        compose.onNodeWithTag("motion_sheet").assertIsDisplayed()
        compose.onNodeWithText("Лист без анимации").assertIsDisplayed()
    }
}
