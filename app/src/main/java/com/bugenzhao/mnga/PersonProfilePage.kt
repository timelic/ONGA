package com.bugenzhao.mnga

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.ui.chrome.AppToast
import com.bugenzhao.mnga.ui.chrome.LocalPageAccent
import com.bugenzhao.mnga.ui.chrome.Refocus
import com.bugenzhao.mnga.ui.chrome.TopBarRowHeight
import com.bugenzhao.mnga.ui.chrome.onPageAccent
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.chrome.pageAccentOrPrimary
import com.bugenzhao.mnga.ui.chrome.pageWash
import com.bugenzhao.mnga.ui.chrome.rememberAvatarAccent
import com.bugenzhao.mnga.ui.discover.OolongPullRefresh
import com.bugenzhao.mnga.ui.discover.OolongTopicCard
import com.bugenzhao.mnga.ui.photo.LocalPhotoViewer
import com.bugenzhao.mnga.ui.photo.PhotoItem
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import com.bugenzhao.mnga.ui.settings.UserReplyCard
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.pressScale
import kotlin.math.roundToInt

/**
 * Coordinates the profile header, collapsing top bar, and pinned liquid-glass tab capsule,
 * matching Oolong's UserProfilePage scroll behaviour.
 */
@Stable
internal class PersonHeaderScrollState(
    val listState: LazyListState,
    private val topBarHeightPx: Float,
) {
    var headerHeightPx by mutableIntStateOf(0)
    private var topBarAwayPx by mutableFloatStateOf(0f)

    val hideProgress: Float
        get() = if (listState.firstVisibleItemIndex == 0 || topBarHeightPx <= 0f) 0f
        else (topBarAwayPx / topBarHeightPx).coerceIn(0f, 1f)

    val pinnedOffsetPx: Int
        get() = if (listState.firstVisibleItemIndex == 0) {
            (headerHeightPx - listState.firstVisibleItemScrollOffset).coerceAtLeast(0)
        } else {
            0
        }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (listState.firstVisibleItemIndex == 0) {
                topBarAwayPx = 0f
            } else {
                topBarAwayPx = (topBarAwayPx - consumed.y).coerceIn(0f, topBarHeightPx)
            }
            return Offset.Zero
        }
    }
}

@Composable
internal fun rememberPersonHeaderScrollState(listState: LazyListState): PersonHeaderScrollState {
    val topBarHeightPx = with(LocalDensity.current) { TopBarRowHeight.toPx() }
    return remember(listState, topBarHeightPx) { PersonHeaderScrollState(listState, topBarHeightPx) }
}

// Adapted from Oolong ui/user/UserProfilePage.kt and UserProfileChrome.kt (GPL-3.0).
@Composable
internal fun PersonPage(
    state: PersonView,
    isSelf: Boolean,
    headerScroll: PersonHeaderScrollState,
    padding: PaddingValues,
    topics: List<TopicItem>,
    onRefresh: () -> Unit,
    onFollow: () -> Unit,
    onLoadMoreTopics: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    onTopic: (TopicItem) -> Unit,
    onTag: (String) -> Unit,
    onAuthor: (String) -> Unit,
    onOpenReply: (UserReplyItem) -> Unit,
    onOpenTopic: (UserReplyItem) -> Unit,
) {
    val scroll = headerScroll.listState
    val colors = LocalOolongColors.current
    val rowsLoading = if (state.selectedTab == 0) state.topics.loading else state.replies.loading
    val error = if (state.selectedTab == 0) state.topics.error else state.replies.error
    val hasMore = if (state.selectedTab == 0) state.topicsHasMore else state.repliesHasMore
    val count = if (state.selectedTab == 0) topics.size else state.replies.values.size
    val nearEnd by remember(scroll) {
        derivedStateOf {
            val last = scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= 0 && last >= scroll.layoutInfo.totalItemsCount - 2
        }
    }
    LaunchedEffect(nearEnd, rowsLoading, error, hasMore, count, state.selectedTab, state.profile) {
        if (state.profile != null && nearEnd && count > 0 && !rowsLoading && error == null && hasMore) {
            if (state.selectedTab == 0) onLoadMoreTopics() else onLoadMoreReplies()
        }
    }

    val avatarAccent = rememberAvatarAccent(state.profile?.avatar.orEmpty())
    CompositionLocalProvider(LocalPageAccent provides avatarAccent) {
        val wash = pageWash()
        val animatedWash by animateColorAsState(
            targetValue = if (wash.isSpecified) wash else Color.Transparent,
            animationSpec = Motion.settle(),
            label = "profileWash",
        )

        // Entire scrollable content (including wash gradient) is the hazeSource, while the
        // liquid-glass tab capsule is drawn above topBarGlass in OolongScaffold's pinnedContent.
        Box(
            Modifier
                .fillMaxSize()
                .oolongGlassContent()
                .nestedScroll(headerScroll.nestedScrollConnection),
        ) {
            if (animatedWash != Color.Transparent) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(Brush.verticalGradient(listOf(animatedWash, Color.Transparent))),
                )
            }
            OolongPullRefresh(
                refreshing = state.loading || (rowsLoading && count == 0),
                onRefresh = onRefresh,
                indicatorTop = padding.calculateTopPadding(),
            ) {
                LazyColumn(
                    state = scroll,
                    contentPadding = padding,
                    modifier = Modifier.fillMaxSize().oolongPageScroll(scroll),
                ) {
                    val profile = state.profile
                    if (profile == null) {
                        item("status") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                when {
                                    state.error != null -> TextButton(onClick = onRefresh) { Text("${state.error} · 点击重试") }
                                    state.loading -> CircularProgressIndicator()
                                    else -> Text("暂无公开资料", color = colors.textSecondary)
                                }
                            }
                        }
                    } else {
                        item("header") {
                            val viewer = LocalPhotoViewer.current
                            val photoId = "avatar:${profile.id}"
                            var bounds by remember(photoId) { mutableStateOf<Rect?>(null) }
                            DisposableEffect(viewer, photoId) { onDispose { viewer?.place(photoId, null) } }
                            val clipboard = LocalClipboardManager.current
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { headerScroll.headerHeightPx = it.height }
                                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
                            ) {
                                AccountAvatar(
                                    profile,
                                    Modifier
                                        .size(ProfileAvatarSize)
                                        .clip(CircleShape)
                                        .onGloballyPositioned {
                                            bounds = it.boundsInWindow()
                                            if (profile.avatar.isNotBlank()) {
                                                viewer?.place(photoId, bounds, !it.boundsInWindow().isEmpty)
                                            }
                                        }
                                        .clickable(enabled = profile.avatar.isNotBlank()) {
                                            viewer?.open(
                                                listOf(PhotoItem(photoId, profile.avatar, author = profile.name)),
                                                0,
                                                from = bounds,
                                            )
                                        },
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = profile.name.ifBlank { "论坛用户" },
                                    fontSize = 23.sp,
                                    lineHeight = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.text,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "UID ${profile.id}" + profile.group.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty(),
                                    modifier = Modifier.clickable {
                                        clipboard.setText(AnnotatedString(profile.id))
                                        AppToast.post("已复制 UID")
                                    },
                                    style = MaterialTheme.typography.body2,
                                    color = colors.textSecondary,
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                    ProfileStat(profile.followersCount.toString(), "粉丝")
                                    ProfileStat(profile.likesCount.toString(), "获赞")
                                    ProfileStat(profile.giftsCount.toString(), "礼物")
                                }
                                if (!isSelf) {
                                    Spacer(Modifier.height(12.dp))
                                    ProfileFollowButton(
                                        followed = profile.followed,
                                        enabled = !state.following,
                                        onClick = onFollow,
                                    )
                                }
                            }
                        }
                        // Reserve space for the floating liquid-glass OolongSegments bar
                        item("tabs-spacer") { Spacer(Modifier.height(TabsBarHeight)) }
                        if (state.selectedTab == 0) {
                            items(topics, key = { "topic:${it.id}" }) { topic ->
                                OolongTopicCard(
                                    topic = topic,
                                    showForum = true,
                                    onClick = { onTopic(topic) },
                                    onTag = onTag,
                                    onAuthor = topic.authorId.takeIf { it.isNotBlank() && it != profile.id }?.let { id -> { onAuthor(id) } },
                                )
                                Divider(color = colors.divider)
                            }
                        } else {
                            items(state.replies.values, key = { "reply:${it.topicId}:${it.postId}" }) { reply ->
                                UserReplyCard(reply, profile, onOpenReply, onOpenTopic)
                            }
                        }
                        item("footer") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                                when {
                                    error != null -> TextButton(
                                        onClick = if (count == 0) onRefresh else if (state.selectedTab == 0) onLoadMoreTopics else onLoadMoreReplies,
                                    ) { Text("$error · 点击重试") }
                                    rowsLoading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                    count == 0 -> Text(if (state.selectedTab == 0) "暂无帖子" else "暂无回复", color = colors.textSecondary)
                                    !hasMore -> Text("已经到底了", color = colors.textSecondary, style = MaterialTheme.typography.caption)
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
private fun ProfileStat(value: String, label: String) {
    val colors = LocalOolongColors.current
    Column {
        Text(
            text = value,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            color = colors.text,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.caption,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun ProfileFollowButton(followed: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalOolongColors.current
    val accent = pageAccentOrPrimary()
    val filled = !followed
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        if (filled) accent else accent.copy(alpha = if (colors.dark) 0.2f else 0.12f),
        Motion.snap(),
        label = "profileButton",
    )
    val contentColor by animateColorAsState(
        if (filled) onPageAccent() else accent,
        Motion.snap(),
        label = "profileButtonContent",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .pressScale(interaction)
            .background(background, SmoothCornerShape.Capsule)
            .clickable(
                interactionSource = interaction,
                indication = PressFeedback.overlay(SmoothCornerShape.Capsule),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Refocus(targetState = filled) { follow ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (follow) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (follow) "关注" else "已关注",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
            }
        }
    }
}

private val ProfileAvatarSize = 80.dp
private val TabsBarHeight = 56.dp
