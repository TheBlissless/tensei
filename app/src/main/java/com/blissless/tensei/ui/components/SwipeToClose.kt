package com.blissless.tensei.ui.components

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Drag distance (as a fraction of the screen height) past which a release closes the
 * screen. Every swipe-to-close screen of the app uses this same threshold.
 */
private const val DISMISS_FRACTION = 1f / 3f

/**
 * A downward fling faster than this closes the screen from any drag offset.
 */
private const val DISMISS_FLING_SPEED_DP_PER_SECOND = 520f

/**
 * The single swipe-down-to-close implementation of the app.
 *
 * A screen owns one [SwipeToCloseState] (see [rememberSwipeToClose]) and puts
 * [swipeToClose] on its root. The screen can then be pulled down in two ways:
 *
 *  - when its scrollable content is at the very top and the finger drags down, the
 *    nested-scroll connection takes the scroll deltas and moves the screen instead;
 *  - on content that does not scroll at all (headers, hero images), the pointer
 *    handler starts the drag itself once the finger passes the touch slop. It backs
 *    off as soon as a child has claimed the gesture, so scrollable children keep
 *    their own scrolling.
 *
 * Releasing past [DISMISS_FRACTION] of the screen height, or with a brisk downward
 * fling, runs the close animation (the screen slides off the bottom and then the
 * close callback fires); otherwise the screen springs back to rest. [SwipeToCloseState.close]
 * runs that same animation from code, which is what every back button and system
 * back press uses, so a swipe, the toolbar button and the Android back gesture all
 * leave the screen the same way.
 */
@Stable
class SwipeToCloseState internal constructor(
    private val scope: CoroutineScope,
    private val density: Density,
    private val onClose: State<() -> Unit>,
) {
    /** Current drag offset of the screen in pixels; 0 at rest. */
    var offsetPx by mutableFloatStateOf(0f)
        private set

    /** Height of the screen in pixels — the distance of the close animation. */
    internal var closeDistancePx = 0f

    /** True while the content the user scrolls is at its top (enables the drag). */
    internal var contentAtTop: () -> Boolean = { true }

    /** True once the close animation started; no gesture can move the screen then. */
    var isClosing = false
        private set

    /** Whether the current gesture has already been settled (closed or sprung back). */
    private var settled = true

    private var settleJob: Job? = null

    /** 0 at rest, 1 when the screen has been dragged over its full height. */
    val progress: Float
        get() = if (closeDistancePx <= 0f) 0f else (offsetPx / closeDistancePx).coerceIn(0f, 1f)

    private val flingSpeedPxPerSecond: Float
        get() = with(density) { DISMISS_FLING_SPEED_DP_PER_SECOND.dp.toPx() }

    internal fun dragStarted() {
        if (isClosing) return
        settleJob?.cancel()
        settled = false
    }

    internal fun dragBy(deltaPx: Float) {
        if (isClosing) return
        dragStarted()
        offsetPx = (offsetPx + deltaPx).coerceAtLeast(0f)
    }

    internal fun dragByNestedScroll(deltaPx: Float) {
        offsetPx = (offsetPx + deltaPx).coerceAtLeast(0f)
    }

    /**
     * Decide what a release means: close past the threshold or on a fast downward
     * fling, spring back otherwise. A gesture is settled at most once, so the nested
     * fling path and the pointer-release path cannot both act on it.
     *
     * @param velocityPxPerSecond downward speed of the finger at the release
     */
    internal fun settle(velocityPxPerSecond: Float) {
        if (settled || isClosing) return
        settled = true
        val pastThreshold = offsetPx > closeDistancePx * DISMISS_FRACTION
        val flungDown = offsetPx > 0f && velocityPxPerSecond > flingSpeedPxPerSecond
        if (pastThreshold || flungDown) {
            close()
        } else {
            settleJob = scope.launch {
                animate(
                    initialValue = offsetPx,
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)
                ) { value, _ -> offsetPx = value }
            }
        }
    }

    /**
     * Slide the screen off the bottom and then run [action] (the screen's close
     * handler when null). Safe to call repeatedly: only the first call animates.
     */
    fun close(action: (() -> Unit)? = null) {
        if (isClosing) return
        isClosing = true
        settled = true
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(
                initialValue = offsetPx,
                targetValue = max(closeDistancePx, 1f),
                animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing)
            ) { value, _ -> offsetPx = value }
            (action ?: onClose.value).invoke()
        }
    }

    /**
     * Applies a vertical scroll delta to the screen and returns the part it consumed.
     * A downward delta moves the screen along; an upward one first gives the screen
     * back to rest and leaves the remainder for the content to scroll.
     */
    internal fun onScrollDelta(availableY: Float): Float = when {
        availableY > 0f -> {
            dragByNestedScroll(availableY)
            availableY
        }
        offsetPx > 0f -> {
            val consumed = max(availableY, -offsetPx)
            dragByNestedScroll(consumed)
            consumed
        }
        else -> 0f
    }

    internal fun canStartFromContent(): Boolean =
        !isClosing && offsetPx <= 0f && contentAtTop()
}

/**
 * Creates the swipe-down-to-close state of one screen.
 *
 * @param onClose runs after the close animation when the screen is closed by a swipe
 *   (or by [SwipeToCloseState.close] without an explicit action).
 * @param key when it changes (the screen shows another entry of the navigation
 *   stack), a fresh state at rest is created — the previous entry may have left in
 *   the middle of its close animation.
 */
@Composable
fun rememberSwipeToClose(onClose: () -> Unit, key: Any? = null): SwipeToCloseState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val closeAction = rememberUpdatedState(onClose)
    return remember(key) { SwipeToCloseState(scope, density, closeAction) }
}

/**
 * Makes the modified layout the draggable screen of [state]: drag-down tracking,
 * the release settle and the drag/close transform (translation, slight fade and
 * rounded corners while the screen is pulled down).
 *
 * @param isContentAtTop read on every scroll event — true while the screen's
 *   scrollable content is at its top, which lets a downward drag move the screen.
 *   Screens without a scrollable leave the default.
 */
fun Modifier.swipeToClose(
    state: SwipeToCloseState,
    isContentAtTop: () -> Boolean = { true },
): Modifier {
    state.contentAtTop = isContentAtTop
    return this
        .graphicsLayer {
            state.closeDistancePx = size.height
            val progress = state.progress
            translationY = state.offsetPx
            alpha = 1f - 0.6f * progress * progress
            if (progress > 0f) {
                shape = RoundedCornerShape(progress * 28.dp.toPx())
                clip = true
            }
        }
        .nestedScroll(SwipeToCloseNestedScrollConnection(state))
        .pointerInput(state) { detectSwipeToClose(state) }
}

private class SwipeToCloseNestedScrollConnection(
    private val state: SwipeToCloseState,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (state.isClosing) return Offset.Zero
        if (state.offsetPx <= 0f) {
            // Only the finger starts a drag — a fling of the content that reaches the
            // top must not drag the screen along.
            if (source != NestedScrollSource.UserInput || available.y <= 0f || !state.canStartFromContent()) {
                return Offset.Zero
            }
            state.dragStarted()
        }
        return Offset(0f, state.onScrollDelta(available.y))
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (state.offsetPx <= 0f) return Velocity.Zero
        state.settle(available.y)
        // The sheet owns this gesture: the content must not fling underneath it.
        return available
    }
}

/**
 * Watches every gesture that starts on the screen. When no child claims the pointer
 * (content that does not scroll) and the finger moves down past the touch slop, the
 * screen follows the finger. Otherwise the nested-scroll connection moves it and this
 * loop only measures the release speed, so a release that produces no fling event is
 * still settled.
 */
private suspend fun PointerInputScope.detectSwipeToClose(state: SwipeToCloseState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val touchSlop = viewConfiguration.touchSlop
        var dragging = false
        var childOwnsGesture = false
        var lastY = down.position.y
        var lastX = down.position.x
        var velocity = 0f
        var lastMoveMillis = down.uptimeMillis
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            val change = pressed.firstOrNull { it.id == down.id } ?: break
            val deltaY = change.position.y - lastY
            val deltaX = change.position.x - lastX
            lastY = change.position.y
            lastX = change.position.x

            if (!dragging && !childOwnsGesture) {
                if (change.isConsumed) {
                    // A scrollable (or other gesture owner) under the finger has it.
                    childOwnsGesture = true
                } else if (
                    abs(change.position.y - down.position.y) > touchSlop &&
                    abs(deltaY) >= abs(deltaX)
                ) {
                    dragging = true
                    state.dragStarted()
                }
            }
            if (dragging) {
                state.dragBy(deltaY)
                change.consume()
            }

            // Speed of the finger over roughly the last 100 ms, in px per second.
            val nowMillis = change.uptimeMillis
            val elapsedMillis = nowMillis - lastMoveMillis
            if (elapsedMillis > 0 && (deltaY != 0f || deltaX != 0f)) {
                velocity = if (elapsedMillis > 100) deltaY / elapsedMillis * 1000f
                else velocity * 0.5f + (deltaY / elapsedMillis * 1000f) * 0.5f
                lastMoveMillis = nowMillis
            }
        }
        state.settle(velocity)
    }
}
