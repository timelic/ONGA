// Adapted from Oolong caaa39ef (GPL-3.0), ui/thread/ThreadList.kt.
package com.bugenzhao.mnga.ui.reader

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.R
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback

@Composable
internal fun ReplySortSwitch(newestFirst: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalOolongColors.current
    val track by animateColorAsState(
        if (newestFirst) colors.text.copy(alpha = 0.12f) else colors.chip, Motion.snap(), label = "sortTrack",
    )
    val turn by animateFloatAsState(if (newestFirst) 1f else 0f, Motion.snap(), label = "sortTurn")
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val label = "倒序浏览"
    Box(
        modifier.size(38.dp)
            .background(track, CircleShape)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = null,
                indication = PressFeedback.overlay(CircleShape),
                onClickLabel = label,
                role = Role.Switch,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                },
                onClick = {
                    haptics.performHapticFeedback(if (newestFirst) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                    Toast.makeText(context, if (newestFirst) "最早在前" else "最新在前", Toast.LENGTH_SHORT).show()
                    onToggle()
                },
            )
            .semantics {
                contentDescription = label
                toggleableState = ToggleableState(newestFirst)
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.oolong_thread_sort),
            contentDescription = null,
            tint = if (newestFirst) colors.text else colors.textSecondary,
            modifier = Modifier.graphicsLayer { scaleY = 1f - 2f * turn },
        )
    }
}
