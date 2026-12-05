package com.bugenzhao.mnga.ui.reader

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import com.bugenzhao.mnga.ui.avatar.NgaAvatar
import com.bugenzhao.mnga.ContentBlock
import com.bugenzhao.mnga.PostItem
import com.bugenzhao.mnga.readerBody
import com.bugenzhao.mnga.R
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale

// Adapted from HuanCheng65/Oolong (GPL-3.0), caaa39ef, ThreadFloor.kt (first post and
// timeline floor geometry/behaviour). NGA's BBCode block adapter supplies the post body.
private val Gutter = 52.dp
private val GutterStart = 4.dp
private val FloorAvatarSize = 36.dp
private val FloorTop = 16.dp
private val FloorBottom = 16.dp
private val NameToBody = 8.dp
private val BodyToTime = 12.dp
private val RuleWidth = 1.25.dp
private const val RuleAlpha = 0.16f
private val StickyEndGap = 40.dp
// The original Bebas Regular 2005 file bundled in Oolong, by Ryoichi Tsunekawa.
// https://github.com/dharmatype/Bebas#license
private val FloorNumerals = FontFamily(Font(R.font.oolong_bebas))

/** Title and author first, followed by a wider and larger post body. */
@Composable
internal fun FirstPostContent(
    title: String,
    post: PostItem?,
    author: String,
    authorAvatar: String,
    authorId: String,
    topicId: String,
    postedAt: Long,
    fontScale: Float,
    showImages: Boolean,
    onImage: (String) -> Unit,
    onLink: (ContentBlock.Link) -> Unit,
    onAuthor: (() -> Unit)?,
    poll: @Composable () -> Unit,
    votes: @Composable () -> Unit,
) {
    val name = post?.author?.ifBlank { author } ?: author
    val time = post?.postedAt?.takeIf { it > 0L } ?: postedAt
    val avatar = post?.avatar?.takeIf(String::isNotBlank) ?: authorAvatar
    val authorClick = if (onAuthor != null) Modifier.clickable(onClick = onAuthor) else Modifier
    Column {
        if (title.isNotBlank()) {
            Text(
                text = title,
                fontSize = 22.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colors.onBackground,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(14.dp))
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            NgaAvatar(
                url = avatar.takeIf { showImages },
                name = name,
                userId = post?.authorId?.ifBlank { authorId } ?: authorId,
                modifier = Modifier.size(28.dp).then(authorClick),
                anonymousScope = topicId,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                name,
                modifier = Modifier.weight(1f).then(authorClick),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (post == null && time > 0L) {
                Spacer(Modifier.width(8.dp))
                PostTime(time)
            }
        }
        if (post != null) {
            Spacer(Modifier.height(16.dp))
            PostBody(
                remember(post.body, post.poll) { post.readerBody() },
                style = TextStyles.bodyLead.scaled(fontScale),
                onImage = onImage,
                onLink = onLink,
                showImages = showImages,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Column(Modifier.padding(horizontal = 16.dp)) { poll() }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (time > 0L) PostTime(time)
                Spacer(Modifier.weight(1f))
                votes()
            }
        }
    }
}

/** A floor's number sits on its avatar, and the timeline runs through the column beside the post. */
@Composable
internal fun ThreadFloor(
    post: PostItem,
    topicId: String,
    listState: LazyListState,
    key: Any,
    stickyTopOffset: () -> Int,
    startsRule: Boolean,
    endsRule: Boolean,
    fontScale: Float,
    showImages: Boolean,
    onImage: (String) -> Unit,
    onLink: (ContentBlock.Link) -> Unit,
    onAuthor: ((PostItem) -> Unit)?,
    onReply: () -> Unit,
    poll: @Composable () -> Unit,
    votes: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rule = MaterialTheme.colors.onBackground.copy(alpha = RuleAlpha)
    var floorHeight by remember { mutableIntStateOf(0) }
    var badgeHeight by remember { mutableIntStateOf(0) }

    Box(modifier.fillMaxWidth().onSizeChanged { floorHeight = it.height }) {
        Canvas(Modifier.matchParentSize()) {
            val x = (GutterStart + Gutter / 2).toPx()
            val badgeCenter = (FloorTop + FloorAvatarSize / 2).toPx()
            val top = if (startsRule) badgeCenter else 0f
            val bottom = if (endsRule) badgeCenter else size.height
            if (bottom > top) drawLine(rule, Offset(x, top), Offset(x, bottom), RuleWidth.toPx())
        }
        Row(Modifier.padding(start = GutterStart, end = 16.dp)) {
            Spacer(Modifier.width(Gutter))
            Column(Modifier.fillMaxWidth().padding(top = FloorTop, bottom = FloorBottom)) {
                Text(
                    text = post.author,
                    modifier = if (onAuthor != null) Modifier.clickable { onAuthor(post) } else Modifier,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(NameToBody))
                PostBody(
                    remember(post.body, post.poll) { post.readerBody() },
                    TextStyles.body.scaled(fontScale), onImage, onLink, showImages,
                )
                poll()
                Spacer(Modifier.height(BodyToTime))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (post.postedAt > 0) PostTime(post.postedAt)
                    if (post.floor > 0) FloorReplyButton(onReply)
                    Spacer(Modifier.weight(1f))
                    votes()
                }
            }
        }
        FloorBadge(
            post,
            topicId = topicId,
            onAuthor = if (onAuthor != null) ({ onAuthor(post) }) else null,
            showImages = showImages,
            modifier = Modifier.padding(start = GutterStart, top = FloorTop)
                .width(Gutter)
                .offset {
                    val layout = listState.layoutInfo
                    val info = layout.visibleItemsInfo.firstOrNull { it.key == key }
                    val room = (floorHeight - badgeHeight - StickyEndGap.roundToPx()).coerceAtLeast(0)
                    IntOffset(0, if (info == null) 0 else (stickyTopOffset() - info.offset).coerceIn(0, room))
                }
                .onSizeChanged { badgeHeight = it.height },
        )
    }
}

@Composable
private fun FloorBadge(
    post: PostItem, topicId: String, modifier: Modifier, onAuthor: (() -> Unit)?, showImages: Boolean,
) {
    val background = MaterialTheme.colors.background
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Box(contentAlignment = Alignment.BottomCenter) {
            val press = remember { MutableInteractionSource() }
            val clickable = if (onAuthor == null) Modifier else Modifier.pressScale(press)
                .clickable(interactionSource = press, indication = PressFeedback.overlay(CircleShape), onClick = onAuthor)
            Box(Modifier.clip(CircleShape).background(background).then(clickable).padding(bottom = 8.dp)) {
                NgaAvatar(post.avatar?.takeIf { showImages }, post.author, post.authorId,
                    Modifier.size(FloorAvatarSize), anonymousScope = topicId)
            }
            Box(
                Modifier.widthIn(max = Gutter).background(background, SmoothCornerShape.Capsule)
                    .padding(2.dp).background(MaterialTheme.colors.onBackground.copy(alpha = 0.07f), SmoothCornerShape.Capsule)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "${post.floor}L",
                    modifier = Modifier.semantics { contentDescription = "第 ${post.floor} 楼" }
                        .graphicsLayer { scaleX = 0.93f; scaleY = 0.93f },
                    style = TextStyle(
                        color = MaterialTheme.colors.onBackground.copy(alpha = 0.70f),
                        fontFamily = FloorNumerals,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                    ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
                )
            }
        }
    }
}

@Composable
private fun FloorReplyButton(onReply: () -> Unit) {
    Box(
        Modifier.heightIn(min = 36.dp).widthIn(min = 48.dp).clip(SmoothCornerShape.Capsule)
            .clickable(role = Role.Button, onClickLabel = "回复此楼", onClick = onReply)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("回复", style = TextStyles.footnote, color = MaterialTheme.colors.primary, maxLines = 1)
    }
}

@Composable
private fun PostTime(postedAt: Long) {
    val date = remember(postedAt) {
        val millis = if (postedAt < 10_000_000_000L) postedAt * 1000 else postedAt
        DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    }
    Text(date.toString(), style = TextStyles.footnote, color = MaterialTheme.colors.onBackground.copy(alpha = 0.60f))
}

@Composable
private fun PostBody(
    blocks: List<ContentBlock>,
    style: TextStyle,
    onImage: (String) -> Unit,
    onLink: (ContentBlock.Link) -> Unit,
    showImages: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is ContentBlock.Text -> SelectionContainer { NgaStickerText(block.text, style, spans = block.spans, onLink = onLink) }
                is ContentBlock.Quote -> CollapsiblePostBlock(
                    title = block.title,
                    body = block.body,
                    index = index,
                    quote = true,
                    style = style,
                    onImage = onImage,
                    onLink = onLink,
                    showImages = showImages,
                )
                is ContentBlock.Image -> {
                    val press = remember { MutableInteractionSource() }
                    val shape = SmoothCornerShape(8.dp)
                    var revealed by rememberSaveable(block.url, showImages) { mutableStateOf(false) }
                    if (showImages || revealed) {
                        SubcomposeAsyncImage(
                            model = block.url,
                            contentDescription = "帖子图片",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 440.dp)
                                .pressScale(press).clip(shape).clickable(
                                    role = Role.Button,
                                    onClickLabel = "查看大图",
                                    interactionSource = press,
                                    indication = PressFeedback.overlay(shape),
                                ) { onImage(block.url) },
                            loading = { ImagePlaceholder { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) } },
                            error = { ImagePlaceholder { Text("图片加载失败", style = TextStyles.footnote) } },
                        )
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(48.dp).clip(shape)
                                .background(MaterialTheme.colors.onBackground.copy(alpha = 0.04f))
                                .clickable(role = Role.Button) { revealed = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("加载图片", color = MaterialTheme.colors.primary, style = TextStyles.footnote)
                        }
                    }
                }
                is ContentBlock.Link -> {
                    val accent = MaterialTheme.colors.primary
                    Row(
                        Modifier.clip(SmoothCornerShape(4.dp)).clickable(
                            onClickLabel = "打开链接",
                            onClick = { onLink(block) },
                        ).padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!block.isOriginalFloor) {
                            Icon(
                                Icons.Default.Link,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.padding(top = 3.dp).size(16.dp),
                            )
                        }
                        NgaStickerText(block.text, style.copy(textDecoration = TextDecoration.Underline), color = accent)
                    }
                }
                is ContentBlock.Fold -> CollapsiblePostBlock(
                    title = block.title,
                    body = block.body,
                    index = index,
                    quote = false,
                    style = style,
                    onImage = onImage,
                    onLink = onLink,
                    showImages = showImages,
                )
            }
        }
    }
}

@Composable
private fun CollapsiblePostBlock(
    title: String,
    body: List<ContentBlock>,
    index: Int,
    quote: Boolean,
    style: TextStyle,
    onImage: (String) -> Unit,
    onLink: (ContentBlock.Link) -> Unit,
    showImages: Boolean,
) {
    var expanded by rememberSaveable(index, title) { mutableStateOf(false) }
    val shape = SmoothCornerShape(8.dp)
    val accent = MaterialTheme.colors.primary
    val ink = MaterialTheme.colors.onBackground
    val background = if (quote) ink.copy(alpha = 0.055f) else accent.copy(alpha = 0.06f)
    val hiddenContentAction = if (expanded) "折叠隐藏的内容" else "显示隐藏的内容"
    Column(Modifier.fillMaxWidth().clip(shape).background(background)) {
        val toggle = if (body.isNotEmpty()) {
            Modifier.clickable(
                role = Role.Button,
                onClickLabel = if (quote) {
                    if (expanded) "折叠引用" else "展开引用"
                } else hiddenContentAction,
            ) { expanded = !expanded }
        } else Modifier
        Row(Modifier.fillMaxWidth().then(toggle).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (quote) title else hiddenContentAction,
                modifier = Modifier.weight(1f),
                style = TextStyles.label,
                color = if (quote) ink.copy(alpha = 0.85f) else accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (body.isNotEmpty()) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
        }
        val content: @Composable () -> Unit = {
            PostBody(body, style, onImage, onLink, showImages,
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
        if (LocalReduceMotion.current) {
            if (expanded) content()
        } else {
            AnimatedVisibility(visible = expanded) { content() }
        }
    }
}

@Composable
private fun ImagePlaceholder(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(92.dp).background(MaterialTheme.colors.onBackground.copy(alpha = 0.04f)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
internal fun ReaderImageViewer(url: String, onClose: () -> Unit) {
    Dialog(onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                var scale by remember(url) { mutableFloatStateOf(1f) }
                var position by remember(url) { mutableStateOf(Offset.Zero) }
                var dimensions by remember(url) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                val zoom = rememberTransformableState { zoomChange, pan, _ ->
                    scale = (scale * zoomChange).coerceIn(1f, 5f)
                    val maxX = dimensions.width * (scale - 1f) / 2f
                    val maxY = dimensions.height * (scale - 1f) / 2f
                    position = Offset(
                        (position.x + pan.x).coerceIn(-maxX, maxX),
                        (position.y + pan.y).coerceIn(-maxY, maxY),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().onSizeChanged { dimensions = it }
                        .transformable(zoom)
                        .pointerInput(url) {
                            detectTapGestures(
                                onDoubleTap = {
                                    scale = if (scale > 1f) 1f else 2.5f
                                    position = Offset.Zero
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SubcomposeAsyncImage(
                        model = url,
                        contentDescription = "大图",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = position.x
                            translationY = position.y
                        },
                        loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) } },
                        error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("图片加载失败") } },
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭大图")
                }
            }
        }
    }
}

private fun TextStyle.scaled(scale: Float): TextStyle {
    val factor = scale.coerceIn(0.8f, 2f)
    return copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)
}
