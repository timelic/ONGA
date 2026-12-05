package com.bugenzhao.mnga.ui.reader

import com.bugenzhao.mnga.readerBody
import com.bugenzhao.mnga.ui.photo.LocalPhotoViewer
import com.bugenzhao.mnga.ui.photo.PhotoItem
import com.bugenzhao.mnga.ui.photo.PhotoFloors
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

import android.content.Intent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.ContentBlock
import com.bugenzhao.mnga.FloorFocus
import com.bugenzhao.mnga.PostItem
import com.bugenzhao.mnga.PostVote
import com.bugenzhao.mnga.PostVotes
import com.bugenzhao.mnga.TopicItem
import com.bugenzhao.mnga.ui.chrome.TopBarRowHeight
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import kotlinx.coroutines.flow.first
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.TextStyles
import kotlin.math.abs
import kotlin.math.roundToInt

// Adapted from HuanCheng65/Oolong (GPL-3.0), caaa39ef.
// ThreadList.kt (first post, reply header and keyed floors),
// ReplyChrome.kt (bottom capsule and its 52dp/16dp/8dp spacing).
private const val ReplyHeaderKey = "reply-header"
private const val ReplyHeaderIndex = 1

internal fun LazyListState.replyHeaderHideProgress(): Float {
    val header = layoutInfo.visibleItemsInfo.firstOrNull { it.key == ReplyHeaderKey }
    if (header == null) return if (firstVisibleItemIndex > ReplyHeaderIndex) 1f else 0f
    // Offset zero is where the header meets the bottom of the reserved top bar.
    return (-header.offset.toFloat() / header.size.coerceAtLeast(1)).coerceIn(0f, 1f)
}

private suspend fun LazyListState.scrollToOriginalFloor(index: Int, pixelsPerSecond: Float) {
    val visible = layoutInfo.visibleItemsInfo
    val first = visible.firstOrNull()?.index ?: firstVisibleItemIndex
    val last = visible.lastOrNull()?.index ?: first
    if (index in first..last) {
        animateScrollToItem(index)
        return
    }

    val direction = if (index < first) -1 else 1
    // For very long jumps, begin the animation within a few floors of the destination.
    val distance = if (direction < 0) first - index else index - last
    if (distance > 8) scrollToItem(index - direction * 5)

    scroll {
        var previousFrame = withFrameNanos { it }
        while (layoutInfo.visibleItemsInfo.none { it.index == index }) {
            val frame = withFrameNanos { it }
            val elapsedSeconds = (frame - previousFrame).coerceAtMost(32_000_000L) / 1_000_000_000f
            previousFrame = frame
            if (scrollBy(direction * pixelsPerSecond * elapsedSeconds) == 0f) break
        }
        val offset = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset
        if (offset != null && offset != 0) {
            val duration = (abs(offset) / pixelsPerSecond * 1_000).roundToInt().coerceIn(160, 850)
            var scrolled = 0f
            animate(0f, offset.toFloat(), animationSpec = tween(duration)) { value, _ ->
                val delta = value - scrolled
                scrollBy(delta)
                scrolled = value
            }
        }
    }
}

@Composable
internal fun OolongThread(
    topic: TopicItem,
    posts: List<PostItem>,
    loading: Boolean,
    error: String?,
    cached: Boolean,
    onRetry: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    topBarHideProgress: () -> Float,
    votesFor: (PostItem) -> PostVotes,
    votePending: (PostItem) -> Boolean,
    onVote: (PostItem, PostVote) -> Unit,
    pollPending: Boolean,
    onSubmitPoll: (PostItem, Set<Long>) -> Unit,
    fontScale: Float = 1f,
    authorOnly: Boolean = false,
    onAuthorOnlyChange: ((Boolean) -> Unit)? = null,
    onReply: (() -> Unit)? = null,
    onFloorReply: (PostItem) -> Unit,
    onAuthor: ((PostItem) -> Unit)? = null,
    favorited: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    showImages: Boolean = true,
    replyOpen: Boolean = false,
    replyAuthor: String? = null,
    draft: String = "",
    onDraft: (String) -> Unit = {},
    onDismissReply: () -> Unit = {},
    onSend: () -> Unit = {},
    sending: Boolean = false,
    replyError: String? = null,
    confirmSend: Boolean = false,
    onProfile: ((String) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    loadMoreError: String? = null,
    refreshingReplies: Boolean = false,
    reversed: Boolean = false,
    onReverse: (() -> Unit)? = null,
    onLink: (ContentBlock.Link) -> Unit,
    floorFocus: FloorFocus? = null,
    onPostFocused: (FloorFocus) -> Unit = {},
) {
    var expandedPolls by rememberSaveable(topic.id) { mutableStateOf(arrayListOf<String>()) }
    val pollContent: @Composable (PostItem) -> Unit = { post ->
        post.poll?.let { poll ->
            Box(Modifier.padding(top = 16.dp)) {
                ThreadPollCard(
                    poll, pollPending, cached,
                    expanded = post.id in expandedPolls,
                    onExpandedChange = { expanded ->
                        expandedPolls = ArrayList(
                            if (expanded) expandedPolls + post.id else expandedPolls - post.id,
                        )
                    },
                    captureCollapseScroll = {
                        val key = if (post.floor == 0) "first-post" else "floor-${post.id}"
                        val item = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                        val startOffset = scroll.firstVisibleItemScrollOffset
                        if (item == null || item.index != scroll.firstVisibleItemIndex || startOffset == 0) null
                        else {
                            var offset = startOffset
                            var following = true
                            // Follow the shrinking card against its original scroll position.
                            { removedHeight: Int ->
                                if (scroll.isScrollInProgress) following = false
                                val target = (startOffset - removedHeight).coerceAtLeast(0)
                                if (following && target != offset) {
                                    scroll.requestScrollToItem(item.index, target)
                                    offset = target
                                }
                            }
                        }
                    },
                ) { onSubmitPoll(post, it) }
            }
        }
    }
    val firstPost = remember(posts) { posts.firstOrNull { it.floor == 0 } }
    val replies = remember(posts, firstPost) {
        if (firstPost == null) posts else posts.filter { it.id != firstPost.id }
    }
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
    val viewer = LocalPhotoViewer.current
    val scope = rememberCoroutineScope()
    val photoItems = remember(firstPost, replies) {
        (listOfNotNull(firstPost) + replies).flatMap { post ->
            val blocks = post.readerBody()
            val text = buildString {
                fun collect(items: List<ContentBlock>) { items.forEach { block -> when (block) {
                    is ContentBlock.Text -> { append(block.text); append(' ') }
                    is ContentBlock.Link -> { append(block.text); append(' ') }
                    is ContentBlock.Quote -> collect(block.body)
                    is ContentBlock.Fold -> collect(block.body)
                    else -> Unit
                } } }
                collect(blocks)
            }.trim().take(300).ifBlank { null }
            val photos = mutableListOf<PhotoItem>()
            fun collect(items: List<ContentBlock>, prefix: String) { items.forEachIndexed { index, block ->
                val id = "$prefix-$index"
                when (block) {
                    is ContentBlock.Image -> photos.add(PhotoItem(id, block.url, post.author, text, post.floor, post.id))
                    is ContentBlock.Quote -> collect(block.body, id)
                    is ContentBlock.Fold -> collect(block.body, id)
                    else -> Unit
                }
            } }
            collect(blocks, "post-${post.id}")
            photos
        }
    }
    val floors = remember(firstPost, replies, scroll, scope) { object : PhotoFloors {
        override fun floorOf(postId: String) = (listOfNotNull(firstPost) + replies).firstOrNull { it.id == postId }?.floor
        override fun show(postId: String) {
            val index = if (firstPost?.id == postId) 0 else replies.indexOfFirst { it.id == postId }.let { if (it < 0) return else it + 2 }
            scope.launch { scroll.scrollToItem(index) }
        }
    } }
    val openPhoto: (String, androidx.compose.ui.geometry.Rect?, coil3.memory.MemoryCache.Key?, Float) -> Unit = { id, bounds, thumbnail, aspect ->
        val index = photoItems.indexOfFirst { it.id == id }
        if (index >= 0) viewer?.open(photoItems, index, bounds, thumbnail, aspect, floors)
    }
    val direction = LocalLayoutDirection.current
    val showThread = posts.isNotEmpty() || refreshingReplies || !loading && error == null
    val showChrome = showThread || replyOpen
    val allowChromeHide = showChrome && !replyOpen && !more
    val layoutPadding = PaddingValues(
        start = padding.calculateStartPadding(direction),
        top = padding.calculateTopPadding(),
        end = padding.calculateEndPadding(direction),
        bottom = padding.calculateBottomPadding() + (if (showChrome) ReplyChromeBarHeight else 0.dp) + 8.dp,
    )
    val reduceMotion = LocalReduceMotion.current
    val topBarHeightPx = with(LocalDensity.current) { TopBarRowHeight.toPx() }
    val floorScrollSpeed = with(LocalDensity.current) { 1_200.dp.toPx() }
    val avatarStickOffset = { -(topBarHeightPx * topBarHideProgress()).roundToInt() }
    val capsuleTravel = with(LocalDensity.current) {
        (ReplyChromeBarHeight + padding.calculateBottomPadding()).toPx()
    }
    var hiddenOffset by remember(topic.id) { mutableFloatStateOf(0f) }
    val scrollWatcher = remember(scroll, allowChromeHide, capsuleTravel, reduceMotion, topic.id) {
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
    val changeSort = onReverse?.let { toggle ->
        {
            if (scroll.firstVisibleItemIndex > ReplyHeaderIndex) scroll.requestScrollToItem(ReplyHeaderIndex)
            toggle()
        }
    }
    val changeAuthor = onAuthorOnlyChange?.let { select ->
        { value: Boolean ->
            if (value != authorOnly) {
                if (scroll.firstVisibleItemIndex > ReplyHeaderIndex) scroll.requestScrollToItem(ReplyHeaderIndex)
                select(value)
            }
        }
    }
    val onFocused by rememberUpdatedState(onPostFocused)
    LaunchedEffect(floorFocus, scroll) {
        val focus = floorFocus ?: return@LaunchedEffect
        val postId = focus.postId
        val index = if (firstPost?.id == postId) 0 else {
            val reply = replies.indexOfFirst { it.id == postId }
            if (reply < 0) return@LaunchedEffect
            reply + 2
        }
        try {
            snapshotFlow { scroll.layoutInfo.totalItemsCount }.first { it > index }
            if (focus.smooth && !reduceMotion) scroll.scrollToOriginalFloor(index, floorScrollSpeed)
            else scroll.scrollToItem(index)
        } finally {
            onFocused(focus)
        }
    }
    val loadMore by rememberUpdatedState(onLoadMore)
    val allowAppend = onLoadMore != null && floorFocus == null && hasMore && !loading && !loadingMore &&
        loadMoreError == null && error == null
    LaunchedEffect(allowAppend, scroll, replies.size) {
        if (allowAppend) {
            snapshotFlow {
                val info = scroll.layoutInfo
                // Two fixed rows come before the floors. Wait for this batch to be laid out.
                info.totalItemsCount >= replies.size + 2 &&
                    (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= (replies.size - 3).coerceAtLeast(0)
            }.first { it }
            loadMore?.invoke()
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
        if (!showThread) {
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
                            authorId = topic.authorId,
                            topicId = topic.id,
                            postedAt = topic.publishedAt,
                            fontScale = fontScale,
                            showImages = showImages,
                            onImage = openPhoto,
                            onLink = onLink,
                            onAuthor = onLeadAuthor,
                            poll = { firstPost?.let { pollContent(it) } },
                            votes = {
                                firstPost?.let { post ->
                                    FloorVoteActions(votesFor(post), votePending(post)) { onVote(post, it) }
                                }
                            },
                        )
                    }
                }
                item(key = ReplyHeaderKey) {
                    val colors = LocalOolongColors.current
                    Row(
                        modifier = Modifier.fillMaxWidth().background(colors.background)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("回复 ${topic.replies}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.text)
                            if (cached) Text("离线内容", color = colors.textSecondary, style = TextStyles.footnote)
                        }
                        Spacer(Modifier.weight(1f))
                        val density = LocalDensity.current
                        val controlsDensity = if (density.fontScale <= 1.3f) density else Density(density.density, 1.3f)
                        CompositionLocalProvider(LocalDensity provides controlsDensity) {
                            if (changeSort != null) {
                                ReplySortSwitch(reversed, onToggle = changeSort, modifier = Modifier.padding(end = 8.dp))
                            }
                            if (changeAuthor != null) {
                                ReplyAuthorSegments(authorOnly, onAuthorOnlyChange = changeAuthor, modifier = Modifier.width(IntrinsicSize.Max))
                            }
                        }
                    }
                }
                itemsIndexed(replies, key = { _, post -> "floor-${post.id}" }) { index, post ->
                    ThreadFloor(
                        post = post,
                        topicId = topic.id,
                        modifier = if (reduceMotion) Modifier else Modifier.animateItem(
                            fadeInSpec = Motion.fadeIn(), fadeOutSpec = Motion.fadeOut(), placementSpec = null,
                        ),
                        listState = scroll,
                        key = "floor-${post.id}",
                        stickyTopOffset = avatarStickOffset,
                        startsRule = index == 0,
                        endsRule = index == replies.lastIndex,
                        fontScale = fontScale,
                        showImages = showImages,
                        onImage = openPhoto,
                        onLink = onLink,
                        onAuthor = authorAction.takeIf { onAuthor != null || onProfile != null && post.authorId.isNotBlank() },
                        onReply = { onFloorReply(post) },
                        poll = { pollContent(post) },
                        votes = { FloorVoteActions(votesFor(post), votePending(post)) { onVote(post, it) } },
                    )
                }
                when {
                    error != null -> item(key = "retry") {
                        val area = if (refreshingReplies) Modifier.fillParentMaxHeight() else Modifier
                        Column(area.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, style = TextStyles.caption)
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                    refreshingReplies && loading -> item(key = "reply-refresh") {
                        Box(Modifier.fillParentMaxHeight().fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) { WavyLoader() }
                        }
                    }
                    loadMoreError != null -> item(key = "append-error") {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(loadMoreError, style = TextStyles.caption)
                            if (onLoadMore != null) TextButton(onClick = onLoadMore) { Text("重试加载") }
                        }
                    }
                    loadingMore -> item(key = "append-loader") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            WavyLoader()
                        }
                    }
                    replies.isEmpty() && !hasMore -> item(key = "empty") {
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
                placeholder = replyAuthor?.let { "回复$it" } ?: "回复楼主",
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
                authorOnly = authorOnly,
                onAuthorOnlyChange = changeAuthor,
                favorited = favorited,
                onFavorite = onFavorite,
                reversed = reversed,
                onReverse = changeSort,
                startPadding = padding.calculateStartPadding(direction),
                endPadding = padding.calculateEndPadding(direction),
                bottomPadding = padding.calculateBottomPadding(),
                modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, hiddenOffset.roundToInt()) },
            )
        }
    }
}
