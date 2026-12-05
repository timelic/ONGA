package com.bugenzhao.mnga.ui.reader

// Adapted from Oolong caaa39ef (GPL-3.0), ToggleIcon.kt and ThreadChrome.kt.
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.PostVote
import com.bugenzhao.mnga.PostVotes
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale

@Composable
internal fun FloorVoteActions(votes: PostVotes, pending: Boolean, onVote: (PostVote) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        val score = votes.netScore
        if (votes.likes == null && votes.dislikes == null && score != null) {
            Text("净分 $score", color = MaterialTheme.colors.onBackground.copy(alpha = 0.60f), style = TextStyles.footnote)
        }
        FloorVoteButton("点赞", votes.likes, votes.mine == PostVote.Like, pending,
            Icons.Outlined.ThumbUp, Icons.Filled.ThumbUp) { onVote(PostVote.Like) }
        FloorVoteButton("点踩", null, votes.mine == PostVote.Dislike, pending,
            Icons.Outlined.ThumbDown, Icons.Filled.ThumbDown) { onVote(PostVote.Dislike) }
    }
}

@Composable
private fun FloorVoteButton(
    label: String,
    count: Int?,
    checked: Boolean,
    pending: Boolean,
    outline: ImageVector,
    filled: ImageVector,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colors
    val tint by animateColorAsState(
        if (checked) colors.primary else colors.onBackground.copy(alpha = 0.60f),
        Motion.snap(), label = "floor vote color",
    )
    val progress by animateFloatAsState(
        if (checked) 1f else 0f,
        if (checked) Motion.pop() else Motion.dismiss(),
        label = "floor vote icon",
    )
    val reduceMotion = LocalReduceMotion.current
    val shape = SmoothCornerShape.Capsule
    val press = remember { MutableInteractionSource() }
    Row(
        Modifier.heightIn(min = 28.dp).pressScale(press).clip(shape).clickable(
            enabled = !pending, role = Role.Button, interactionSource = press,
            indication = PressFeedback.overlay(shape),
            onClickLabel = if (checked) "取消$label" else label, onClick = onClick,
        ).semantics(mergeDescendants = true) {
            contentDescription = label
            stateDescription = if (pending) "提交中" else if (checked) "已$label" else "未$label"
        }.padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(14.dp)) {
            Icon(outline, null, Modifier.graphicsLayer { alpha = (1f - progress).coerceIn(0f, 1f) }, tint)
            Icon(filled, null, Modifier.graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                if (!reduceMotion) {
                    val scale = 0.65f + 0.35f * progress.coerceAtLeast(0f)
                    scaleX = scale
                    scaleY = scale
                }
            }, tint)
        }
        if (count != null) Text(count.toString(), color = tint, style = TextStyles.footnote)
    }
}
