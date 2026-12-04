/*
 * Adapted from Oolong caaa39ef (GPL-3.0), ui/designsystem/GlassTabRow.kt and
 * ui/main/explore/ExplorePage.kt. The selection is controlled by the caller instead of a PagerState.
 */
package com.bugenzhao.mnga.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bugenzhao.mnga.ui.chrome.floatingGlass
import com.bugenzhao.mnga.ui.chrome.glassLens
import com.bugenzhao.mnga.ui.chrome.isLensGlass
import com.bugenzhao.mnga.ui.chrome.lensTarget
import com.bugenzhao.mnga.ui.chrome.liquidLensOptics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.pressScale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val RowHeight = 48.dp
private val TabInset = 4.dp
private val TabCapsule = SmoothCornerShape.Capsule
private const val LensScale = 1.4f
private const val BubbleAlpha = 0.12f
private const val LensHandOverMillis = 800L
private val LensScrollEdge = 32.dp
private val LensScrollStep = 12.dp

/** Positions measured in the scrollable row, shared by the selection bubble and drag lens. */
private class TabSpans {
    var starts = IntArray(0)
    var widths = IntArray(0)

    fun at(position: Float): Pair<Float, Float> {
        val last = starts.lastIndex
        val p = position.coerceIn(0f, last.toFloat())
        val from = floor(p).toInt()
        val to = (from + 1).coerceAtMost(last)
        return lerp(starts[from].toFloat(), starts[to].toFloat(), p - from) to
            lerp(widths[from].toFloat(), widths[to].toFloat(), p - from)
    }

    fun indexAt(x: Float): Int? = starts.indices.firstOrNull { x >= starts[it] && x < starts[it] + widths[it] }

    fun positionAt(x: Float): Float {
        val last = starts.lastIndex
        fun middle(index: Int) = starts[index] + widths[index] / 2f
        if (x <= middle(0)) return 0f
        if (x >= middle(last)) return last.toFloat()
        val from = (0 until last).first { x < middle(it + 1) }
        return from + (x - middle(from)) / (middle(from + 1) - middle(from))
    }
}

/** Oolong's 48 dp Explore capsule. Bold labels reserve their width and long rows scroll. */
@Composable
fun OolongSegments(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    pagePosition: (() -> Float)? = null,
    height: Dp = RowHeight,
    labelPadding: Dp = 16.dp,
) {
    if (labels.isEmpty()) return
    val index = selected.coerceIn(labels.indices)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    val colors = LocalOolongColors.current
    val spans = remember { TabSpans() }
    val currentIndex by rememberUpdatedState(index)
    val currentSelect by rememberUpdatedState(onSelect)
    val glass = isLensGlass()
    val animated by animateFloatAsState(index.toFloat(), Motion.snap(), label = "segment bubble")
    val lens = remember { Animatable(index.toFloat()) }
    var lensActive by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val held by animateFloatAsState(
        if (holding) 1f else 0f,
        if (holding) Motion.press() else Motion.release(),
        label = "segment lens lift",
    )

    val position: () -> Float = {
        if (glass && lensActive) lens.value else pagePosition?.invoke() ?: animated
    }
    val letGo: suspend (Boolean) -> Unit = { released ->
        if (released) {
            withTimeoutOrNull(LensHandOverMillis) {
                snapshotFlow { animated }.first { abs(it - lens.value) < 0.02f }
            }
        } else {
            lens.animateTo(animated, Motion.snap())
        }
        if (!holding) lensActive = false
    }
    val inset = with(density) { TabInset.roundToPx() }
    val trackHeight = height - TabInset * 2
    val growth = with(density) { trackHeight.toPx() * (LensScale - 1f) }
    val optics = remember(trackHeight) { liquidLensOptics(trackHeight * LensScale) }

    val width = if (fill) Modifier.fillMaxWidth() else Modifier
    Box(modifier.height(height)) {
        Box(width.fillMaxHeight().lensTarget(), contentAlignment = Alignment.CenterStart) {
            Box(width.fillMaxHeight().floatingGlass(TabCapsule).clip(TabCapsule), contentAlignment = Alignment.CenterStart) {
                Layout(
                    content = {
                        labels.forEachIndexed { i, label ->
                            OolongSegment(label, i == index, glass, labelPadding) { onSelect(i) }
                        }
                    },
                    modifier = width.horizontalScroll(scroll)
                        .padding(horizontal = TabInset)
                        .selectableGroup()
                        .drawBehind {
                            if (spans.starts.isEmpty()) return@drawBehind
                            val (start, width) = spans.at(position())
                            drawRoundRect(
                                colors.emphasis.copy(alpha = BubbleAlpha * if (glass) 1f - held else 1f),
                                topLeft = Offset(start, 0f),
                                size = Size(width, size.height),
                                cornerRadius = CornerRadius(size.height / 2),
                            )
                        }
                        .then(
                            if (!glass) Modifier else Modifier.pointerInput(labels.size) {
                                // Observe taps before children; once the selection lens is dragged,
                                // it consumes moves so the underlying row or tab does not take them.
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    val hit = spans.indexAt(down.position.x) ?: return@awaitEachGesture
                                    val carriesLens = scroll.maxValue == 0 || hit == currentIndex
                                    val from = position()
                                    lensActive = true
                                    holding = true
                                    scope.launch {
                                        lens.snapTo(from)
                                        lens.animateTo(hit.toFloat(), Motion.snap())
                                    }
                                    var released = false
                                    var dragging = false
                                    var last = hit
                                    try {
                                        while (true) {
                                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                                .firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                released = true
                                                if (dragging) {
                                                    change.consume()
                                                    val target = spans.positionAt(change.position.x).roundToInt()
                                                    if (target != currentIndex) currentSelect(target)
                                                    scope.launch { lens.animateTo(target.toFloat(), Motion.snap()) }
                                                }
                                                break
                                            }
                                            if (change.isConsumed) break
                                            val moved = change.position - down.position
                                            if (!dragging && (abs(moved.x) > slop || abs(moved.y) > slop)) {
                                                if (abs(moved.y) > abs(moved.x) || !carriesLens) break
                                                dragging = true
                                            }
                                            if (dragging) {
                                                change.consume()
                                                val x = change.position.x
                                                val target = spans.positionAt(x)
                                                scope.launch { lens.snapTo(target) }
                                                if (target.roundToInt() != last) {
                                                    last = target.roundToInt()
                                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                }
                                                val inView = x - scroll.value
                                                val edge = LensScrollEdge.toPx()
                                                when {
                                                    inView < edge -> scope.launch { scroll.scrollBy(-LensScrollStep.toPx()) }
                                                    inView > scroll.viewportSize - edge -> scope.launch { scroll.scrollBy(LensScrollStep.toPx()) }
                                                }
                                            }
                                        }
                                    } finally {
                                        holding = false
                                        scope.launch { letGo(released) }
                                    }
                                }
                            },
                        ),
                ) { measurables, constraints ->
                    val height = trackHeight.roundToPx()
                    val placeables = measurables.mapIndexed { index, measurable ->
                        val width = constraints.minWidth
                        val cell = width / measurables.size + if (index < width % measurables.size) 1 else 0
                        val cellConstraints = if (fill && cell > 0) Constraints.fixed(cell, height)
                            else Constraints(minHeight = height, maxHeight = height)
                        measurable.measure(cellConstraints)
                    }
                    val starts = IntArray(placeables.size)
                    var x = 0
                    placeables.forEachIndexed { i, placeable ->
                        starts[i] = x
                        x += placeable.width
                    }
                    spans.starts = starts
                    spans.widths = IntArray(placeables.size) { placeables[it].width }
                    layout(x, height) {
                        placeables.forEachIndexed { i, placeable -> placeable.place(starts[i], 0) }
                    }
                }
            }
        }
        if (glass && held > 0f) {
            Box(modifier = Modifier.matchParentSize()) {
                Box(
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset {
                            if (spans.starts.isEmpty()) return@offset IntOffset.Zero
                            val (start, _) = spans.at(lens.value)
                            IntOffset(
                                (inset + start - scroll.value - growth * held / 2).roundToInt(),
                                (inset - growth * held / 2).roundToInt(),
                            )
                        }
                        .layout { measurable, _ ->
                            if (spans.starts.isEmpty()) return@layout layout(0, 0) {}
                            val (_, width) = spans.at(lens.value)
                            val height = trackHeight.toPx()
                            val w = (width + growth * held).roundToInt()
                            val h = (height + growth * held).roundToInt()
                            val child = measurable.measure(Constraints.fixed(w, h))
                            layout(w, h) { child.place(0, 0) }
                        }
                        .glassLens(TabCapsule, optics),
                )
            }
        }
    }

    LaunchedEffect(index, labels) {
        withFrameNanos { }
        if (index !in spans.starts.indices) return@LaunchedEffect
        val center = inset + spans.starts[index] + spans.widths[index] / 2
        scroll.animateScrollTo((center - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue), Motion.settle())
    }
}

@Composable
private fun OolongSegment(label: String, selected: Boolean, lens: Boolean, labelPadding: Dp, onClick: () -> Unit) {
    val colors = LocalOolongColors.current
    val textColor by animateColorAsState(
        if (selected) colors.text else colors.textSecondary,
        Motion.snap(),
        label = "segment label color",
    )
    val source = remember { MutableInteractionSource() }
    val style = MaterialTheme.typography.button
    Box(
        modifier = Modifier
            .then(if (lens) Modifier else Modifier.pressScale(source))
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = if (lens) null else PressFeedback.overlay(TabCapsule),
                role = Role.Tab,
                onClick = onClick,
            )
            .fillMaxHeight()
            .padding(horizontal = labelPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = style.copy(fontWeight = FontWeight.Bold), maxLines = 1,
            modifier = Modifier.alpha(0f).clearAndSetSemantics {},
        )
        Text(
            label, style = style.copy(fontWeight = if (selected) FontWeight.Bold else style.fontWeight),
            color = textColor, maxLines = 1,
        )
    }
}
