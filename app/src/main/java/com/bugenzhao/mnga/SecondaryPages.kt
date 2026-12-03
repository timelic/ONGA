package com.bugenzhao.mnga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import coil3.compose.AsyncImage
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.settings.OolongSettingIcon
import com.bugenzhao.mnga.ui.settings.SettingIcon
import oolong.core.designsystem.theme.Corners

@Composable
internal fun ProfilePage(
    signedIn: Boolean,
    profile: NgaProfile?,
    padding: PaddingValues,
    login: () -> Unit,
    logout: () -> Unit,
    open: (ExtraPage) -> Unit,
    profilePage: () -> Unit,
) {
    val scroll = rememberLazyListState()
    LazyColumn(state = scroll, contentPadding = padding, modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item {
            val action = if (signedIn) logout else login
            Surface(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(),
                color = MaterialTheme.colors.surface,
                shape = Corners.lg,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountAvatar(profile, Modifier.size(52.dp).clickable(onClick = profilePage))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).clickable(onClick = profilePage)) {
                        Text(profile?.name?.ifBlank { "NGA 账号" } ?: if (signedIn) "NGA 账号" else "登录 NGA",
                            style = MaterialTheme.typography.h6)
                        if (signedIn) Text("个人资料", color = MaterialTheme.colors.onSurface.copy(alpha = 0.66f),
                            style = MaterialTheme.typography.body2)
                    }
                    TextButton(action) { Text(if (signedIn) "退出登录" else "登录") }
                }
            }
        }
        item {
            SectionCard {
                MenuRow("我的收藏", SettingIcon.Bookmark) { open(ExtraPage.Favorites) }
                MenuRow("浏览历史", SettingIcon.History) { open(ExtraPage.History) }
            }
        }
        item {
            SectionCard {
                MenuRow("外观", SettingIcon.Appearance) { open(ExtraPage.Appearance) }
                MenuRow("阅读与数据", SettingIcon.Reading) { open(ExtraPage.Reading) }
            }
        }
    }
}

@Composable
internal fun NotificationPage(
    state: ReaderState,
    padding: PaddingValues,
    login: () -> Unit,
    refresh: () -> Unit,
    open: (NoticeItem) -> Unit,
    loadConversations: (Boolean) -> Unit,
    openConversation: (NgaConversation) -> Unit,
) {
    if (!state.signedIn) {
        SignInPrompt(padding, login)
        return
    }
    val unknown = state.alerts.values.any { it.kind == null }
    val labels = if (unknown) listOf("互动消息", "系统消息", "私信", "其他") else listOf("互动消息", "系统消息", "私信")
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val selected = tab.coerceIn(labels.indices)
    val scroll = rememberLazyListState()
    LaunchedEffect(selected) {
        scroll.scrollToItem(0)
        if (selected == 2) loadConversations(false)
    }
    val shown = state.alerts.values.filter {
        when (selected) {
            0 -> it.kind == NoticeKind.Interaction
            1 -> it.kind == NoticeKind.System
            2 -> it.kind == NoticeKind.Private
            else -> it.kind == null
        }
    }
    LazyColumn(state = scroll, contentPadding = padding,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item("notice-tabs") {
            ScrollableTabRow(selectedTabIndex = selected, edgePadding = 16.dp,
                backgroundColor = MaterialTheme.colors.background, contentColor = MaterialTheme.colors.primary) {
                labels.forEachIndexed { index, label -> Tab(selected == index, { tab = index }, text = { Text(label) }) }
            }
        }
        if (selected == 2) {
            items(state.conversations.values, key = { "conversation-${it.id}" }) { conversation ->
                ListRow(conversation.title, conversation.summary, { openConversation(conversation) }, conversation.unread)
            }
            if (state.conversations.loading || state.conversations.error != null || state.conversations.values.isEmpty()) {
                item { ListStatus(state.conversations.loading, state.conversations.error, "暂无私信") { loadConversations(true) } }
            }
        } else {
            items(shown, key = { "notice-${it.id}" }) { notice ->
                ListRow(notice.title, notice.summary, { open(notice) }, unread = !notice.read)
            }
            if (state.alerts.loading || state.alerts.error != null || shown.isEmpty()) {
                val empty = when (selected) {
                    0 -> "暂无互动消息"
                    1 -> "暂无系统消息"
                    else -> "暂无其他通知"
                }
                item { ListStatus(state.alerts.loading, state.alerts.error, empty, refresh) }
            }
        }
    }
}

@Composable
internal fun PersonPage(state: PersonView, padding: PaddingValues, retry: () -> Unit) {
    val scroll = rememberLazyListState()
    LazyColumn(state = scroll, contentPadding = padding,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        if (state.profile == null) {
            item { ListStatus(state.loading, state.error, "暂无公开资料", retry) }
        } else {
            val profile = state.profile
            item {
                SectionCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AccountAvatar(profile, Modifier.size(76.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(profile.name.ifBlank { "论坛用户" }, style = MaterialTheme.typography.h5)
                        Spacer(Modifier.height(6.dp))
                        Text("帖子 ${profile.postCount}", color = MaterialTheme.colors.onSurface.copy(alpha = 0.65f))
                    }
                }
            }
            if (profile.signature.isNotBlank()) item {
                SectionCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("签名", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(profile.signature)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConversationPage(view: ConversationView, padding: PaddingValues, retry: () -> Unit) {
    val scroll = rememberLazyListState()
    LazyColumn(state = scroll, contentPadding = padding,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        items(view.messages.values, key = NgaMessage::id) { message ->
            SectionCard {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(message.author, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colors.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(message.text)
                }
            }
        }
        if (view.messages.loading || view.messages.error != null || view.messages.values.isEmpty()) {
            item { ListStatus(view.messages.loading, view.messages.error, "这段会话暂无消息", retry) }
        }
    }
}

@Composable
private fun AccountAvatar(profile: NgaProfile?, modifier: Modifier = Modifier) {
    val url = profile?.avatar.orEmpty()
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(CircleShape).background(MaterialTheme.colors.primary.copy(alpha = 0.12f))
        .semantics { contentDescription = "账号头像"; stateDescription = if (loaded) "已加载" else "占位" },
        contentAlignment = Alignment.Center) {
        if (!loaded) Icon(Icons.Default.Person, null, Modifier.fillMaxSize(0.64f), tint = MaterialTheme.colors.primary)
        if (url.isNotBlank()) {
            AsyncImage(url, null, Modifier.matchParentSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                onSuccess = { loaded = true }, onError = { loaded = false })
        }
    }
}

@Composable
internal fun SearchPage(
    state: ReaderState,
    padding: PaddingValues,
    change: (String) -> Unit,
    submit: () -> Unit,
    openForum: (ForumItem) -> Unit,
    openTopic: (TopicItem) -> Unit,
) {
    val scroll = rememberLazyListState()
    LazyColumn(state = scroll, contentPadding = padding,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item {
            OutlinedTextField(
                state.query, change,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("搜索版面或主题") },
                trailingIcon = { IconButton(submit, enabled = state.query.isNotBlank()) { Icon(Icons.Default.Search, "开始搜索") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                singleLine = true,
            )
        }
        if (state.searchForums.loading || state.searchForums.loaded) {
            item { ListHeading("版面") }
            items(state.searchForums.values, key = { "forum-${it.key}" }) { forum ->
                ListRow(forum.name, "", { openForum(forum) })
            }
            if (state.searchForums.loading || state.searchForums.values.isEmpty()) {
                item { ListStatus(state.searchForums.loading, state.searchForums.error, "没有相关版面", submit) }
            }
        }
        if (state.searchTopics.loading || state.searchTopics.loaded) {
            item { ListHeading("主题") }
            items(state.searchTopics.values, key = { "topic-${it.id}" }) { topic ->
                ListRow(topic.title, topic.author, { openTopic(topic) })
            }
            if (state.searchTopics.loading || state.searchTopics.values.isEmpty()) {
                item { ListStatus(state.searchTopics.loading, state.searchTopics.error, "没有相关主题", submit) }
            }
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
private fun MenuRow(title: String, icon: SettingIcon, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = open).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        OolongSettingIcon(icon, Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f))
        OolongSettingIcon(SettingIcon.Chevron, Modifier.size(18.dp))
    }
}

@Composable
private fun ListHeading(title: String) {
    Text(title, Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        color = MaterialTheme.colors.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ListRow(title: String, summary: String, open: (() -> Unit)?, unread: Boolean = false) {
    Column(Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
        .padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (unread) Box(Modifier.padding(end = 8.dp).size(7.dp).clip(CircleShape)
                .background(MaterialTheme.colors.primary))
            Text(title, fontWeight = FontWeight.Medium)
        }
        if (summary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(summary, style = MaterialTheme.typography.body2,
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
