package com.glebskorobogatov.subscriptiontracker.ui.navigation

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import com.glebskorobogatov.subscriptiontracker.ui.design.LocalRootPanels
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerMotion
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerRootChrome
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTab
import com.glebskorobogatov.subscriptiontracker.ui.design.WithoutVerticalSafeBringIntoView
import com.glebskorobogatov.subscriptiontracker.ui.design.rememberRootPanels
import com.glebskorobogatov.subscriptiontracker.ui.design.rememberRootScrollConnection
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackerRootPager(
    route: TrackerTab,
    onSettled: (TrackerTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    saveFeedback: String? = null,
    page: @Composable (TrackerTab) -> Unit,
) {
    val tabs = TrackerTab.entries
    val pager = rememberPagerState(initialPage = route.ordinal) { tabs.size }
    // Lazy Pager may drop offscreen page state when its enclosing Android state is saved.
    val pageStates = rememberSaveableStateHolder()
    val panels = tabs.map { tab -> key(tab) { rememberRootPanels(tab) } }
    val currentOnSettled by rememberUpdatedState(onSettled)
    val currentRoute by rememberUpdatedState(route)
    var reconciledRoute by remember { mutableStateOf<TrackerTab?>(null) }
    val motion = trackerMotionDuration() > 0
    val scope = rememberCoroutineScope()
    var selectionJob by remember { mutableStateOf<Job?>(null) }

    // Route changes from system Back, restored navigation or an external request are authoritative.
    LaunchedEffect(route) {
        val restoredBetweenPages = !pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f
        if (pager.settledPage != route.ordinal || restoredBetweenPages) {
            selectionJob?.cancel()
            pager.scrollToPage(route.ordinal)
        }
        reconciledRoute = route
    }
    LaunchedEffect(pager) {
        // A cancelled animation can leave currentPage on the closest page at a nonzero offset.
        // Only a fully aligned, idle page becomes the route.
        snapshotFlow {
            pager.currentPage.takeIf {
                reconciledRoute == currentRoute && !pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) < 0.001f
            }
        }.filterNotNull().distinctUntilChanged().collect { currentOnSettled(tabs[it]) }
    }

    val visible = tabs[pager.currentPage]
    // A child's horizontal nested scroll must not move this Pager, even at the chart edges.
    // The Pager still owns horizontal drags initiated on the rest of the page.
    val preserveChildScroll = remember { object : NestedScrollConnection {} }
    TrackerRootChrome(
        selected = visible,
        onSelect = { tab ->
            selectionJob?.cancel()
            if (motion) {
                selectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    pager.animateScrollToPage(tab.ordinal, animationSpec = spring(stiffness = TrackerMotion.pagerStiffness))
                }
            } else {
                // A reduced-motion tap moves both the Pager and the real route in the same event.
                selectionJob = null
                pager.requestScrollToPage(tab.ordinal)
                onSettled(tab)
            }
        },
        onAdd = onAdd,
        modifier = modifier,
        panelController = panels[visible.ordinal],
        pagePosition = { pager.currentPage + pager.currentPageOffsetFraction },
        saveFeedback = saveFeedback,
    ) {
        val verticalSpec = LocalBringIntoViewSpec.current
        WithoutVerticalSafeBringIntoView {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().testTag("root_pager"),
                key = { tabs[it].name },
                pageNestedScrollConnection = preserveChildScroll,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    snapAnimationSpec = if (motion) spring(stiffness = TrackerMotion.pagerStiffness) else snap(),
                ),
            ) { index ->
                val tab = tabs[index]
                val controller = panels[index]
                val scroll = rememberRootScrollConnection(controller, motion)
                pageStates.SaveableStateProvider(tab.name) {
                    CompositionLocalProvider(
                        LocalRootPanels provides controller,
                        LocalBringIntoViewSpec provides verticalSpec,
                    ) {
                        Box(Modifier.fillMaxSize().nestedScroll(scroll).testTag("root_page_${tab.tag}")) {
                            page(tab)
                        }
                    }
                }
            }
        }
    }
}
