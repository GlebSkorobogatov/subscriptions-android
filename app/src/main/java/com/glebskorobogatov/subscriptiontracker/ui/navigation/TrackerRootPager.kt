package com.glebskorobogatov.subscriptiontracker.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.glebskorobogatov.subscriptiontracker.ui.design.LocalRootPanels
import com.glebskorobogatov.subscriptiontracker.ui.design.RootTitlePosition
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerChrome
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerMotion
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerRootChrome
import com.glebskorobogatov.subscriptiontracker.ui.design.TrackerTab
import com.glebskorobogatov.subscriptiontracker.ui.design.WithoutVerticalSafeBringIntoView
import com.glebskorobogatov.subscriptiontracker.ui.design.rememberRootPanels
import com.glebskorobogatov.subscriptiontracker.ui.design.rememberRootScrollConnection
import com.glebskorobogatov.subscriptiontracker.ui.design.rootTitlePosition
import com.glebskorobogatov.subscriptiontracker.ui.design.trackerMotionDuration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private class DirectTabTransition(val from: Int, val to: Int, val indicatorStart: Float) {
    val progress = Animatable(0f)
    fun indicatorPosition() = lerp(indicatorStart, to.toFloat(), progress.value)
    fun titlePosition() = RootTitlePosition(from, to, progress.value)
    fun currentTitle() = if (progress.value < 0.5f) from else to
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackerRootPager(
    route: TrackerTab,
    onSettled: (TrackerTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    saveFeedback: String? = null,
    onFeedbackDismiss: () -> Unit = {},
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
    val tapDuration = trackerMotionDuration(animatedMillis = TrackerChrome.titleMotionMillis)
    val motion = tapDuration > 0
    val scope = rememberCoroutineScope()
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    var selectionJob by remember { mutableStateOf<Job?>(null) }
    var directTransition by remember { mutableStateOf<DirectTabTransition?>(null) }

    // Route changes from system Back, restored navigation or an external request are authoritative.
    LaunchedEffect(route) {
        val restoredBetweenPages = !pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f
        if (pager.settledPage != route.ordinal || restoredBetweenPages) {
            selectionJob?.cancel()
            directTransition = null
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

    LaunchedEffect(dragging) {
        if (dragging && directTransition != null) {
            selectionJob?.cancel()
            directTransition = null
        }
    }
    LaunchedEffect(motion) {
        if (!motion && selectionJob?.isActive == true) {
            val destination = directTransition?.to ?: pager.targetPage
            selectionJob?.cancel()
            directTransition = null
            pager.scrollToPage(destination)
        }
    }

    val visible = tabs[pager.currentPage]
    fun currentPagePosition() = pager.currentPage + pager.currentPageOffsetFraction
    // The default pager pre-scroll connection can consume the orthogonal axis while a page
    // is partially offset. Each page keeps its vertical deltas, the Pager owns horizontal drags.
    val isolatedPageScroll = remember { object : NestedScrollConnection {} }
    TrackerRootChrome(
        selected = visible,
        onSelect = choose@{ tab ->
            val previous = directTransition
            if (previous?.to == tab.ordinal || (selectionJob?.isActive == true && pager.targetPage == tab.ordinal
                    && previous == null)) return@choose
            val source = previous?.currentTitle() ?: pager.currentPage
            val indicator = previous?.indicatorPosition() ?: currentPagePosition()
            selectionJob?.cancel()
            if (!motion) {
                selectionJob = null
                directTransition = null
                pager.requestScrollToPage(tab.ordinal)
                onSettled(tab)
            } else if (abs(tab.ordinal - pager.currentPage) > 1 || previous != null) {
                // AndroidX only pre-jumps for distances of at least three pages. In this
                // three-tab pager, snap straight to the destination and animate its arrival.
                val transition = DirectTabTransition(source, tab.ordinal, indicator)
                directTransition = transition
                pager.requestScrollToPage(tab.ordinal)
                selectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        transition.progress.animateTo(1f, tween(tapDuration))
                    } finally {
                        if (directTransition === transition) directTransition = null
                    }
                }
            } else {
                selectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    pager.animateScrollToPage(tab.ordinal, animationSpec = tween(tapDuration))
                }
            }
        },
        onAdd = onAdd,
        modifier = modifier,
        panelController = panels[visible.ordinal],
        pagePosition = { directTransition?.indicatorPosition() ?: currentPagePosition() },
        titlePosition = { directTransition?.titlePosition() ?: rootTitlePosition(currentPagePosition()) },
        saveFeedback = saveFeedback,
        onFeedbackDismiss = onFeedbackDismiss,
    ) {
        val verticalSpec = LocalBringIntoViewSpec.current
        WithoutVerticalSafeBringIntoView {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().testTag("root_pager"),
                key = { tabs[it].name },
                pageNestedScrollConnection = isolatedPageScroll,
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
                        val transition = directTransition?.takeIf { it.to == index }
                        val arrival = if (transition == null) Modifier else Modifier.graphicsLayer {
                            val distance = (1f - transition.progress.value)
                            translationX = (transition.to - transition.from).sign * 24.dp.toPx() * distance
                            alpha = 1f - 0.18f * distance
                        }
                        Box(
                            Modifier.fillMaxSize().nestedScroll(scroll).testTag("root_page_${tab.tag}"),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(Modifier.widthIn(max = TrackerChrome.contentMaxWidth).fillMaxSize().then(arrival)) {
                                page(tab)
                            }
                        }
                    }
                }
            }
        }
    }
}
