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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.AlertDialog
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bugenzhao.mnga.auth.LoginPanel
import com.bugenzhao.mnga.ui.chrome.AppToast
import com.bugenzhao.mnga.ui.photo.PhotoViewerHost
import com.bugenzhao.mnga.ui.chrome.OolongScaffold
import com.bugenzhao.mnga.ui.discover.OolongForum
import com.bugenzhao.mnga.ui.discover.OolongHome
import com.bugenzhao.mnga.ui.discover.OolongHot
import com.bugenzhao.mnga.ui.reader.OolongThread
import com.bugenzhao.mnga.ui.reader.replyHeaderHideProgress
import com.bugenzhao.mnga.ui.search.OolongSearch
import com.bugenzhao.mnga.ui.settings.AppearanceStore
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import com.bugenzhao.mnga.ui.settings.MngaReadingSettings
import com.bugenzhao.mnga.ui.settings.OolongAppearance
import com.bugenzhao.mnga.ui.settings.OolongSegments
import com.bugenzhao.mnga.ui.settings.OolongAboutPage
import com.bugenzhao.mnga.ui.settings.MyRepliesPage
import com.bugenzhao.mnga.ui.settings.OolongSettingsHome
import com.bugenzhao.mnga.ui.settings.OolongTheme
import com.bugenzhao.mnga.ui.settings.displayName
import com.bugenzhao.mnga.ui.settings.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import oolong.core.designsystem.theme.Motion

class MainActivity : ComponentActivity() {
    private val model by viewModels<ReaderViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EmojiCompat.init(BundledEmojiCompatConfig(applicationContext).setUseAfterUpdatableSystemFonts(true))
        val appearance = AppearanceStore(applicationContext)
        enableEdgeToEdge()
        setContent {
            OolongTheme(appearance.value) { AppToast.Host { PhotoViewerHost { Reader(model, appearance) } } }
        }
    }
}

private enum class Section { Main, Extra, Forum, Thread, Person, NoticeGroup, Notice, Conversation, Login }

private data class Destination(
    val section: Section,
    val extra: ExtraPage? = null,
    val forum: ForumView? = null,
    val thread: ThreadView? = null,
    val search: SearchView? = null,
    val detailId: String = "",
    val notice: NoticeItem? = null,
    val noticeGroup: NoticeGroup? = null,
) {
    val key: String
        get() = when (section) {
            Section.Main -> "main"
            Section.Extra -> search?.id?.let { "search-$it" } ?: "extra-$extra"
            Section.Forum -> forum?.returnThread?.let { "linked-forum-${it.navigationId}" }
                ?: "forum-${forum?.forum?.key}"
            Section.Thread -> thread?.takeIf { it.previous != null }?.let { "linked-thread-${it.navigationId}" }
                ?: "thread-${thread?.topic?.id}"
            Section.Person -> "person-$detailId"
            Section.NoticeGroup -> "notice-group-${noticeGroup?.name}"
            Section.Notice -> "notice-${notice?.id}"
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
        state.selectedNotice != null -> Destination(Section.Notice, notice = state.selectedNotice)
        state.noticeGroup != null -> Destination(Section.NoticeGroup, noticeGroup = state.noticeGroup)
        state.searchVisible -> Destination(Section.Extra, extra = ExtraPage.Search,
            search = state.search)
        currentForum != null -> Destination(Section.Forum, forum = currentForum)
        state.extra != null -> Destination(Section.Extra, extra = state.extra)
        else -> Destination(Section.Main)
    }
    BackHandler(destination.section != Section.Main || state.tab != 0) { model.goBack() }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmClearCache by rememberSaveable { mutableStateOf(false) }
    val scrollStates = rememberSaveableStateHolder()
    val linkedRoutes = buildSet {
        fun addThreadChain(thread: ThreadView?) {
            generateSequence(thread, ThreadView::previous).filter { it.previous != null }
                .forEach { add("linked-thread-${it.navigationId}") }
        }
        addThreadChain(state.thread)
        generateSequence(state.search, SearchView::previous).forEach { add("search-${it.id}") }
        state.forums.forEach { forum ->
            forum.returnThread?.let {
                add("linked-forum-${it.navigationId}")
                addThreadChain(it)
            }
        }
    }
    var previousLinkedRoutes by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(linkedRoutes) {
        (previousLinkedRoutes - linkedRoutes).forEach(scrollStates::removeState)
        previousLinkedRoutes = linkedRoutes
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
                    val targetSearch = targetState.search
                    val initialSearch = initialState.search
                    val forward = when {
                        targetSearch != null && initialSearch != null -> targetSearch.id >= initialSearch.id
                        targetState.search != null && initialState.section == Section.Forum -> true
                        initialState.search != null && targetState.section == Section.Forum -> false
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
                    Section.Main -> {
                        val hotPager = rememberPagerState(initialPage = state.hotChannel.ordinal) { HotChannel.entries.size }
                        val hotScope = rememberCoroutineScope()
                        LaunchedEffect(hotPager, state.tab) {
                            if (state.tab == 1) {
                                snapshotFlow { hotPager.settledPage }.collect { page ->
                                    model.selectHotChannel(HotChannel.entries[page])
                                }
                            }
                        }
                        OolongScaffold(
                            title = if (state.tab == 3) "" else tabTitles[state.tab],
                            tabs = true, selectedTab = state.tab, onTab = model::selectTab,
                            unreadCount = state.alerts.values.count { !it.read },
                            sampleContent = state.tab != 2,
                            holdTopBarGlass = state.tab == 1 && hotPager.isScrollInProgress,
                            topBarContent = if (state.tab == 1) {
                                { compactFraction ->
                                    OolongSegments(
                                        labels = HotChannel.entries.map(HotChannel::label),
                                        selected = hotPager.currentPage,
                                        onSelect = { page ->
                                            hotScope.launch {
                                                if (reduceMotion) hotPager.scrollToPage(page)
                                                else hotPager.animateScrollToPage(page, animationSpec = Motion.page())
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(1f - 0.12f * compactFraction)
                                            .padding(horizontal = 16.dp),
                                        fill = true,
                                        pagePosition = { hotPager.currentPage + hotPager.currentPageOffsetFraction },
                                        height = lerp(48.dp, 46.dp, compactFraction),
                                        labelPadding = 6.dp,
                                    )
                                }
                            } else null,
                            actions = {
                                if (state.tab == 0) IconButton(onClick = { model.openSearch() }) {
                                    Icon(Icons.Default.Search, "搜索")
                                }
                                if (state.tab == 2 && state.signedIn) {
                                    InboxActions(state.alerts.values.any { !it.read },
                                        refresh = { model.loadInbox(force = true) },
                                        markRead = model::markAllMessagesRead,
                                        compose = { model.composeMessage() })
                                }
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
                                    1 -> HorizontalPager(
                                        state = hotPager,
                                        modifier = Modifier.fillMaxSize(),
                                        key = { HotChannel.entries[it].name },
                                    ) { page ->
                                        val channel = HotChannel.entries[page]
                                        if (state.signedIn) {
                                            val feed = state.hotFeeds[channel] ?: HotFeedView()
                                            val active = channel == state.hotChannel && page == hotPager.settledPage
                                            scrollStates.SaveableStateProvider("hot-${channel.name}") {
                                                OolongHot(
                                                    media(feed.items), !feed.loadingMore && (feed.loading ||
                                                        feed.page == 0 && feed.error == null),
                                                    feed.error, model::openTopic, model::searchTag, { model.loadHot(force = true) },
                                                    rememberLazyListState(), padding,
                                                    onVisibleTopics = if (active) {
                                                        { model.enrichHotAuthors(channel, it) }
                                                    } else null,
                                                    onAuthor = model::openPerson,
                                                    onLoadMore = { model.appendHot(channel) },
                                                    hasMore = active && feed.hasMore,
                                                    loadingMore = feed.loadingMore,
                                                    appendError = feed.appendError,
                                                )
                                            }
                                        } else SignInPrompt(padding, model::showLogin)
                                    }
                                    2 -> NotificationPage(state, padding, model::showLogin,
                                        { model.loadInbox(force = true) }, model::openNoticeGroup,
                                        { model.loadConversations() }, model::openConversation)
                                    3 -> ProfilePage(state.signedIn, state.myProfile, padding, model::showLogin,
                                        model::openExtra, model::openMyProfile, state.history.values.firstOrNull()?.title,
                                        state.favorites.values.size, appearance.value.accent.displayName())
                                }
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
                                state.signedIn, model::openTopic, model::searchTag, { model.appendTopics(view.forum.key) }, model::refreshTopics,
                                model::showLogin, rememberLazyListState(), padding,
                                subforums = view.subforums, onSubforum = model::openForum, onRetry = model::retryTopics,
                                onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson,
                                loadingMore = view.loading && !view.retryRefresh)
                        }
                    }
                    Section.Thread -> {
                        val view = requireNotNull(route.thread)
                        val uriHandler = LocalUriHandler.current
                        val scroll = rememberSaveable(view.navigationId, saver = LazyListState.Saver) { LazyListState() }
                        val board = state.threadForum(view.topic)
                        val boardName = board?.name ?: view.topic.forumName
                        val topBarHideProgress = { scroll.replyHeaderHideProgress() }
                        OolongScaffold(boardName.ifBlank { "NGA" }, onBack = model::goBack, sampleContent = false,
                            titleIcon = board?.iconUrl.orEmpty(), showTitleIcon = boardName.isNotBlank(),
                            onTitleClick = if (boardName.isNotBlank()) ({ model.openThreadForum(view.navigationId) }) else null,
                            scrolledTitle = view.topic.title,
                            topBarHideProgress = topBarHideProgress) { padding ->
                            OolongThread(view.topic, view.posts, view.loading, view.error, view.cached,
                                model::retryThread, scroll, padding,
                                topBarHideProgress = topBarHideProgress,
                                votesFor = { post -> state.changedVotes[PostVoteKey(view.topic.id, post.id)] ?: post.votes },
                                votePending = { post -> PostVoteKey(view.topic.id, post.id) in state.pendingVotes },
                                onVote = { post, vote -> model.voteOnFloor(view.navigationId, post.id, vote) },
                                pollPending = state.pendingPoll != null,
                                onSubmitPoll = { post, options -> model.submitPoll(view.navigationId, post.id, options) },
                                fontScale = appearance.value.readingScale,
                                authorOnly = view.authorOnly,
                                onAuthorOnlyChange = model::setAuthorOnly,
                                favorited = view.topic.favored,
                                onFavorite = { model.toggleTopic(view.topic) },
                                onReply = model::beginReply, showImages = model.reading.value.showImages,
                                onFloorReply = { post -> model.beginFloorReply(view.navigationId, post.id) },
                                replyOpen = state.replying, replyAuthor = state.replyTarget?.author,
                                draft = state.draft, onDraft = model::changeDraft,
                                onDismissReply = model::dismissReply, onSend = model::sendReply,
                                sending = state.busyAction, replyError = state.replyError,
                                confirmSend = model.reading.value.confirmReply, onProfile = model::openPerson,
                                onLoadMore = model::loadMoreThread, hasMore = view.hasMore,
                                loadingMore = view.loadingMore, loadMoreError = view.loadMoreError,
                                refreshingReplies = view.refreshingReplies,
                                reversed = view.reversed, onReverse = model::toggleThreadOrder,
                                onLink = { link ->
                                    if (!model.openPostLink(view.navigationId, link)) {
                                        safeLink(link.url)?.let { runCatching { uriHandler.openUri(it) } }
                                    }
                                },
                                floorFocus = view.floorFocus,
                                onPostFocused = { model.finishPostJump(view.navigationId, it) })
                        }
                    }
                    Section.Extra -> {
                        val page = requireNotNull(route.extra)
                        val title = when (page) {
                            ExtraPage.Settings -> "设置"
                            ExtraPage.Appearance -> "主题选择"
                            ExtraPage.Reading -> "阅读与数据"
                            ExtraPage.Favorites -> "我的收藏"
                            ExtraPage.History -> "浏览记录"
                            ExtraPage.Search -> "搜索"
                            ExtraPage.MyTopics -> "我的主题"
                            ExtraPage.MyReplies -> "我的回复"
                            ExtraPage.About -> "关于"
                        }
                        if (page == ExtraPage.Search) {
                            val search = requireNotNull(route.search)
                            val current = state.search?.takeIf { it.id == search.id } ?: search
                            OolongSearch(current.query, model::setQuery, model::search,
                                current.forums.values, media(current.topics.values),
                                current.forums.loading, current.topics.loading,
                                current.forums.error, current.topics.error,
                                model::openForum, model::openTopic, model::searchTag, model::goBack,
                                forumScope = current.scope, initialQuery = current.initialQuery,
                                onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                        } else OolongScaffold(title, onBack = model::goBack) { padding ->
                            when (page) {
                                ExtraPage.Settings -> OolongSettingsHome(
                                    state.signedIn, state.myProfile, padding, model::openMyProfile,
                                    onAppearance = { model.openExtra(ExtraPage.Appearance) },
                                    onReading = { model.openExtra(ExtraPage.Reading) },
                                    onSignOut = { confirmSignOut = true },
                                    onClearCache = { confirmClearCache = true },
                                    themeName = appearance.value.accent.displayName(),
                                )
                                ExtraPage.Appearance -> OolongAppearance(appearance.value, appearance::save, padding)
                                ExtraPage.Reading -> MngaReadingSettings(model.reading.value, model.reading::save,
                                    { confirmClearCache = true }, padding)
                                ExtraPage.Search -> Unit
                                ExtraPage.About -> OolongAboutPage(padding)
                                ExtraPage.MyTopics -> if (state.signedIn) {
                                    OolongHot(media(state.myTopics.values), state.myTopics.loading && state.myTopics.values.isEmpty(),
                                        if (state.myTopics.values.isEmpty()) state.myTopics.error else null,
                                        model::openTopic, model::searchTag, { model.loadMyTopics(refresh = true) }, rememberLazyListState(), padding,
                                        onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson,
                                        onLoadMore = { model.loadMyTopics() }, hasMore = state.myTopicsHasMore,
                                        loadingMore = state.myTopics.loading && state.myTopics.values.isNotEmpty(),
                                        appendError = state.myTopics.error.takeIf { state.myTopics.values.isNotEmpty() })
                                } else SignInPrompt(padding, model::showLogin)
                                ExtraPage.MyReplies -> if (state.signedIn) {
                                    MyRepliesPage(state.myReplies.values, state.myReplies.loading, state.myReplies.error, state.myRepliesHasMore, state.myProfile, padding,
                                        { model.loadMyReplies(refresh = true) }, { model.loadMyReplies() }, model::openReply,
                                        { reply -> model.openTopic(TopicItem(id = reply.topicId, title = reply.topicTitle, author = "", replies = 0, forumName = reply.forumName)) })
                                } else SignInPrompt(padding, model::showLogin)
                                ExtraPage.Favorites -> if (state.signedIn) {
                                    OolongHot(media(state.favorites.values), state.favorites.loading, state.favorites.error,
                                        model::openTopic, model::searchTag, { model.loadFavorites(force = true) }, rememberLazyListState(), padding,
                                        onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                                } else SignInPrompt(padding, model::showLogin)
                                ExtraPage.History -> OolongHot(media(state.history.values), state.history.loading, state.history.error,
                                    model::openTopic, model::searchTag, { model.loadHistory(force = true) }, rememberLazyListState(), padding,
                                    onVisibleTopics = model::enrichVisible, onAuthor = model::openPerson)
                            }
                        }
                    }
                    Section.Person -> {
                        val person = state.person
                        val isSelf = person?.id?.isNotBlank() == true && person.id == state.myProfile?.id
                        val listState = rememberSaveable(person?.id.orEmpty(), saver = LazyListState.Saver) { LazyListState() }
                        val headerScroll = rememberPersonHeaderScrollState(listState)
                        OolongScaffold(
                            title = "",
                            scrolledTitle = person?.profile?.name.orEmpty().ifBlank { "个人主页" },
                            sampleContent = false,
                            onBack = model::goBack,
                            topBarHideProgress = { headerScroll.hideProgress },
                            pinnedOffset = { headerScroll.pinnedOffsetPx },
                            pinnedContent = if (person?.profile != null && headerScroll.headerHeightPx > 0) {
                                {
                                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                        OolongSegments(
                                            labels = listOf("帖子", "回复"),
                                            selected = person.selectedTab,
                                            onSelect = model::selectPersonTab,
                                            fill = true,
                                        )
                                    }
                                }
                            } else null,
                        ) { padding ->
                            if (person != null) PersonPage(person, isSelf, headerScroll, padding, media(person.topics.values), model::refreshPerson,
                                model::toggleFollowPerson, { model.loadPersonTopics() }, { model.loadPersonReplies() },
                                model::openTopic, model::searchTag, model::openPerson, model::openReply,
                                { reply -> model.openTopic(TopicItem(id = reply.topicId, title = reply.topicTitle, author = "", replies = 0, forumName = reply.forumName)) })
                        }
                    }
                    Section.NoticeGroup -> {
                        val group = requireNotNull(route.noticeGroup)
                        OolongScaffold(group.label, onBack = model::goBack) { padding ->
                            NoticeGroupPage(group, state, padding, { model.loadNotices(force = true) },
                                model::openNotice, model::openConversation)
                        }
                    }
                    Section.Notice -> {
                        val notice = requireNotNull(route.notice)
                        OolongScaffold("通知详情", onBack = model::goBack) { padding ->
                            NoticeDetailPage(notice, padding)
                        }
                    }
                    Section.Conversation -> {
                        val conversation = state.conversation?.takeIf { it.id == route.detailId }
                        OolongScaffold(conversation?.conversation?.title ?: "私信", onBack = model::goBack, actions = {
                            if (conversation?.messages?.loaded == true) {
                                TextButton(onClick = { model.composeMessage(reply = true) }) { Text("回复") }
                            }
                        }) { padding ->
                            if (conversation != null) ConversationPage(conversation, padding,
                                refresh = { model.loadConversation(refresh = true) }, loadMore = { model.loadConversation() })
                        }
                    }
                    Section.Login -> LoginPanel(model::receiveSession, model::cancelLogin, state.loginChecking, state.loginError)
                }
            }
        }
        state.messageDraft?.let { draft ->
            MessageComposeDialog(draft, model::editMessage, model::closeMessageDraft, model::sendMessage)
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
        LaunchedEffect(state.message) {
            state.message?.let { AppToast.post(it); model.clearMessage() }
        }
        LaunchedEffect(state.replyError, state.replying) {
            if (!state.replying) state.replyError?.let { AppToast.post(it) }
        }
    }
}

@Composable
private fun FavoriteAction(selected: Boolean, label: String, busy: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = !busy) {
        Icon(if (selected) Icons.Filled.Star else Icons.Outlined.StarBorder, if (selected) "取消$label" else label)
    }
}

private val tabTitles = listOf("版面", "热帖", "消息", "我的")
