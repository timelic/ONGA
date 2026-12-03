package com.bugenzhao.mnga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.ui.avatar.NgaAvatar
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import com.bugenzhao.mnga.ui.settings.OolongSegments
import com.bugenzhao.mnga.ui.settings.OolongSettingIcon
import com.bugenzhao.mnga.ui.settings.SettingIcon
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.PressFeedback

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
) {
    val scroll = rememberLazyListState()
    val colors = LocalOolongColors.current
    LazyColumn(state = scroll, contentPadding = padding, modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item("account") {
            val onAccount = if (signedIn) profilePage else login
            val accountName = profile?.name.orEmpty().ifBlank { if (signedIn) "NGA 账号" else "登录 NGA" }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clickable(interactionSource = null, indication = PressFeedback.overlay(Corners.lg),
                        role = Role.Button, onClick = onAccount)
                    .padding(top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(accountName, color = colors.text, fontSize = 24.sp, lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (signedIn) profile?.signature.orEmpty().ifBlank { "个人资料" } else "登录账号",
                            color = colors.textSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        )
                        OolongSettingIcon(SettingIcon.Chevron, Modifier.size(16.dp), colors.textSecondary)
                    }
                }
                AccountAvatar(profile, Modifier.size(56.dp))
            }
        }
        if (signedIn && profile != null) item("posts") {
            Column(
                Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp)
                    .clickable(interactionSource = null, indication = PressFeedback.overlay(Corners.md),
                        role = Role.Button, onClick = profilePage),
            ) {
                Text(profile.postCount.toString(), color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("发帖", color = colors.textSecondary, fontSize = 12.sp)
            }
        } else item("account-space") { Spacer(Modifier.height(16.dp)) }
        item("shortcuts") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProfileShortcut("我的收藏", SettingIcon.Bookmark, modifier = Modifier.weight(1f).fillMaxHeight()) {
                    open(ExtraPage.Favorites)
                }
                ProfileShortcut("浏览历史", SettingIcon.History, recentThread, Modifier.weight(1f).fillMaxHeight()) {
                    open(ExtraPage.History)
                }
            }
        }
        item("menu") {
            Column(Modifier.padding(top = 16.dp)) {
                MenuRow("外观", SettingIcon.Appearance) { open(ExtraPage.Appearance) }
                MenuRow("设置", SettingIcon.Settings) { open(ExtraPage.Settings) }
            }
        }
    }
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
    val direction = LocalLayoutDirection.current
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = scroll, contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction),
            top = padding.calculateTopPadding() + 54.dp, bottom = padding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize().oolongGlassContent().oolongPageScroll(scroll)) {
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
        OolongSegments(labels, selected, { tab = it },
            Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()))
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
private fun MenuRow(title: String, icon: SettingIcon, open: () -> Unit) {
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
        OolongSettingIcon(SettingIcon.Chevron, Modifier.size(20.dp), colors.textSecondary)
    }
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
