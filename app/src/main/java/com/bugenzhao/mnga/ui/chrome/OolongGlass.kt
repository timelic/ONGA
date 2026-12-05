// Ported from Oolong's Glass.kt (caaa39ef, GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bugenzhao.mnga.ui.settings.DefaultGlassClarity
import com.bugenzhao.mnga.ui.settings.GlassMode
import com.bugenzhao.mnga.ui.settings.LocalAppearance
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeSourceSelection
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.SmoothCornerShape

private enum class Tier { Glass, Blur, Solid }

@Composable
private fun glassFrost(): Float {
    val clarity = LocalAppearance.current.glassClarity
    return if (clarity < DefaultGlassClarity) lerp(2f, 1f, clarity / DefaultGlassClarity)
    else lerp(1f, 0.25f, (clarity - DefaultGlassClarity) / (1f - DefaultGlassClarity))
}

@Composable
private fun tier(): Tier {
    val supported = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Tier.Glass
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Tier.Blur
        else -> Tier.Solid
    }
    val preferred = when (LocalAppearance.current.glass) {
        GlassMode.Blur -> Tier.Blur
        GlassMode.Solid -> Tier.Solid
        else -> Tier.Glass
    }
    return maxOf(supported, preferred)
}

private const val LensTargetZIndex = 1f

@OptIn(ExperimentalHazeApi::class)
internal class GlassSource(val state: HazeState, val key: Any? = null) {
    val input = if (key == null) HazeInput.Sources(state) else HazeInput.Sources(state, HazeSourceSelection.Behind.where { it.key === key })
    // A lens above the pill samples it, whereas the pill itself samples only the page.
    val belowLensTargets = HazeInput.Sources(
        state,
        HazeSourceSelection.Behind.where { it.zIndex < LensTargetZIndex && (key == null || it.key === key) },
    )
}

internal val LocalGlassSource = staticCompositionLocalOf<GlassSource?> { null }

@Composable
internal fun isLensGlass(): Boolean = LocalGlassSource.current != null && tier() == Tier.Glass

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.lensTarget(): Modifier {
    val source = LocalGlassSource.current
    if (source == null || tier() != Tier.Glass) return this
    return hazeSource(source.state, zIndex = LensTargetZIndex)
}

/**
 * Marks scrollable content that is drawn separately from its floating controls.
 * The containing scaffold should have sampleContent disabled.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.oolongGlassContent(): Modifier {
    val source = LocalGlassSource.current ?: return this
    return if (tier() == Tier.Solid) this else hazeSource(source.state)
}

/** Oolong's glass uses the app's choice of day or night highlights. */
@Composable
internal fun ProvideGlassAppearance(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val night = !MaterialTheme.colors.isLight
    val stored = remember(configuration, night) {
        Configuration(configuration).apply {
            val display = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or display
        }
    }
    CompositionLocalProvider(LocalConfiguration provides stored, content = content)
}

@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.oolongFloatingGlass(shape: Shape): Modifier = floatingGlass(shape)

private val LightAbove = BiasAlignment(horizontalBias = 0f, verticalBias = 8f)

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.floatingGlass(shape: Shape, touchLight: InteractionSource? = null): Modifier {
    val source = LocalGlassSource.current
    val background = MaterialTheme.colors.background
    val frost = glassFrost()
    val edge = if (MaterialTheme.colors.isLight) Color.Black.copy(alpha = 0.06f)
        else Color.White.copy(alpha = 0.10f)
    return when (if (source == null) Tier.Solid else tier()) {
        Tier.Glass -> {
            val style = remember(shape, background, touchLight != null, frost) {
                GlassStyle.regular.then {
                    shape(shape.circular())
                    backgroundColor(background)
                    lightPosition(LightAbove)
                    optics { copy(depth = OpticalSizeValue.Fixed(1f), blurRadius = OpticalSizeValue.Fixed(4.dp * frost)) }
                    if (frost > 1f) tint(background.copy(alpha = 0.5f * (frost - 1f)))
                    if (touchLight != null) {
                        interactionPositionAnimationSpec(snap())
                        pressed {
                            animate(toSpec = Motion.press(), fromSpec = Motion.release()) {
                                lightingIntensity(1f)
                                whitePointDelta(0.15f)
                            }
                        }
                    }
                }
            }
            clip(shape).hazeGlass(
                input = checkNotNull(source).belowLensTargets,
                style = style,
                interactionSource = touchLight,
                interactionTransformTarget = GlassTransformTarget.MaterialAndContent,
            )
        }
        Tier.Blur -> {
            val style = remember(background, frost) {
                HazeBlurStyle {
                    backgroundColor(background)
                    blurRadius(20.dp * frost)
                    noiseFactor(0f)
                    colorEffects(listOf(HazeColorEffect.tint(background.copy(alpha = (0.72f * frost).coerceAtMost(0.92f)))))
                }
            }
            shadow(3.dp, shape, clip = false)
                .clip(shape)
                .hazeBlur(input = checkNotNull(source).belowLensTargets, style = style)
                .border(0.5.dp, edge, shape)
        }
        Tier.Solid -> background(background, shape)
            .border(0.5.dp, edge, shape)
    }
}

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.glassLens(shape: Shape, optics: GlassOptics): Modifier {
    val source = LocalGlassSource.current
    val background = MaterialTheme.colors.background
    if (source == null || tier() != Tier.Glass) {
        val veil = MaterialTheme.colors.onBackground.copy(alpha = 0.10f)
        return drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), veil) }
    }
    val style = remember(shape, background, optics) {
        GlassStyle.clear.then {
            shape(shape.circular())
            backgroundColor(background)
            optics(optics)
        }
    }
    return clip(shape).hazeGlass(
        input = source.input,
        style = style,
        performanceMode = HazePerformanceMode.Quality,
    )
}

/** A pressed control's lens samples its own track and labels. */
@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.controlLens(state: HazeState, shape: Shape, alpha: Float, optics: GlassOptics): Modifier {
    val style = remember(shape, alpha, optics) {
        GlassStyle.clear.then {
            shape(shape.circular())
            backgroundColor(Color.Transparent)
            optics(optics)
            alpha(alpha)
        }
    }
    return clip(shape).hazeGlass(
        input = HazeInput.Sources(state),
        style = style,
        performanceMode = HazePerformanceMode.Quality,
    )
}

@OptIn(ExperimentalHazeApi::class)
internal fun liquidLensOptics(height: Dp): GlassOptics = GlassOptics.clear.copy(
    refractionDisplacement = height * 0.25f,
    refractionProfile = RefractionProfile.Edge(height * 0.36f),
    blurRadius = OpticalSizeValue.Fixed(0.dp),
)

private fun Shape.circular(): RoundedCornerShape = when (this) {
    is RoundedCornerShape -> this
    is SmoothCornerShape -> toCircular()
    else -> RoundedCornerShape(0)
}

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.topBarGlass(shown: () -> Float, stableBlur: Boolean = false): Modifier {
    val background = MaterialTheme.colors.background
    val source = LocalGlassSource.current
    val solid = source == null || tier() == Tier.Solid
    val frost = glassFrost()
    val density = LocalDensity.current
    var height by remember { mutableIntStateOf(0) }
    val measured = onSizeChanged { height = it.height }
    val clear by remember(shown) { derivedStateOf { shown() == 0f } }
    if (clear && !stableBlur) return measured

    // Port Oolong's measured fade: blur stays full beside the title and fades only as it
    // reaches the lower 48 dp. The last 16 dp mask it into the sharp content.
    val fadePixels = with(density) { 48.dp.toPx() }
    val handOffPixels = with(density) { 16.dp.toPx() }
    val blurEdge = if (height > 0) (1f - fadePixels / height).coerceIn(0f, 1f) else 0f
    if (solid) {
        val tint = remember(background, blurEdge) { scrollEdgeTint(background, 0.85f, blurEdge) }
        return measured.graphicsLayer { alpha = shown() }.background(tint)
    }

    val strength by remember(shown) { derivedStateOf { shown() } }
    val progressive = remember(blurEdge) {
        HazeProgressive.verticalGradient(
            easing = { t ->
                val x = if (t <= blurEdge) 0f else ((t - blurEdge) / (1f - blurEdge)).coerceIn(0f, 1f)
                x * x * (3f - 2f * x)
            },
            startIntensity = 1f,
            endIntensity = 0f,
        )
    }
    val handOff = remember(height, handOffPixels) {
        val stop = if (height > 0) (handOffPixels / height).coerceIn(0f, 1f) else 0f
        Brush.verticalGradient(0f to Color.Black, 1f - stop to Color.Black, 1f to Color.Transparent)
    }
    val tintAlpha = (0.5f * frost).coerceAtMost(0.92f)
    val tint = remember(background, tintAlpha) { HazeColorEffect.tint(scrollEdgeTint(background, tintAlpha)) }
    val style = remember(background, progressive, handOff, shown, frost, stableBlur, tint) {
        HazeBlurStyle {
            backgroundColor(background)
            noiseFactor(0f)
            progressive(progressive)
            mask(handOff)
            if (stableBlur) {
                // Keep the blur attached and reuse one kernel while the feed scrolls underneath it.
                blurRadius(12.dp * frost)
                colorEffects(listOf(tint))
                alpha(strength)
            } else {
                blurRadius(12.dp * strength * frost)
                colorEffects(listOf(HazeColorEffect.tint(scrollEdgeTint(background, tintAlpha * strength))))
            }
        }
    }
    return measured.hazeBlur(
        input = checkNotNull(source).belowLensTargets,
        style = style,
        performanceMode = HazePerformanceMode.Performance,
    )
}

// Same smootherstep tint curve used for Oolong's scroll-edge glass.
private fun scrollEdgeTint(color: Color, alpha: Float, heldTo: Float = 0f) = Brush.verticalGradient(
    *Array(33) { index ->
        val t = index / 32f
        val x = if (heldTo >= 1f) 0f else ((t - heldTo) / (1f - heldTo)).coerceIn(0f, 1f)
        val gone = x * x * x * (x * (x * 6f - 15f) + 10f)
        t to color.copy(alpha = alpha * (1f - gone))
    },
)


internal val LocalPressedByGlass = staticCompositionLocalOf { false }

/** Clear, dimmed glass for chrome over media. */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.mediaGlass(shape: Shape, pressable: Boolean = false): Modifier {
    val source = LocalGlassSource.current
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val watch = if (pressable) Modifier.pointerInput(interactions) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val press = PressInteraction.Press(down.position)
            interactions.tryEmit(press)
            try { do { val event = awaitPointerEvent(PointerEventPass.Initial) } while (event.changes.any { it.pressed }) }
            finally { interactions.tryEmit(PressInteraction.Release(press)) }
        }
    } else Modifier
    if (source == null || tier() != Tier.Glass) return then(watch).floatingGlass(shape, if (pressable) interactions else null)
    val style = remember(shape, pressable) {
        GlassStyle.clear.then {
            shape(shape.circular())
            backgroundColor(Color.Black)
            tint(Color.Black.copy(alpha = 0.35f))
            lightPosition(LightAbove)
            if (pressable) pressed {
                animate(toSpec = Motion.press(), fromSpec = Motion.release()) {
                    lightingIntensity(1f)
                    whitePointDelta(0.06f)
                }
            }
        }
    }
    return then(watch).clip(shape).hazeGlass(input = source.input, style = style,
        interactionSource = if (pressable) interactions else null,
        interactionTransformTarget = GlassTransformTarget.MaterialAndContent)
}
