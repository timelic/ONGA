// Ported from Oolong's NavigationComponents.kt and MainTabs.kt (caaa39ef, GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.R
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.ExperimentalHazeApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.SmoothCornerShape
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private data class Tab(val label: String, val icon: Int)

private val NavigationItems = listOf(
    Tab("版面", R.drawable.oolong_animated_rounded_inventory_2),
    Tab("热帖", R.drawable.oolong_animated_toy_fans),
    Tab("消息", R.drawable.oolong_animated_rounded_notifications),
    Tab("我的", R.drawable.oolong_animated_rounded_person),
)

private val NavPillShape = SmoothCornerShape.Capsule
private val NavPillPadding = 6.dp
private val NavPillMargin = 12.dp
private val NavItemWidth = 68.dp
private val NavItemCollapsedWidth = 52.dp
private val NavItemHeight = 52.dp
private val NavItemCollapsedHeight = 40.dp
internal val FloatingNavBarHeight = NavItemHeight + NavPillPadding * 2 + NavPillMargin
private const val LensScale = 1.4f
private const val LensVelocityScale = 10f
private val PillSwell = 6.dp
private val MaxOverdrag = 48.dp
private const val OverdragGive = 0.3f
private val OverdragSpring = spring<Float>(dampingRatio = 0.55f, stiffness = 380f)

/**
 * The main navigation as a pill floating over the content, above the system navigation bar.
 * The bar always measures at its expanded height so content padding does not change while it
 * collapses. The selection lens can be picked up and dragged across the bar.
 */
@OptIn(ExperimentalAnimationGraphicsApi::class, ExperimentalHazeApi::class)
@Composable
internal fun FloatingNavBar(
    currentPosition: Int,
    onSelect: (Int) -> Unit,
    unreadCount: Int,
    collapsedFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val range = 0f..(NavigationItems.size - 1).toFloat()
    val lens = rememberElasticPress(currentPosition.toFloat(), range, LensScale, LensVelocityScale)
    var indicatorDragged by remember { mutableStateOf(false) }
    LaunchedEffect(currentPosition) {
        if (!indicatorDragged) lens.glideTo(currentPosition.toFloat())
    }
    val touch = remember { MutableInteractionSource() }
    val overdrag = remember { Animatable(0f) }
    val shown by rememberUpdatedState(currentPosition)
    val select by rememberUpdatedState(onSelect)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .height(FloatingNavBarHeight),
        contentAlignment = Alignment.TopCenter,
    ) {
        val fullItemWidth = minOf(
            NavItemWidth,
            ((maxWidth - NavPillMargin * 2 - NavPillPadding * 2) / NavigationItems.size).coerceAtLeast(1.dp),
        )
        val fraction = collapsedFraction().coerceIn(0f, 1f)
        val itemWidth = lerp(fullItemWidth, minOf(fullItemWidth, NavItemCollapsedWidth), fraction)
        val itemHeight = lerp(NavItemHeight, NavItemCollapsedHeight, fraction)
        val density = LocalDensity.current
        val itemWidthPx = with(density) { itemWidth.toPx() }
        val gestureItemWidthPx by rememberUpdatedState(itemWidthPx)
        val highlighted = lens.value.roundToInt()
        val swellPx = with(density) { PillSwell.toPx() }
        val maxOverdragPx = with(density) { MaxOverdrag.toPx() }
        val padPx = with(density) { NavPillPadding.toPx() }
        val glassShift = remember { floatArrayOf(0f, 0f) }
        val pillShift = remember { floatArrayOf(0f) }
        Box(
            modifier = Modifier
                .padding(top = NavItemHeight - itemHeight)
                .offset {
                    val shift = overdrag.value
                    pillShift[0] = shift
                    IntOffset(shift.roundToInt(), 0)
                },
        ) {
            Box(modifier = Modifier.lensTarget()) {
                // The pill's own material swells while it is pressed, leaving the items in place.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .layout { measurable, constraints ->
                            val w = constraints.maxWidth
                            val h = constraints.maxHeight
                            val swellX = swellPx * lens.pressProgress
                            val swellY = swellX * h / w.coerceAtLeast(1)
                            val placeable = measurable.measure(
                                Constraints.fixed((w + swellX).roundToInt(), (h + swellY).roundToInt()),
                            )
                            layout(w, h) {
                                val left = -swellX / 2
                                val top = -swellY / 2
                                glassShift[0] = -left
                                glassShift[1] = -top
                                placeable.place(left.roundToInt(), top.roundToInt())
                            }
                        }
                        .floatingGlass(NavPillShape, touchLight = touch),
                )
                Box(
                    modifier = Modifier.padding(NavPillPadding).pointerInput(density) {
                        val last = NavigationItems.lastIndex
                        fun indexAt(x: Float) = (x / gestureItemWidthPx).toInt().coerceIn(0, last)
                        fun positionAt(x: Float) = (x / gestureItemWidthPx - 0.5f).coerceIn(range)

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var lit: PressInteraction.Press? = null
                            fun light(at: Offset) {
                                val press = PressInteraction.Press(at + Offset(padPx + glassShift[0], padPx + glassShift[1]))
                                touch.tryEmit(press)
                                lit?.let { touch.tryEmit(PressInteraction.Release(it)) }
                                lit = press
                            }

                            fun settle() {
                                coroutineScope.launch { overdrag.animateTo(0f, OverdragSpring) }
                                lit?.let { touch.tryEmit(PressInteraction.Release(it)) }
                                lit = null
                            }

                            val downX = down.position.x + pillShift[0]
                            try {
                                light(down.position)
                                lens.press()
                                lens.glideTo(positionAt(downX).roundToInt().toFloat())
                                var dragging = false
                                var lastX = downX
                                var released = false
                                var releasedAt = 0L
                                var lost = false
                                fun follow(event: PointerEvent) {
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        lost = true
                                        return
                                    }
                                    if (!change.pressed) {
                                        released = true
                                        releasedAt = change.uptimeMillis
                                        change.consume()
                                        return
                                    }
                                    lastX = change.position.x + pillShift[0]
                                    light(change.position)
                                    if (!dragging && abs(lastX - downX) > viewConfiguration.touchSlop) {
                                        dragging = true
                                        indicatorDragged = true
                                    }
                                    if (dragging) {
                                        change.consume()
                                        lens.follow(positionAt(lastX))
                                        val reach = lastX / gestureItemWidthPx - 0.5f
                                        val pastPx = (reach - reach.coerceIn(range)) * gestureItemWidthPx
                                        val resisted = sign(pastPx) * maxOverdragPx *
                                            (1f - 1f / (abs(pastPx) * OverdragGive / maxOverdragPx + 1f))
                                        coroutineScope.launch { overdrag.snapTo(resisted) }
                                    }
                                }
                                while (!released && !lost) follow(awaitPointerEvent())
                                indicatorDragged = false
                                settle()
                                if (released) {
                                    val target = if (dragging) positionAt(lastX).roundToInt() else indexAt(downX)
                                    lens.moveTo(target.toFloat())
                                    val tapped = !dragging &&
                                        releasedAt - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                                    if (target != shown || tapped) select(target)
                                } else {
                                    lens.glideTo(shown.toFloat())
                                    lens.release()
                                }
                            } catch (error: CancellationException) {
                                lens.glideTo(shown.toFloat())
                                lens.release()
                                settle()
                                indicatorDragged = false
                                throw error
                            }
                        }
                    },
                ) {
                    val colors = LocalOolongColors.current
                    val accent = colors.emphasis
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((lens.value * itemWidthPx).roundToInt(), 0) }
                            .size(width = itemWidth, height = itemHeight)
                            .graphicsLayer { alpha = 1f - lens.pressProgress }
                            .background(accent.copy(alpha = 0.12f), NavPillShape),
                    )
                    Row(modifier = Modifier.selectableGroup()) {
                        NavigationItems.forEachIndexed { index, item ->
                            val selected = index == currentPosition
                            val contentColor = if (index == highlighted) accent
                                else colors.textSecondary
                            Column(
                                modifier = Modifier
                                    .size(width = itemWidth, height = itemHeight)
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Tab
                                        if (index == 2 && unreadCount > 0) contentDescription = "消息，$unreadCount 条未读"
                                        this.selected = selected
                                        onClick(label = item.label) {
                                            select(index)
                                            true
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box {
                                    Icon(
                                        painter = rememberAnimatedVectorPainter(
                                            animatedImageVector = AnimatedImageVector.animatedVectorResource(item.icon),
                                            atEnd = selected,
                                        ),
                                        contentDescription = if (fraction < 1f || index == 2 && unreadCount > 0)
                                            null else item.label,
                                        tint = contentColor,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    if (index == 2) {
                                        UnreadBadge(unreadCount, modifier = Modifier.align(Alignment.TopEnd))
                                    }
                                }
                                if (fraction < 1f) {
                                    Text(
                                        text = item.label,
                                        color = contentColor,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 1,
                                        modifier = Modifier.height(14.dp * (1f - fraction))
                                            .graphicsLayer { alpha = (1f - fraction * 2f).coerceAtLeast(0f) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val lensGlass = isLensGlass()
            val lensWidth = itemWidth * if (lensGlass) lens.scaleX * lens.stretchX else 1f
            val lensHeight = itemHeight * if (lensGlass) lens.scaleY * lens.stretchY else 1f
            val lensOptics = remember(itemHeight) { liquidLensOptics(itemHeight * LensScale) }
            // Avoid drawing the full-quality glass effect when this lens is invisible.
            if (lens.pressProgress > 0f) {
                Box(modifier = Modifier.matchParentSize()) {
                    Box(
                        modifier = Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .offset {
                                val padding = NavPillPadding.roundToPx()
                                val grownX = ((lensWidth - itemWidth) / 2).roundToPx()
                                val grownY = ((lensHeight - itemHeight) / 2).roundToPx()
                                IntOffset((lens.value * itemWidthPx).roundToInt() + padding - grownX, padding - grownY)
                            }
                            .size(width = lensWidth, height = lensHeight)
                            .graphicsLayer { alpha = lens.pressProgress }
                            .glassLens(NavPillShape, lensOptics),
                    )
                }
            }
        }
    }
}


@Composable
private fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReduceMotion.current
    var shown by remember { mutableStateOf("") }
    if (count > 0) shown = if (count > 99) "99+" else count.toString()
    AnimatedVisibility(
        visible = count > 0,
        enter = if (reducedMotion) fadeIn(Motion.fadeIn()) else
            fadeIn(Motion.fadeIn()) + scaleIn(Motion.pop(), initialScale = 0.4f),
        exit = if (reducedMotion) fadeOut(Motion.fadeOut()) else
            fadeOut(Motion.fadeOut()) + scaleOut(Motion.dismiss(), targetScale = 0.4f),
        modifier = modifier.offset(x = 5.dp, y = (-1).dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.heightIn(min = 14.dp).widthIn(min = 14.dp)
                .background(LocalOolongColors.current.emphasis, CircleShape).padding(horizontal = 3.dp),
        ) {
            Text(shown, fontSize = 10.sp, lineHeight = 14.sp, color = Color.White, maxLines = 1)
        }
    }
}
