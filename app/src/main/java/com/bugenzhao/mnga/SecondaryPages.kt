package com.bugenzhao.mnga

import android.graphics.Typeface
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import oolong.core.designsystem.theme.Motion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.ui.avatar.NgaAvatar
import com.bugenzhao.mnga.ui.chrome.OolongMenuItem
import com.bugenzhao.mnga.ui.chrome.oolongMenuAnchor
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.chrome.rememberOolongMenuAnchor
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import com.bugenzhao.mnga.ui.settings.OolongSettingIcon
import com.bugenzhao.mnga.ui.settings.SettingIcon
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.PressFeedback
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first
import com.bugenzhao.mnga.ui.discover.OolongPullRefresh

// Adapted from Oolong ui/main/user/UserPage.kt (GPL-3.0).
@Composable
internal fun ProfilePage(
    signedIn: Boolean,
    profile: NgaProfile?,
    padding: PaddingValues,
    login: () -> Unit,
    open: (ExtraPage) -> Unit,
    profilePage: () -> Unit,
    recentThread: String?,
    favoriteCount: Int,
    currentThemeName: String,
) {
    val scroll = rememberLazyListState()
    val colors = LocalOolongColors.current
    LazyColumn(state = scroll, contentPadding = padding, modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item("account") {
            val headerClick = if (signedIn) Modifier.clickable(
                interactionSource = null,
                indication = PressFeedback.overlay(Corners.lg),
                role = Role.Button,
                onClick = profilePage,
            ) else Modifier
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(headerClick).padding(top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if (signedIn) profile?.name.orEmpty().ifBlank { "NGA 账号" } else "未登录",
                        color = colors.text, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (signedIn) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(profile?.let { "UID ${it.id}" + it.group.takeIf(String::isNotBlank)?.let { group -> " · $group" }.orEmpty() } ?: "个人资料",
                                color = colors.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            OolongSettingIcon(SettingIcon.Chevron, Modifier.size(16.dp), colors.textSecondary)
                        }
                    } else {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = login, shape = Corners.full) { Text("登录", fontWeight = FontWeight.Bold) }
                    }
                }
                AccountAvatar(if (signedIn) profile else null, Modifier.size(56.dp))
            }
        }
        if (signedIn && profile != null) item("stats") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
                listOf("关注" to profile.followingCount, "粉丝" to profile.followersCount,
                    "获赞" to profile.likesCount, "礼物" to profile.giftsCount).forEach { (label, count) ->
                    val number by animateIntAsState(count, Motion.settle(), label = label)
                    Column(Modifier.weight(1f)) {
                        Text(number.toString(), color = colors.text, fontSize = 28.sp, lineHeight = 28.sp,
                            fontFamily = rememberStatNumerals(), maxLines = 1,
                            style = LocalTextStyle.current.copy(lineHeightStyle = LineHeightStyle(
                                LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)))
                        Spacer(Modifier.height(4.dp))
                        Text(label, color = colors.textSecondary, fontSize = 12.sp)
                    }
                }
            }
        } else item("account-space") { Spacer(Modifier.height(16.dp)) }
        item("shortcuts") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProfileShortcut("我的收藏", SettingIcon.Bookmark, if (favoriteCount > 0) "共 ${favoriteCount} 帖" else null, modifier = Modifier.weight(1f).fillMaxHeight()) {
                    open(ExtraPage.Favorites)
                }
                ProfileShortcut("浏览记录", SettingIcon.History, recentThread, Modifier.weight(1f).fillMaxHeight()) {
                    open(ExtraPage.History)
                }
            }
        }
        item("menu") {
            Column(Modifier.padding(top = 16.dp)) {
                if (signedIn) {
                    MenuRow("我的主题", SettingIcon.Reading) { open(ExtraPage.MyTopics) }
                    MenuRow("我的回复", SettingIcon.Reply) { open(ExtraPage.MyReplies) }
                }
                MenuRow("主题选择", SettingIcon.Appearance, currentThemeName) { open(ExtraPage.Appearance) }
                Spacer(Modifier.height(16.dp))
                MenuRow("设置", SettingIcon.Settings) { open(ExtraPage.Settings) }
                MenuRow("关于", SettingIcon.About) { open(ExtraPage.About) }
            }
        }
    }
}

@Composable
internal fun rememberStatNumerals(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) { FontFamily(Typeface.createFromAsset(assets, "bebas.ttf")) }
}

@Composable
private fun ProfileShortcut(
    title: String,
    icon: SettingIcon,
    detail: String? = null,
    modifier: Modifier = Modifier,
    open: () -> Unit,
) {
    val colors = LocalOolongColors.current
    Column(
        modifier.clip(Corners.lg).background(colors.inset)
            .clickable(interactionSource = null, indication = PressFeedback.overlay(Corners.lg),
                role = Role.Button, onClick = open)
            .heightIn(min = 92.dp)
            .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        OolongSettingIcon(icon, Modifier.size(26.dp), colors.text)
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            if (!detail.isNullOrBlank()) Text(detail, color = colors.textSecondary,
                fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun NotificationPage(
    state: ReaderState,
    padding: PaddingValues,
    login: () -> Unit,
    refresh: () -> Unit,
    openGroup: (NoticeGroup) -> Unit,
    loadMore: () -> Unit,
    openConversation: (NgaConversation) -> Unit,
) {
    if (!state.signedIn) {
        SignInPrompt(padding, login)
        return
    }
    val scroll = rememberLazyListState()
    val notices = state.alerts
    val conversations = state.conversations
    val system = conversations.values.filter(NgaConversation::system)
    val unreadNotices = notices.values.filterNot(NoticeItem::read)
    val unreadDialogs = unreadNotices.mapNotNull(NoticeItem::conversationId).toSet()
    val loadedIds = conversations.values.map(NgaConversation::id).toSet()
    val unlisted = unreadNotices.filter { it.kind == NoticeKind.Private }.mapNotNull { notice ->
        val id = notice.conversationId?.takeUnless(loadedIds::contains) ?: return@mapNotNull null
        NgaConversation(id, notice.title, notice.summary, publishedAt = notice.publishedAt)
    }.distinctBy(NgaConversation::id)
    val private = (conversations.values.filterNot(NgaConversation::system) + unlisted)
        .sortedByDescending(NgaConversation::publishedAt)
    val canAppend = conversations.loaded && state.nextConversationPage != null && !conversations.loading &&
        conversations.error == null
    LoadMoreMessagesOnScroll(scroll, canAppend, "conversation-more", loadMore)
    OolongPullRefresh(
        refreshing = notices.loading || conversations.loading && !conversations.loaded,
        onRefresh = refresh,
        indicatorTop = padding.calculateTopPadding(),
    ) {
        LazyColumn(state = scroll, contentPadding = padding,
            modifier = Modifier.fillMaxSize().oolongGlassContent().oolongPageScroll(scroll)) {
            item("interaction") {
                NoticeGroupRow(NoticeGroup.Interaction, notices.values, openGroup)
            }
            item("system") {
                val hasNotices = notices.values.any { it.kind == NoticeKind.System }
                val onlyConversation = system.singleOrNull()
                if (!hasNotices && onlyConversation != null) {
                    ConversationRow(onlyConversation, onlyConversation.id in unreadDialogs, openConversation)
                } else {
                    val latest = system.maxByOrNull(NgaConversation::publishedAt)
                    NoticeGroupRow(NoticeGroup.System, notices.values, openGroup, latest,
                        system.any { it.id in unreadDialogs })
                }
            }
            if (notices.values.any { it.kind == null }) item("other-notices") {
                NoticeGroupRow(NoticeGroup.Other, notices.values, openGroup)
            }
            if (conversations.loaded || private.isNotEmpty()) item("private-heading") {
                Text("私信", modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.subtitle2, color = MaterialTheme.colors.primary)
            }
            items(private, key = { "conversation-${it.id}" }) { conversation ->
                ConversationRow(conversation, conversation.id in unreadDialogs, openConversation)
            }
            if (notices.error != null) item("notice-error") {
                ListStatus(false, notices.error, "", refresh)
            }
            if (conversations.loading || conversations.error != null || private.isEmpty() && state.nextConversationPage == null) {
                item("conversation-status") { ListStatus(conversations.loading, conversations.error, "暂无私信", {
                    if (conversations.loaded) loadMore() else refresh()
                }) }
            }
            if (canAppend) item("conversation-more") { MoreMessages(loadMore) }
        }
    }
}

@Composable
private fun NoticeGroupRow(
    group: NoticeGroup,
    notices: List<NoticeItem>,
    open: (NoticeGroup) -> Unit,
    conversation: NgaConversation? = null,
    conversationUnread: Boolean = false,
) {
    val matching = notices.filter { it.kind == group.kind }
    val latest = matching.firstOrNull()
    val time = maxOf(latest?.publishedAt ?: 0, conversation?.publishedAt ?: 0)
    val summary = if (conversation != null && conversation.publishedAt == time) conversation.summary else latest?.title.orEmpty()
    ListRow(group.label, summary, { open(group) }, unread = conversationUnread || matching.any { !it.read }, timestamp = time)
}

@Composable
private fun ConversationRow(row: NgaConversation, unread: Boolean, open: (NgaConversation) -> Unit) {
    ListRow(row.title, row.summary, { open(row) }, unread = unread, timestamp = row.publishedAt)
}

@Composable
internal fun NoticeGroupPage(
    group: NoticeGroup,
    state: ReaderState,
    padding: PaddingValues,
    refresh: () -> Unit,
    open: (NoticeItem) -> Unit,
    openConversation: (NgaConversation) -> Unit,
) {
    val scroll = rememberLazyListState()
    val notices = state.alerts
    val shown = notices.values.filter { it.kind == group.kind }
    val conversations = if (group == NoticeGroup.System) state.conversations.values.filter(NgaConversation::system)
        else emptyList()
    val unread = notices.values.filterNot(NoticeItem::read).mapNotNull(NoticeItem::conversationId).toSet()
    OolongPullRefresh(refreshing = notices.loading, onRefresh = refresh, indicatorTop = padding.calculateTopPadding()) {
        LazyColumn(state = scroll, contentPadding = padding,
            modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
            items(shown, key = NoticeItem::id) { notice ->
                ListRow(notice.title, notice.summary, { open(notice) }, !notice.read, notice.publishedAt)
            }
            items(conversations, key = { "system-${it.id}" }) { conversation ->
                ConversationRow(conversation, conversation.id in unread, openConversation)
            }
            if (shown.isEmpty() && conversations.isEmpty() || notices.error != null) item {
                ListStatus(notices.loading, notices.error, "暂无${group.label}", refresh)
            }
        }
    }
}

@Composable
internal fun NoticeDetailPage(notice: NoticeItem, padding: PaddingValues) {
    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(notice.title, style = MaterialTheme.typography.subtitle1)
                    MessageTime(notice.publishedAt)
                    if (notice.summary.isNotBlank()) Text(notice.summary)
                }
            }
        }
    }
}

@Composable
internal fun InboxActions(canMarkRead: Boolean, refresh: () -> Unit, markRead: () -> Unit, compose: () -> Unit) {
    val menu = rememberOolongMenuAnchor()
    val tint = LocalContentColor.current
    val icon = Icons.Default.MoreVert
    IconButton(
        onClick = {
            menu.show(
                label = "消息操作",
                items = listOf(
                    OolongMenuItem("发私信", Icons.AutoMirrored.Filled.Send, onClick = compose),
                    OolongMenuItem("一键已读", Icons.Default.DoneAll, enabled = canMarkRead, onClick = markRead),
                    OolongMenuItem("刷新消息", Icons.Default.Refresh, onClick = refresh),
                ),
                icon = icon,
                iconTint = tint,
            )
        },
        modifier = Modifier.oolongMenuAnchor(menu),
    ) {
        Icon(icon, "更多消息操作", Modifier.graphicsLayer { alpha = if (menu.open) 0f else 1f })
    }
}

@Composable
internal fun MessageComposeDialog(
    draft: MessageDraft,
    onChange: (String, String, String) -> Unit,
    onClose: () -> Unit,
    onSend: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (draft.conversationId == null) "发私信" else "回复私信") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (draft.conversationId == null) OutlinedTextField(
                    value = draft.recipients, onValueChange = { onChange(it, draft.subject, draft.body) },
                    label = { Text("收件人") }, placeholder = { Text("ID 或用户名，用逗号分隔") },
                    enabled = !draft.sending, modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                OutlinedTextField(
                    value = draft.subject, onValueChange = { onChange(draft.recipients, it, draft.body) },
                    label = { Text("标题") }, enabled = !draft.sending, modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                OutlinedTextField(
                    value = draft.body, onValueChange = { onChange(draft.recipients, draft.subject, it) },
                    label = { Text("内容") }, enabled = !draft.sending, modifier = Modifier.fillMaxWidth(),
                    minLines = 3, maxLines = 7,
                )
                draft.error?.let { Text(it, color = MaterialTheme.colors.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = draft.canSend && !draft.sending, onClick = onSend) {
                Text(if (draft.sending) "发送中…" else "发送")
            }
        },
        dismissButton = { TextButton(enabled = !draft.sending, onClick = onClose) { Text("取消") } },
    )
}

@Composable
internal fun ConversationPage(
    view: ConversationView,
    padding: PaddingValues,
    refresh: () -> Unit,
    loadMore: () -> Unit,
) {
    val scroll = rememberLazyListState()
    val canAppend = view.messages.loaded && view.nextPage != null && !view.messages.loading && view.messages.error == null
    LoadMoreMessagesOnScroll(scroll, canAppend, "message-more", loadMore)
    OolongPullRefresh(refreshing = view.messages.loading && !view.messages.loaded, onRefresh = refresh,
        indicatorTop = padding.calculateTopPadding()) {
        LazyColumn(state = scroll, contentPadding = padding,
            modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
            items(view.messages.values, key = NgaMessage::id) { message ->
                SectionCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(message.author, modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colors.primary)
                            MessageTime(message.publishedAt)
                        }
                        if (message.subject.isNotBlank()) Text(message.subject, fontWeight = FontWeight.Medium)
                        if (message.text.isNotBlank()) Text(message.text)
                    }
                }
            }
            if (view.messages.loading || view.messages.error != null || view.messages.values.isEmpty()) {
                item {
                    ListStatus(view.messages.loading, view.messages.error, "这段会话暂无消息",
                        if (view.messages.loaded) loadMore else refresh)
                }
            }
            if (canAppend) item("message-more") { MoreMessages(loadMore) }
        }
    }
}

@Composable
private fun LoadMoreMessagesOnScroll(state: LazyListState, enabled: Boolean, key: String, loadMore: () -> Unit) {
    LaunchedEffect(state, enabled, key) {
        if (enabled) {
            snapshotFlow {
                state.isScrollInProgress && state.layoutInfo.visibleItemsInfo.any { it.key == key }
            }.first { it }
            loadMore()
        }
    }
}

@Composable
private fun MoreMessages(loadMore: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = loadMore) { Text("加载更多") }
    }
}

@Composable
private fun MessageTime(timestamp: Long) {
    if (timestamp <= 0) return
    val text = remember(timestamp) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp * 1000)) }
    Text(text, style = MaterialTheme.typography.caption, color = LocalOolongColors.current.textSecondary, maxLines = 1)
}

@Composable
internal fun AccountAvatar(profile: NgaProfile?, modifier: Modifier = Modifier) {
    if (profile != null) {
        NgaAvatar(profile.avatar, profile.name, profile.id, modifier, description = "账号头像")
    } else {
        Box(modifier.clip(CircleShape).background(MaterialTheme.colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Person, null, Modifier.fillMaxSize(0.64f), tint = MaterialTheme.colors.primary)
        }
    }
}

@Composable
internal fun SignInPrompt(padding: PaddingValues, login: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("登录后查看")
            Spacer(Modifier.height(8.dp))
            Button(login, shape = Corners.full) { Text("登录 NGA") }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        .clip(Corners.lg).background(MaterialTheme.colors.surface), content = content)
}

@Composable
private fun MenuRow(title: String, icon: SettingIcon, detail: String? = null, open: () -> Unit) {
    val colors = LocalOolongColors.current
    Row(
        Modifier.fillMaxWidth()
            .clickable(interactionSource = null, indication = PressFeedback.overlay(Corners.md),
                role = Role.Button, onClick = open)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OolongSettingIcon(icon, Modifier.size(24.dp), colors.text)
        Spacer(Modifier.width(16.dp))
        Text(title, Modifier.weight(1f), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (detail != null) {
            Text(detail, color = colors.textSecondary, fontSize = 12.sp)
            OolongSettingIcon(SettingIcon.Chevron, Modifier.padding(start = 4.dp).size(18.dp), colors.textSecondary)
        }
    }
}

@Composable
private fun ListRow(title: String, summary: String, open: () -> Unit, unread: Boolean, timestamp: Long) {
    Column(Modifier.fillMaxWidth().clickable(onClick = open)
        .padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (unread) Box(Modifier.padding(end = 8.dp).size(7.dp).clip(CircleShape)
                .background(MaterialTheme.colors.primary))
            Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            MessageTime(timestamp)
        }
        if (summary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(summary, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.65f))
        }
    }
    Divider(Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun ListStatus(loading: Boolean, error: String?, empty: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Text(error ?: empty, style = MaterialTheme.typography.body2)
        if (error != null && !loading) TextButton(retry) { Text("重试") }
    }
}
