package com.bugenzhao.mnga.ui.reader

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.AlertDialog
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.PostItem
import com.bugenzhao.mnga.TopicItem
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.TextStyles
import oolong.core.designsystem.theme.pressScale
import kotlin.math.roundToInt

// Adapted from HuanCheng65/Oolong (GPL-3.0), caaa39ef.
// ThreadList.kt (first post, reply header and keyed floors), ThreadFloor.kt (action pills),
// ThreadScreen.kt (jump prompt) and ReplyChrome.kt (bottom capsule and its 52dp/16dp/8dp spacing).
@Composable
fun OolongThread(
    topic: TopicItem,
    posts: List<PostItem>,
    page: Int,
    pages: Int,
    loading: Boolean,
    error: String?,
    cached: Boolean,
    onPage: (Int) -> Unit,
    onRetry: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    fontScale: Float = 1f,
    authorOnly: Boolean = false,
    onAuthorOnlyChange: ((Boolean) -> Unit)? = null,
    onReply: (() -> Unit)? = null,
    onAuthor: ((PostItem) -> Unit)? = null,
    favorited: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    showImages: Boolean = true,
    replyOpen: Boolean = false,
    draft: String = "",
    onDraft: (String) -> Unit = {},
    onDismissReply: () -> Unit = {},
    onSend: () -> Unit = {},
    sending: Boolean = false,
    replyError: String? = null,
    confirmSend: Boolean = false,
    onProfile: ((String) -> Unit)? = null,
) {
    val firstPost = remember(posts, page) { if (page == 1) posts.firstOrNull { it.floor == 0 } else null }
    val replies = remember(posts, firstPost) {
        if (firstPost == null) posts else posts.filter { it.id != firstPost.id }
    }
    var jumpVisible by rememberSaveable(topic.id) { mutableStateOf(false) }
    var more by rememberSaveable(topic.id) { mutableStateOf(false) }
    val authorAction = remember(onAuthor, onProfile) {
        { post: PostItem ->
            if (onProfile != null && post.authorId.isNotBlank()) onProfile(post.authorId)
            else onAuthor?.invoke(post)
            Unit
        }
    }
    val leadId = firstPost?.authorId?.takeIf(String::isNotBlank) ?: topic.authorId
    val onLeadAuthor: (() -> Unit)? = when {
        onProfile != null && leadId.isNotBlank() -> ({ onProfile(leadId) })
        firstPost != null && onAuthor != null -> ({ onAuthor(firstPost) })
        else -> null
    }
    var image by remember(topic.id, page) { mutableStateOf<String?>(null) }
    val direction = LocalLayoutDirection.current
    val showChrome = posts.isNotEmpty() || !loading && error == null || replyOpen
    val allowChromeHide = showChrome && !replyOpen && !more
    val layoutPadding = PaddingValues(
        start = padding.calculateStartPadding(direction),
        top = padding.calculateTopPadding(),
        end = padding.calculateEndPadding(direction),
        bottom = padding.calculateBottomPadding() + (if (showChrome) ReplyChromeBarHeight else 0.dp) + 8.dp,
    )
    val reduceMotion = LocalReduceMotion.current
    val capsuleTravel = with(LocalDensity.current) {
        (ReplyChromeBarHeight + padding.calculateBottomPadding()).toPx()
    }
    var hiddenOffset by remember(topic.id, page) { mutableFloatStateOf(0f) }
    val scrollWatcher = remember(scroll, allowChromeHide, capsuleTravel, reduceMotion, topic.id, page) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (allowChromeHide && !reduceMotion) {
                    hiddenOffset = (hiddenOffset - consumed.y).coerceIn(0f, capsuleTravel)
                }
                return Offset.Zero
            }
        }
    }
    val atEdge = !scroll.canScrollBackward || !scroll.canScrollForward
    LaunchedEffect(atEdge, scroll.isScrollInProgress, allowChromeHide, reduceMotion, capsuleTravel) {
        if (!allowChromeHide || reduceMotion) {
            hiddenOffset = 0f
        } else if (!scroll.isScrollInProgress) {
            val stop = if (atEdge || hiddenOffset < capsuleTravel / 2) 0f else capsuleTravel
            if (hiddenOffset != stop) {
                animate(hiddenOffset, stop, animationSpec = Motion.snap()) { value, _ -> hiddenOffset = value }
            }
        }
    }
    val context = LocalContext.current
    val shareThread: () -> Unit = {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
            Intent.EXTRA_TEXT,
            android.net.Uri.Builder().scheme("https").authority("bbs.nga.cn").path("read.php")
                .appendQueryParameter("tid", topic.id).build().toString(),
        )
        context.startActivity(Intent.createChooser(share, null))
    }

    Box(Modifier.fillMaxSize()) {
        if (posts.isEmpty() && (loading || error != null)) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(layoutPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (loading) {
                    WavyLoader()
                } else {
                    Text(error.orEmpty(), style = TextStyles.caption)
                    TextButton(onClick = onRetry) { Text("重试") }
                }
            }
        } else {
            LazyColumn(
                state = scroll,
                contentPadding = layoutPadding,
                modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxSize()
                    .oolongGlassContent().oolongPageScroll(scroll).nestedScroll(scrollWatcher),
            ) {
                item(key = "first-post") {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp)) {
                        FirstPostContent(
                            title = topic.title,
                            post = firstPost,
                            author = topic.author,
                            authorAvatar = topic.authorAvatar,
                            postedAt = topic.publishedAt,
                            fontScale = fontScale,
                            showImages = showImages,
                            onImage = { image = it },
                            onAuthor = onLeadAuthor,
                        )
                        if (page == 1 && onFavorite != null) {
                            Spacer(Modifier.height(20.dp))
                            Row(
                                Modifier.padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ReaderPill(
                                    label = if (favorited) "已收藏" else "收藏",
                                    active = favorited,
                                    onClick = onFavorite,
                                )
                            }
                        }
                    }
                }
                item(key = "reply-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("回复 ${topic.replies}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        if (cached) {
                            Text(
                                "离线内容",
                                modifier = Modifier.padding(start = 8.dp),
                                color = MaterialTheme.colors.onBackground.copy(alpha = 0.60f),
                                style = TextStyles.footnote,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (onAuthorOnlyChange != null) {
                            ReaderPill(
                                label = if (authorOnly) "只看楼主" else "全部",
                                active = authorOnly,
                                onClick = { onAuthorOnlyChange(!authorOnly) },
                            )
                        }
                    }
                }
                itemsIndexed(replies, key = { _, post -> "floor-${post.id}" }) { index, post ->
                    ThreadFloor(
                        post = post,
                        listState = scroll,
                        key = "floor-${post.id}",
                        startsRule = index == 0,
                        endsRule = index == replies.lastIndex,
                        fontScale = fontScale,
                        showImages = showImages,
                        onImage = { image = it },
                        onAuthor = authorAction.takeIf { onAuthor != null || onProfile != null && post.authorId.isNotBlank() },
                    )
                }
                when {
                    error != null -> item(key = "retry") {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, style = TextStyles.caption)
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                    replies.isEmpty() -> item(key = "empty") {
                        Text("暂无回复", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                            color = MaterialTheme.colors.onBackground.copy(alpha = 0.60f), style = TextStyles.caption)
                    }
                }
            }
        }

        if (replyOpen || more) {
            Box(
                Modifier.matchParentSize().clickable(
                    interactionSource = null,
                    indication = null,
                    enabled = !sending,
                    onClick = {
                        if (replyOpen) onDismissReply() else more = false
                    },
                ),
            )
        }
        if (showChrome) {
            ReaderReplyChrome(
                opened = replyOpen,
                draft = draft,
                onDraft = onDraft,
                onOpen = onReply,
                onDismiss = onDismissReply,
                onSend = onSend,
                sending = sending,
                error = replyError,
                confirmSend = confirmSend,
                more = more,
                onMore = { more = it },
                onShare = {
                    more = false
                    shareThread()
                },
                onJump = if (pages > 1 && !loading) ({
                    more = false
                    jumpVisible = true
                }) else null,
                pageActions = {
                    if (pages > 1) {
                        PagerArrow(previous = true, enabled = page > 1 && !loading) { onPage(page - 1) }
                        Text(
                            text = "$page / $pages",
                            modifier = Modifier.clip(SmoothCornerShape.Capsule)
                                .clickable(enabled = !loading, role = Role.Button, onClickLabel = "跳转页码") {
                                    jumpVisible = true
                                }
                                .padding(horizontal = 7.dp, vertical = 10.dp),
                            style = TextStyles.label,
                            fontWeight = FontWeight.SemiBold,
                        )
                        PagerArrow(previous = false, enabled = page < pages && !loading) { onPage(page + 1) }
                    }
                },
                hasPageActions = pages > 1,
                startPadding = padding.calculateStartPadding(direction),
                endPadding = padding.calculateEndPadding(direction),
                bottomPadding = padding.calculateBottomPadding(),
                modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, hiddenOffset.roundToInt()) },
            )
        }
    }
    if (jumpVisible) JumpToPage(page, pages, onDismiss = { jumpVisible = false }) { selected ->
        jumpVisible = false
        if (selected != page) onPage(selected)
    }
    image?.let { ReaderImageViewer(it, onClose = { image = null }) }
}

@Composable
private fun PagerArrow(previous: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier.pressScale(press).size(42.dp).clip(SmoothCornerShape.Capsule)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = press,
                indication = PressFeedback.overlay(SmoothCornerShape.Capsule),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (previous) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = if (previous) "上一页" else "下一页",
            tint = MaterialTheme.colors.onSurface.copy(alpha = if (enabled) 0.80f else 0.28f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun JumpToPage(page: Int, pages: Int, onDismiss: () -> Unit, onPage: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val value = input.toIntOrNull()?.takeIf { it in 1..pages }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转页码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前第 $page 页，共 $pages 页", style = TextStyles.caption)
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 9 && it.all { ch -> ch in '0'..'9' }) input = it },
                    label = { Text("页码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = { TextButton(onClick = { value?.let(onPage) }, enabled = value != null) { Text("跳转") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ReaderPill(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = SmoothCornerShape.Capsule
    val interaction = remember { MutableInteractionSource() }
    val ink by animateColorAsState(
        if (active) MaterialTheme.colors.primary else MaterialTheme.colors.onBackground,
        Motion.snap(),
        label = "thread action",
    )
    Row(
        modifier = Modifier.pressScale(interaction).height(36.dp)
            .background(ink.copy(alpha = 0.08f), shape)
            .clickable(
                interactionSource = interaction,
                indication = PressFeedback.overlay(shape),
                role = Role.Button,
                onClick = onClick,
            ).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ink)
    }
}
