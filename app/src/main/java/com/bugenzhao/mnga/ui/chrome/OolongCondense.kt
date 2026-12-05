package com.bugenzhao.mnga.ui.chrome

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion


/**
 * Comes into focus: from blurred, a little lower and smaller, and transparent, to sharp as
 * [progress] goes from 0 to 1. Blur is drawn from Android 12; before, it only fades and rises.
 * The layer is drawn with room around the content, which the blur spreads into instead of being
 * cut off square at the content's edges; the room takes no space in the layout.
 */
@Composable
fun Modifier.condense(
    progress: () -> Float,
    blur: Dp,
    rise: Dp = 0.dp,
    scale: Float = 1f,
    fadeFaster: Float = 1f,
): Modifier {
    // With motion reduced it only fades
    if (LocalReduceMotion.current) return graphicsLayer { alpha = (progress() * fadeFaster).coerceIn(0f, 1f) }
    return condensing(progress, blur, rise, scale, fadeFaster)
}

private fun Modifier.condensing(progress: () -> Float, blur: Dp, rise: Dp, scale: Float, fadeFaster: Float): Modifier = this
    .layout { measurable, constraints ->
        val room = (blur * 2).roundToPx()
        val placeable = measurable.measure(constraints.offset(room * 2, room * 2))
        layout((placeable.width - room * 2).coerceAtLeast(0), (placeable.height - room * 2).coerceAtLeast(0)) {
            placeable.place(-room, -room)
        }
    }
    .graphicsLayer {
        val p = progress()
        alpha = (p * fadeFaster).coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val s = lerp(scale, 1f, p)
        scaleX = s
        scaleY = s
        val radius = (1f - p.coerceAtMost(1f)) * blur.toPx()
        renderEffect = if (radius > .5f) BlurEffect(radius, radius, TileMode.Decal) else null
    }
    .padding(blur * 2)

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** How blurred content is as it leaves, and as it starts to come into focus. */
private val RefocusBlur = 6.dp

/**
 * Shows [targetState], swapping it in place by refocusing: the old content blurs and fades away,
 * the new one comes from blurred and a little smaller into focus. Blur is drawn from Android 12;
 * before, the content only fades and grows.
 */
@Composable
fun <T> Refocus(
    targetState: T,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    contentKey: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) {
    // With motion reduced the two only cross-fade
    val reduced = LocalReduceMotion.current
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        contentAlignment = contentAlignment,
        contentKey = contentKey,
        transitionSpec = {
            val enter = if (reduced) fadeIn(Motion.fadeIn()) else fadeIn(Motion.fadeIn()) + scaleIn(Motion.settle(), initialScale = 0.92f)
            enter togetherWith fadeOut(Motion.fadeOut()) using SizeTransform(clip = false) { _, _ -> Motion.settle() }
        },
        label = "Refocus",
    ) { state ->
        val blur by transition.animateFloat(transitionSpec = { Motion.settle() }, label = "RefocusBlur") {
            if (it == EnterExitState.Visible || reduced) 0f else 1f
        }
        Box(modifier = Modifier.blurred({ blur })) { content(state) }
    }
}

/**
 * Blurs the content by [amount] of [RefocusBlur], drawing it with room around it for the blur to
 * spread into instead of being cut off square; the room takes no space in the layout.
 */
private fun Modifier.blurred(amount: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val room = (RefocusBlur * 2).roundToPx()
        val placeable = measurable.measure(constraints.offset(room * 2, room * 2))
        layout(
            constraints.constrainWidth(placeable.width - room * 2),
            constraints.constrainHeight(placeable.height - room * 2),
        ) { placeable.place(-room, -room) }
    }
    .graphicsLayer {
        val radius = amount() * RefocusBlur.toPx()
        renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
    }
    .padding(RefocusBlur * 2)

private val RevealBlur = 10.dp

/**
 * Shows [value]'s content in place while it is not null (design-system.md §7.2): the space opens
 * on `settle` and the content condenses in from a blur; going, the space closes on `dismiss` and
 * the content blurs away, still showing the last value. A value with another [contentKey] while
 * shown fades over in place; by default the content just takes the new value, as a list does. With motion reduced the content only
 * fades; the space still opens and closes, so what follows moves rather than jumps.
 */
@Composable
fun <T : Any> Reveal(
    value: T?,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any? = { Unit },
    content: @Composable (T) -> Unit,
) {
    var shown by remember { mutableStateOf(value) }
    if (value != null) shown = value
    val progress = remember { Animatable(if (value != null) 1f else 0f, Motion.ProgressThreshold) }
    LaunchedEffect(value != null) {
        if (value != null) {
            progress.animateTo(1f, Motion.settle(Motion.ProgressThreshold))
        } else {
            progress.animateTo(0f, Motion.dismiss(Motion.ProgressThreshold))
            shown = null
        }
    }
    val last = shown ?: return
    val reduced = LocalReduceMotion.current
    Layout(
        modifier = modifier.clipToBounds(),
        content = {
            Box(
                modifier = Modifier
                    .wrapContentHeight(unbounded = true)
                    .graphicsLayer {
                        val f = progress.value.coerceIn(0f, 1f)
                        alpha = ((f - 0.3f) / 0.7f).coerceIn(0f, 1f)
                        if (!reduced) {
                            val scale = 0.96f + 0.04f * f
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            val radius = RevealBlur.toPx() * (1f - f)
                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radius > 0.5f) BlurEffect(radius, radius) else null
                        }
                    },
            ) {
                // Another value while shown fades over in place, the space easing to its size
                AnimatedContent(
                    targetState = last,
                    transitionSpec = { fadeIn(Motion.fadeIn()) togetherWith fadeOut(Motion.fadeOut()) using SizeTransform(clip = false) { _, _ -> Motion.settle() } },
                    contentKey = contentKey,
                    label = "RevealValue",
                ) { content(it) }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val height = (placeable.height * progress.value.coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, height) { placeable.place(0, 0) }
    }
}