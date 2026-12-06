package com.glebskorobogatov.subscriptiontracker.ui.design

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import com.glebskorobogatov.subscriptiontracker.R
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

/** Drag distance directly controls exposure. Reduced motion uses a discrete gesture threshold. */
internal class RootScrollPolicy(initialExposure: Float = 1f) {
    var exposure = initialExposure.coerceIn(0f, 1f)
        private set
    val hidden get() = exposure <= 0f
    private var scrollable = false
    private var top = true
    private var pinned = false
    private var emptyGestures = false
    private var travel = 0f

    fun viewport(canScroll: Boolean, atTop: Boolean, keepVisible: Boolean = false, allowEmptyGestures: Boolean = false) {
        scrollable = canScroll
        top = atTop
        pinned = keepVisible
        emptyGestures = allowEmptyGestures
        if (pinned || !emptyGestures && (!canScroll || atTop)) {
            exposure = 1f
            travel = 0f
        }
    }

    fun scroll(x: Float, y: Float, animated: Boolean = false) {
        if (pinned || !emptyGestures && (!scrollable || top) || !x.isFinite() || !y.isFinite()) return
        if (abs(x) >= abs(y)) return
        if (animated) {
            exposure = (exposure + y / TrackerChrome.dragDistanceDp).coerceIn(0f, 1f)
            if (exposure < 0.001f) exposure = 0f
            if (exposure > 0.999f) exposure = 1f
            return
        }
        if (travel * y < 0f) travel = 0f
        travel += y
        if (abs(travel) >= TrackerChrome.reducedMotionThresholdDp) {
            exposure = if (travel < 0f) 0f else 1f
            travel = 0f
        }
    }

    fun stop() { travel = 0f }
}

internal data class RootViewport(
    val scrollable: Boolean,
    val top: Boolean,
    val scrolling: Boolean = false,
    val measured: Boolean = true,
    val dragging: Boolean = false,
    val allowEmptyGestures: Boolean = false,
)

internal class RootPanelController(val tab: TrackerTab, exposure: Float = 1f) {
    private val policy = RootScrollPolicy(exposure)
    var exposure by mutableFloatStateOf(exposure)
        private set
    var scrolling by mutableStateOf(false)
        private set
    var scrolledPastTop by mutableStateOf(false)
        private set
    val hidden get() = exposure <= 0f
    var readViewport: (() -> RootViewport)? = null
    var keepVisible = false

    fun refresh() {
        val viewport = readViewport?.invoke() ?: return
        if (!viewport.measured) return
        policy.viewport(viewport.scrollable, viewport.top, keepVisible, viewport.allowEmptyGestures)
        exposure = policy.exposure
        scrolling = viewport.scrolling
        scrolledPastTop = !viewport.top
    }

    fun scroll(x: Float, consumedY: Float, availableY: Float, animated: Boolean) {
        val viewport = readViewport?.invoke()?.takeIf { it.dragging } ?: return
        refresh()
        // A short, empty finance page can expose chrome through a real drag without moving its content.
        val y = if (viewport.allowEmptyGestures) consumedY + availableY else consumedY
        policy.scroll(x, y, animated)
        exposure = policy.exposure
    }

    fun stop() = policy.stop()
}

@Composable
internal fun rememberRootPanels(tab: TrackerTab): RootPanelController = rememberSaveable(
    tab,
    saver = Saver(save = { it.exposure }, restore = { RootPanelController(tab, it) }),
) { RootPanelController(tab) }

@Composable internal fun trackerPageHorizontalPadding() = with(LocalDensity.current) {
    TrackerDimensions.horizontalPadding(LocalWindowInfo.current.containerSize.width.toDp())
}

internal val LocalRootPanels = staticCompositionLocalOf<RootPanelController?> { null }
internal val LocalRootContentPadding = staticCompositionLocalOf<PaddingValues> { PaddingValues(0.dp) }
/** Spec that was current before the island inset. Horizontal containers restore it. */
internal val LocalVerticalSafeBringIntoViewParent = staticCompositionLocalOf<BringIntoViewSpec?> { null }

internal fun verticalSafeBringIntoViewDistance(
    parentDistance: Float,
    offset: Float,
    size: Float,
    containerSize: Float,
    inset: Float,
    topInset: Float,
): Float {
    val safeEnd = (containerSize - inset).coerceAtLeast(0f)
    if (size > safeEnd - topInset || (inset <= 0f && topInset <= 0f)) return parentDistance
    val newOffset = offset - parentDistance
    val newEnd = newOffset + size
    val extra = (newOffset - topInset).coerceAtMost(0f) + (newEnd - safeEnd).coerceAtLeast(0f)
    return parentDistance + extra
}

/** The island inset is vertical. A nested horizontal scroller must keep the spec from outside the chrome. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WithoutVerticalSafeBringIntoView(content: @Composable () -> Unit) {
    val parent = LocalVerticalSafeBringIntoViewParent.current
    if (parent == null) content()
    else CompositionLocalProvider(LocalBringIntoViewSpec provides parent, content = content)
}

@Composable
internal fun BindRootList(
    tab: TrackerTab,
    state: LazyListState,
    canHide: Boolean = true,
    ready: Boolean = true,
    allowEmptyGestures: Boolean = false,
) {
    if (!ready) return
    val dragging by state.interactionSource.collectIsDraggedAsState()
    BindRootViewport(tab, canHide) {
        RootViewport(
            state.canScrollBackward || state.canScrollForward,
            !state.canScrollBackward,
            state.isScrollInProgress,
            measured = state.layoutInfo.viewportSize.height > 0,
            dragging = dragging,
            allowEmptyGestures = allowEmptyGestures,
        )
    }
}

@Composable
internal fun BindRootScroll(tab: TrackerTab, state: ScrollState, canHide: Boolean = true) {
    val dragging by state.interactionSource.collectIsDraggedAsState()
    BindRootViewport(tab, canHide) {
        RootViewport(state.maxValue > 0, state.value == 0, state.isScrollInProgress,
            measured = state.maxValue != Int.MAX_VALUE, dragging = dragging)
    }
}

@Composable
private fun BindRootViewport(tab: TrackerTab, canHide: Boolean, viewport: () -> RootViewport) {
    val controller = LocalRootPanels.current?.takeIf { it.tab == tab } ?: return
    val allowed by rememberUpdatedState(canHide)
    val current by rememberUpdatedState(viewport)
    val read = remember(controller) { { if (allowed) current() else RootViewport(false, true) } }
    DisposableEffect(controller, read) {
        controller.readViewport = read
        controller.refresh()
        onDispose { if (controller.readViewport === read) controller.readViewport = null }
    }
    LaunchedEffect(controller, read) {
        snapshotFlow { read() }.distinctUntilChanged().collect { controller.refresh() }
    }
}

@Composable private fun touchExplorationEnabled(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager }
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled ?: false) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}
private enum class RootSlot { HEADER, ISLAND, CONTENT, FEEDBACK }

/** Content padding is independent of panel exposure so scrolling never moves the viewport. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackerRootChrome(
    selected: TrackerTab?,
    onSelect: (TrackerTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = LocalTrackerAnimations.current,
    visibleOverride: Boolean? = null,
    saveFeedback: String? = null,
    onFeedbackDismiss: () -> Unit = {},
    panelController: RootPanelController? = null,
    pagePosition: () -> Float = { (selected?.ordinal ?: 0).toFloat() },
    titlePosition: () -> RootTitlePosition = { rootTitlePosition(pagePosition()) },
    content: @Composable () -> Unit,
) {
    val fallbackController = if (panelController == null && selected != null) {
        key(selected) { rememberRootPanels(selected) }
    } else null
    val controller = panelController ?: fallbackController
    val pinned = touchExplorationEnabled()
    SideEffect { controller?.let { it.keepVisible = pinned; it.refresh() } }
    val duration = trackerMotionDuration(animationsEnabled)
    val dragAnimated = duration > 0
    val forcedExposure by animateFloatAsState(
        if (visibleOverride == false) 0f else 1f, tween(duration), label = "root panels override",
    )
    val fadeAmount by animateFloatAsState(
        if (dragAnimated && !pinned && controller?.scrolling == true) 1f else 0f,
        tween(duration), label = "scroll edge fade",
    )
    val nestedScroll = if (panelController == null) {
        Modifier.nestedScroll(rememberRootScrollConnection(controller, dragAnimated))
    } else Modifier
    fun currentExposure() = when {
        visibleOverride != null -> if (dragAnimated) forcedExposure else if (visibleOverride) 1f else 0f
        pinned -> 1f
        else -> (controller?.exposure ?: 1f).let { if (dragAnimated || it == 0f) it else 1f }
    }
    val interactive by remember(controller, pinned, dragAnimated, visibleOverride) {
        derivedStateOf { visibleOverride != false && currentExposure() > 0f }
    }
    val background = TrackerDesign.colors.background
    val topInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
    val otherInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    val density = LocalDensity.current
    var consumedTopInsets by remember { mutableIntStateOf(0) }
    SubcomposeLayout(
        modifier.fillMaxSize()
            .windowInsetsPadding(otherInsets)
            .onConsumedWindowInsetsChanged { consumedTopInsets = it.getTop(density) }
            .consumeWindowInsets(topInsets)
            .clipToBounds()
            .then(nestedScroll),
    ) { constraints ->
        val statusTop = (topInsets.getTop(this) - consumedTopInsets).coerceIn(0, constraints.maxHeight)
        val panels = constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight - statusTop)
        val header = subcompose(RootSlot.HEADER) {
            if (selected != null) RootHeader(selected, onAdd, duration, interactive, titlePosition, ::currentExposure)
        }.map { it.measure(panels) }
        val island = subcompose(RootSlot.ISLAND) {
            if (selected != null) TrackerBottomNavigation(
                selected, onSelect, windowInsets = WindowInsets(0, 0, 0, 0),
                enabled = interactive, pagePosition = pagePosition,
            )
        }.map { it.measure(panels) }
        val top = header.maxOfOrNull { it.height } ?: 0
        val bottom = island.maxOfOrNull { it.height } ?: 0
        val insets = PaddingValues(top = (statusTop + top).toDp(), bottom = bottom.toDp())
        val safeTop = if (pinned) statusTop + top else statusTop
        val body = subcompose(RootSlot.CONTENT) {
            val parentBringIntoView = LocalBringIntoViewSpec.current
            // Accessibility focus remains between both islands when touch exploration pins them.
            val safeBringIntoView = remember(safeTop, bottom, parentBringIntoView) {
                object : BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                        val base = parentBringIntoView.calculateScrollDistance(offset, size, containerSize)
                        return verticalSafeBringIntoViewDistance(
                            base, offset, size, containerSize, bottom.toFloat(), safeTop.toFloat(),
                        )
                    }
                }
            }
            CompositionLocalProvider(
                LocalRootPanels provides controller,
                LocalRootContentPadding provides insets,
                LocalBringIntoViewSpec provides safeBringIntoView,
                LocalVerticalSafeBringIntoViewParent provides parentBringIntoView,
            ) {
                Box(
                    Modifier.fillMaxSize().rootScrollEdges(
                        background, statusTop.toDp(),
                        scrolledPastTop = { controller?.scrolledPastTop == true },
                        bottomFade = { fadeAmount },
                    ),
                ) { content() }
            }
        }.map { it.measure(constraints) }
        val feedbackGap = TrackerDimensions.navigationGap.roundToPx()
        val feedback = if (saveFeedback == null) emptyList() else subcompose(RootSlot.FEEDBACK) {
            TrackerSuccessCapsule(saveFeedback, Modifier.testTag("editor_save_feedback"), onDismiss = onFeedbackDismiss)
        }.map {
            it.measure(constraints.copy(
                minWidth = 0, minHeight = 0,
                maxWidth = minOf(
                    (constraints.maxWidth - 2 * feedbackGap).coerceAtLeast(0),
                    TrackerChrome.contentMaxWidth.roundToPx(),
                ),
                maxHeight = (constraints.maxHeight - statusTop - bottom - feedbackGap).coerceAtLeast(0),
            ))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            body.forEach { it.placeRelative(0, 0) }
            val shown = currentExposure()
            if (shown > 0f) header.forEach { it.placeRelative(0, statusTop, zIndex = 1f) }
            if (shown == 1f) {
                island.forEach { it.placeRelative(0, constraints.maxHeight - bottom, zIndex = 1f) }
            } else if (shown > 0f) {
                // Travel ends at the visual surface edges, before the outer layout gaps.
                val bottomTravel = (bottom - feedbackGap).coerceAtLeast(0)
                island.forEach {
                    it.placeRelativeWithLayer(
                        0, constraints.maxHeight - bottom + (bottomTravel * (1f - shown)).roundToInt(), zIndex = 1f,
                    ) { alpha = shown }
                }
            }
            feedback.forEach {
                it.placeRelative((constraints.maxWidth - it.width) / 2,
                    constraints.maxHeight - bottom - feedbackGap - it.height, zIndex = 2f)
            }
        }
    }
}

@Composable
internal fun rememberRootScrollConnection(
    controller: RootPanelController?,
    dragAnimated: Boolean,
): NestedScrollConnection {
    val density = LocalDensity.current
    return remember(controller, density, dragAnimated) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    controller?.scroll(
                        (consumed.x + available.x) / density.density,
                        consumed.y / density.density,
                        available.y / density.density,
                        dragAnimated,
                    )
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                controller?.stop()
                return Velocity.Zero
            }
        }
    }
}

@Composable
private fun RootHeader(
    tab: TrackerTab,
    onAdd: () -> Unit,
    duration: Int,
    interactive: Boolean,
    titlePosition: () -> RootTitlePosition,
    exposure: () -> Float,
) {
    val colors = TrackerDesign.colors
    val minimum = TrackerDimensions.minimumTouchTarget
    val sidePadding = trackerPageHorizontalPadding()
    val gap = TrackerDimensions.itemSpacing
    val showAction = tab == TrackerTab.Subscriptions
    val semantics = if (interactive) Modifier else Modifier.clearAndSetSemantics {}
    Box(Modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.then(semantics).widthIn(max = TrackerChrome.contentMaxWidth).fillMaxWidth()
                .graphicsLayer {
                    val shown = exposure()
                    translationY = -(size.height - TrackerDimensions.navigationGap.toPx()).coerceAtLeast(0f) * (1f - shown)
                    alpha = shown
                }
                .padding(horizontal = sidePadding, vertical = TrackerDimensions.navigationGap),
        ) {
            Surface(
                Modifier.padding(end = if (showAction || duration > 0) minimum + gap else 0.dp)
                    .align(Alignment.TopStart).then(if (interactive) Modifier.testTag("root_header") else Modifier),
                shape = TrackerShapes.capsule,
                color = colors.surface,
                border = BorderStroke(TrackerDimensions.outlineWidth, colors.divider),
            ) {
                RootIslandTitle(tab, duration > 0, interactive, titlePosition)
            }
            val action: @Composable () -> Unit = {
                Surface(
                    shape = TrackerShapes.capsule, color = colors.surface,
                    border = BorderStroke(TrackerDimensions.outlineWidth, colors.divider),
                ) {
                    val enabled = interactive && showAction
                    val actionSemantics = if (enabled) Modifier.testTag("root_action")
                        else Modifier.clearAndSetSemantics { hideFromAccessibility() }
                    IconButton(onClick = onAdd, enabled = enabled, modifier = Modifier.size(minimum).then(actionSemantics)) {
                        Icon(
                            Icons.Default.Add, if (enabled) stringResource(R.string.add_subscription) else null,
                            tint = colors.textPrimary,
                        )
                    }
                }
            }
            if (duration > 0) {
                AnimatedVisibility(showAction, Modifier.align(Alignment.TopEnd), enter = fadeIn(tween(duration)),
                    exit = fadeOut(tween(duration))) { action() }
            } else if (showAction) {
                Box(Modifier.align(Alignment.TopEnd)) { action() }
            }
        }
    }
}
