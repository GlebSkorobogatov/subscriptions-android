package com.glebskorobogatov.subscriptiontracker.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.DragScope
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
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
    var awaitingRoute by remember { mutableStateOf<TrackerTab?>(null) }
    val tapDuration = trackerMotionDuration(animatedMillis = TrackerChrome.titleMotionMillis)
    val motion = tapDuration > 0
    val scope = rememberCoroutineScope()
    var selectionJob by remember { mutableStateOf<Job?>(null) }
    var selectionTarget by remember { mutableIntStateOf(route.ordinal) }
    var directTransition by remember { mutableStateOf<DirectTabTransition?>(null) }

    // Route changes from system Back, restored navigation or an external request are authoritative.
    LaunchedEffect(route) {
        // The NavHost can acknowledge a settled page after a new gesture or tap has started.
        val acknowledgement = route == awaitingRoute
        awaitingRoute = null
        val restoredBetweenPages = !pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f
        if (!acknowledgement && (pager.settledPage != route.ordinal || restoredBetweenPages)) {
            selectionJob?.cancel()
            directTransition = null
            pager.jumpTo(route.ordinal)
        }
        reconciledRoute = route
    }
    LaunchedEffect(pager) {
        // A cancelled animation can leave currentPage on the closest page at a nonzero offset.
        // Only a fully aligned, idle page becomes the route.
        snapshotFlow {
            tabs[pager.currentPage].takeIf {
                it != currentRoute && awaitingRoute == null && reconciledRoute == currentRoute &&
                    !pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) < 0.001f
            }
        }.filterNotNull().collect {
            awaitingRoute = it
            currentOnSettled(it)
        }
    }

    LaunchedEffect(motion) {
        if (!motion && selectionJob?.isActive == true) {
            selectionJob?.cancel()
            directTransition = null
            pager.jumpTo(selectionTarget)
        }
    }

    val visible = tabs[pager.currentPage]
    fun currentPagePosition() = pager.currentPage + pager.currentPageOffsetFraction
    fun selectTab(tab: TrackerTab) {
        if (selectionJob?.isActive == true && selectionTarget == tab.ordinal) return
        val previous = directTransition
        val source = previous?.currentTitle() ?: pager.currentPage
        val indicator = previous?.indicatorPosition() ?: currentPagePosition()
        selectionJob?.cancel()
        selectionTarget = tab.ordinal
        val direct = abs(tab.ordinal - pager.currentPage) > 1 || previous != null
        if (!motion || direct) {
            val transition = if (motion) DirectTabTransition(source, tab.ordinal, indicator) else null
            directTransition = transition
            selectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    pager.jumpTo(tab.ordinal)
                    transition?.progress?.animateTo(1f, tween(tapDuration))
                } finally {
                    if (directTransition === transition) directTransition = null
                }
            }
        } else {
            selectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                pager.animateScrollToPage(tab.ordinal, animationSpec = tween(tapDuration))
            }
        }
    }

    // Keep nested vertical deltas inside their page, even while the pager has a fractional offset.
    val isolatedPageScroll = remember { object : NestedScrollConnection {} }
    val dragState = remember(pager) { RootPagerDragState(pager) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fling = PagerDefaults.flingBehavior(
        state = pager,
        snapAnimationSpec = if (motion) spring(stiffness = TrackerMotion.pagerStiffness) else snap(),
    )
    fun selectNeighbor(offset: Int): Boolean {
        val next = tabs.getOrNull(pager.currentPage + offset) ?: return false
        selectTab(next)
        return true
    }
    TrackerRootChrome(
        selected = visible,
        onSelect = ::selectTab,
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
                // Scrollable inside Pager claims DOWN during its fling before the gesture has an
                // axis. Draggable waits for horizontal touch slop, including during settling.
                modifier = Modifier.fillMaxSize().testTag("root_pager")
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        reverseDirection = !rtl,
                        onDragStarted = {
                            selectionJob?.cancel()
                            directTransition = null
                        },
                        onDragStopped = { velocity -> pager.settleAfterDrag(fling, velocity) },
                    )
                    .semantics {
                        pageLeft { selectNeighbor(if (rtl) 1 else -1) }
                        pageRight { selectNeighbor(if (rtl) -1 else 1) }
                        scrollBy { x, _ -> x != 0f && selectNeighbor(if (x > 0f) 1 else -1) }
                        scrollToIndex { index -> tabs.getOrNull(index)?.let { selectTab(it); true } ?: false }
                    },
                userScrollEnabled = false,
                key = { tabs[it].name },
                pageNestedScrollConnection = isolatedPageScroll,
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

/** The native horizontal drag and Pager's native fling share the PagerState scroll lock. */
private class RootPagerDragState(private val pager: PagerState) : DraggableState {
    override suspend fun drag(dragPriority: MutatePriority, block: suspend DragScope.() -> Unit) {
        pager.scroll(dragPriority) {
            val scroll = this
            block(object : DragScope {
                override fun dragBy(pixels: Float) { scroll.scrollBy(pixels) }
            })
        }
    }

    override fun dispatchRawDelta(delta: Float) { pager.dispatchRawDelta(delta) }
}

private suspend fun PagerState.jumpTo(page: Int) {
    scroll(MutatePriority.PreventUserInput) { updateCurrentPage(page) }
}

private suspend fun PagerState.settleAfterDrag(fling: TargetedFlingBehavior, velocity: Float) {
    scroll {
        val scroll = this
        with(fling) {
            scroll.performFling(velocity) { remaining ->
                val stride = layoutInfo.pageSize + layoutInfo.pageSpacing
                if (stride > 0) {
                    val displacement = (remaining / stride + currentPageOffsetFraction).roundToInt()
                    scroll.updateTargetPage(currentPage + displacement)
                }
            }
        }
        if (abs(currentPageOffsetFraction) < 0.001f && currentPageOffsetFraction != 0f) {
            updateCurrentPage(currentPage)
        }
    }
}
