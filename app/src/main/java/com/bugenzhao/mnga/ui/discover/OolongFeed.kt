package com.bugenzhao.mnga.ui.discover

// Adapted from Oolong at caaa39ef: ui/components/FeedCard.kt, ui/designsystem/Headers.kt,
// ui/main/explore/personalized/PersonalizedPage.kt, and ui/forum/{ForumChrome,ForumThreadList}.kt.
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import coil3.memory.MemoryCache
import com.bugenzhao.mnga.ui.photo.LocalPhotoViewer
import com.bugenzhao.mnga.ui.photo.PhotoItem

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.bugenzhao.mnga.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.bugenzhao.mnga.ui.avatar.NgaAvatar
import com.bugenzhao.mnga.ForumItem
import com.bugenzhao.mnga.TopicItem
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.pressScale

@Composable
fun OolongHot(
    items: List<TopicItem>,
    loading: Boolean,
    error: String?,
    onTopic: (TopicItem) -> Unit,
    onTag: (String) -> Unit,
    onRetry: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    onVisibleTopics: ((List<TopicItem>) -> Unit)? = null,
    onAuthor: ((String) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    appendError: String? = null,
) {
    LoadMoreWhenVisible(scroll, items, hasMore && !loading && !loadingMore && error == null && appendError == null, onLoadMore)
    FeedSurface(
        items = items,
        loading = loading,
        onRefresh = onRetry,
        scroll = scroll,
        padding = padding,
        header = {},
        footer = {
            when {
                items.isEmpty() || error != null -> DiscoverState(loading, error, "暂无热帖", onRetry)
                appendError != null && onLoadMore != null -> DiscoverState(false, appendError, "", onLoadMore)
                loadingMore -> DiscoverState(true, null, "", onRetry)
            }
        },
        showForum = true,
        onTopic = onTopic,
        onTag = onTag,
        onVisibleTopics = onVisibleTopics,
        onAuthor = onAuthor,
    )
}

@Composable
fun OolongForum(
    forum: ForumItem,
    topics: List<TopicItem>,
    loading: Boolean,
    error: String?,
    hasMore: Boolean,
    signedIn: Boolean,
    onTopic: (TopicItem) -> Unit,
    onTag: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onSignIn: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    subforums: List<ForumItem> = emptyList(),
    onSubforum: (ForumItem) -> Unit = {},
    onRetry: () -> Unit = onRefresh,
    onVisibleTopics: ((List<TopicItem>) -> Unit)? = null,
    onAuthor: ((String) -> Unit)? = null,
    loadingMore: Boolean = false,
) {
    LoadMoreWhenVisible(scroll, topics, hasMore && !loading && error == null, onLoadMore)

    FeedSurface(
        items = topics,
        loading = loading && !loadingMore,
        onRefresh = onRefresh,
        scroll = scroll,
        padding = padding,
        header = {
            if (!signedIn) {
                TextButton(
                    onClick = onSignIn,
                    modifier = Modifier.padding(start = 8.dp).semantics {
                        contentDescription = "登录后查看 ${forum.name}"
                    },
                ) { Text("登录") }
            }
            if (subforums.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    items(subforums, key = { it.key }) { subforum ->
                        Text(
                            subforum.name, style = MaterialTheme.typography.body2, fontSize = 13.sp,
                            modifier = Modifier.background(chipColor(), Corners.full)
                                .clickable(role = Role.Button) { onSubforum(subforum) }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        },
        footer = {
            when {
                topics.isEmpty() || error != null -> DiscoverState(loading, error, "暂无主题", onRetry)
                loadingMore -> DiscoverState(true, null, "", onRetry)
            }
        },
        showForum = false,
        onTopic = onTopic,
        onTag = onTag,
        onVisibleTopics = onVisibleTopics,
        onAuthor = onAuthor,
    )
}

@Composable
private fun LoadMoreWhenVisible(
    scroll: LazyListState, items: List<TopicItem>, enabled: Boolean, onLoadMore: (() -> Unit)?,
) {
    val fetchNextPage by rememberUpdatedState(onLoadMore)
    val endKeys = items.takeLast(3).map(TopicItem::feedKey).toSet()
    LaunchedEffect(scroll, endKeys, enabled) {
        if (enabled && endKeys.isNotEmpty()) {
            snapshotFlow {
                scroll.layoutInfo.visibleItemsInfo.any { item ->
                    (item.key as? String)?.let(endKeys::contains) == true
                }
            }.first { it }
            fetchNextPage?.invoke()
        }
    }
}

@Composable
private fun FeedSurface(
    items: List<TopicItem>,
    loading: Boolean,
    onRefresh: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    showForum: Boolean,
    onTopic: (TopicItem) -> Unit,
    onTag: (String) -> Unit,
    onVisibleTopics: ((List<TopicItem>) -> Unit)?,
    onAuthor: ((String) -> Unit)?,
) {
    if (onVisibleTopics != null) ObserveVisibleTopics(scroll, items, onVisibleTopics)

    OolongPullRefresh(
        refreshing = loading && items.isNotEmpty(),
        onRefresh = onRefresh,
        indicatorTop = padding.calculateTopPadding(),
    ) {
        LazyColumn(
            state = scroll,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize().oolongPageScroll(scroll),
        ) {
            item(key = "FeedHeader") { header() }
            items(items, key = TopicItem::feedKey) { topic ->
                OolongTopicCard(
                    topic = topic,
                    showForum = showForum,
                    onClick = { onTopic(topic) },
                    onTag = onTag,
                    onAuthor = onAuthor?.let { open -> topic.authorId.takeIf(String::isNotBlank)?.let { id -> { open(id) } } },
                )
                Divider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colors.onBackground.copy(alpha = 0.045f),
                )
            }
            item(key = "FeedFooter") { footer() }
            item(key = "EndSpace") { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
internal fun OolongTopicCard(
    topic: TopicItem, showForum: Boolean, onClick: () -> Unit,
    onTag: (String) -> Unit, onAuthor: (() -> Unit)?,
) {
    val destination = topic.destination
    val kindLabel = destination?.let { if (it.key.startsWith("s:")) "合集" else "子版面" }
    Card(
        onClick = onClick,
        modifier = Modifier.semantics {
            contentDescription = if (kindLabel != null) "$kindLabel ${topic.title}" else "主题 ${topic.title}"
        },
        header = {
            if (destination != null && kindLabel != null) {
                SubforumHeader(
                    iconUrl = destination.iconUrl,
                    label = kindLabel,
                    time = topic.publishedAt,
                )
            } else {
                UserHeader(
                    name = topic.author,
                    avatar = topic.authorAvatar,
                    userId = topic.authorId,
                    topicId = topic.id,
                    time = topic.publishedAt,
                    onClick = onAuthor,
                )
            }
        },
        content = {
            Column {
                ThreadContent(title = topic.title, abstractText = topic.summary)
                ThreadPhotos(topic)
            }
        },
        action = {
            FeedCardActions(
                forum = {
                    val boardBadge = kindLabel ?: topic.forumName.takeIf { showForum }
                    ThreadBadges(boardBadge, topic.tags, onTag)
                },
            ) {
                if (kindLabel != null) {
                    Box(
                        modifier = Modifier.height(28.dp).padding(horizontal = 8.dp)
                            .semantics { contentDescription = "进入$kindLabel" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.oolong_setting_chevron),
                            contentDescription = null,
                            tint = mutedColor(),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    ActionBtn(
                        icon = {
                            Icon(
                                DiscoverIcons.Comment, contentDescription = null,
                                tint = mutedColor(),
                            )
                        },
                        text = { Text("${topic.replies}", fontSize = 13.sp, color = mutedColor()) },
                        modifier = Modifier.semantics { contentDescription = "${topic.replies} 条回复" },
                    )
                }
            }
        },
    )
}

@Composable
private fun SubforumHeader(iconUrl: String, label: String, time: Long) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ForumIcon(iconUrl, 32.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label, style = MaterialTheme.typography.subtitle1, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (time > 0) {
                val timestamp = remember(time) { relativeTime(time) }
                Text(
                    timestamp, style = MaterialTheme.typography.caption,
                    fontSize = 11.sp, color = mutedColor(),
                )
            }
        }
    }
}

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
    action: @Composable (ColumnScope.() -> Unit)? = null,
    onClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier.fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = PressFeedback.overlay(Corners.md),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 16.dp)
            .padding(contentPadding),
    ) {
        header()
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
            content = content,
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(12.dp))
            action()
        }
    }
}

@Composable
private fun UserHeader(
    name: String, avatar: String, userId: String, topicId: String, time: Long, onClick: (() -> Unit)?,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onClick == null) {
            NgaAvatar(avatar, name, userId, Modifier.size(32.dp), anonymousScope = topicId)
        } else {
            val press = remember { MutableInteractionSource() }
            Box(
                Modifier.pressScale(press)
                    .semantics { contentDescription = "查看 ${name} 的资料" }
                    .clickable(
                        interactionSource = press,
                        indication = PressFeedback.overlay(CircleShape),
                        role = Role.Button,
                        onClick = onClick,
                    ),
            ) {
                NgaAvatar(avatar, name, userId, Modifier.size(32.dp), anonymousScope = topicId)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name, style = MaterialTheme.typography.subtitle1, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (time > 0) {
                val timestamp = remember(time) { relativeTime(time) }
                Text(
                    timestamp, style = MaterialTheme.typography.caption,
                    fontSize = 11.sp, color = mutedColor(),
                )
            }
        }
    }
}

@Composable
private fun ThreadContent(title: String, abstractText: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title.isNotBlank()) {
            Text(
                title, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.body1.copy(fontWeight = FontWeight.Bold),
            )
        }
        if (abstractText.isNotBlank()) {
            Text(
                abstractText, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.body1,
            )
        }
    }
}

@Composable
private fun ThreadBadges(board: String?, tags: List<String>, onTag: (String) -> Unit) {
    val visible = remember(board, tags) {
        tags.map(String::trim).filter { it.isNotEmpty() && it != board }.distinct().take(4)
    }
    if (board.isNullOrBlank() && visible.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!board.isNullOrBlank()) item(key = "board") { ForumInfoChip(board) }
        items(visible, key = { "tag-$it" }) { tag ->
            ForumInfoChip(tag, onClick = { onTag(tag) })
        }
    }
}

@Composable
private fun ThreadPhotos(topic: TopicItem) {
    val photos = remember(topic.previewImages) { topic.previewImages.filter(String::isNotBlank) }
    val items = remember(topic.id, topic.author, topic.title, photos) { photos.mapIndexed { index, url ->
        PhotoItem("feed-${topic.id}-$index", url, topic.author, topic.title)
    } }
    val animate = !LocalReduceMotion.current
    // Keep decoded image dimensions out of list measurements. The outer size settles when
    // the detail lookup fills in the URLs, and Coil fades just the image within its reserved tile.
    val resize = if (animate) Modifier.animateContentSize(Motion.settle()) else Modifier
    Box(Modifier.fillMaxWidth().then(resize)) {
        if (photos.isEmpty()) return@Box
        Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            when {
                photos.size == 1 -> ThreadPhoto(
                    items, 0,
                    Modifier.fillMaxWidth().heightIn(max = 220.dp).aspectRatio(16f / 9), animate,
                )
                photos.size > 1 -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val shown = photos.take(3)
                        shown.forEachIndexed { index, _ ->
                            Box(Modifier.weight(1f).aspectRatio(1f)) {
                                ThreadPhoto(items, index, Modifier.matchParentSize(), animate)
                                if (index == shown.lastIndex && photos.size > shown.size) {
                                    Text(
                                        "+${photos.size - shown.size}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                            .background(Color.Black.copy(alpha = 0.58f), Corners.full)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadPhoto(items: List<PhotoItem>, index: Int, modifier: Modifier, crossfade: Boolean) {
    val item = items[index]
    val url = item.url
    val viewer = LocalPhotoViewer.current
    var bounds by remember(item.id) { mutableStateOf<Rect?>(null) }
    var thumbnail by remember(item.id) { mutableStateOf<MemoryCache.Key?>(null) }
    var aspect by remember(item.id) { mutableStateOf(0f) }
    DisposableEffect(viewer, item.id) { onDispose { viewer?.place(item.id, null) } }
    // Oolong's Images.kt uses the same flat fill while a correctly sized tile loads.
    val colors = LocalOolongColors.current
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var failure by remember(url) { mutableStateOf<Throwable?>(null) }
    val request = remember(context, url, crossfade, attempt) {
        ImageRequest.Builder(context).data(url).crossfade(crossfade).apply {
            if (attempt > 0) diskCachePolicy(CachePolicy.WRITE_ONLY)
        }.build()
    }
    LaunchedEffect(attempt, failure) {
        if (attempt == 0 && failure is IOException) {
            delay(1_200)
            attempt++
        }
    }
    val placeholder = remember(colors.inset) { ColorPainter(colors.inset) }
    Box(modifier.onGloballyPositioned { bounds = it.boundsInWindow(); viewer?.place(item.id, bounds, !it.boundsInWindow().isEmpty) }
        .clip(Corners.sm).background(colors.inset).clickable {
            if (failure == null) viewer?.open(items, index, bounds, thumbnail, aspect) else attempt++
        }, contentAlignment = Alignment.Center) {
        AsyncImage(
            model = request,
            contentDescription = "帖子预览图 ${index + 1}",
            modifier = Modifier.matchParentSize(),
            placeholder = placeholder,
            error = placeholder,
            contentScale = ContentScale.Crop,
            onLoading = { failure = null },
            onSuccess = { state ->
                failure = null
                thumbnail = state.result.memoryCacheKey
                val image = state.result.image
                aspect = if (image.width > 0) image.height.toFloat() / image.width else 0f
            },
            onError = { failure = it.result.throwable },
        )
        if (failure != null) {
            Box(
                Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "重试预览图",
                ) { attempt++ },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    DiscoverIcons.Image,
                    contentDescription = "预览图加载失败",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ForumInfoChip(name: String, onClick: (() -> Unit)? = null) {
    val action = if (onClick == null) Modifier else Modifier.clickable(
        interactionSource = null, indication = PressFeedback.overlay(Corners.full),
        role = Role.Button, onClickLabel = "搜索标签", onClick = onClick,
    )
    Row(
        Modifier.heightIn(min = 28.dp)
            .background(chipColor(), Corners.full)
            .then(action).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            name, style = MaterialTheme.typography.body2, color = mutedColor(), fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FeedCardActions(forum: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f)) { forum() }
        Row(modifier = Modifier.offset(x = 8.dp), content = actions)
    }
}

@Composable
private fun ActionBtn(icon: @Composable () -> Unit, text: @Composable () -> Unit, modifier: Modifier) {
    Row(
        modifier.height(28.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(18.dp)) { icon() }
        Spacer(Modifier.width(4.dp))
        text()
    }
}

private fun relativeTime(epochSeconds: Long): String {
    val now = Instant.now().epochSecond
    val elapsed = (now - epochSeconds).coerceAtLeast(0)
    return when {
        elapsed < 60 -> "刚刚"
        elapsed < 3_600 -> "${elapsed / 60} 分钟前"
        elapsed < 86_400 -> "${elapsed / 3_600} 小时前"
        elapsed < 604_800 -> "${elapsed / 86_400} 天前"
        else -> dateFormatter.format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()))
    }
}

private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun TopicItem.feedKey(): String = "topic-$id"

@Composable
private fun ObserveVisibleTopics(
    scroll: LazyListState,
    items: List<TopicItem>,
    onVisibleTopics: (List<TopicItem>) -> Unit,
) {
    val topicsByKey by rememberUpdatedState(remember(items) { items.associateBy(TopicItem::feedKey) })
    val order by rememberUpdatedState(remember(items) { items.map(TopicItem::feedKey) })
    val positions by rememberUpdatedState(remember(items) { items.mapIndexed { index, item -> item.feedKey() to index }.toMap() })
    val callback by rememberUpdatedState(onVisibleTopics)
    LaunchedEffect(scroll) {
        snapshotFlow {
            scroll.layoutInfo.visibleItemsInfo.mapNotNull { item ->
                (item.key as? String)?.takeIf { it.startsWith("topic-") }
            }
        }.collectLatest { keys ->
            if (keys.isEmpty()) {
                callback(emptyList())
                return@collectLatest
            }
            val after = keys.lastOrNull()?.let(positions::get)?.plus(1) ?: return@collectLatest
            val visible = (keys + order.subList(after, (after + 2).coerceAtMost(order.size))).mapNotNull(topicsByKey::get)
            if (visible.isNotEmpty()) callback(visible)
        }
    }
}
