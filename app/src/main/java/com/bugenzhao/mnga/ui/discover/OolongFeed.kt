package com.bugenzhao.mnga.ui.discover

// Adapted from Oolong at caaa39ef: ui/components/FeedCard.kt, ui/designsystem/Headers.kt,
// ui/main/explore/personalized/PersonalizedPage.kt, and ui/forum/{ForumChrome,ForumThreadList}.kt.
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.bugenzhao.mnga.ForumItem
import com.bugenzhao.mnga.TopicItem
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.pressScale

@Composable
fun OolongHot(
    items: List<TopicItem>,
    loading: Boolean,
    error: String?,
    onTopic: (TopicItem) -> Unit,
    onRetry: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    onVisibleTopics: ((List<TopicItem>) -> Unit)? = null,
    onAuthor: ((String) -> Unit)? = null,
) {
    FeedSurface(
        items = items,
        loading = loading,
        onRefresh = onRetry,
        scroll = scroll,
        padding = padding,
        header = {},
        footer = {
            if (items.isEmpty() || error != null) {
                DiscoverState(loading, error, "暂无热帖", onRetry)
            }
        },
        showForum = true,
        onTopic = onTopic,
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
) {
    FeedSurface(
        items = topics,
        loading = loading,
        onRefresh = onRefresh,
        scroll = scroll,
        padding = padding,
        header = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DiscoverAvatar(forum.iconUrl, forum.name, 56.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    forum.name, fontSize = 25.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (!signedIn) TextButton(onClick = onSignIn) { Text("登录") }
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
                loading -> DiscoverState(true, null, "", onRetry)
                hasMore -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onLoadMore, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("加载更多")
                    }
                }
            }
        },
        showForum = false,
        onTopic = onTopic,
        onVisibleTopics = onVisibleTopics,
        onAuthor = onAuthor,
    )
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
                FeedCard(
                    topic = topic,
                    showForum = showForum,
                    onClick = { onTopic(topic) },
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
private fun FeedCard(topic: TopicItem, showForum: Boolean, onClick: () -> Unit, onAuthor: (() -> Unit)?) {
    Card(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = "主题 ${topic.title}" },
        header = {
            UserHeader(
                name = topic.author,
                avatar = topic.authorAvatar,
                time = topic.publishedAt,
                onClick = onAuthor,
            )
        },
        content = {
            ThreadContent(title = topic.title, abstractText = topic.summary, tags = topic.tags)
            ThreadPhotos(topic.previewImages)
        },
        action = {
            FeedCardActions(
                forum = {
                    if (showForum && topic.forumName.isNotBlank()) {
                        ForumInfoChip(topic.forumName)
                    }
                },
            ) {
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
        },
    )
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
private fun UserHeader(name: String, avatar: String, time: Long, onClick: (() -> Unit)?) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onClick == null) {
            DiscoverAvatar(avatar, name, 32.dp)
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
                DiscoverAvatar(avatar, name, 32.dp)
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
private fun ThreadContent(title: String, abstractText: String, tags: List<String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ThreadTags(tags)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadTags(tags: List<String>) {
    val visible = remember(tags) { tags.map(String::trim).filter(String::isNotEmpty).distinct().take(4) }
    if (visible.isEmpty()) return
    val colors = LocalOolongColors.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (tag in visible) {
            Text(
                tag,
                color = colors.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
                    .background(colors.accent.copy(alpha = 0.11f), Corners.full)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun ThreadPhotos(images: List<String>) {
    val photos = remember(images) { images.filter(String::isNotBlank).distinct() }
    if (photos.isEmpty()) return
    if (photos.size == 1) {
        // NGA list previews currently provide URLs only. Reserve the space before decoding.
        ThreadPhoto(
            photos[0], 0,
            Modifier.fillMaxWidth().heightIn(max = 220.dp).aspectRatio(16f / 9),
        )
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val shown = photos.take(3)
            shown.forEachIndexed { index, photo ->
                Box(Modifier.weight(1f).aspectRatio(1f)) {
                    ThreadPhoto(photo, index, Modifier.matchParentSize())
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

@Composable
private fun ThreadPhoto(url: String, index: Int, modifier: Modifier) {
    AsyncImage(
        model = url,
        contentDescription = "帖子预览图 ${index + 1}",
        modifier = modifier.clip(Corners.sm).background(LocalOolongColors.current.inset),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun ForumInfoChip(name: String) {
    Row(
        Modifier.heightIn(min = 28.dp)
            .background(chipColor(), Corners.full)
            .padding(horizontal = 10.dp),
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

@OptIn(FlowPreview::class)
@Composable
private fun ObserveVisibleTopics(
    scroll: LazyListState,
    items: List<TopicItem>,
    onVisibleTopics: (List<TopicItem>) -> Unit,
) {
    val topicsByKey by rememberUpdatedState(remember(items) { items.associateBy(TopicItem::feedKey) })
    val callback by rememberUpdatedState(onVisibleTopics)
    LaunchedEffect(scroll) {
        snapshotFlow {
            scroll.layoutInfo.visibleItemsInfo.mapNotNull { item ->
                (item.key as? String)?.takeIf { it.startsWith("topic-") }
            }
        }.debounce(200).collect { keys ->
            val visible = keys.mapNotNull(topicsByKey::get)
            if (visible.isNotEmpty()) callback(visible)
        }
    }
}
