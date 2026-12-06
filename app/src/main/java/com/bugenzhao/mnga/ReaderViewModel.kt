package com.bugenzhao.mnga

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bugenzhao.mnga.auth.SessionStore
import com.bugenzhao.mnga.auth.NgaSession
import com.bugenzhao.mnga.ui.settings.ReadingOptionsStore
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class ForumView(
    val forum: ForumItem,
    val topics: List<TopicItem> = emptyList(),
    val subforums: List<ForumItem> = emptyList(),
    val page: Int = 0,
    val pages: Int = 1,
    val loading: Boolean = false,
    val error: String? = null,
    val retryRefresh: Boolean = true,
    val returnThread: ThreadView? = null,
)

internal data class FloorFocus(val postId: String, val smooth: Boolean = false)

internal data class ReplyQuery(val reversed: Boolean, val authorOnly: Boolean)

internal data class LoadedReplies(
    val posts: List<PostItem>,
    val initialPage: Int,
    val loadedPage: Int,
    val pages: Int,
    val cached: Boolean,
)

internal data class ThreadView(
    val topic: TopicItem,
    val navigationId: Int,
    val previous: ThreadView? = null,
    val link: NgaLink.Thread? = null,
    val floorFocus: FloorFocus? = null,
    val posts: List<PostItem> = emptyList(),
    val initialPage: Int = 1,
    val loadedPage: Int = 0,
    val pages: Int = 1,
    val reversed: Boolean = false,
    val authorOnly: Boolean = false,
    val loadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val cached: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val refreshingReplies: Boolean = false,
    val replyQueries: Map<ReplyQuery, LoadedReplies> = emptyMap(),
    val returnPerson: PersonView? = null,
) {
    val hasMore: Boolean
        get() = loadedPage > 0 && if (reversed) loadedPage > 1 else loadedPage < pages
}

internal enum class ExtraPage { Settings, Appearance, Reading, Favorites, History, Search, MyTopics, MyReplies, About }

internal data class HotFeedView(
    val items: List<TopicItem> = emptyList(),
    val page: Int = 0,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val appendError: String? = null,
)

internal data class Rows<T>(
    val values: List<T> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
)

internal data class SearchView(
    val id: Int,
    val forumDepth: Int,
    val scope: ForumItem? = null,
    val query: String = "",
    val initialQuery: String = "",
    val forums: Rows<ForumItem> = Rows(),
    val topics: Rows<TopicItem> = Rows(),
    val previous: SearchView? = null,
)

internal data class PersonView(
    val id: String, val profile: NgaProfile? = null, val loading: Boolean = true, val error: String? = null,
    val selectedTab: Int = 0,
    val following: Boolean = false,
    val topics: Rows<TopicItem> = Rows(), val topicsPage: Int = 0, val topicsHasMore: Boolean = true,
    val replies: Rows<UserReplyItem> = Rows(), val repliesPage: Int = 0, val repliesHasMore: Boolean = true,
)
internal enum class NoticeGroup(val label: String, val kind: NoticeKind?) {
    Interaction("互动通知", NoticeKind.Interaction),
    System("系统消息", NoticeKind.System),
    Other("其他通知", null),
}

internal data class ConversationView(
    val conversation: NgaConversation,
    val messages: Rows<NgaMessage> = Rows(),
    val nextPage: Int? = 1,
) {
    val id: String get() = conversation.id
}

internal data class ReplyTarget(val postId: String, val author: String)

internal data class ReaderState(
    val groups: List<ForumGroup> = emptyList(),
    val homeLoading: Boolean = true,
    val homeError: String? = null,
    val forums: List<ForumView> = emptyList(),
    val thread: ThreadView? = null,
    val changedVotes: Map<PostVoteKey, PostVotes> = emptyMap(),
    val pendingVotes: Set<PostVoteKey> = emptySet(),
    val pendingPoll: PostVoteKey? = null,
    val signedIn: Boolean = false,
    val loginVisible: Boolean = false,
    val loginChecking: Boolean = false,
    val loginError: String? = null,
    val tab: Int = 0,
    val extra: ExtraPage? = null,
    val returnsToSettings: Boolean = false,
    val hotChannel: HotChannel = HotChannel.Recommended,
    val hotFeeds: Map<HotChannel, HotFeedView> = emptyMap(),
    val alerts: Rows<NoticeItem> = Rows(),
    val conversations: Rows<NgaConversation> = Rows(),
    val nextConversationPage: Int? = 1,
    val noticeGroup: NoticeGroup? = null,
    val selectedNotice: NoticeItem? = null,
    val messageDraft: MessageDraft? = null,
    val conversation: ConversationView? = null,
    val myProfile: NgaProfile? = null,
    val person: PersonView? = null,
    val topicAvatars: Map<String, String> = emptyMap(),
    val favoriteForums: Rows<ForumItem> = Rows(),
    val recentForums: List<ForumItem> = emptyList(),
    val favorites: Rows<TopicItem> = Rows(),
    val history: Rows<TopicItem> = Rows(),
    val myTopics: Rows<TopicItem> = Rows(),
    val myTopicsPage: Int = 0,
    val myTopicsHasMore: Boolean = true,
    val myReplies: Rows<UserReplyItem> = Rows(),
    val myRepliesPage: Int = 0,
    val myRepliesHasMore: Boolean = true,
    val search: SearchView? = null,
    val busyAction: Boolean = false,
    val message: String? = null,
    val replying: Boolean = false,
    val replyTarget: ReplyTarget? = null,
    val replyDrafts: Map<String, String> = emptyMap(),
    val replyError: String? = null,
) {
    val draft: String get() = replyDrafts[replyTarget?.postId ?: "0"].orEmpty()

    fun threadForum(topic: TopicItem): ForumItem? {
        val known = forums.asReversed().asSequence().flatMap { sequenceOf(it.forum) + it.subforums.asSequence() } +
            groups.asSequence().flatMap { it.forums.asSequence() } +
            favoriteForums.values.asSequence() + recentForums.asSequence()
        return if (topic.forumKey.isNotBlank()) {
            known.firstOrNull { it.key == topic.forumKey }
                ?: topic.forumName.takeIf(String::isNotBlank)?.let { ForumItem(topic.forumKey, it) }
        } else {
            topic.forumName.takeIf(String::isNotBlank)?.let { name -> known.firstOrNull { it.name == name } }
        }
    }

    val searchVisible: Boolean
        get() = search?.forumDepth == forums.size
}

internal class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = NgaRepository(application)
    private val store = SessionStore(application)
    val reading = ReadingOptionsStore(application)
    private val visits = application.getSharedPreferences("recent-forums", 0)
    private val mutable = MutableStateFlow(ReaderState(recentForums = restoreRecentForums()))
    val state = mutable.asStateFlow()

    private var nextThreadId = 0
    private var initialized = false
    private var homeJob: Job? = null
    private var forumJob: Job? = null
    private var threadJob: Job? = null
    private val voteJobs = mutableMapOf<PostVoteKey, Job>()
    private var authJob: Job? = null
    private val hotJobs = mutableMapOf<HotChannel, Job>()
    private var noticesJob: Job? = null
    private val markMessageJobs = mutableSetOf<Job>()
    private var sendMessageJob: Job? = null
    private var boardsJob: Job? = null
    private var collectionJob: Job? = null
    private var historyJob: Job? = null
    private var searchJob: Job? = null
    private var meJob: Job? = null
    private var personJob: Job? = null
    private var personTopicsJob: Job? = null
    private var personRepliesJob: Job? = null
    private var conversationsJob: Job? = null
    private var conversationJob: Job? = null
    private val avatarJobs = mutableMapOf<String, Job>()

    init {
        loadHome()
    }

    fun loadHome() {
        if (homeJob?.isActive == true) return
        homeJob = viewModelScope.launch {
            mutable.update { it.copy(homeLoading = true, homeError = null) }
            try {
                if (!initialized) {
                    val saved = withContext(Dispatchers.IO) {
                        try {
                            store.restore()
                        } catch (_: GeneralSecurityException) {
                            NgaSession()
                        } catch (_: IOException) {
                            NgaSession()
                        }
                    }
                    repo.initialize(saved)
                    initialized = true
                    mutable.update {
                        it.copy(signedIn = saved.signedIn)
                    }
                }
                val groups = repo.groups()
                update { it.copy(groups = groups, homeLoading = false) }
                if (state.value.signedIn) {
                    refreshFavoriteForums()
                    if (state.value.tab == 3) loadCurrentProfile()
                }
                when (state.value.tab) {
                    1 -> loadHot()
                    2 -> loadInbox()
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(homeLoading = false, homeError = message(failure)) }
            } catch (_: LinkageError) {
                update { it.copy(homeLoading = false, homeError = "当前设备无法加载 NGA 核心。") }
            }
        }
    }

    fun openForum(forum: ForumItem) = openForum(forum, returnThread = null)

    private fun openForum(forum: ForumItem, returnThread: ThreadView?) {
        if (returnThread == null && !state.value.searchVisible && state.value.forums.lastOrNull()?.forum?.key == forum.key) return
        if (returnThread != null) threadJob?.cancel()
        stopEnriching()
        forumJob?.cancel()
        val recent = (listOf(forum) + state.value.recentForums).distinctBy(ForumItem::key).take(20)
        saveRecentForums(recent)
        update {
            val view = ForumView(forum, returnThread = returnThread)
            it.copy(forums = it.forums + view, thread = null, recentForums = recent)
        }
        loadTopics(refresh = true)
    }

    fun refreshTopics() {
        loadTopics(refresh = true)
    }

    fun appendTopics(expectedForumKey: String) {
        val current = state.value
        if (current.searchVisible || current.thread != null || current.person != null ||
            current.forums.lastOrNull()?.forum?.key != expectedForumKey) return
        loadTopics(refresh = false)
    }

    fun retryTopics() {
        mutable.value.forums.lastOrNull()?.let { loadTopics(refresh = it.retryRefresh) }
    }

    private fun loadTopics(refresh: Boolean) {
        val view = mutable.value.forums.lastOrNull() ?: return
        if (!initialized || view.loading || view.page >= view.pages && !refresh) return
        val page = if (refresh) 1 else view.page + 1
        val key = view.forum.key
        replaceCurrentForum(key) { it.copy(loading = true, error = null, retryRefresh = refresh) }
        forumJob = viewModelScope.launch {
            try {
                val next = repo.topics(view.forum, page)
                replaceCurrentForum(key) { current ->
                    val existing = if (refresh) emptyList() else current.topics
                    val topics = (existing + next.items).distinctBy(TopicItem::id)
                    current.copy(
                        topics = topics,
                        subforums = if (refresh) next.subforums.filter { it.key != key } else current.subforums,
                        page = page,
                        pages = if (!refresh && topics.size == existing.size) page else next.pages,
                        loading = false,
                    )
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                replaceCurrentForum(key) { it.copy(loading = false, error = message(failure)) }
                handleExpired(failure)
            }
        }
    }

    fun openTopic(topic: TopicItem) {
        stopEnriching()
        topic.destination?.let {
            openForum(it)
            return
        }
        threadJob?.cancel()
        val current = state.value
        val origin = current.forums.lastOrNull()?.forum?.takeUnless { current.searchVisible }
        val source = if (origin != null && topic.forumKey.isBlank() &&
            (topic.forumName.isBlank() || topic.forumName == origin.name)) {
            topic.copy(forumName = origin.name, forumKey = origin.key)
        } else topic
        val fromPerson = current.person
        val thread = ThreadView(
            source,
            ++nextThreadId,
            previous = if (fromPerson != null) current.thread else null,
            returnPerson = fromPerson,
        )
        update { it.copy(thread = thread, person = null, replying = false, replyTarget = null, replyDrafts = emptyMap(), replyError = null) }
        loadThread()
    }

    fun openThreadForum(navigationId: Int) {
        val current = state.value
        val source = current.thread?.takeIf { it.navigationId == navigationId } ?: return
        current.threadForum(source.topic)?.let { forum ->
            openLinkedForum(source, forum)
            return
        }
        val name = source.topic.forumName.takeIf(String::isNotBlank) ?: return
        viewModelScope.launch {
            try {
                val forum = repo.searchForums(name).firstOrNull { it.name == name }
                    ?: throw NgaError("NGA", false, "未找到版面「$name」。")
                state.value.thread?.takeIf { it.navigationId == navigationId }?.let { openLinkedForum(it, forum) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { if (it.thread?.navigationId == navigationId) it.copy(message = message(failure)) else it }
            }
        }
    }

    private fun openLinkedForum(source: ThreadView, forum: ForumItem) {
        openForum(forum, source.copy(loading = false, loadingMore = false, floorFocus = null))
    }

    fun openPostLink(navigationId: Int, block: ContentBlock.Link): Boolean {
        val link = ngaLink(block.url) ?: return false
        val source = state.value.thread?.takeIf { it.navigationId == navigationId } ?: return true
        when (link) {
            is NgaLink.Thread -> {
                val postId = link.postId
                val sameTopic = link.topicId == null || link.topicId == source.topic.id
                val loadedPost = postId != null && sameTopic && source.posts.any { it.id == postId }
                if (block.isOriginalFloor && sameTopic && postId != null) {
                    if (loadedPost) {
                        replaceThread(navigationId) { it.copy(floorFocus = FloorFocus(postId, smooth = true)) }
                    } else {
                        loadThread(floorLink = link)
                    }
                } else {
                    threadJob?.cancel()
                    val previous = source.copy(loading = false, loadingMore = false, floorFocus = null)
                    val topic = source.topic.takeIf { link.topicId == it.id }
                        ?: TopicItem(link.topicId.orEmpty(), "", "", 0)
                    val target = topic.copy(accessCode = link.accessCode.ifBlank { topic.accessCode })
                    val id = ++nextThreadId
                    val destination = if (loadedPost) {
                        previous.copy(navigationId = id, previous = previous, floorFocus = postId?.let(::FloorFocus))
                    } else {
                        ThreadView(target, id, previous = previous, link = link, initialPage = link.page ?: 1)
                    }
                    update { it.copy(thread = destination, replying = false, replyTarget = null, replyDrafts = emptyMap(), replyError = null) }
                    if (!loadedPost) loadThread()
                }
            }
            is NgaLink.Forum -> {
                val current = state.value
                val forum = (current.groups.asSequence().flatMap { it.forums.asSequence() } +
                    current.favoriteForums.values.asSequence() + current.recentForums.asSequence())
                    .firstOrNull { it.key == link.key }
                    ?: ForumItem(link.key, "NGA 版面")
                openLinkedForum(source, forum)
            }
            is NgaLink.User -> openPerson(link.id)
        }
        return true
    }

    fun finishPostJump(navigationId: Int, focus: FloorFocus) = update { state ->
        val thread = state.thread
        if (thread?.navigationId == navigationId && thread.floorFocus == focus) {
            state.copy(thread = thread.copy(floorFocus = null))
        } else state
    }

    fun retryThread() = loadThread()
    fun loadMoreThread() = loadThread(append = true)

    fun toggleThreadOrder() {
        val view = state.value.thread ?: return
        switchReplyQuery(view, ReplyQuery(reversed = !view.reversed, authorOnly = view.authorOnly))
    }

    fun setAuthorOnly(authorOnly: Boolean) {
        val view = state.value.thread ?: return
        if (view.authorOnly == authorOnly) return
        switchReplyQuery(view, ReplyQuery(reversed = view.reversed, authorOnly = authorOnly))
    }

    private fun switchReplyQuery(view: ThreadView, query: ReplyQuery) {
        threadJob?.cancel()
        val firstPost = view.posts.firstOrNull { it.floor == 0 }
        val loaded = if (view.loadedPage > 0) {
            LoadedReplies(view.posts.filter { it.floor != 0 }, view.initialPage, view.loadedPage, view.pages, view.cached)
        } else null
        val previousQuery = ReplyQuery(view.reversed, view.authorOnly)
        val snapshots = if (loaded == null) view.replyQueries else view.replyQueries + (previousQuery to loaded)
        // A one-page thread already has both ends, so changing its order needs no load.
        val restored = snapshots[query] ?: loaded?.takeIf {
            query.authorOnly == view.authorOnly && it.pages == 1
        }?.let { it.copy(posts = it.posts.asReversed()) }
        val currentPosts = view.posts.associateBy(PostItem::id)
        val replies = restored?.posts.orEmpty().map { currentPosts[it.id] ?: it }
        replaceThread(view.navigationId) {
            view.copy(
                reversed = query.reversed, authorOnly = query.authorOnly,
                initialPage = restored?.initialPage ?: 1, loadedPage = restored?.loadedPage ?: 0,
                pages = restored?.pages ?: 1, posts = listOfNotNull(firstPost) + replies,
                link = null, floorFocus = null, loading = false, loadingMore = false,
                cached = restored?.cached ?: view.cached, error = null, loadMoreError = null,
                refreshingReplies = restored == null, replyQueries = snapshots - query,
            )
        }
        if (restored == null) loadThread()
    }

    private fun loadThread(append: Boolean = false, floorLink: NgaLink.Thread? = null) {
        val view = state.value.thread ?: return
        if (floorLink == null && (view.loading || view.loadingMore || (append && !view.hasMore))) return
        if (floorLink != null) threadJob?.cancel()
        val requestedPage = when {
            !append -> view.initialPage
            view.reversed -> view.loadedPage - 1
            else -> view.loadedPage + 1
        }
        replaceThread(view.navigationId) { current ->
            current.copy(loading = !append, loadingMore = append, error = null, loadMoreError = null)
        }
        threadJob = viewModelScope.launch {
            try {
                val preferWeb = reading.value.preferWeb
                var page = requestedPage
                val target = floorLink ?: view.link.takeUnless { append }
                val linkedTopic = if (floorLink != null) {
                    view.topic.copy(accessCode = floorLink.accessCode.ifBlank { view.topic.accessCode })
                } else view.topic
                var result = if (target != null) loadLinkedThread(linkedTopic, target, preferWeb)
                    else repo.thread(view.topic, page, preferWeb, view.authorOnly)
                if (target == null && !append && view.reversed && result.pages > page) {
                    page = result.pages
                    result = repo.thread(view.topic, page, preferWeb, view.authorOnly)
                }
                if (append) {
                    val advanced = if (view.reversed) result.actualPage < view.loadedPage
                        else result.actualPage > view.loadedPage || result.pages <= view.loadedPage
                    if (!advanced) throw NgaError("NGA", false, "NGA 返回了重复的楼层页，请重试。")
                }
                val crossTopic = floorLink != null && result.topic?.let { it.id != view.topic.id } == true
                val nextNavigation = if (crossTopic) ++nextThreadId else view.navigationId
                if (crossTopic) update { it.copy(replyTarget = null, replyDrafts = emptyMap(), replyError = null) }
                val topicId = result.topic?.id ?: view.topic.id
                val refreshedVotes = result.posts.mapTo(mutableSetOf()) { PostVoteKey(topicId, it.id) }
                if (!result.cached) update { state ->
                    state.copy(changedVotes = state.changedVotes - (refreshedVotes - state.pendingVotes))
                }
                replaceThread(view.navigationId) { current ->
                    val actual = result.topic
                    val sourceTopic = if (crossTopic) requireNotNull(actual) else current.topic
                    val anonymous = actual?.anonymousAuthor == true || sourceTopic.anonymousAuthor
                    val topic = if (actual == null) sourceTopic else sourceTopic.copy(
                        id = actual.id, title = actual.title, author = actual.author, replies = actual.replies,
                        accessCode = actual.accessCode.ifBlank { sourceTopic.accessCode },
                        authorId = if (anonymous) "" else actual.authorId.ifBlank { sourceTopic.authorId },
                        authorAvatar = if (anonymous) "" else actual.authorAvatar.ifBlank { sourceTopic.authorAvatar },
                        anonymousAuthor = anonymous,
                        favored = sourceTopic.favored || (!append && current.loadedPage == 0 && actual.favored),
                        forumName = actual.forumName.ifBlank { sourceTopic.forumName },
                        forumKey = actual.forumKey.ifBlank { sourceTopic.forumKey },
                    )
                    val destination = if (crossTopic) {
                        ThreadView(topic, nextNavigation, previous = view.copy(loading = false, loadingMore = false, floorFocus = null))
                    } else current
                    val rows = if (destination.reversed) result.posts.asReversed() else result.posts
                    val firstPost = rows.firstOrNull { it.floor == 0 }
                        ?: current.posts.firstOrNull { !crossTopic && it.floor == 0 }
                    val previous = if (append) current.posts.filter { it.floor != 0 } else emptyList()
                    val replies = (previous + rows.filter { it.floor != 0 }).distinctBy(PostItem::id)
                    destination.copy(topic = topic, posts = listOfNotNull(firstPost) + replies,
                        initialPage = if (floorLink != null) result.actualPage else destination.initialPage,
                        authorOnly = floorLink == null && destination.authorOnly,
                        loadedPage = result.actualPage, pages = result.pages, link = null,
                        floorFocus = target?.postId?.let(::FloorFocus) ?: current.floorFocus,
                        cached = result.cached || (append && current.cached), loading = false, loadingMore = false,
                        refreshingReplies = false, replyQueries = if (floorLink != null) emptyMap() else destination.replyQueries)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                replaceThread(view.navigationId) { it.copy(loading = false, loadingMore = false,
                    error = if (append || floorLink != null) null else message(failure),
                    loadMoreError = if (append) message(failure) else null) }
                if (floorLink != null && state.value.thread?.navigationId == view.navigationId) {
                    update { it.copy(message = message(failure)) }
                }
                handleExpired(failure)
            }
        }
    }

    private suspend fun loadLinkedThread(topic: TopicItem, link: NgaLink.Thread, preferWeb: Boolean): ThreadPage {
        val postId = link.postId
        if (postId == null) return repo.thread(topic, link.page ?: 1, preferWeb)
        if (link.topicId != null && (link.page != null || postId == "0")) {
            val page = repo.thread(topic, if (postId == "0") 1 else requireNotNull(link.page), preferWeb)
            if (page.posts.any { it.id == postId }) return page
        }
        if (postId != "0") {
            val location = repo.locatePost(postId)
            val tid = location?.topicId
            if (tid != null && (link.topicId == null || link.topicId == tid)) {
                val destination = if (topic.id == tid) topic else TopicItem(tid, "", "", 0, accessCode = link.accessCode)
                val page = repo.thread(destination, location.page ?: 1, preferWeb)
                if (page.posts.any { it.id == postId }) return page
            }
        }
        throw NgaError("NGA", false, "未能找到原楼层，可能已删除或暂无查看权限。")
    }

    fun showLogin() {
        if (initialized && !mutable.value.signedIn) {
            update { it.copy(loginVisible = true, loginError = null) }
        }
    }

    fun cancelLogin() {
        if (!mutable.value.loginChecking) update { it.copy(loginVisible = false, loginError = null) }
    }

    fun receiveSession(candidate: NgaSession) {
        if (authJob?.isActive == true || !mutable.value.loginVisible) return
        update { it.copy(loginChecking = true, loginError = null) }
        authJob = viewModelScope.launch {
            try {
                repo.validateNewSession(candidate) { store.save(candidate) }
                update { it.copy(signedIn = true, loginVisible = false, loginChecking = false) }
                refreshFavoriteForums()
                if (state.value.tab == 3) loadCurrentProfile()
                if (state.value.tab == 1) loadHot(force = true)
                if (state.value.tab == 2) loadInbox(force = true)
                if (state.value.extra == ExtraPage.Favorites) loadFavorites(force = true)
                val thread = mutable.value.thread
                when {
                    thread != null -> retryThread()
                    mutable.value.forums.isNotEmpty() -> refreshTopics()
                    else -> loadHome()
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(loginChecking = false, loginError = message(failure)) }
            }
        }
    }

    fun signOut() {
        clearSession(openLogin = false)
    }

    private fun handleExpired(failure: Exception) {
        if (failure is NgaError && failure.signedOut && mutable.value.signedIn) {
            clearSession(openLogin = true)
        }
    }

    private fun clearSession(openLogin: Boolean) {
        if (authJob?.isActive == true) return
        myTopicsJob?.cancel()
        myRepliesJob?.cancel()
        personTopicsJob?.cancel()
        personRepliesJob?.cancel()
        forumJob?.cancel()
        threadJob?.cancel()
        voteJobs.values.forEach(Job::cancel)
        voteJobs.clear()
        stopEnriching()
        hotJobs.values.forEach(Job::cancel)
        hotJobs.clear()
        markMessageJobs.toList().forEach(Job::cancel)
        for (job in listOf(noticesJob, boardsJob, collectionJob, historyJob, searchJob,
            meJob, personJob, conversationsJob, conversationJob, sendMessageJob)) job?.cancel()
        update {
            it.copy(
                hotFeeds = emptyMap(), alerts = Rows(), favoriteForums = Rows(), favorites = Rows(),
                myProfile = null, person = null, conversations = Rows(), conversation = null, topicAvatars = emptyMap(),
                nextConversationPage = 1, noticeGroup = null, selectedNotice = null, messageDraft = null,
                history = Rows(), myTopics = Rows(), myTopicsPage = 0, myTopicsHasMore = true,
                myReplies = Rows(), myRepliesPage = 0, myRepliesHasMore = true, search = null, recentForums = emptyList(),
                forums = it.forums.map { view -> ForumView(view.forum) },
                thread = null,
                changedVotes = emptyMap(), pendingVotes = emptySet(),
                replying = false, replyTarget = null, replyDrafts = emptyMap(), replyError = null,
                loginChecking = true,
                signedIn = false,
                loginVisible = openLogin,
                loginError = null,
            )
        }
        saveRecentForums(emptyList())
        authJob = viewModelScope.launch {
            try {
                repo.signOut { store.clear() }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(loginVisible = true, loginError = "未能完成会话清理，请重启后再试。") }
            } finally {
                update { it.copy(loginChecking = false) }
            }
        }
    }

    fun goBack() {
        val snapshot = mutable.value
        when {
            snapshot.loginVisible -> cancelLogin()
            snapshot.person != null -> {
                personJob?.cancel()
                personTopicsJob?.cancel()
                personRepliesJob?.cancel()
                update { it.copy(person = null) }
            }
            snapshot.messageDraft != null -> closeMessageDraft()
            snapshot.conversation != null -> {
                conversationJob?.cancel()
                update { it.copy(conversation = null) }
            }
            snapshot.replying -> dismissReply()
            snapshot.thread != null -> {
                threadJob?.cancel()
                val returnedPerson = snapshot.thread.returnPerson
                update { it.copy(thread = snapshot.thread.previous, person = returnedPerson ?: it.person) }
                if (returnedPerson == null && state.value.thread?.let { it.posts.isEmpty() && it.error == null } == true) loadThread()
            }
            snapshot.selectedNotice != null -> update { it.copy(selectedNotice = null) }
            snapshot.noticeGroup != null -> update { it.copy(noticeGroup = null) }
            snapshot.searchVisible -> {
                searchJob?.cancel()
                stopEnriching()
                update { it.copy(search = snapshot.search?.previous) }
                if (state.value.searchVisible && state.value.search?.let { it.topics.loading || it.forums.loading } == true) search()
            }
            snapshot.forums.isNotEmpty() -> {
                stopEnriching()
                forumJob?.cancel()
                update { current ->
                    val forums = current.forums.dropLast(1)
                    current.copy(forums = forums.map { it.copy(loading = false) },
                        thread = current.forums.lastOrNull()?.returnThread)
                }
                if (state.value.thread?.let { it.posts.isEmpty() && it.error == null } == true) loadThread()
                if (state.value.thread == null && state.value.forums.lastOrNull()?.page == 0) refreshTopics()
            }
            snapshot.extra != null -> update {
                it.copy(extra = if (it.returnsToSettings) ExtraPage.Settings else null, returnsToSettings = false)
            }
            snapshot.tab != 0 -> selectTab(0)
        }
    }

    fun selectTab(tab: Int) {
        stopEnriching()
        searchJob?.cancel()
        update { it.copy(tab = tab, extra = null, returnsToSettings = false, search = null) }
        when (tab) {
            1 -> loadHot()
            2 -> loadInbox()
            3 -> loadCurrentProfile()
        }
    }

    fun openExtra(page: ExtraPage) {
        if (page == ExtraPage.Search) {
            openSearch()
            return
        }
        stopEnriching()
        update {
            it.copy(extra = page, search = null, returnsToSettings =
                it.extra == ExtraPage.Settings && (page == ExtraPage.Appearance || page == ExtraPage.Reading))
        }
        when (page) {
            ExtraPage.Favorites -> loadFavorites()
            ExtraPage.History -> loadHistory(force = true)
            ExtraPage.MyTopics -> if (!state.value.myTopics.loaded) loadMyTopics()
            ExtraPage.MyReplies -> if (!state.value.myReplies.loaded) loadMyReplies()
            else -> Unit
        }
    }

    private var myTopicsJob: Job? = null
    private var myRepliesJob: Job? = null

    fun loadMyTopics(refresh: Boolean = false) {
        val current = state.value
        if (!current.signedIn || myTopicsJob?.isActive == true || (!refresh && !current.myTopicsHasMore)) return
        val page = if (refresh) 1 else current.myTopicsPage + 1
        update { it.copy(myTopics = it.myTopics.copy(loading = true, error = null)) }
        myTopicsJob = viewModelScope.launch {
            try {
                val result = repo.myTopics(page)
                update {
                    val old = if (refresh) emptyList() else it.myTopics.values
                    val items = (old + result.items).distinctBy(TopicItem::id)
                    it.copy(myTopics = Rows(items, loaded = true), myTopicsPage = page,
                        myTopicsHasMore = page < result.pages && items.size > old.size)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(myTopics = it.myTopics.copy(loading = false, error = message(failure))) }
                handleExpired(failure)
            }
        }
    }

    fun loadMyReplies(refresh: Boolean = false) {
        val current = state.value
        if (!current.signedIn || myRepliesJob?.isActive == true || (!refresh && !current.myRepliesHasMore)) return
        val page = if (refresh) 1 else current.myRepliesPage + 1
        update { it.copy(myReplies = it.myReplies.copy(loading = true, error = null)) }
        myRepliesJob = viewModelScope.launch {
            try {
                val result = repo.myReplies(page)
                update {
                    val old = if (refresh) emptyList() else it.myReplies.values
                    val items = (old + result.items).distinctBy(UserReplyItem::postId)
                    it.copy(myReplies = Rows(items, loaded = true), myRepliesPage = page,
                        myRepliesHasMore = result.hasMore && items.size > old.size)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(myReplies = it.myReplies.copy(loading = false, error = message(failure))) }
                handleExpired(failure)
            }
        }
    }

    fun openReply(reply: UserReplyItem) {
        threadJob?.cancel()
        val current = state.value
        val fromPerson = current.person
        val topic = TopicItem(id = reply.topicId, title = reply.topicTitle, author = "", replies = 0, forumName = reply.forumName)
        val thread = ThreadView(
            topic,
            ++nextThreadId,
            previous = if (fromPerson != null) current.thread else null,
            link = NgaLink.Thread(reply.topicId, null, reply.postId),
            returnPerson = fromPerson,
        )
        update { it.copy(thread = thread, person = null, replying = false, replyTarget = null, replyDrafts = emptyMap(), replyError = null) }
        loadThread()
    }

    fun selectHotChannel(channel: HotChannel) {
        if (state.value.hotChannel == channel) return
        stopEnriching()
        update { it.copy(hotChannel = channel) }
        loadHot()
    }

    fun loadHot(force: Boolean = false) = loadHotPage(state.value.hotChannel, refresh = true, force = force)

    fun appendHot(channel: HotChannel) {
        val current = state.value
        if (current.tab != 1 || current.hotChannel != channel || current.thread != null ||
            current.person != null || current.extra != null || current.search != null) return
        loadHotPage(channel, refresh = false)
    }

    private fun loadHotPage(channel: HotChannel, refresh: Boolean, force: Boolean = false) {
        val current = state.value
        val feed = current.hotFeeds[channel] ?: HotFeedView()
        if (!initialized || !current.signedIn || hotJobs[channel]?.isActive == true) return
        if (refresh && !force && feed.page > 0) return
        if (!refresh && !feed.hasMore) return
        val page = if (refresh) 1 else feed.page + 1
        replaceHotFeed(channel, feed.copy(loading = true, loadingMore = !refresh, error = null, appendError = null))
        hotJobs[channel] = viewModelScope.launch {
            try {
                val result = repo.hotTopics(channel, page)
                val items = if (refresh) result.items else (feed.items + result.items).distinctBy(TopicItem::id)
                replaceHotFeed(channel, HotFeedView(items, page,
                    hasMore = result.hasMore && (refresh || items.size > feed.items.size)))
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                replaceHotFeed(channel, feed.copy(loading = false, loadingMore = false,
                    error = if (refresh) message(failure) else null,
                    appendError = if (refresh) null else message(failure)))
                handleExpired(failure)
            }
        }
    }

    private fun replaceHotFeed(channel: HotChannel, feed: HotFeedView) =
        update { it.copy(hotFeeds = it.hotFeeds + (channel to feed)) }

    fun loadInbox(force: Boolean = false) {
        loadNotices(force)
        if (force || !state.value.conversations.loaded) loadConversations(refresh = true)
    }

    fun loadNotices(force: Boolean = false) {
        if (!state.value.signedIn || noticesJob?.isActive == true || (!force && state.value.alerts.loaded)) return
        noticesJob = fetchRows({ it.alerts }, { state, rows -> state.copy(alerts = rows) }, repo::notifications)
    }

    private fun refreshFavoriteForums() {
        if (!state.value.signedIn || boardsJob?.isActive == true) return
        boardsJob = fetchRows({ it.favoriteForums }, { state, rows -> state.copy(favoriteForums = rows) }, repo::favoriteForums)
    }

    fun loadFavorites(force: Boolean = false) {
        if (!state.value.signedIn || collectionJob?.isActive == true || (!force && state.value.favorites.loaded)) return
        collectionJob = fetchRows({ it.favorites }, { state, rows -> state.copy(favorites = rows) }, repo::favoriteTopics)
    }

    fun loadHistory(force: Boolean = false) {
        if (!initialized || historyJob?.isActive == true || (!force && state.value.history.loaded)) return
        historyJob = fetchRows({ it.history }, { state, rows -> state.copy(history = rows) }, repo::history)
    }

    private var nextSearchId = 0

    fun openSearch(forum: ForumItem? = null) = openSearch(forum, "")

    fun searchTag(tag: String) {
        openSearch(null, tag.trim().take(80))
        search()
    }

    private fun openSearch(forum: ForumItem?, query: String) {
        stopEnriching()
        searchJob?.cancel()
        val id = ++nextSearchId
        update {
            it.copy(person = null, search = SearchView(id, it.forums.size, forum, query, initialQuery = query, previous = it.search))
        }
    }

    fun setQuery(query: String) = update { state ->
        state.copy(search = state.search?.copy(query = query.take(80)))
    }

    fun search() {
        val state = state.value
        val view = state.search ?: return
        val query = view.query.trim()
        if (query.isEmpty() || !initialized || !state.searchVisible) return
        val forum = view.scope
        searchJob?.cancel()
        updateSearch(view.id) { it.copy(forums = Rows(loading = forum == null), topics = Rows(loading = true)) }
        searchJob = viewModelScope.launch {
            launch {
                fetchSearch(
                    { repo.searchTopics(query, forum) },
                    { rows -> updateSearch(view.id) { it.copy(topics = rows) } },
                )
            }
            if (forum == null) launch {
                fetchSearch(
                    { repo.searchForums(query) },
                    { rows -> updateSearch(view.id) { it.copy(forums = rows) } },
                )
            }
        }
    }

    private fun updateSearch(id: Int, change: (SearchView) -> SearchView) = update { state ->
        val search = state.search
        if (search?.id == id) state.copy(search = change(search)) else state
    }

    private suspend fun <T> fetchSearch(load: suspend () -> List<T>, result: (Rows<T>) -> Unit) {
        try {
            result(Rows(load(), loaded = true))
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            result(Rows(error = message(failure), loaded = true))
        }
    }

    fun toggleForum(forum: ForumItem) {
        if (!state.value.signedIn) { showLogin(); return }
        if (state.value.busyAction) return
        val add = state.value.favoriteForums.values.none { it.key == forum.key }
        runAction(if (add) "已收藏版面" else "已取消收藏版面") {
            repo.setFavoriteForum(forum, add)
            update { s ->
                val items = s.favoriteForums.values.filterNot { it.key == forum.key }
                s.copy(favoriteForums = s.favoriteForums.copy(values = if (add) listOf(forum) + items else items))
            }
        }
    }

    fun toggleTopic(topic: TopicItem) {
        if (!state.value.signedIn) { showLogin(); return }
        if (state.value.busyAction) return
        val view = state.value.thread?.takeIf { it.topic.id == topic.id } ?: return
        val add = !view.topic.favored
        runAction(if (add) "已收藏帖子" else "已取消收藏帖子") {
            repo.setFavoriteTopic(topic, add)
            replaceThread(view.navigationId) { it.copy(topic = it.topic.copy(favored = add)) }
            update { it.copy(favorites = Rows()) }
        }
    }

    fun openNoticeGroup(group: NoticeGroup) = update { it.copy(noticeGroup = group) }

    fun markAllMessagesRead() = markMessagesRead()

    private fun markMessagesRead(noticeId: String? = null, conversationId: String? = null) {
        if (!state.value.signedIn) return
        val job = viewModelScope.launch {
            try {
                val stored = repo.markMessagesRead(noticeId, conversationId)
                val read = stored.filter(NoticeItem::read).mapTo(mutableSetOf(), NoticeItem::id)
                update { state ->
                    val notices = state.alerts.values.map { if (it.id in read) it.copy(read = true) else it }
                    state.copy(
                        alerts = state.alerts.copy(values = notices),
                        conversations = state.conversations.copy(values = state.conversations.values.map { row ->
                            row.copy(unread = notices.any { !it.read && it.conversationId == row.id })
                        }),
                    )
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(message = message(failure)) }
                handleExpired(failure)
            }
        }
        markMessageJobs += job
        job.invokeOnCompletion { markMessageJobs.remove(job) }
    }

    fun openNotice(notice: NoticeItem) {
        if (!notice.read) markMessagesRead(noticeId = notice.id)
        notice.conversationId?.let { id ->
            openConversation(state.value.conversations.values.firstOrNull { it.id == id }
                ?: NgaConversation(id, notice.title, notice.summary))
            return
        }
        val id = notice.topicId
        if (id == null) {
            update { it.copy(selectedNotice = notice) }
            return
        }
        threadJob?.cancel()
        val page = notice.page.coerceAtLeast(1)
        val topic = TopicItem(id = id, title = "", author = "", replies = 0)
        val thread = ThreadView(topic, ++nextThreadId, initialPage = page,
            link = NgaLink.Thread(id, page, notice.postId))
        update { it.copy(thread = thread, replying = false, replyTarget = null, replyDrafts = emptyMap(), replyError = null) }
        loadThread()
    }

    fun loadConversations(refresh: Boolean = false) {
        val current = state.value
        if (!current.signedIn || conversationsJob?.isActive == true) return
        val page = if (refresh) 1 else current.nextConversationPage ?: return
        update { it.copy(conversations = it.conversations.copy(loading = true, error = null), nextConversationPage = page) }
        conversationsJob = viewModelScope.launch {
            try {
                val result = repo.conversations(page)
                update { state ->
                    val old = if (page == 1) emptyList() else state.conversations.values
                    val rows = (old + result.items).distinctBy(NgaConversation::id)
                    state.copy(conversations = Rows(rows, loaded = true),
                        nextConversationPage = (page + 1).takeIf { result.hasMore && rows.size > old.size })
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(conversations = it.conversations.copy(loading = false, error = message(failure))) }
                handleExpired(failure)
            }
        }
    }

    fun openConversation(conversation: NgaConversation) {
        conversationJob?.cancel()
        conversationJob = null
        update { it.copy(conversation = ConversationView(conversation)) }
        loadConversation(refresh = true)
    }

    fun loadConversation(refresh: Boolean = false) {
        val view = state.value.conversation ?: return
        if (conversationJob?.isActive == true) return
        val page = if (refresh) 1 else view.nextPage ?: return
        updateConversation(view.id) { it.copy(messages = it.messages.copy(loading = true, error = null), nextPage = page) }
        conversationJob = viewModelScope.launch {
            try {
                val result = repo.conversation(view.id, page)
                updateConversation(view.id) {
                    val old = if (page == 1) emptyList() else it.messages.values
                    val rows = (old + result.items).distinctBy(NgaMessage::id)
                        .sortedWith(compareByDescending<NgaMessage> { row -> row.publishedAt }.thenByDescending { row -> row.id.toLongOrNull() })
                    it.copy(messages = Rows(rows, loaded = true),
                        nextPage = (page + 1).takeIf { result.hasMore && rows.size > old.size })
                }
                if (page == 1) markMessagesRead(conversationId = view.id)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                updateConversation(view.id) { it.copy(messages = it.messages.copy(loading = false, error = message(failure))) }
                handleExpired(failure)
            }
        }
    }

    private fun updateConversation(id: String, change: (ConversationView) -> ConversationView) = update { state ->
        val view = state.conversation
        if (view?.id == id) state.copy(conversation = change(view)) else state
    }

    fun composeMessage(reply: Boolean = false) {
        if (!state.value.signedIn) return
        val conversation = if (reply) state.value.conversation ?: return else null
        update { it.copy(messageDraft = MessageDraft(conversationId = conversation?.id)) }
    }

    fun editMessage(recipients: String, subject: String, body: String) = update { state ->
        val draft = state.messageDraft
        if (draft == null || draft.sending) state
        else state.copy(messageDraft = draft.copy(recipients = recipients, subject = subject, body = body, error = null))
    }

    fun closeMessageDraft() = update {
        if (it.messageDraft?.sending == true) it else it.copy(messageDraft = null)
    }

    fun sendMessage() {
        val draft = state.value.messageDraft?.takeIf { it.canSend && !it.sending } ?: return
        update { it.copy(messageDraft = draft.copy(sending = true, error = null)) }
        sendMessageJob = viewModelScope.launch {
            try {
                repo.sendMessage(draft)
                update { it.copy(messageDraft = null, message = "私信已发送") }
                conversationJob?.join()
                conversationsJob?.join()
                loadConversation(refresh = true)
                loadInbox(force = true)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                val error = if (failure is NgaError && failure.category == "Network Connection") {
                    "未能确认发送结果。请先刷新会话，再决定是否重发。"
                } else message(failure)
                update { it.copy(messageDraft = draft.copy(sending = false, error = error)) }
                handleExpired(failure)
            }
        }
    }

    private fun loadCurrentProfile() {
        if (!state.value.signedIn || state.value.myProfile != null || meJob?.isActive == true) return
        meJob = viewModelScope.launch {
            try {
                val me = repo.currentProfile()
                if (state.value.signedIn) update { it.copy(myProfile = me) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
            }
        }
    }

    fun openMyProfile() {
        if (!state.value.signedIn) { showLogin(); return }
        state.value.myProfile?.let { openPerson(it.id); return }
        personJob?.cancel()
        personTopicsJob?.cancel()
        personRepliesJob?.cancel()
        stopEnriching()
        update { it.copy(person = PersonView("")) }
        personJob = viewModelScope.launch {
            try {
                val me = repo.currentProfile()
                update {
                    if (it.person?.id == "") it.copy(myProfile = me,
                        person = PersonView(me?.id.orEmpty(), me, false, if (me == null) "暂无账号资料" else null))
                    else it
                }
                if (me != null && state.value.person?.id == me.id) loadPersonTopics(refresh = true)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { if (it.person?.id == "") it.copy(person = PersonView("", loading = false, error = message(failure))) else it }
            }
        }
    }

    fun openPerson(id: String) {
        if (id.isBlank()) return
        stopEnriching()
        personJob?.cancel()
        personTopicsJob?.cancel()
        personRepliesJob?.cancel()
        val own = state.value.myProfile?.takeIf { it.id == id }
        update { it.copy(person = PersonView(id, own, loading = own == null)) }
        loadPersonTopics(refresh = true)
        if (own == null) loadPersonProfile(id)
    }

    private fun loadPersonProfile(id: String, refresh: Boolean = false) {
        personJob?.cancel()
        update { state -> state.person?.takeIf { it.id == id }?.let {
            state.copy(person = it.copy(loading = true, error = null))
        } ?: state }
        personJob = viewModelScope.launch {
            try {
                val profile = repo.profile(id, refresh)
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    state.copy(person = it.copy(profile = profile, loading = false,
                        error = if (profile == null) "暂无公开资料" else null))
                } ?: state }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    state.copy(person = it.copy(loading = false, error = message(failure)))
                } ?: state }
                handleExpired(failure)
            }
        }
    }

    fun refreshPerson() {
        val person = state.value.person ?: return
        if (person.id.isBlank()) { openMyProfile(); return }
        loadPersonProfile(person.id, refresh = true)
        if (person.selectedTab == 0) loadPersonTopics(refresh = true) else loadPersonReplies(refresh = true)
    }

    fun toggleFollowPerson() {
        val current = state.value
        if (!current.signedIn) { showLogin(); return }
        val person = current.person ?: return
        val profile = person.profile ?: return
        if (person.following || profile.id == current.myProfile?.id) return
        val target = !profile.followed
        val optimistic = profile.copy(
            followed = target,
            followersCount = (profile.followersCount + if (target) 1 else -1).coerceAtLeast(0),
        )
        update { s -> s.person?.takeIf { it.id == person.id }?.let { s.copy(person = it.copy(profile = optimistic, following = true)) } ?: s }
        viewModelScope.launch {
            try {
                repo.setFollowUser(profile.id, target)
                update { s ->
                    val next = s.person?.takeIf { it.id == person.id }?.let { s.copy(person = it.copy(following = false)) } ?: s
                    next.copy(message = if (target) "已关注" else "已取消关注")
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { s ->
                    val reverted = s.person?.takeIf { it.id == person.id }?.let {
                        s.copy(person = it.copy(profile = profile, following = false))
                    } ?: s
                    reverted.copy(message = message(failure))
                }
            }
        }
    }

    fun selectPersonTab(tab: Int) {
        if (tab !in 0..1) return
        update { state -> state.person?.let { state.copy(person = it.copy(selectedTab = tab)) } ?: state }
        val person = state.value.person ?: return
        if (tab == 0 && !person.topics.loaded && !person.topics.loading) loadPersonTopics(refresh = true)
        if (tab == 1 && !person.replies.loaded && !person.replies.loading) loadPersonReplies(refresh = true)
    }

    fun loadPersonTopics(refresh: Boolean = false) {
        val person = state.value.person ?: return
        if (!person.id.matches(Regex("[1-9][0-9]*")) || (!refresh && (person.topics.loading || !person.topicsHasMore))) return
        if (refresh) personTopicsJob?.cancel()
        val id = person.id
        val page = if (refresh) 1 else person.topicsPage + 1
        update { state -> state.person?.takeIf { it.id == id }?.let {
            state.copy(person = it.copy(topics = it.topics.copy(loading = true, error = null)))
        } ?: state }
        personTopicsJob = viewModelScope.launch {
            try {
                val result = repo.userTopics(id, page)
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    val old = if (refresh) emptyList() else it.topics.values
                    val items = (old + result.items).distinctBy(TopicItem::id)
                    state.copy(person = it.copy(topics = Rows(items, loaded = true), topicsPage = page,
                        topicsHasMore = page < result.pages && items.size > old.size))
                } ?: state }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    state.copy(person = it.copy(topics = it.topics.copy(loading = false, error = message(failure))))
                } ?: state }
                handleExpired(failure)
            }
        }
    }

    fun loadPersonReplies(refresh: Boolean = false) {
        val person = state.value.person ?: return
        if (!person.id.matches(Regex("[1-9][0-9]*")) || (!refresh && (person.replies.loading || !person.repliesHasMore))) return
        if (refresh) personRepliesJob?.cancel()
        val id = person.id
        val page = if (refresh) 1 else person.repliesPage + 1
        update { state -> state.person?.takeIf { it.id == id }?.let {
            state.copy(person = it.copy(replies = it.replies.copy(loading = true, error = null)))
        } ?: state }
        personRepliesJob = viewModelScope.launch {
            try {
                val result = repo.userReplies(id, page)
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    val old = if (refresh) emptyList() else it.replies.values
                    val items = (old + result.items).distinctBy(UserReplyItem::postId)
                    state.copy(person = it.copy(replies = Rows(items, loaded = true), repliesPage = page,
                        repliesHasMore = result.hasMore && items.size > old.size))
                } ?: state }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { state -> state.person?.takeIf { it.id == id }?.let {
                    state.copy(person = it.copy(replies = it.replies.copy(loading = false, error = message(failure))))
                } ?: state }
                handleExpired(failure)
            }
        }
    }

    fun enrichHotAuthors(channel: HotChannel, topics: List<TopicItem>) {
        val current = state.value
        if (current.tab == 1 && current.hotChannel == channel && current.extra == null && current.search == null) enrichVisible(topics)
    }

    fun enrichVisible(topics: List<TopicItem>) {
        val current = state.value
        if (!initialized || !current.signedIn || current.thread != null || current.person != null || current.loginVisible) return
        val authors = topics.asSequence().filter {
            it.destination == null && !it.anonymousAuthor && it.authorId.isNotBlank() && it.authorAvatar.isBlank()
        }.map(TopicItem::authorId).distinct().take(8).toSet()
        for (id in avatarJobs.keys.toList()) {
            if (id !in authors) avatarJobs.remove(id)?.cancel()
        }
        for (id in authors) {
            if (id in state.value.topicAvatars || avatarJobs[id]?.isActive == true) continue
            avatarJobs[id] = viewModelScope.launch {
                try {
                    val avatar = repo.topicAuthorAvatar(id).takeIf(String::isNotBlank) ?: return@launch
                    update { current ->
                        val cached = current.topicAvatars.toMutableMap()
                        cached[id] = avatar
                        if (cached.size > 160) cached.remove(cached.keys.first())
                        current.copy(topicAvatars = cached)
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                }
            }
        }
    }

    private fun stopEnriching() {
        avatarJobs.values.forEach(Job::cancel)
        avatarJobs.clear()
    }

    fun voteOnFloor(navigationId: Int, postId: String, vote: PostVote) {
        val state = state.value
        val thread = state.thread?.takeIf { it.navigationId == navigationId } ?: return
        if (!state.signedIn) { showLogin(); return }
        val post = thread.posts.firstOrNull { it.id == postId } ?: return
        val key = PostVoteKey(thread.topic.id, postId)
        if (key in state.pendingVotes) return
        val before = state.changedVotes[key] ?: post.votes
        update { it.copy(pendingVotes = it.pendingVotes + key) }
        voteJobs[key] = viewModelScope.launch {
            try {
                val result = repo.vote(key, before, vote)
                update { it.copy(changedVotes = it.changedVotes + (key to result)) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(message = message(failure)) }
                handleExpired(failure)
            } finally {
                update { it.copy(pendingVotes = it.pendingVotes - key) }
                voteJobs.remove(key)
            }
        }
    }

    fun submitPoll(navigationId: Int, postId: String, selected: Set<Long>) {
        val current = state.value
        val thread = current.thread?.takeIf { it.navigationId == navigationId && !it.cached } ?: return
        if (!current.signedIn) { showLogin(); return }
        if (current.pendingPoll != null) return
        val post = thread.posts.firstOrNull { it.id == postId } ?: return
        if (post.poll == null) return
        val key = PostVoteKey(thread.topic.id, postId)
        update { it.copy(pendingPoll = key) }
        viewModelScope.launch {
            try {
                val result = repo.submitPoll(thread.topic, post, selected)
                replaceThread(navigationId) { view ->
                    view.copy(posts = view.posts.map { if (it.id == postId) it.copy(poll = result) else it })
                }
                update { it.copy(message = "投票成功") }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(message = message(failure)) }
                handleExpired(failure)
            } finally {
                update { it.copy(pendingPoll = null) }
            }
        }
    }

    fun beginReply() {
        val current = state.value
        if (current.thread == null || current.busyAction) return
        if (!current.signedIn) { showLogin(); return }
        val target = current.replyTarget.takeIf { current.draft.isNotBlank() }
        update { it.copy(replying = true, replyTarget = target, replyError = null) }
    }

    fun beginFloorReply(navigationId: Int, postId: String) {
        val current = state.value
        val thread = current.thread?.takeIf { it.navigationId == navigationId } ?: return
        if (current.busyAction) return
        val post = thread.posts.firstOrNull { it.id == postId && it.floor > 0 } ?: return
        if (!current.signedIn) { showLogin(); return }
        val target = ReplyTarget(post.id, post.author.ifBlank { "该楼层" })
        update { it.copy(replying = true, replyTarget = target, replyError = null) }
    }

    fun changeDraft(draft: String) = update {
        val key = it.replyTarget?.postId ?: "0"
        it.copy(replyDrafts = if (draft.isEmpty()) it.replyDrafts - key else it.replyDrafts + (key to draft.take(12_000)))
    }

    fun dismissReply() {
        if (!state.value.busyAction) update { it.copy(replying = false, replyError = null) }
    }

    fun sendReply() {
        val current = state.value
        val thread = current.thread ?: return
        val postId = current.replyTarget?.postId ?: "0"
        val draft = current.draft.trim()
        if (draft.isEmpty() || current.busyAction || !current.replying) return
        update { it.copy(busyAction = true, replyError = null) }
        viewModelScope.launch {
            try {
                repo.reply(thread.topic, postId, draft)
                replaceThread(thread.navigationId) { it.copy(replyQueries = emptyMap()) }
                update { it.copy(replying = false, replyTarget = null,
                    replyDrafts = it.replyDrafts - postId, message = "回复已发送") }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(replyError = message(failure)) }
            } finally {
                update { it.copy(busyAction = false) }
            }
        }
    }

    fun clearReadingCache() {
        if (!initialized || state.value.busyAction) return
        runAction("阅读缓存已清理") {
            repo.clearReadingCache()
            update { it.copy(history = Rows()) }
        }
    }

    fun clearMessage() = update { it.copy(message = null) }

    private fun runAction(success: String, block: suspend () -> Unit) {
        update { it.copy(busyAction = true) }
        viewModelScope.launch {
            try {
                block()
                update { it.copy(message = success) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                update { it.copy(message = message(failure)) }
            } finally {
                update { it.copy(busyAction = false) }
            }
        }
    }

    private fun <T> fetchRows(
        read: (ReaderState) -> Rows<T>,
        write: (ReaderState, Rows<T>) -> ReaderState,
        fetch: suspend () -> List<T>,
    ) = viewModelScope.launch {
        update { write(it, read(it).copy(loading = true, error = null)) }
        try {
            val result = fetch()
            update { write(it, Rows(values = result, loaded = true)) }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            update { write(it, read(it).copy(loading = false, loaded = true, error = message(failure))) }
            handleExpired(failure)
        }
    }

    private fun restoreRecentForums(): List<ForumItem> = runCatching {
        val stored = JSONArray(visits.getString("forums", "[]"))
        List(stored.length().coerceAtMost(20)) { index ->
            val item = stored.getJSONObject(index)
            ForumItem(item.getString("key"), item.getString("name"), item.optString("icon"))
        }
    }.getOrDefault(emptyList())

    private fun saveRecentForums(items: List<ForumItem>) {
        val stored = JSONArray()
        for (item in items) stored.put(JSONObject()
            .put("key", item.key).put("name", item.name).put("icon", item.iconUrl))
        visits.edit().putString("forums", stored.toString()).apply()
    }

    private fun replaceCurrentForum(key: String, change: (ForumView) -> ForumView) = update {
        val current = it.forums.lastOrNull()
        if (current?.forum?.key == key) it.copy(forums = it.forums.dropLast(1) + change(current)) else it
    }

    private fun replaceThread(id: Int, change: (ThreadView) -> ThreadView) = update {
        val current = it.thread
        if (current?.navigationId == id) it.copy(thread = change(current)) else it
    }

    private fun update(change: (ReaderState) -> ReaderState) = mutable.update(change)
}

private fun message(failure: Exception): String = (failure as? NgaError)?.message ?: "读取失败，请重试。"
