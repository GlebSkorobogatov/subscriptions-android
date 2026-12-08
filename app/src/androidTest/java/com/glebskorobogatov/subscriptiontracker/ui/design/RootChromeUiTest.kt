package com.glebskorobogatov.subscriptiontracker.ui.design

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.glebskorobogatov.subscriptiontracker.data.settings.Theme
import com.glebskorobogatov.subscriptiontracker.ui.finance.revealForecastTouchTarget
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Real layout/gestures/pixels when run on Android; entirely synthetic, no dataset. */
class RootChromeUiTest {
    @get:Rule val compose = createComposeRule()
    private val rows = (1L..40L).map { SubscriptionsPreviewData.video.copy(id = UUID(0,it),name = "Учебная строка $it") }
    private fun state() = SubscriptionsPreviewData.content(rows,emptyList())

    @Test fun narrowChromeKeepsItsTitleAndAddActionAtTheLargestFontSize() {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 2f)
            CompositionLocalProvider(LocalDensity provides density) {
                TrackerTheme(Theme.DARK) {
                    Box(Modifier.width(220.dp).fillMaxHeight()) {
                        TrackerRootChrome(TrackerTab.Subscriptions, {}, {}, animationsEnabled = false) {}
                    }
                }
            }
        }
        val title = compose.onNodeWithText("Подписки").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val add = compose.onNodeWithTag("root_action").assertHasClickAction().assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue("The whole heading and the add action must have distinct bounds", title.right <= add.left)
        TrackerTab.entries.forEach {
            compose.onNodeWithTag(it.tag).assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp)
        }
    }

    @Test fun disabledAnimationsAndZeroScaleHideOnTheNextFrameWhileEnabledMotionStaysVisible() {
        val saved = shell("settings get global animator_duration_scale")
        try {
            shell("settings put global animator_duration_scale 1")
            verifyMotion()
        } finally {
            if (saved == "null") shell("settings delete global animator_duration_scale")
            else shell("settings put global animator_duration_scale $saved")
        }
    }

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }
    }

    private fun verifyMotion() {
        compose.mainClock.autoAdvance = false
        var animations by mutableStateOf(false)
        var forced by mutableStateOf<Boolean?>(null)
        val resolvedDuration = AtomicInteger(-1)
        compose.setContent {
            TrackerTheme(Theme.DARK) {
                ProvideTrackerMotion(animations) {
                    val duration = trackerMotionDuration()
                    SideEffect { resolvedDuration.set(duration) }
                    TrackerRootChrome(TrackerTab.Subscriptions, {}, {}, visibleOverride = forced) {
                        SubscriptionsScreen(state(), {}, {}, {})
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("subscriptions_screen").performTouchInput {
            swipe(Offset(centerX,height*0.7f),Offset(centerX,height*0.25f),1000)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("bottom_navigation").assertIsNotDisplayed()
        compose.onNodeWithTag("root_header").assertIsNotDisplayed()
        compose.onNodeWithTag("subscriptions_screen").performTouchInput {
            swipe(Offset(centerX,height*0.3f),Offset(centerX,height*0.55f),1000)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        // A swipe advances the test clock by its own duration, so it cannot measure a 220 ms tween.
        // The hide clears semantics at once; pixels stay until the tween ends.
        compose.runOnUiThread { animations = true; forced = true }
        compose.mainClock.advanceTimeByFrame()
        val bounds = compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot
        val before = meanIn(bounds)
        compose.runOnUiThread { forced = false }
        compose.mainClock.advanceTimeBy(32)
        val mid = meanIn(bounds)
        compose.mainClock.advanceTimeBy(220)
        val late = meanIn(bounds)
        assertTrue("Island still drawn at 32 ms: before=$before mid=$mid late=$late",kotlin.math.abs(mid-before) < kotlin.math.abs(late-before))
        assertTrue("Island gone after 220 ms: before=$before late=$late",kotlin.math.abs(late-before) > 0.02f)

        // The global setting arrives through a ContentObserver on the main thread. Measure
        // the first frame from the override change after that observer has updated Compose.
        compose.mainClock.autoAdvance = true
        shell("settings put global animator_duration_scale 0")
        compose.waitUntil(5_000) { resolvedDuration.get() == 0 }
        compose.runOnIdle { forced = true }
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { forced = false }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("bottom_navigation").assertDoesNotExist()
    }
    private fun meanIn(bounds: androidx.compose.ui.geometry.Rect): Float {
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val x0 = bounds.left.toInt().coerceIn(0,pixels.width-1)
        val x1 = (bounds.right.toInt()-1).coerceIn(0,pixels.width-1)
        val y0 = bounds.top.toInt().coerceIn(0,pixels.height-1)
        val y1 = (bounds.bottom.toInt()-1).coerceIn(0,pixels.height-1)
        var sum = 0.0
        var count = 0
        for(y in y0..y1 step 2) for(x in x0..x1 step 2) {
            val color = pixels[x,y]
            sum += (color.red+color.green+color.blue)/3.0
            count++
        }
        return if(count == 0) 0f else (sum/count).toFloat()
    }
    @Test fun realVerticalGesturesHideAndReverseRestoresBothPanels() {
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{},animationsEnabled = false) {
            SubscriptionsScreen(state(),{},{},{})
        } } }
        compose.onNodeWithTag("subscriptions_screen").performTouchInput {
            swipe(Offset(centerX,height*0.7f),Offset(centerX,height*0.25f),1000)
        }
        compose.onNodeWithTag("bottom_navigation").assertIsNotDisplayed()
        compose.onNodeWithTag("root_header").assertIsNotDisplayed()
        compose.onNodeWithTag("subscriptions_screen").performTouchInput {
            swipe(Offset(centerX,height*0.3f),Offset(centerX,height*0.5f),1000)
        }
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        compose.onNodeWithTag("root_header").assertIsDisplayed()
    }
    @Test fun showHideDoesNotChangeListPositionOrReservedPadding() {
        var shown by mutableStateOf(true)
        lateinit var list: LazyListState
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{},animationsEnabled = false,visibleOverride = shown) {
            list = rememberLazyListState()
            SubscriptionsScreen(state(),{},{},{},list)
        } } }
        compose.onNodeWithTag("subscriptions_screen").performScrollToIndex(12)
        var position = 0 to 0
        compose.runOnIdle { position = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset; shown = false }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(position,list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset); shown = true }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(position,list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset) }
    }
    @Test fun firstAndLastRowsStayAccessibleAboveOverlaysAndIconsRemainFiftyFourDp() {
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{}) { SubscriptionsScreen(state(),{},{},{}) } } }
        val first = compose.onNodeWithTag("subscription_${rows.first().id}").fetchSemanticsNode().boundsInRoot
        val header = compose.onNodeWithTag("root_header").fetchSemanticsNode().boundsInRoot
        assertTrue(first.top >= header.bottom)
        compose.onNodeWithTag("subscription_icon_${rows.first().id}",useUnmergedTree = true).assertWidthIsEqualTo(54.dp).assertHeightIsEqualTo(54.dp)
        compose.onNodeWithTag("subscriptions_screen").performScrollToIndex(rows.lastIndex)
        val last = compose.onNodeWithTag("subscription_${rows.last().id}").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val island = compose.onNodeWithTag("bottom_navigation").fetchSemanticsNode().boundsInRoot
        assertTrue(last.bottom <= island.top)
    }
    @Test fun rowPlacesPriceRightOfNameAndProgressAcrossTheCardContent() {
        val row = rows.first()
        compose.setContent { TrackerTheme { Box(Modifier.requiredWidth(390.dp)) { SubscriptionsScreen(SubscriptionsPreviewData.content(listOf(row),emptyList()),{},{},{}) } } }
        val name = compose.onNodeWithTag("subscription_name_${row.id}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val price = compose.onNodeWithTag("subscription_price_${row.id}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val logo = compose.onNodeWithTag("subscription_icon_${row.id}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val date = compose.onNodeWithTag("subscription_date_${row.id}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val progress = compose.onNodeWithTag("subscription_progress_track_${row.id}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(price.left >= name.right)
        assertEquals(logo.left, progress.left, 1f)
        assertEquals(price.right, progress.right, 1f)
        assertTrue(progress.top >= maxOf(logo.bottom, date.bottom, price.bottom))
    }
    @Test fun emptyAndShortScreensKeepPanelsVisible() {
        var state by mutableStateOf<SubscriptionsUiState>(SubscriptionsUiState.Empty())
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{},animationsEnabled = false) { SubscriptionsScreen(state,{},{},{}) } } }
        compose.onNodeWithTag("subscriptions_screen").performTouchInput { swipeUp() }
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        compose.onNodeWithTag("root_header").assertIsDisplayed()
        compose.runOnIdle { state = SubscriptionsPreviewData.content(listOf(rows.first()),emptyList()) }
        compose.onNodeWithTag("subscriptions_screen").performTouchInput { swipeUp() }
        compose.onNodeWithTag("bottom_navigation").assertIsDisplayed()
    }
    @Test fun horizontalAndProgrammaticScrollDoNotHideRootChrome() {
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Finance,{},{},animationsEnabled = false) {
            com.glebskorobogatov.subscriptiontracker.ui.finance.FinancePane(com.glebskorobogatov.subscriptiontracker.ui.preview.FinancePreviewData.chartState())
        } } }
        val navigation = compose.onNodeWithTag("bottom_navigation")
        val header = compose.onNodeWithTag("root_header")
        val initialNavigation = navigation.fetchSemanticsNode().boundsInWindow
        val initialHeader = header.fetchSemanticsNode().boundsInWindow
        compose.onNodeWithTag("finance_screen").performScrollToNode(hasTestTag("finance_month_chart"))
        assertEquals(initialNavigation, navigation.assertIsDisplayed().fetchSemanticsNode().boundsInWindow)
        assertEquals(initialHeader, header.assertIsDisplayed().fetchSemanticsNode().boundsInWindow)
        val chart = compose.revealForecastTouchTarget("finance_month_chart")
        assertFalse(SemanticsProperties.HorizontalScrollAxisRange in chart.fetchSemanticsNode().config)
        chart.performTouchInput { swipeLeft() }
        assertEquals(initialNavigation, navigation.assertIsDisplayed().fetchSemanticsNode().boundsInWindow)
        assertEquals(initialHeader, header.assertIsDisplayed().fetchSemanticsNode().boundsInWindow)
    }
    @Test fun islandBackgroundSelectionAndIconsAreOpaque() {
        compose.setContent { TrackerTheme(Theme.LIGHT) { Box(Modifier.fillMaxSize().background(Color.Black)) {
            TrackerBottomNavigation(TrackerTab.Subscriptions,{},windowInsets = WindowInsets(0,0,0,0))
        } } }
        val bitmap = compose.onNodeWithTag("bottom_navigation").captureToImage()
        val pixels = bitmap.toPixelMap()
        assertEquals(LightTrackerColors.surfaceRaised.toArgb(), pixels[bitmap.width / 2, bitmap.height / 6].toArgb())
        val selected = compose.onNodeWithTag("tab_subscriptions").captureToImage().toPixelMap()
        assertEquals(LightTrackerColors.selectedTabBg.toArgb(), selected[selected.width / 2, selected.height / 8].toArgb())
        assertTrue((0 until selected.width).any { x -> (0 until selected.height).any { y ->
            selected[x, y].toArgb() == LightTrackerColors.textPrimary.toArgb()
        } })
    }
    @Test fun floatingWrapperDoesNotInterceptTouchesOutsideTheCompactIsland() {
        var clicks = 0
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{}) {
            Box(Modifier.fillMaxSize()) {
                TrackerIconButton(Icons.Outlined.Close,"Фоновое действие",{ clicks++ },Modifier.align(androidx.compose.ui.Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(bottom = 12.dp).testTag("background_action"))
            }
        } } }
        compose.onNodeWithTag("background_action").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1,clicks) }
    }
    @Test fun unplacedHiddenPanelsDoNotInterceptFormerIslandArea() {
        var clicks = 0
        compose.setContent { TrackerTheme { TrackerRootChrome(TrackerTab.Subscriptions,{},{},animationsEnabled = false,visibleOverride = false) {
            Box(Modifier.fillMaxSize()) {
                TrackerIconButton(Icons.Outlined.Close,"Фоновое действие",{ clicks++ },Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(bottom = 12.dp).testTag("background_action"))
            }
        } } }
        compose.onNodeWithTag("bottom_navigation").assertIsNotDisplayed()
        compose.onNodeWithTag("background_action").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1,clicks) }
    }
}
