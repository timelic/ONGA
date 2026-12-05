// Adapted from Oolong's MediaGlass.kt (GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.HazeState
import oolong.core.designsystem.theme.SmoothCornerShape

@Composable
fun ProvideMediaGlass(state: HazeState, content: @Composable () -> Unit) {
    val colors = LocalOolongColors.current
    val tone = Color(0xFF3A3B40)
    val chrome = remember(colors) { colors.copy(background = tone, text = Color.White, topBarContent = Color.White, dark = true) }
    val material = MaterialTheme.colors.copy(background = tone, onBackground = Color.White, isLight = false)
    val source = remember(state) { GlassSource(state) }
    CompositionLocalProvider(LocalOolongColors provides chrome, LocalGlassSource provides source) {
        MaterialTheme(colors = material) { ProvideGlassAppearance(content) }
    }
}

@Composable
fun MediaGlassActions(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.mediaGlass(SmoothCornerShape.Capsule, true), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides Color.White, LocalPressedByGlass provides true) { content() }
    }
}

@Composable
fun MediaGlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp,
    enabled: Boolean = true, onClickLabel: String? = null, content: @Composable BoxScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(modifier.size(size).mediaGlass(CircleShape, enabled).clip(CircleShape)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled,
            onClickLabel = onClickLabel, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
    }
}

@Composable
fun MediaGlassPill(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    onClickLabel: String? = null, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(modifier.mediaGlass(SmoothCornerShape.Capsule, onClick != null).then(
        if (onClick == null) Modifier else Modifier.clickable(interactionSource = interaction, indication = null,
            onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
    }
}
