// Adapted from HuanCheng65/Oolong ThreadMenu.kt, GPL-3.0.
package com.bugenzhao.mnga.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale

private val TileHeight = 72.dp
private val MenuTopPadding = 12.dp
internal val ThreadMenuContentHeight = TileHeight + MenuTopPadding
private val TileShape = SmoothCornerShape(14.dp)

@Composable
internal fun OolongThreadMenu(
    authorOnly: Boolean,
    onAuthorOnlyChange: ((Boolean) -> Unit)?,
    favorited: Boolean,
    onFavorite: (() -> Unit)?,
    reversed: Boolean,
    onReverse: (() -> Unit)?,
    onShare: () -> Unit,
    enabled: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = MenuTopPadding)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onAuthorOnlyChange != null) {
                MenuTile("只看楼主", Icons.Default.PersonOutline, authorOnly, Role.Switch, enabled) {
                    onAuthorOnlyChange(!authorOnly)
                }
            }
            if (onFavorite != null) {
                MenuTile(
                    label = if (favorited) "已收藏" else "收藏",
                    image = if (favorited) Icons.Default.Star else Icons.Default.StarOutline,
                    checked = favorited,
                    role = Role.Switch,
                    enabled = enabled,
                    onClick = onFavorite,
                )
            }
            MenuTile("分享", Icons.Default.Share, enabled = enabled, onClick = onShare)
            if (onReverse != null) {
                MenuTile("倒序浏览", Icons.Default.SwapVert, reversed, Role.Switch, enabled, onClick = onReverse)
            }
        }
    }
}

@Composable
private fun RowScope.MenuTile(
    label: String,
    image: ImageVector,
    checked: Boolean = false,
    role: Role = Role.Button,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val ink = MaterialTheme.colors.onSurface
    val accent = MaterialTheme.colors.primary
    val rest = ink.copy(alpha = if (MaterialTheme.colors.isLight) 0.05f else 0.08f)
    val background by animateColorAsState(if (checked) accent.copy(alpha = 0.16f) else rest, Motion.snap(), label = "tileBackground")
    val content by animateColorAsState(if (checked) accent else ink, Motion.snap(), label = "tileContent")
    val press = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val select = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    val action = if (role == Role.Switch) {
        Modifier.toggleable(checked, press, PressFeedback.overlay(TileShape), enabled = enabled, role = role) { select() }
    } else {
        Modifier.clickable(
            interactionSource = press,
            indication = PressFeedback.overlay(TileShape),
            role = role,
            enabled = enabled,
            onClick = select,
        )
    }
    Column(
        modifier = Modifier.weight(1f).height(TileHeight).pressScale(press).clip(TileShape)
            .background(background, TileShape).then(action).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(image, contentDescription = null, tint = content)
        Text(label, style = TextStyles.footnote, color = content, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
