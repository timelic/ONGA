package com.bugenzhao.mnga.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.AccountAvatar
import com.bugenzhao.mnga.NgaProfile
import com.bugenzhao.mnga.UserReplyItem
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.discover.OolongPullRefresh
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape

// Adapted from Oolong ui/user/post/UserPostPage.kt (UserRepliesItem, GPL-3.0).
@Composable
internal fun MyRepliesPage(
    items: List<UserReplyItem>,
    loading: Boolean,
    error: String?,
    hasMore: Boolean,
    fallbackProfile: NgaProfile?,
    padding: PaddingValues,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenReply: (UserReplyItem) -> Unit,
    onOpenTopic: (UserReplyItem) -> Unit,
) {
    val scroll = rememberLazyListState()
    val colors = LocalOolongColors.current
    val nearEnd by remember {
        derivedStateOf {
            val last = scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= scroll.layoutInfo.totalItemsCount - 2
        }
    }
    LaunchedEffect(nearEnd, loading, error, hasMore, items.size) {
        if (nearEnd && items.isNotEmpty() && !loading && error == null && hasMore) onLoadMore()
    }
    OolongPullRefresh(loading && items.isEmpty(), onRefresh, padding.calculateTopPadding()) {
        LazyColumn(
            state = scroll,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize().oolongGlassContent().oolongPageScroll(scroll),
        ) {
            items(items, key = { "${it.topicId}:${it.postId}" }) { reply ->
                UserReplyCard(reply, fallbackProfile, onOpenReply, onOpenTopic)
            }
            item("footer") {
                Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                    when {
                        error != null -> TextButton(onClick = if (items.isEmpty()) onRefresh else onLoadMore) {
                            Text("$error · 点击重试")
                        }
                        loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        items.isEmpty() -> Text("暂无回复", color = colors.textSecondary, style = MaterialTheme.typography.body2)
                        !hasMore -> Text("已经到底了", color = colors.textSecondary, style = MaterialTheme.typography.caption)
                    }
                }
            }
        }
    }
}

@Composable
internal fun UserReplyCard(reply: UserReplyItem, fallbackProfile: NgaProfile?, onOpenReply: (UserReplyItem) -> Unit, onOpenTopic: (UserReplyItem) -> Unit) {
    val colors = LocalOolongColors.current
                val author = reply.author.ifBlank { fallbackProfile?.name.orEmpty().ifBlank { "我" } }
                val avatar = reply.authorAvatar.ifBlank { fallbackProfile?.avatar.orEmpty() }
                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccountAvatar(NgaProfile(fallbackProfile?.id.orEmpty(), author, avatar), Modifier.size(34.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = author,
                                color = colors.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = listOfNotNull(
                                reply.postedAt.takeIf { it > 0 }?.let(::formatRelativeReplyTime),
                                reply.forumName.takeIf(String::isNotBlank),
                            ).joinToString(" · ")
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    text = subtitle,
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenReply(reply) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = reply.content.ifBlank { "查看回复内容" },
                            color = colors.text,
                            style = MaterialTheme.typography.body1,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val shape = SmoothCornerShape(6.dp)
                    Text(
                        text = reply.topicTitle,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .background(colors.inset, shape)
                            .clickable(interactionSource = null, indication = PressFeedback.overlay(shape)) {
                                onOpenTopic(reply)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        color = colors.text,
                        style = MaterialTheme.typography.body2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    Divider(color = colors.divider)
                }
}

private fun formatRelativeReplyTime(timestamp: Long): String {
    val millis = if (timestamp < 100_000_000_000L) timestamp * 1000L else timestamp
    return DateUtils.getRelativeTimeSpanString(
        millis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}
