package com.glebskorobogatov.subscriptiontracker.ui.design

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val neighborScale = 28f / 37f
private const val tickIntervalMillis = 75L
private val wheelShape = RoundedCornerShape(25.dp)

/** Visual transition only. Semantics and scroll bounds are those of the new list. */
internal data class WheelLabelTransition(val outgoing: String, val direction: Int, val fraction: Float)

@Composable
internal fun rememberWheelTick(): () -> Unit {
    val view = LocalView.current
    val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    return remember(view) {
        var lastTick = -tickIntervalMillis
        val perform: () -> Unit = {
            val now = SystemClock.uptimeMillis()
            if (now - lastTick >= tickIntervalMillis) {
                lastTick = now
                view.performHapticFeedback(effect)
            }
        }
        perform
    }
}

@Composable
internal fun TrackerWheel(
    state: LazyListState,
    itemCount: Int,
    valueAt: (Int) -> String,
    label: String,
    tag: String,
    width: Dp,
    rowHeight: Dp,
    viewportHeight: Dp,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    interactive: Boolean,
    stepEnabled: Boolean,
    animateNumbers: Boolean,
    onTick: () -> Unit,
    stepTarget: (Int) -> Int? = { it.takeIf { index -> index in 0 until itemCount } },
    centerRestoredOffset: Boolean = true,
    labelTransition: () -> WheelLabelTransition? = { null },
    bounded: Boolean = false,
) {
    val colors = TrackerDesign.colors
    val increase = stringResource(R.string.settings_time_increase)
    val decrease = stringResource(R.string.settings_time_decrease)
    val scope = rememberCoroutineScope()
    val tick by rememberUpdatedState(onTick)
    val centered by remember(state) { derivedStateOf { state.centeredIndex() } }
    LaunchedEffect(state) {
        // A restored list can carry the offset saved partway through a drag. Start centered.
        if (centerRestoredOffset && state.firstVisibleItemScrollOffset != 0) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
            state.scrollToItem(state.centeredIndex())
        }
        snapshotFlow { centered }.drop(1).collect { tick() }
    }
    fun step(direction: Int): Boolean {
        if (!interactive || !stepEnabled) return false
        if (stepTarget(state.centeredIndex() + direction) == null) return false
        scope.launch { stepTarget(state.centeredIndex() + direction)?.let { state.scrollToItem(it) } }
        return true
    }
    val contentPadding = with(LocalDensity.current) {
        ((viewportHeight.roundToPx() - rowHeight.roundToPx()) / 2).coerceAtLeast(0).toDp()
    }
    val snap = rememberSnapFlingBehavior(state, SnapPosition.Center)
    val boundary = if (bounded) {
        val limit = with(LocalDensity.current) { if (animateNumbers) 12.dp.toPx() else 0f }
        remember(state, limit) { WheelBoundary(limit, scope) }
    } else null
    val boundaryModifier = if (boundary == null) Modifier else {
        Modifier.nestedScroll(boundary).keepWheelGesture(rememberUpdatedState(boundary))
    }
    val fling = if (bounded) remember(state, snap) { snap.withinWheelBounds(state) } else snap
    LazyColumn(
        modifier = Modifier.width(width).height(viewportHeight)
            .clip(wheelShape)
            .background(colors.surfaceSubtle)
            .then(boundaryModifier)
            .drawWheel(state, valueAt, rowHeight, textMeasurer, style, animateNumbers, colors, labelTransition) {
                boundary?.displacement ?: 0f
            }
            .testTag(tag)
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = valueAt(centered)
                role = Role.ValuePicker
                if (interactive && stepEnabled) {
                    verticalScrollAxisRange = ScrollAxisRange({ centered.toFloat() }, { (itemCount - 1).toFloat() })
                    scrollBy { _, vertical ->
                        when {
                            vertical > 0f -> step(1)
                            vertical < 0f -> step(-1)
                            else -> false
                        }
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(increase) { step(1) },
                        CustomAccessibilityAction(decrease) { step(-1) },
                    )
                } else disabled()
            }
            .onKeyEvent { event ->
                event.type == KeyEventType.KeyDown && when (event.key) {
                    Key.DirectionUp -> step(-1)
                    Key.DirectionDown -> step(1)
                    else -> false
                }
            }
            .focusable(interactive && stepEnabled),
        state = state,
        contentPadding = PaddingValues(vertical = contentPadding),
        flingBehavior = fling,
        // The list still owns touch on a fixed date column. Its selection actions remain disabled.
        userScrollEnabled = interactive || bounded,
        overscrollEffect = null,
    ) {
        items(itemCount) { index ->
            Spacer(Modifier.fillMaxWidth().height(rowHeight).testTag("${tag}_item_${valueAt(index)}"))
        }
    }
}

// Replacing a LazyListState on a range change cancels its drag detector. Keep ownership of
// an already recognized vertical drag while the finger is still down so Compose cannot hand it upward.
private fun Modifier.keepWheelGesture(boundary: State<WheelBoundary>) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val touchedBoundary = boundary.value
        touchedBoundary.touchStarted()
        try {
            var owned = false
            do {
                val event = awaitPointerEvent()
                owned = owned || event.changes.any { it.isConsumed && it.positionChangeIgnoreConsumed().y != 0f }
                if (owned) event.changes.forEach { if (it.positionChangeIgnoreConsumed().y != 0f) it.consume() }
            } while (event.changes.any { it.pressed })
        } finally {
            touchedBoundary.touchEnded()
        }
    }
}

private class WheelBoundary(private val limit: Float, private val scope: CoroutineScope) : NestedScrollConnection {
    var displacement by mutableFloatStateOf(0f)
        private set
    private var touching = false
    private var returning: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!touching || source != NestedScrollSource.UserInput || available.y * displacement >= 0f) {
            return Offset.Zero
        }
        // Unwind the small visual offset first. Any remaining reverse movement reaches the list.
        val taken = minOf(abs(available.y), abs(displacement)) * available.y.sign
        displacement += taken
        return Offset(0f, taken)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (touching && source == NestedScrollSource.UserInput && limit > 0f) {
            val resistance = (1f - abs(displacement) / limit) * 0.3f
            displacement = (displacement + available.y * resistance).coerceIn(-limit, limit)
        }
        // Both pointer drags and fling frames stop propagating vertically at this wheel.
        return Offset(0f, available.y)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity(0f, available.y)

    fun touchStarted() {
        touching = true
        returning?.cancel()
    }

    fun touchEnded() {
        touching = false
        if (displacement == 0f) return
        returning = scope.launch {
            animate(displacement, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                displacement = value
            }
        }
    }
}

// Foundation reports nested consumption to the fling. Preserve snap's normal early exit
// at the list boundary even though the wheel has absorbed the unused vertical delta.
private fun FlingBehavior.withinWheelBounds(state: LazyListState): FlingBehavior = object : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val source = this
        val bounded = object : ScrollScope {
            override fun scrollBy(pixels: Float): Float = when {
                pixels > 0f && !state.canScrollForward -> 0f
                pixels < 0f && !state.canScrollBackward -> 0f
                else -> source.scrollBy(pixels)
            }
        }
        return with(this@withinWheelBounds) { bounded.performFling(initialVelocity) }
    }
}

private fun Modifier.drawWheel(
    state: LazyListState,
    valueAt: (Int) -> String,
    rowHeight: Dp,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    animateNumbers: Boolean,
    colors: TrackerColors,
    labelTransition: () -> WheelLabelTransition?,
    boundaryOffset: () -> Float,
) = drawWithCache {
    val capsuleInset = 6.dp.toPx()
    val capsuleRadius = CornerRadius(17.dp.toPx())
    val capsuleHalfHeight = (rowHeight - 8.dp).toPx() / 2f
    val rowHeightPixels = rowHeight.toPx()
    val middle = size.height / 2f
    val capsule = Rect(capsuleInset, middle - capsuleHalfHeight, size.width - capsuleInset, middle + capsuleHalfHeight)
    val mask = Path().apply { addRoundRect(RoundRect(capsule, capsuleRadius)) }
    onDrawBehind {
        drawPath(mask, colors.primaryButtonBg)
        val layout = state.layoutInfo
        val transition = labelTransition()
        val selected = if (animateNumbers && transition == null) null else state.centeredIndex()
        val displacement = boundaryOffset()
        for (item in layout.visibleItemsInfo) {
            val glyphCenter = Offset(center.x, layout.itemCenter(item.offset, item.size) + displacement)
            val value = valueAt(item.index)
            if (transition != null && item.index == selected && transition.outgoing != value) {
                clipPath(mask) {
                    fun drawLabel(label: String, offset: Float, opacity: Float) {
                        val text = textMeasurer.measure(label, style, maxLines = 1)
                        val topLeft = Offset(glyphCenter.x - text.size.width / 2f, glyphCenter.y + offset - text.size.height / 2f)
                        drawText(text, color = colors.primaryButtonText.copy(alpha = opacity), topLeft = topLeft)
                    }
                    val distance = transition.direction * rowHeightPixels / 2f
                    drawLabel(transition.outgoing, -distance * transition.fraction, 1f - transition.fraction)
                    drawLabel(value, distance * (1f - transition.fraction), transition.fraction)
                }
                continue
            }
            val distance = abs(glyphCenter.y - center.y) / rowHeightPixels
            val proximity = if (animateNumbers) 1f - distance.coerceIn(0f, 1f) else if (selected == item.index) 1f else 0f
            val zoom = neighborScale + (1f - neighborScale) * proximity
            val number = textMeasurer.measure(value, style, maxLines = 1)
            val textTop = glyphCenter.y - number.size.height / 2f
            val topLeft = Offset(glyphCenter.x - number.size.width / 2f, textTop)
            val outside = lerp(colors.textSecondary, colors.textPrimary, proximity)
            val inside = colors.primaryButtonText.copy(alpha = 0.8f + 0.2f * proximity)
            // Use each surface's own foreground even when a glyph crosses the capsule edge.
            clipPath(mask, ClipOp.Difference) {
                scale(zoom, pivot = glyphCenter) { drawText(number, color = outside, topLeft = topLeft) }
            }
            if (textTop + number.size.height > capsule.top && textTop < capsule.bottom) {
                clipPath(mask) {
                    scale(zoom, pivot = glyphCenter) { drawText(number, color = inside, topLeft = topLeft) }
                }
            }
        }
    }
}

private fun LazyListLayoutInfo.itemCenter(offset: Int, size: Int) = offset - viewportStartOffset + size / 2f

internal fun LazyListState.centeredIndex(): Int {
    val layout = layoutInfo
    val center = (layout.viewportEndOffset - layout.viewportStartOffset) / 2f
    return layout.visibleItemsInfo.minByOrNull { abs(layout.itemCenter(it.offset, it.size) - center) }?.index
        ?: firstVisibleItemIndex
}
