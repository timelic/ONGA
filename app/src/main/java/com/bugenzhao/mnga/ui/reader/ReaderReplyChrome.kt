// Adapted from Oolong's ui/reply/ReplyChrome.kt and ReplyComposer.kt, GPL-3.0.
package com.bugenzhao.mnga.ui.reader

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onSizeChanged
import com.bugenzhao.mnga.ui.chrome.LocalToastFloors

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import com.bugenzhao.mnga.ui.chrome.oolongFloatingGlass
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale

private val ReplyCapsuleHeight = 52.dp
private val ReplySideMargin = 16.dp
private val ReplyBottomMargin = 8.dp
internal val ReplyChromeBarHeight = ReplyCapsuleHeight + ReplyBottomMargin * 2
private val ComposerCorner = 24.dp
private val MenuWidth = 420.dp

@Composable
internal fun ReaderReplyChrome(
    opened: Boolean,
    placeholder: String,
    draft: String,
    onDraft: (String) -> Unit,
    onOpen: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
    sending: Boolean,
    error: String?,
    confirmSend: Boolean,
    more: Boolean,
    onMore: (Boolean) -> Unit,
    onShare: () -> Unit,
    authorOnly: Boolean,
    onAuthorOnlyChange: ((Boolean) -> Unit)?,
    favorited: Boolean,
    onFavorite: (() -> Unit)?,
    reversed: Boolean,
    onReverse: (() -> Unit)?,
    startPadding: Dp,
    endPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val floors = LocalToastFloors.current
    val floorOwner = remember { Any() }
    DisposableEffect(floors) { onDispose { floors?.remove(floorOwner) } }
    val reduceMotion = LocalReduceMotion.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val ime = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val open by animateFloatAsState(
        targetValue = if (opened) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else if (opened) Motion.morph() else Motion.dismiss(),
        label = "reply glass",
    )
    val menuOpen by animateFloatAsState(
        targetValue = if (more && !opened) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else if (more) Motion.morph() else Motion.dismiss(),
        label = "thread more",
    )
    val closeEditor = {
        if (!sending) {
            keyboard?.hide()
            focus.clearFocus()
            onDismiss()
        }
    }
    BackHandler(enabled = opened || more) {
        if (opened) closeEditor() else onMore(false)
    }
    val progress = open.coerceIn(0f, 1f)
    val dock = ((ime - bottomPadding).value / 40f).coerceIn(0f, 1f) * progress
    val side = lerp(lerp(ReplySideMargin, ReplyBottomMargin, progress), 0.dp, dock)
    val bottom = maxOf(bottomPadding, ime) + lerp(ReplyBottomMargin, 0.dp, dock)
    BoxWithConstraints(
        modifier.onSizeChanged { floors?.report(floorOwner, it.height) }.fillMaxWidth().padding(start = startPadding + side, end = endPadding + side, bottom = bottom),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val actionsAtRest = ReplyCapsuleHeight
        val grow = menuOpen.coerceIn(0f, 1f)
        val dissolve = (grow * 1.4f).coerceIn(0f, 1f)
        val menuWidth = MenuWidth.coerceAtMost(maxWidth)
        val actionWidth = lerp(actionsAtRest.coerceAtMost(maxWidth), menuWidth, grow)
        val actionHeight = ReplyCapsuleHeight + ThreadMenuContentHeight * grow
        val actionShape = SmoothCornerShape(26.dp)
        if (!opened && open < 0.01f) {
            Box(
                Modifier.align(Alignment.BottomEnd).width(actionWidth).height(actionHeight)
                    .oolongFloatingGlass(actionShape).clip(actionShape),
            ) {
                if (more || grow > 0f) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(bottom = ReplyCapsuleHeight)
                            .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                            .width(menuWidth).graphicsLayer { alpha = grow },
                    ) {
                        OolongThreadMenu(
                            authorOnly, onAuthorOnlyChange, favorited, onFavorite,
                            reversed, onReverse, onShare, enabled = more,
                        )
                    }
                }
            }
            // Both icons share a fixed anchor while the glass expands behind them.
            Box(Modifier.align(Alignment.BottomEnd).size(actionsAtRest), contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = { onMore(!more) },
                    modifier = Modifier.semantics { contentDescription = if (more) "关闭更多" else "更多" },
                ) {
                    Box(Modifier.size(24.dp)) {
                        Icon(Icons.Default.MoreVert, null, Modifier.graphicsLayer {
                            alpha = 1f - grow
                            if (!reduceMotion) rotationZ = 90f * grow
                        })
                        Icon(Icons.Default.Close, null, Modifier.graphicsLayer {
                            alpha = grow
                            if (!reduceMotion) rotationZ = -45f * (1f - grow)
                        })
                    }
                }
            }
        }

        if (onOpen != null && (dissolve < 1f || opened)) {
            val compactWidth = (maxWidth - actionsAtRest - 8.dp).coerceAtLeast(0.dp)
            val width = lerp(compactWidth, maxWidth, progress)
            val radius = lerp(ReplyCapsuleHeight / 2, ComposerCorner, progress)
            val upper = CornerSize(radius)
            val lower = CornerSize(lerp(radius, 0.dp, dock))
            val shape = SmoothCornerShape(upper, upper, lower, lower)
            AnimatedContent(
                targetState = opened,
                modifier = Modifier.align(Alignment.BottomStart).width(width)
                    .zIndex(-1f)
                    .graphicsLayer { alpha = if (opened) 1f else 1f - dissolve }
                    .oolongFloatingGlass(shape)
                    .clip(shape),
                transitionSpec = {
                    (fadeIn(Motion.fadeIn()) togetherWith fadeOut(Motion.fadeOut()))
                        .using(SizeTransform(clip = true) { _, _ ->
                            if (reduceMotion) snap() else if (targetState) Motion.morph() else Motion.dismiss()
                        })
                },
                contentAlignment = Alignment.BottomStart,
                label = "reply expansion",
            ) { editing ->
                if (editing) {
                    InlineReplyEditor(
                        placeholder, draft, onDraft, closeEditor, onSend, sending, error, confirmSend,
                        active = opened,
                    )
                } else {
                    val saved = draft.isNotBlank()
                    Row(
                        modifier = Modifier.height(ReplyCapsuleHeight).fillMaxWidth()
                            .clickable(
                                enabled = !more && dissolve == 0f,
                                role = Role.Button,
                                onClickLabel = "回复主题",
                                onClick = onOpen,
                            )
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (saved) "草稿  " + draft.trim().replace('\n', ' ') else "评论一番",
                            modifier = Modifier.graphicsLayer {
                                if (!reduceMotion && dissolve > 0f) {
                                    val scale = 1f - 0.25f * dissolve
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    val radiusPx = 6.dp.toPx() * dissolve
                                    renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Decal)
                                }
                            },
                            style = TextStyles.label,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineReplyEditor(
    placeholder: String,
    draft: String,
    onDraft: (String) -> Unit,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
    sending: Boolean,
    error: String?,
    confirmSend: Boolean,
    active: Boolean,
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var confirming by rememberSaveable { mutableStateOf(false) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { delta -> dragged += delta }
    val dismissDistance = with(LocalDensity.current) { 36.dp.toPx() }
    LaunchedEffect(active) {
        if (active) {
            withFrameNanos { }
            requester.requestFocus()
            keyboard?.show()
        } else {
            keyboard?.hide()
            focus.clearFocus()
        }
    }

    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colors.surface.copy(alpha = 0.25f)),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(20.dp).draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                enabled = active && !sending,
                onDragStarted = { dragged = 0f },
                onDragStopped = { velocity ->
                    if (dragged > dismissDistance || velocity > dismissDistance * 15) onDismiss()
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            Spacer(
                Modifier.size(width = 36.dp, height = 4.dp).background(
                    MaterialTheme.colors.onSurface.copy(alpha = 0.27f), SmoothCornerShape.Capsule,
                ),
            )
        }
        if (!error.isNullOrBlank()) {
            Text(
                error,
                color = MaterialTheme.colors.error,
                style = TextStyles.caption,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        BasicTextField(
            value = draft,
            onValueChange = {
                confirming = false
                onDraft(it)
            },
            enabled = active && !sending,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .heightIn(min = 38.dp, max = 140.dp).focusRequester(requester)
                .semantics { contentDescription = "回复内容" },
            textStyle = TextStyles.body.copy(color = MaterialTheme.colors.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            decorationBox = { edit ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
                    if (draft.isEmpty()) {
                        Text(
                            placeholder,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.55f),
                            style = TextStyles.body,
                        )
                    }
                    edit()
                }
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (confirming) {
                Text(
                    "确认发送这条回复？",
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    color = MaterialTheme.colors.onSurface,
                    style = TextStyles.caption,
                )
                TextButton(onClick = { confirming = false }, enabled = active && !sending) { Text("取消") }
            } else {
                TextButton(onClick = onDismiss, enabled = active && !sending) { Text("关闭") }
                Spacer(Modifier.weight(1f))
            }
            val enabled = active && !sending && draft.isNotBlank()
            if (confirming) {
                TextButton(
                    enabled = enabled,
                    onClick = {
                        confirming = false
                        onSend()
                    },
                ) {
                    Text("确认发送", style = TextStyles.label)
                }
            } else {
                SendReplyButton(sending, enabled) {
                    if (confirmSend) confirming = true else onSend()
                }
            }
        }
    }
}

// Same 40dp pressable send disk and arrow-to-loader treatment as ReplyComposer.kt.
@Composable
private fun SendReplyButton(sending: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colors.onSurface
    val foreground = MaterialTheme.colors.surface
    val press = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        if (enabled || sending) ink else ink.copy(alpha = 0.25f),
        Motion.snap(),
        label = "send button",
    )
    Box(
        modifier = Modifier.pressScale(press).size(40.dp).clip(CircleShape).background(background)
            .clickable(
                interactionSource = press,
                indication = PressFeedback.overlay(CircleShape),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = sending,
            transitionSpec = { fadeIn(Motion.fadeIn()) togetherWith fadeOut(Motion.fadeOut()) },
            contentAlignment = Alignment.Center,
            label = "send progress",
        ) { busy ->
            if (busy) WavyLoader(color = foreground)
            else Icon(Icons.Default.ArrowUpward, "发送", Modifier.size(22.dp), tint = foreground)
        }
    }
}
