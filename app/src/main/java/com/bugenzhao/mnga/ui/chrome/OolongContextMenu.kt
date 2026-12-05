// Tap menus adapted from HuanCheng65/Oolong ContextMenu.kt and ContextMenuTriggers.kt (GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.rememberHazeState
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.Dimens
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale
import kotlin.math.roundToInt

internal data class OolongMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val leading: (@Composable () -> Unit)? = null,
    val selected: Boolean? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

internal class MenuRequest(
    val owner: OolongMenuAnchor,
    val label: String,
    val anchor: Rect,
    val items: List<OolongMenuItem>,
    val icon: ImageVector?,
    val iconTint: Color,
)

@Stable
internal class OolongMenus {
    var request by mutableStateOf<MenuRequest?>(null)
}

private val LocalOolongMenus = staticCompositionLocalOf<OolongMenus?> { null }

@Stable
internal class OolongMenuAnchor(private val menus: OolongMenus?) {
    internal var bounds = Rect.Zero

    val open: Boolean get() = menus?.request?.owner === this

    fun show(label: String, items: List<OolongMenuItem>, icon: ImageVector? = null, iconTint: Color = Color.Unspecified) {
        if (menus?.request == null && !bounds.isEmpty && items.isNotEmpty()) {
            menus?.request = MenuRequest(this, label, bounds, items, icon, iconTint)
        }
    }

    internal fun clear() {
        if (open) menus?.request = null
    }
}

@Composable
internal fun rememberOolongMenuAnchor(): OolongMenuAnchor {
    val menus = LocalOolongMenus.current
    val anchor = remember(menus) { OolongMenuAnchor(menus) }
    DisposableEffect(anchor) { onDispose { anchor.clear() } }
    return anchor
}

internal fun Modifier.oolongMenuAnchor(anchor: OolongMenuAnchor): Modifier =
    onGloballyPositioned { anchor.bounds = it.boundsInWindow() }

@Composable
internal fun OolongMenuHost(content: @Composable () -> Unit) {
    val menus = remember { OolongMenus() }
    val haze = rememberHazeState()
    val source = remember(haze) { GlassSource(haze) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val request = menus.request
    CompositionLocalProvider(LocalOolongMenus provides menus) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
            CompositionLocalProvider(LocalGlassSource provides if (request != null) source else null) {
                val modal = if (request != null) Modifier.clearAndSetSemantics {} else Modifier
                Box(Modifier.fillMaxSize().oolongGlassContent().then(modal)) { content() }
            }
            if (request != null) {
                CompositionLocalProvider(LocalGlassSource provides source) {
                    ProvideGlassAppearance {
                        OolongMenuOverlay(request, origin)
                    }
                }
            }
        }
    }
}

@Composable
private fun OolongMenuOverlay(request: MenuRequest, origin: Offset) {
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val colors = LocalOolongColors.current
    val insets = WindowInsets.safeDrawing
    val progress = remember(request) { Animatable(0f) }
    var closing by remember(request) { mutableStateOf(false) }
    var action by remember(request) { mutableStateOf<(() -> Unit)?>(null) }
    val rowsRevealed by remember(progress, reduceMotion) {
        derivedStateOf { reduceMotion || progress.value >= 0.5f }
    }
    val focus = remember(request) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val firstEnabled = request.items.indexOfFirst(OolongMenuItem::enabled)

    LaunchedEffect(request, closing, reduceMotion) {
        if (closing) {
            progress.animateTo(0f, if (reduceMotion) Motion.fadeOut() else Motion.dismiss())
            val selected = action
            request.owner.clear()
            selected?.invoke()
        } else {
            progress.animateTo(1f, if (reduceMotion) Motion.fadeIn() else Motion.morph())
        }
    }
    LaunchedEffect(rowsRevealed, request) {
        if (rowsRevealed && !closing && firstEnabled >= 0 && inputMode.inputMode == InputMode.Keyboard) {
            focus.requestFocus()
        }
    }
    BackHandler { closing = true }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (colors.dark) 0.20f else 0.09f))
                .clickable(interactionSource = null, indication = null, onClick = { closing = true })
                .clearAndSetSemantics {},
        )
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Column(
                    Modifier.fillMaxWidth()
                        .shadow(10.dp, Corners.lg, clip = false)
                        .oolongFloatingGlass(Corners.lg)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 5.dp)
                        .focusGroup()
                        .semantics { paneTitle = request.label }
                        // Keep the panel's padding from acting as an outside tap.
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                ) {
                    request.items.forEachIndexed { index, item ->
                        MenuRow(item, rowsRevealed && !closing, if (index == firstEnabled) {
                            Modifier.focusRequester(focus)
                        } else Modifier, opacity = {
                            if (reduceMotion) 1f else ((progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        }) {
                            if (!closing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                action = item.onClick
                                closing = true
                            }
                        }
                    }
                }
                request.icon?.let {
                    Icon(it, contentDescription = null, tint = request.iconTint, modifier = Modifier.size(24.dp))
                }
            },
        ) { children, constraints ->
            val margin = 8.dp.roundToPx()
            val left = insets.getLeft(this, layoutDirection) + margin
            val top = insets.getTop(this) + margin
            val right = (constraints.maxWidth - insets.getRight(this, layoutDirection) - margin).coerceAtLeast(left)
            val bottom = (constraints.maxHeight - insets.getBottom(this) - margin).coerceAtLeast(top)
            val width = (right - left).coerceAtMost(232.dp.roundToPx())
            val panel = children.first().measure(Constraints.fixedWidth(width).copy(maxHeight = bottom - top))
            val icon = children.getOrNull(1)?.measure(Constraints())
            val anchor = request.anchor.translate(-origin)
            val end = if (layoutDirection == LayoutDirection.Ltr) anchor.right - width else anchor.left
            val x = end.roundToInt().coerceIn(left, right - width)
            val y = (if (anchor.top + panel.height <= bottom) anchor.top else anchor.bottom - panel.height)
                .roundToInt().coerceIn(top, bottom - panel.height)

            layout(constraints.maxWidth, constraints.maxHeight) {
                panel.placeWithLayer(x, y) {
                    val p = progress.value.coerceIn(0f, 1.025f)
                    if (reduceMotion) {
                        alpha = p.coerceAtMost(1f)
                    } else {
                        val startWidth = anchor.width.coerceIn(1f, width.coerceAtLeast(1).toFloat())
                        val startHeight = anchor.height.coerceIn(1f, panel.height.coerceAtLeast(1).toFloat())
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = lerp(startWidth / width.coerceAtLeast(1), 1f, p)
                        scaleY = lerp(startHeight / panel.height.coerceAtLeast(1), 1f, p)
                        translationX = lerp(anchor.center.x - startWidth / 2 - x, 0f, p)
                        translationY = lerp(anchor.center.y - startHeight / 2 - y, 0f, p)
                    }
                }
                if (icon != null && !reduceMotion) {
                    icon.placeWithLayer(
                        (anchor.center.x - icon.width / 2f).roundToInt(),
                        (anchor.center.y - icon.height / 2f).roundToInt(),
                    ) {
                        alpha = (1f - progress.value * 2.5f).coerceIn(0f, 1f)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    item: OolongMenuItem,
    interactive: Boolean,
    modifier: Modifier,
    opacity: () -> Float,
    onClick: () -> Unit,
) {
    val colors = LocalOolongColors.current
    val press = remember { MutableInteractionSource() }
    val tint = when {
        !item.enabled -> colors.text.copy(alpha = 0.38f)
        item.selected == true -> colors.emphasis
        else -> colors.text
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .heightIn(min = Dimens.MinTouchTarget)
            .graphicsLayer { alpha = opacity() }
            .pressScale(press)
            .background(if (item.selected == true) colors.chip else Color.Transparent, Corners.md)
            .clickable(
                interactionSource = press,
                indication = PressFeedback.overlay(Corners.md),
                enabled = interactive && item.enabled,
                role = if (item.selected != null) Role.RadioButton else Role.Button,
                onClick = onClick,
            )
            .semantics { item.selected?.let { selected = it } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (item.leading != null) item.leading.invoke()
        else if (item.icon != null) Icon(item.icon, null, Modifier.size(20.dp), tint)
        Text(item.label, Modifier.weight(1f), style = TextStyles.bodyCompact, color = tint)
        if (item.selected == true) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint)
    }
}
