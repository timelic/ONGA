package com.bugenzhao.mnga.ui.discover

// Adapted from Oolong caaa39ef: ui/designsystem/PullRefresh.kt.
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.ui.reader.ArcFrame
import com.bugenzhao.mnga.ui.reader.LoaderCanvas
import com.bugenzhao.mnga.ui.reader.drawWavyArc
import com.bugenzhao.mnga.ui.reader.rememberLoaderTime
import com.bugenzhao.mnga.ui.reader.spinningArc
import com.bugenzhao.mnga.ui.reader.wavePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion

private val RefreshDistance = 72.dp
private val RefreshingOffset = 56.dp
private const val Resistance = 0.55f
private const val BumpVelocity = 2.5f

@Composable
internal fun OolongPullRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    indicatorTop: Dp,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = remember { PullState(scope) }
    val refreshPx = with(density) { RefreshDistance.toPx() }
    val holdPx = with(density) { RefreshingOffset.toPx() }
    val curRefreshing by rememberUpdatedState(refreshing)
    val curOnRefresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(refreshing) {
        if (!refreshing && !state.dragging && state.offset > 0f) state.settle(0f, Motion.dismiss())
    }

    val connection = remember(state, refreshPx, holdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                state.grab()
                return if (state.offset > 0f && available.y < 0f) {
                    Offset(0f, state.pullBy(available.y))
                } else Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                return Offset(0f, state.pullBy(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                state.dragging = false
                val offset = state.offset
                if (offset == 0f) return Velocity.Zero
                when {
                    curRefreshing -> state.settle(holdPx, Motion.snap(), available.y)
                    offset >= refreshPx -> {
                        curOnRefresh()
                        state.settle(holdPx, Motion.snap(), available.y)
                        scope.launch {
                            delay(200)
                            if (!curRefreshing && !state.dragging) state.settle(0f, Motion.dismiss())
                        }
                    }
                    else -> state.settle(0f, Motion.dismiss(), available.y)
                }
                return available
            }
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { state.height = it.height.toFloat() }.nestedScroll(connection)) {
        Box(Modifier.graphicsLayer { translationY = state.offset }) { content() }
        RefreshIndicator(state, refreshing, indicatorTop, refreshPx)
    }
}

@Composable
private fun BoxScope.RefreshIndicator(state: PullState, refreshing: Boolean, top: Dp, refreshPx: Float) {
    val haptics = LocalHapticFeedback.current
    val color = MaterialTheme.colors.primary
    val reduceMotion = LocalReduceMotion.current
    val armed by remember(refreshPx) { derivedStateOf { state.offset >= refreshPx } }
    val bump = remember { Animatable(1f) }
    var armedFelt by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (!armed && armedFelt && state.dragging) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        armedFelt = armed && state.dragging && !refreshing
        if (armedFelt) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (!reduceMotion) bump.animateTo(1f, Motion.pop(), initialVelocity = BumpVelocity)
        }
    }
    var spinning by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            spinning = true
        } else {
            snapshotFlow { state.offset <= 0f || state.dragging }.first { it }
            spinning = false
        }
    }
    val wave by animateFloatAsState(if (armed || spinning) 1f else 0f, Motion.snap(), label = "Wave")
    val time = rememberLoaderTime(running = spinning)

    LoaderCanvas(
        Modifier.align(Alignment.TopCenter).graphicsLayer {
            val offset = state.offset.coerceAtLeast(0f)
            val progress = (offset / refreshPx).coerceAtMost(1f)
            translationY = top.toPx() + offset / 2 - size.height / 2
            alpha = (offset / (refreshPx * 0.45f)).coerceIn(0f, 1f)
            val scale = (0.6f + 0.4f * progress) * bump.value
            scaleX = scale
            scaleY = scale
        },
    ) { path ->
        if (state.offset <= 0f) return@LoaderCanvas
        val frame = if (spinning) {
            val t = time.value
            val loop = spinningArc(t)
            val mix = (t / 0.3f).coerceAtMost(1f)
            ArcFrame(loop.start * mix, 1f + (loop.sweep - 1f) * mix, loop.rotation + 180f * (1f - mix))
        } else {
            val progress = (state.offset / refreshPx).coerceAtMost(1f)
            ArcFrame(0f, progress, progress * 180f)
        }
        drawWavyArc(frame, wave, if (spinning) wavePhase(time.value) else 0f, color, path)
    }
}

@Stable
private class PullState(private val scope: CoroutineScope) {
    var offset by mutableFloatStateOf(0f)
        private set
    var dragging by mutableStateOf(false)
    var height = 0f
    private var finger = 0f
    private var settling: Job? = null

    fun grab() {
        if (dragging) return
        dragging = true
        settling?.cancel()
        finger = fingerFor(offset)
    }

    fun pullBy(dy: Float): Float {
        val clamped = (finger + dy).coerceAtLeast(0f)
        val used = clamped - finger
        finger = clamped
        offset = resisted(finger)
        return used
    }

    fun settle(target: Float, spec: AnimationSpec<Float>, velocity: Float = 0f) {
        settling?.cancel()
        settling = scope.launch {
            animate(offset, target, velocity, spec) { value, _ -> offset = value.coerceAtLeast(0f) }
            finger = fingerFor(offset)
        }
    }

    private val dim get() = height.coerceAtLeast(1f)
    private fun resisted(x: Float) = (1f - 1f / (x * Resistance / dim + 1f)) * dim
    private fun fingerFor(pull: Float): Float {
        val p = pull.coerceAtMost(dim * 0.99f)
        return (1f / (1f - p / dim) - 1f) * dim / Resistance
    }
}
