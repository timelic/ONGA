package com.bugenzhao.mnga

import android.os.Bundle
import androidx.emoji2.bundled.BundledEmojiCompatConfig
import androidx.emoji2.text.EmojiCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.AlertDialog
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Snackbar
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bugenzhao.mnga.auth.LoginPanel
import com.bugenzhao.mnga.ui.chrome.OolongScaffold
import com.bugenzhao.mnga.ui.discover.OolongForum
import com.bugenzhao.mnga.ui.discover.OolongHome
import com.bugenzhao.mnga.ui.discover.OolongHot
import com.bugenzhao.mnga.ui.reader.OolongThread
import com.bugenzhao.mnga.ui.search.OolongSearch
import com.bugenzhao.mnga.ui.settings.AppearanceStore
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import com.bugenzhao.mnga.ui.settings.MngaReadingSettings
import com.bugenzhao.mnga.ui.settings.OolongAppearance
import com.bugenzhao.mnga.ui.settings.OolongSettingsHome
import com.bugenzhao.mnga.ui.settings.OolongTheme
import com.bugenzhao.mnga.ui.settings.ThemeMode
import kotlinx.coroutines.delay
import oolong.core.designsystem.theme.Motion

class MainActivity : ComponentActivity() {
    private val model by viewModels<ReaderViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EmojiCompat.init(BundledEmojiCompatConfig(applicationContext).setUseAfterUpdatableSystemFonts(true))
        val appearance = AppearanceStore(applicationContext)
        enableEdgeToEdge()
        setContent {
            OolongTheme(appearance.value) { Reader(model, appearance) }
        }
    }
}

private enum class Section { Main, Extra, Forum, Thread, Person, Conversation, Login }

private data class Destination(
    val section: Section,
    val extra: ExtraPage? = null,
    val forum: ForumView? = null,
    val thread: ThreadView? = null,
    val searchScope: ForumItem? = null,
    val searchGeneration: Int? = null,
    val detailId: String = "",
) {
    val key: String
        get() = when (section) {
            Section.Main -> "main"
            Section.Extra -> searchGeneration?.let { "search-$it" } ?: "extra-$extra"
            Section.Forum -> "forum-${forum?.forum?.key}"
            Section.Thread -> "thread-${thread?.topic?.id}"
            Section.Person -> "person-$detailId"
            Section.Conversation -> "conversation-$detailId"
            Section.Login -> "login"
        }
}

@Composable
private fun Reader(model: ReaderViewModel, appearance: AppearanceStore) {
    val state by model.state.collectAsStateWithLifecycle()
    val currentForum = state.forums.lastOrNull()
    val currentThread = state.thread
    val destination = when {
        state.loginVisible -> Destination(Section.Login)
        state.person != null -> Destination(Section.Person, detailId = state.person!!.id)
        state.conversation != null -> Destination(Section.Conversation, detailId = state.conversation!!.id)
        currentThread != null -> Destination(Section.Thread, thread = currentThread)
        state.searchVisible -> Destination(Section.Extra, extra = ExtraPage.Search,
            searchScope = state.searchScope, searchGeneration = state.searchGeneration)
        currentForum != null -> Destination(Section.Forum, forum = currentForum)
        state.extra != null -> Destination(Section.Extra, extra = state.extra)
        else -> Destination(Section.Main)
    }
    BackHandler(destination.section != Section.Main || state.tab != 0) { model.goBack() }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmClearCache by rememberSaveable { mutableStateOf(false) }
    val scrollStates = rememberSaveableStateHolder()
    var latestSearchGeneration by rememberSaveable { mutableStateOf(state.searchGeneration) }
    LaunchedEffect(state.searchGeneration) {
        if (latestSearchGeneration != state.searchGeneration) {
            scrollStates.removeState("search-$latestSearchGeneration")
            latestSearchGeneration = state.searchGeneration
        }
    }
    val reduceMotion = appearance.value.reduceMotion
    val showPreviews = model.reading.value.previewImages && model.reading.value.showImages
    fun media(items: List<TopicItem>): List<TopicItem> = items.map { item ->
        item.copy(
            authorAvatar = item.authorAvatar.ifBlank { state.topicAvatars[item.authorId].orEmpty() }
                .takeUnless { item.anonymousAuthor }.orEmpty(),
            previewImages = if (showPreviews) item.previewImages else emptyList(),
        )
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = destination,
            modifier = Modifier.fillMaxSize(),
            contentKey = { it.key },
            transitionSpec = {
                if (reduceMotion || targetState.section == Section.Login || initialState.section == Section.Login) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val forward = when {
                        targetState.searchScope != null && initialState.section == Section.Forum -> true
                        initialState.searchScope != null && targetState.section == Section.Forum -> false
                        else -> targetState.section.ordinal >= initialState.section.ordinal
                    }
                    val direction = if (forward) SlideDirection.Left else SlideDirection.Right
                    (slideIntoContainer(direction, Motion.page()) { it / 2 } + fadeIn()) togetherWith
                        (slideOutOfContainer(direction, Motion.page()) { it / 3 } + fadeOut())
                }
            },
            label = "Oolong page transition",
        ) { route ->
            scrollStates.SaveableStateProvider(route.key) {
                when (route.section) {
                    Section.Main -> OolongScaffold(
                        title = if (state.tab == 3) "" else tabTitles[state.tab], tabs = true, selectedTab = state.tab, onTab = model::selectTab,
                        unreadCount = state.alerts.values.count { !it.read },
                        sampleContent = state.tab != 2,
                        actions = {
                            if (state.tab in 0..1) IconButton(onClick = { model.openSearch() }) {
                                Icon(Icons.Default.Search, "搜索")
                            }
                            if (state.tab == 1 || state.tab == 2) IconButton(onClick = {
                                if (state.tab == 1) model.loadHot(force = true) else model.loadNotices(force = true)
                            }) { Icon(Icons.Default.Refresh, "刷新") }
                            if (state.tab == 3) {
                                val dark = LocalOolongColors.current.dark
                                IconButton(onClick = {
                                    appearance.save(appearance.value.copy(mode = if (dark) ThemeMode.Light else ThemeMode.Dark))
                                }) {
                                    Icon(
                                        painterResource(if (dark) R.drawable.oolong_me_night_on else R.drawable.oolong_me_night),
                                        if (dark) "切换到浅色外观" else "切换到深色外观",
                                    )
                                }
                            }
                        },
                    ) { padding ->
                        scrollStates.SaveableStateProvider("tab-${state.tab}") {
                            when (state.tab) {
                                0 -> OolongHome(state.groups, state.favoriteForums.values, state.homeLoading,
                                    state.homeError, model::openForum, model::loadHome, rememberLazyListState(),
                                    padding, recentForums = state.recentForums)
                                1 -> if (state.signedIn) {
                                    OolongHot(media(state.hot.values), state.hot.loading, state.hot.error, model::openTopic,
                                        { model.loadHot(force = true) }, rememberLazyListState(), padding,
                                        onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                                } else SignInPrompt(padding, model::showLogin)
                                2 -> NotificationPage(state, padding, model::showLogin,
                                    { model.loadNotices(force = true) }, model::openNotice,
                                    model::loadConversations, model::openConversation)
                                3 -> ProfilePage(state.signedIn, state.myProfile, padding, model::showLogin,
                                    model::openExtra, model::openMyProfile, state.history.values.firstOrNull()?.title)
                            }
                        }
                    }
                    Section.Forum -> {
                        val view = requireNotNull(route.forum)
                        val selected = state.favoriteForums.values.any { it.key == view.forum.key }
                        OolongScaffold(view.forum.name, onBack = model::goBack,
                            titleIcon = view.forum.iconUrl, showTitleIcon = true, actions = {
                            IconButton(onClick = { model.openSearch(view.forum) }) {
                                Icon(Icons.Default.Search, "在本版面搜索")
                            }
                            FavoriteAction(selected, "收藏版面", state.busyAction) { model.toggleForum(view.forum) }
                        }) { padding ->
                            OolongForum(view.forum, media(view.topics), view.loading, view.error, view.page < view.pages,
                                state.signedIn, model::openTopic, { model.appendTopics(view.forum.key) }, model::refreshTopics,
                                model::showLogin, rememberLazyListState(), padding,
                                subforums = view.subforums, onSubforum = model::openForum, onRetry = model::retryTopics,
                                onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson,
                                loadingMore = view.loading && !view.retryRefresh)
                        }
                    }
                    Section.Thread -> {
                        val view = requireNotNull(route.thread)
                        val scroll = rememberSaveable(view.authorOnly, view.reversed, saver = LazyListState.Saver) { LazyListState() }
                        val board = view.topic.forumName.ifBlank { currentForum?.forum?.name.orEmpty() }
                        val forumIcon = currentForum?.forum?.takeIf { it.name == board }?.iconUrl.orEmpty()
                            .ifBlank { state.groups.asSequence().flatMap { it.forums.asSequence() }
                                .firstOrNull { it.name == board }?.iconUrl.orEmpty() }
                        OolongScaffold(board.ifBlank { "NGA" }, onBack = model::goBack, sampleContent = false,
                            titleIcon = forumIcon, showTitleIcon = board.isNotBlank(), scrolledTitle = view.topic.title) { padding ->
                            OolongThread(view.topic, view.posts, view.loading, view.error, view.cached,
                                model::retryThread, scroll, padding,
                                fontScale = appearance.value.readingScale,
                                authorOnly = view.authorOnly,
                                onAuthorOnlyChange = { model.toggleAuthorOnly() },
                                favorited = view.topic.favored,
                                onFavorite = { model.toggleTopic(view.topic) },
                                onReply = model::beginReply, showImages = model.reading.value.showImages,
                                replyOpen = state.replying, draft = state.draft, onDraft = model::changeDraft,
                                onDismissReply = model::dismissReply, onSend = model::sendReply,
                                sending = state.busyAction, replyError = state.replyError,
                                confirmSend = model.reading.value.confirmReply, onProfile = model::openPerson,
                                onLoadMore = model::loadMoreThread, hasMore = view.hasMore,
                                loadingMore = view.loadingMore, loadMoreError = view.loadMoreError,
                                reversed = view.reversed, onReverse = model::toggleThreadOrder)
                        }
                    }
                    Section.Extra -> {
                        val page = requireNotNull(route.extra)
                        val title = when (page) {
                            ExtraPage.Settings -> "设置"
                            ExtraPage.Appearance -> "外观"
                            ExtraPage.Reading -> "阅读与数据"
                            ExtraPage.Favorites -> "我的收藏"
                            ExtraPage.History -> "浏览历史"
                            ExtraPage.Search -> "搜索"
                        }
                        if (page == ExtraPage.Search) {
                            OolongSearch(state.query, model::setQuery, model::search,
                                state.searchForums.values, media(state.searchTopics.values),
                                state.searchForums.loading, state.searchTopics.loading,
                                state.searchForums.error, state.searchTopics.error,
                                model::openForum, model::openTopic, model::goBack, forumScope = route.searchScope,
                                onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                        } else OolongScaffold(title, onBack = model::goBack) { padding ->
                            when (page) {
                                ExtraPage.Settings -> OolongSettingsHome(
                                    state.signedIn, state.myProfile, padding, model::openMyProfile,
                                    onAppearance = { model.openExtra(ExtraPage.Appearance) },
                                    onReading = { model.openExtra(ExtraPage.Reading) },
                                    onSignOut = { confirmSignOut = true },
                                )
                                ExtraPage.Appearance -> OolongAppearance(appearance.value, appearance::save, padding)
                                ExtraPage.Reading -> MngaReadingSettings(model.reading.value, model.reading::save,
                                    { confirmClearCache = true }, padding)
                                ExtraPage.Search -> Unit
                                ExtraPage.Favorites -> if (state.signedIn) {
                                    OolongHot(media(state.favorites.values), state.favorites.loading, state.favorites.error,
                                        model::openTopic, { model.loadFavorites(force = true) }, rememberLazyListState(), padding,
                                        onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                                } else SignInPrompt(padding, model::showLogin)
                                ExtraPage.History -> OolongHot(media(state.history.values), state.history.loading, state.history.error,
                                    model::openTopic, { model.loadHistory(force = true) }, rememberLazyListState(), padding,
                                    onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                            }
                        }
                    }
                    Section.Person -> {
                        val person = state.person
                        OolongScaffold("个人资料", onBack = model::goBack) { padding ->
                            if (person != null) PersonPage(person, padding) {
                                if (person.id.isBlank()) model.openMyProfile() else model.openPerson(person.id)
                            }
                        }
                    }
                    Section.Conversation -> {
                        val conversation = state.conversation
                        OolongScaffold(conversation?.title ?: "私信", onBack = model::goBack) { padding ->
                            if (conversation != null) ConversationPage(conversation, padding) {
                                model.openConversation(NgaConversation(conversation.id, conversation.title, ""))
                            }
                        }
                    }
                    Section.Login -> LoginPanel(model::receiveSession, model::cancelLogin, state.loginChecking, state.loginError)
                }
            }
        }
        if (confirmSignOut) {
            AlertDialog(
                onDismissRequest = { confirmSignOut = false },
                title = { Text("退出 NGA 登录？") },
                text = { Text("本机保存的会话和阅读缓存将被清除。") },
                confirmButton = { TextButton(onClick = { confirmSignOut = false; model.signOut() }) { Text("退出登录") } },
                dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("取消") } },
            )
        }
        if (confirmClearCache) {
            AlertDialog(
                onDismissRequest = { confirmClearCache = false },
                title = { Text("清理阅读缓存？") },
                text = { Text("已保存的帖子正文与浏览历史将被清除。") },
                confirmButton = { TextButton(onClick = { confirmClearCache = false; model.clearReadingCache() }) { Text("清理") } },
                dismissButton = { TextButton(onClick = { confirmClearCache = false }) { Text("取消") } },
            )
        }
        val message = state.message ?: state.replyError
        if (message != null && !state.replying) {
            Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 104.dp)) { Text(message) }
        }
        LaunchedEffect(state.message) { if (state.message != null) { delay(3000); model.clearMessage() } }
    }
}

@Composable
private fun FavoriteAction(selected: Boolean, label: String, busy: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = !busy) {
        Icon(if (selected) Icons.Filled.Star else Icons.Outlined.StarBorder, if (selected) "取消$label" else label)
    }
}

private val tabTitles = listOf("版面", "热帖", "消息", "我的")
