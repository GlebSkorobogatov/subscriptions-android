package com.glebskorobogatov.subscriptiontracker.ui.review

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.catalog.OfflineIconCatalog
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTheme
import com.glebskorobogatov.subscriptiontracker.ui.editor.EditorState
import com.glebskorobogatov.subscriptiontracker.ui.editor.EditorUnsavedDialog
import com.glebskorobogatov.subscriptiontracker.ui.preview.DetailsEditorPreviewData
import com.glebskorobogatov.subscriptiontracker.ui.preview.EditorDemo
import java.time.LocalDate
import kotlin.math.min
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Emulator pixels of the editor redesign. Fixtures are synthetic and are not committed. */
class R5aGalleryUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun captureEditorStates() {
        compose.activityRule.scenario.onActivity { activity ->
            activity.enableEdgeToEdge()
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        data class Frame(val variant: String, val theme: Theme, val width: Int, val height: Int, val font: Float,
            val night: Boolean, val editing: Boolean, val state: EditorState, val action: String = "")
        val filled = DetailsEditorPreviewData.editor
        val empty = EditorState(loading = false, today = filled.today, fields = mapOf(
            "name" to "", "label" to "", "amount" to "", "unit" to "MONTH", "count" to "1", "date" to "2027-04-01"))
        val custom = filled.copy(fields = filled.fields + mapOf("unit" to "MONTH", "count" to "6"))
        val invalid = filled.copy(fields = filled.fields + ("amount" to "нет"), errors = mapOf("amount" to R.string.editor_invalid))
        val december = filled.copy(today = LocalDate.of(2026, 12, 28), fields = filled.fields +
            mapOf("unit" to "WEEK", "count" to "1", "date" to "2026-12-29"))
        val january = december.copy(fields = december.fields + ("date" to "2027-01-04"))
        val month = filled.copy(today = LocalDate.of(2028, 1, 31), fields = filled.fields + ("date" to "2028-02-29"))
        val custom30 = month.copy(fields = month.fields + mapOf("unit" to "DAY", "count" to "30", "date" to "2028-03-01"))
        val manual = month.copy(fields = month.fields + mapOf("manual" to "true", "date" to "2029-03-09"))
        val frames = listOf(
            Frame("create-empty", Theme.LIGHT, 390, 844, 1f, false, false, empty),
            Frame("create-filled", Theme.LIGHT, 390, 844, 1f, false, false, filled),
            Frame("edit", Theme.LIGHT, 390, 844, 1f, false, true, filled),
            Frame("dark", Theme.DARK, 390, 844, 1f, true, true, filled),
            Frame("custom", Theme.LIGHT, 390, 844, 1f, false, true, custom),
            Frame("extra", Theme.LIGHT, 390, 844, 1f, false, true, filled, action = "extra"),
            Frame("create-date-wheels", Theme.LIGHT, 390, 844, 1f, false, false, empty, action = "wheels"),
            Frame("edit-date-wheels", Theme.LIGHT, 390, 844, 1f, false, true, filled, action = "wheels"),
            Frame("date-wheels-dark", Theme.DARK, 390, 844, 1f, true, true, filled, action = "wheels"),
            Frame("date-wheels-font-2", Theme.LIGHT, 320, 720, 2f, false, true, filled, action = "wheels"),
            Frame("r3-week-december", Theme.LIGHT, 390, 844, 1f, false, true, december, action = "wheels"),
            Frame("r3-week-january", Theme.LIGHT, 390, 844, 1f, false, true, january, action = "wheels"),
            Frame("r3-month-leap", Theme.LIGHT, 390, 844, 1f, false, true, month, action = "wheels"),
            Frame("r3-custom-days", Theme.LIGHT, 390, 844, 1f, false, true, custom30, action = "wheels"),
            Frame("r3-manual-date", Theme.DARK, 390, 844, 1f, true, true, manual, action = "wheels"),
            Frame("calendar", Theme.LIGHT, 390, 844, 1f, false, true, filled, action = "calendar"),
            Frame("catalog", Theme.DARK, 390, 844, 1f, true, true, filled, action = "catalog"),
            Frame("validation", Theme.LIGHT, 390, 844, 1f, false, true, invalid),
            Frame("unsaved", Theme.LIGHT, 390, 844, 1f, false, true, filled, action = "unsaved"),
            Frame("unsaved-dark-font-2", Theme.DARK, 320, 720, 2f, true, true, filled, action = "unsaved"),
            Frame("font-2", Theme.LIGHT, 320, 720, 2f, false, true, filled),
            Frame("landscape", Theme.DARK, 844, 390, 1f, true, true, custom),
            Frame("narrow", Theme.LIGHT, 320, 720, 1.5f, false, true, filled),
        )
        val current = mutableStateOf(frames.first())
        var density = 1f
        compose.setContent {
            val frame = current.value
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val original = LocalDensity.current
                val scaled = min(with(original) { maxWidth.toPx() } / frame.width, with(original) { maxHeight.toPx() } / frame.height)
                val configuration = Configuration(LocalConfiguration.current).apply {
                    fontScale = frame.font
                    screenWidthDp = frame.width
                    screenHeightDp = frame.height
                    orientation = if (frame.width > frame.height) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        if (frame.night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
                SideEffect { density = scaled }
                CompositionLocalProvider(LocalDensity provides Density(scaled, frame.font), LocalConfiguration provides configuration) {
                    Box(Modifier.requiredSize(frame.width.dp, frame.height.dp).testTag("ui06_viewport")) {
                        key(frame.variant) {
                            val editor = remember { mutableStateOf(frame.state) }
                            EditorDemo(editor.value, frame.theme, editing = frame.editing,
                                onChange = { key, value -> editor.value = editor.value.copy(fields = editor.value.fields + (key to value)) })
                            if (frame.action == "unsaved") TrackerTheme(frame.theme) {
                                EditorUnsavedDialog(onDiscard = {}, onContinue = {})
                            }
                        }
                    }
                }
            }
        }
        val artifacts = ReviewArtifacts("r5a-editor")
        for (frame in frames) {
            compose.runOnIdle { current.value = frame }
            compose.waitForIdle()
            when (frame.action) {
                "wheels" -> {
                    compose.onNodeWithTag("field_date_month").performScrollTo().assertIsDisplayed()
                    if (frame.font == 1f) {
                        compose.onNodeWithTag("field_date_day").assertIsDisplayed()
                        compose.onNodeWithTag("field_date_year").assertIsDisplayed()
                    }
                }
                "extra" -> compose.onNodeWithTag("editor_extra").performScrollTo().performClick()
                "calendar" -> compose.onNodeWithTag("date_picker_date").performScrollTo().performClick()
                "catalog" -> compose.onNodeWithTag("editor_choose_catalog").performClick()
            }
            compose.waitForIdle()
            when (frame.variant) {
                "create-empty" -> {
                    val title = compose.onNodeWithText("Добавление подписки")
                    compose.waitUntil(5_000) { title.isDisplayed() }
                    title.assertIsDisplayed()
                }
                "custom", "landscape" -> {
                    compose.onNodeWithTag("frequency_custom").performScrollTo().assertIsSelected()
                    compose.onNodeWithTag("field_count").performScrollTo().assertTextContains("6")
                }
                "extra" -> compose.onNodeWithTag("field_anchorDay").performScrollTo().assertTextContains("31")
                "calendar" -> compose.onNodeWithTag("editor_date_confirm").assertIsDisplayed()
                "catalog" -> {
                    OfflineIconCatalog.entries.forEach { entry ->
                        compose.onNodeWithTag("catalog_${entry.id}").performScrollTo().assertIsDisplayed()
                    }
                    compose.onNodeWithTag("catalog_pick_image").assertIsDisplayed()
                }
                "validation" -> compose.onNodeWithTag("field_amount").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
                "unsaved", "unsaved-dark-font-2" -> {
                    compose.onNodeWithText("Есть несохранённые изменения").assertIsDisplayed()
                    compose.onNodeWithText("Введённые изменения ещё не сохранены").assertIsDisplayed()
                    compose.onNodeWithText("Продолжить редактирование").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                    compose.onNodeWithText("Выйти без сохранения").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                }
                "font-2" -> compose.onNodeWithTag("editor_save").performScrollTo().assertIsDisplayed()
            }
            if (frame.action != "calendar" && frame.action != "catalog" && frame.action != "unsaved")
                compose.onNodeWithTag("editor_icon").assertExists()
            compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            artifacts.capture(compose, ReviewScene.EditorEdit, frame.theme.name.lowercase(), frame.font, density, frame.variant)
            if (frame.action == "catalog") compose.onNodeWithText("Закрыть каталог").performClick()
            if (frame.action == "calendar") compose.onNodeWithTag("editor_date_confirm").performClick()
        }
        artifacts.finish()
    }
}
