package com.bugenzhao.mnga

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import com.bugenzhao.mnga.auth.NgaSession
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class NgaError(val category: String, val signedOut: Boolean, message: String) : Exception(message)

internal data class HotPage(val items: List<TopicItem>, val hasMore: Boolean)
internal data class TopicPage(val items: List<TopicItem>, val pages: Int, val subforums: List<ForumItem>)
internal data class ThreadPage(
    val posts: List<PostItem>,
    val pages: Int,
    val cached: Boolean,
    val topic: TopicItem? = null,
    val requestedPage: Int = 1,
    val actualPage: Int = requestedPage,
    val rows: Int = 0,
)

internal class NgaRepository(context: Context) {
    private val calls = Mutex()
    private val appApi = NgaAppApi()
    private val web = NgaWebApi()
    private val webReader = NgaWebReader(web)
    private val webActions = NgaWebActions(web)
    private val messages = NgaWebMessages(web, appApi, context)
    private val retiredReaderCache = File(context.noBackupFilesDir, "reader-core-v1")
    private val postVotes = context.getSharedPreferences("reader-post-votes", Context.MODE_PRIVATE)
    private val readerStore = LocalReaderStore(File(context.noBackupFilesDir, "reader-local-v1"))
    @Volatile private var session = NgaSession()
    private val currentUid: String get() = session.uid
    private var defaultFavoriteFolder: String? = null
    private val anonymousOwnerHints = LruCache<String, String>(64)
    private val profiles = LruCache<String, ProfileCache>(128)
    private val avatars = LruCache<Pair<NgaSession, String>, AvatarCache>(256)
    private val avatarRequests = Semaphore(3)
    private val avatarLocks = Array(16) { Mutex() }

    private data class ProfileCache(val result: NgaProfile, val expiresAt: Long)
    private data class AvatarCache(val url: String, val expiresAt: Long)

    @Volatile
    private var forumDirectory: List<ForumGroup> = emptyList()

    suspend fun initialize(session: NgaSession) = serialized {
        setAuth(session)
        if (retiredReaderCache.exists() && !retiredReaderCache.deleteRecursively()) {
            debugRoute("retired cache could not be removed")
        }
    }

    suspend fun validateNewSession(candidate: NgaSession, save: () -> Unit) = serialized {
        // A visitor cannot read personal favorites. A public profile or directory cannot validate login.
        appApi.favoriteForums(candidate)
        setAuth(candidate)
        try {
            save()
        } catch (failure: Exception) {
            setAuth(NgaSession())
            throw failure
        }
    }

    suspend fun signOut(remove: () -> Unit) = serialized {
        val account = currentUid
        setAuth(NgaSession())
        try {
            readerStore.clearPages(account)
        } finally {
            remove()
        }
    }

    suspend fun groups(): List<ForumGroup> = serialized {
        appApi.groups().also {
            forumDirectory = it
            debugRoute("directory loaded")
        }
    }

    suspend fun topics(forum: ForumItem, page: Int): TopicPage = serialized {
        val account = liveSession
        if (account != null) {
            appList("board") { appApi.topics(account, forum, page, ::forumName) }?.let { return@serialized it }
        }
        webReader.topics(account, forum, page)
    }

    suspend fun hotTopics(channel: HotChannel, page: Int): HotPage = serialized {
        appApi.hotTopics(channel, page, liveSession, ::forumName).also { debugRoute("hot ${channel.name} loaded") }
    }

    suspend fun userTopics(uid: String, page: Int): TopicPage = serialized {
        webReader.userTopics(liveSession, uid, page)
    }

    suspend fun userReplies(uid: String, page: Int): MessagePage<UserReplyItem> = serialized {
        webReader.userReplies(liveSession, uid, page)
    }

    suspend fun myTopics(page: Int): TopicPage = serialized {
        val account = requireSession()
        webReader.userTopics(account, account.uid, page)
    }

    suspend fun myReplies(page: Int): MessagePage<UserReplyItem> = serialized {
        val account = requireSession()
        webReader.userReplies(account, account.uid, page)
    }

    suspend fun favoriteForums(): List<ForumItem> = serialized {
        val account = requireSession()
        appList("favorite forums") { appApi.favoriteForums(account) } ?: webActions.favoriteForums(account)
    }

    suspend fun setFavoriteForum(forum: ForumItem, favorite: Boolean) = serialized {
        webActions.setFavoriteForum(requireSession(), forum, favorite)
    }

    suspend fun favoriteTopics(): List<TopicItem> = serialized {
        val account = requireSession()
        val folder = favoriteFolder(account)
        val items = mutableListOf<TopicItem>()
        for (page in 1..5) {
            val result = webReader.favoriteTopics(account, folder, page)
            items += result.items.map { it.copy(favored = true) }
            if (result.pages <= page || result.items.isEmpty()) break
        }
        items.distinctBy(TopicItem::id)
    }

    suspend fun setFavoriteTopic(topic: TopicItem, favorite: Boolean) = serialized {
        val account = requireSession()
        webActions.setFavoriteTopic(account, favoriteFolder(account), topic, favorite)
    }

    suspend fun setFollowUser(uid: String, follow: Boolean): Unit = serialized {
        val account = requireSession()
        webActions.setFollowUser(account, uid, follow)
        profiles.remove(uid)
        Unit
    }

    suspend fun history(): List<TopicItem> = serialized { readerStore.history(currentUid) }

    private fun recordThread(topic: TopicItem) {
        val recent = topic.copy(publishedAt = System.currentTimeMillis() / 1000)
        try {
            readerStore.writeHistory(currentUid, listOf(recent) + readerStore.history(currentUid))
        } catch (_: IOException) {
            debugRoute("history could not be saved")
        }
    }

    suspend fun notifications(): List<NoticeItem> = serialized { messages.notifications(requireSession()) }

    suspend fun markMessagesRead(noticeId: String?, conversationId: String?): List<NoticeItem> =
        serialized { messages.markRead(requireSession(), noticeId, conversationId) }

    suspend fun conversations(page: Int): MessagePage<NgaConversation> =
        serialized { messages.conversations(requireSession(), page) }

    suspend fun conversation(id: String, page: Int): MessagePage<NgaMessage> =
        serialized { messages.conversation(requireSession(), id, page) }

    suspend fun sendMessage(draft: MessageDraft) = serialized { messages.send(requireSession(), draft) }

    suspend fun currentProfile(): NgaProfile? = serialized {
        currentUid.takeIf(::validRemoteId)?.let { requestProfile(it) }
    }

    suspend fun profile(id: String, refresh: Boolean = false): NgaProfile? {
        if (!validRemoteId(id)) return null
        return serialized { requestProfile(id, refresh) }
    }

    suspend fun topicAuthorAvatar(authorId: String): String {
        if (!validRemoteId(authorId)) return ""
        val account = liveSession ?: return ""
        val key = account to authorId
        val lock = avatarLocks[authorId.hashCode() and (avatarLocks.size - 1)]
        return lock.withLock {
            val now = SystemClock.elapsedRealtime()
            avatars.get(key)?.takeIf { it.expiresAt > now }?.let { return@withLock it.url }
            avatarRequests.withPermit {
                withContext(Dispatchers.IO) {
                    if (session !== account) return@withContext ""
                    val url = try {
                        appApi.avatar(authorId, account).orEmpty()
                    } catch (error: NgaError) {
                        if (error.signedOut) throw error
                        avatars.put(key, AvatarCache("", SystemClock.elapsedRealtime() + 20_000))
                        return@withContext ""
                    }
                    val lifetime = if (url.isEmpty()) 5 * 60_000L else 30 * 60_000L
                    avatars.put(key, AvatarCache(url, SystemClock.elapsedRealtime() + lifetime))
                    if (url.isNotEmpty()) debugRoute("topic avatar loaded")
                    url
                }
            }
        }
    }

    private fun requestProfile(id: String, refresh: Boolean = false): NgaProfile {
        val now = SystemClock.elapsedRealtime()
        if (!refresh) profiles.get(id)?.takeIf { it.expiresAt > now }?.let { return it.result }
        val profile = appApi.profile(id, liveSession)
        debugRoute("profile loaded")
        profiles.put(id, ProfileCache(profile, now + 15 * 60_000L))
        return profile
    }

    suspend fun searchForums(query: String): List<ForumItem> {
        val key = query.trim()
        if (key.isEmpty()) return emptyList()
        return serialized {
            val account = liveSession
            if (account != null) {
                appList("forum search") { appApi.searchForums(account, key) }?.let { return@serialized it }
            }
            webReader.searchForums(account, key)
        }
    }

    suspend fun searchTopics(query: String, forum: ForumItem? = null): List<TopicItem> {
        val key = query.trim()
        if (key.isEmpty()) return emptyList()
        return serialized {
            val account = liveSession
            val route = if (forum == null) "topic search" else "board topic search"
            if (account != null) {
                appList(route) { appApi.searchTopics(account, key, forum, ::forumName) }?.let { return@serialized it }
            }
            webReader.searchTopics(account, key, forum).also { debugRoute("$route web loaded") }
        }
    }

    suspend fun vote(key: PostVoteKey, before: PostVotes, vote: PostVote): PostVotes = serialized {
        val account = requireSession()
        val delta = try {
            webActions.vote(account, key, vote)
        } catch (failure: NgaError) {
            if (failure.signedOut || failure.category == "NGA") throw failure
            throw NgaError("Vote Outcome Unknown", false, "暂时无法确认投票结果，请重新打开帖子查看。")
        }
        val updated = before.afterVote(vote, delta)
        postVotes.edit().apply {
            val storageKey = voteStorageKey(account.uid, key)
            if (updated.mine == PostVote.None) remove(storageKey)
            else putInt(storageKey, updated.mine.value)
        }.apply()
        updated
    }

    private fun voteStorageKey(uid: String, key: PostVoteKey) = "$uid:${key.topicId}:${key.postId}"

    private fun ThreadPage.withLocalVotes(account: NgaSession?, topicId: String): ThreadPage {
        if (account == null) return this
        return copy(posts = posts.map { post ->
            val key = voteStorageKey(account.uid, PostVoteKey(topicId, post.id))
            val mine = when (postVotes.getInt(key, 0)) {
                PostVote.Like.value -> PostVote.Like
                PostVote.Dislike.value -> PostVote.Dislike
                else -> PostVote.None
            }
            val poll = post.poll?.let { poll ->
                val selected = localPollSelection(key, poll)
                if (selected.isEmpty()) poll else poll.copy(hasVoted = true, chosen = poll.chosen.ifEmpty { selected })
            }
            post.copy(votes = post.votes.copy(mine = mine), poll = poll)
        })
    }

    suspend fun reply(topic: TopicItem, postId: String, content: String) = serialized {
        require(content.isNotBlank())
        webActions.reply(requireSession(), topic, postId, content)
    }

    private fun favoriteFolder(account: NgaSession): String =
        defaultFavoriteFolder ?: webActions.favoriteFolder(account).also { defaultFavoriteFolder = it }

    private fun forumName(fid: String): String = forumDirectory.firstNotNullOfOrNull { group ->
        group.forums.firstOrNull { it.key == "f:$fid" }?.name
    }.orEmpty()

    private suspend fun <T> appList(route: String, load: suspend () -> T): T? = try {
        load().also { debugRoute("$route loaded") }
    } catch (error: NgaError) {
        if (error.signedOut) throw error
        debugRoute("$route unavailable (${error.category})")
        null
    }

    private fun localPollSelection(key: String, poll: ThreadPoll): Set<Long> {
        val selected = postVotes.getString("poll:$key", null).orEmpty().split(',')
            .mapNotNull { it.toLongOrNull() }.toSet()
        return selected.takeIf(poll::allowsSelection).orEmpty()
    }

    suspend fun submitPoll(topic: TopicItem, post: PostItem, selected: Set<Long>): ThreadPoll =
        serialized {
            val account = requireSession()
            val poll = requireNotNull(post.poll)
            val key = voteStorageKey(account.uid, PostVoteKey(topic.id, post.id))
            if (poll.closed || poll.hasVoted || !poll.allowsSelection(selected) || localPollSelection(key, poll).isNotEmpty()) {
                throw NgaError("NGA", false, "投票已结束或选项不符合投票规则，请刷新帖子。")
            }
            webActions.submitPoll(account, topic.id, selected)
            postVotes.edit().putString("poll:$key", selected.joinToString(",")).apply()
            val previous = if (poll.resultsVisible(closed = false)) poll
                else poll.copy(options = poll.options.map { it.copy(votes = null) }, voters = null)
            val refreshed = try {
                val page = post.floor.takeIf { it == 0 }?.let { 1 }
                    ?: web.locatePost(post.id, account)?.page
                page?.let { webReader.thread(account, topic, it, preferWeb = false) }
                    ?.posts?.firstOrNull { it.id == post.id }?.poll
            } catch (_: NgaError) {
                null
            }
            (refreshed ?: previous).copy(hasVoted = true, chosen = refreshed?.chosen.orEmpty().ifEmpty { selected })
        }

    suspend fun clearReadingCache() = serialized { readerStore.clear(currentUid) }

    suspend fun thread(topic: TopicItem, page: Int, preferWeb: Boolean, authorOnly: Boolean = false): ThreadPage {
        require(validRemoteId(topic.id))
        val requestedPage = page.coerceAtLeast(1)
        return serialized {
            val account = liveSession
            val owner = if (authorOnly) resolveThreadAuthor(topic, account, preferWeb) else null
            val loaded = try {
                fetchThread(account, topic, requestedPage, preferWeb, owner)
            } catch (error: NgaError) {
                if (error.signedOut || authorOnly || error.category != "Network Connection") throw error
                readerStore.threadPage(currentUid, topic, requestedPage)
                    ?: throw error
            }
            if (!authorOnly && !loaded.cached) recordThread(loaded.topic ?: topic)
            loaded.withLocalVotes(account, topic.id)
        }
    }

    suspend fun locatePost(postId: String): NgaLink.Thread? = serialized {
        web.locatePost(postId, liveSession)
    }

    private fun fetchThread(
        account: NgaSession?, topic: TopicItem, page: Int, preferWeb: Boolean, owner: WebThreadAuthor?,
    ): ThreadPage {
        if (preferWeb) {
            try {
                return webThread(account, topic, page, preferWeb, owner)
            } catch (error: NgaError) {
                if (error.signedOut) throw error
                return try {
                    appThread(account, topic, page, owner)
                } catch (fallback: NgaError) {
                    if (fallback.signedOut || fallback.category == "Network Connection") throw fallback
                    throw error
                }
            }
        }
        try {
            return appThread(account, topic, page, owner)
        } catch (error: NgaError) {
            if (error.signedOut) throw error
            if (error.category == "Network Connection" && owner == null) {
                readerStore.threadPage(currentUid, topic, page)?.let { return it }
            }
            return try {
                webThread(account, topic, page, preferWeb = false, owner = owner)
            } catch (fallback: NgaError) {
                if (fallback.signedOut || fallback.category == "Network Connection") throw fallback
                throw error
            }
        }
    }

    private fun appThread(account: NgaSession?, topic: TopicItem, page: Int, owner: WebThreadAuthor?): ThreadPage {
        val anonymousOnly = owner?.anonymous == true
        val hint = appOwnerHint(account, topic, owner)
        val payload = appApi.thread(account, topic, page, hint, anonymousOnly)
        val thread = payload.toAppThreadPage(topic, page, hint, anonymousOnly)
        if (owner == null) {
            payload.appAnonymousOwnerHint()?.let { anonymousOwnerHints.put(topic.id, it) }
            storePage { readerStore.writePage(currentUid, topic.id, thread.actualPage, payload) }
        }
        debugRoute(when {
            anonymousOnly -> "reader anonymous author loaded"
            owner == null -> "reader loaded"
            else -> "reader author loaded"
        })
        return thread
    }

    private fun appOwnerHint(account: NgaSession?, topic: TopicItem, owner: WebThreadAuthor?): String? {
        if (owner?.anonymous != true) return owner?.uid
        return anonymousOwnerHints.get(topic.id)
            ?: appApi.thread(account, topic, 1, null).appAnonymousOwnerHint()?.also {
                anonymousOwnerHints.put(topic.id, it)
            }
            ?: throw NgaError("App API", false, "暂时无法确认这篇帖子的匿名楼主。")
    }

    private fun webThread(
        account: NgaSession?, topic: TopicItem, page: Int, preferWeb: Boolean, owner: WebThreadAuthor?,
    ): ThreadPage {
        val pageData = webReader.thread(account, topic, page, preferWeb, owner)
        // The web response has a score. Match the app's separate counts by PID when available.
        val counts = if (preferWeb) {
            try {
                val hint = appOwnerHint(account, topic, owner)
                appApi.thread(account, topic, pageData.actualPage, hint, owner?.anonymous == true).appFloorVotes(topic.id)
            } catch (failure: NgaError) {
                if (failure.signedOut) throw failure
                emptyMap()
            }
        } else emptyMap()
        val thread = if (counts.isEmpty()) pageData else pageData.copy(posts = pageData.posts.map { post ->
            val votes = counts[post.id]
            if (votes == null) post else post.copy(votes = votes.copy(netScore = post.votes.netScore))
        })
        if (owner == null) storePage { readerStore.writeWebPage(currentUid, topic.id, thread) }
        debugRoute(if (owner == null) "web reader loaded" else "web reader author loaded")
        return thread
    }

    private fun storePage(write: () -> Unit) {
        try {
            write()
        } catch (_: IOException) {
            debugRoute("reader page could not be cached")
        }
    }

    private fun resolveThreadAuthor(topic: TopicItem, account: NgaSession?, preferWeb: Boolean): WebThreadAuthor {
        if (topic.anonymousAuthor) return WebThreadAuthor(anonymous = true)
        if (validRemoteId(topic.authorId)) return WebThreadAuthor(uid = topic.authorId)
        val loaded = readerStore.threadPage(currentUid, topic, 1)?.topic
            ?: fetchThread(account, topic, 1, preferWeb, owner = null).topic
        if (loaded?.anonymousAuthor == true) return WebThreadAuthor(anonymous = true)
        if (loaded != null && validRemoteId(loaded.authorId)) return WebThreadAuthor(uid = loaded.authorId)
        throw NgaError("NGA", false, "暂时无法确认这篇帖子的楼主。")
    }

    private val liveSession: NgaSession? get() = session.takeIf(NgaSession::signedIn)

    private fun requireSession(): NgaSession =
        liveSession ?: throw NgaError("NGA", false, "请先登录 NGA。")

    private fun setAuth(session: NgaSession) {
        defaultFavoriteFolder = null
        profiles.evictAll()
        anonymousOwnerHints.evictAll()
        avatars.evictAll()
        this.session = session
    }

    private fun debugRoute(message: String) {
        if (Log.isLoggable("QitieNGA", Log.DEBUG)) Log.d("QitieNGA", message)
    }

    // Finish in-flight transactions before changing credentials or clearing the reader cache.
    private suspend fun <T> serialized(block: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            calls.withLock {
                withContext(NonCancellable) { block() }
            }
        }
}

private val REMOTE_ID = Regex("[1-9][0-9]*")

private fun validRemoteId(id: String): Boolean = REMOTE_ID.matches(id)

private val LEADING_TAG = Regex(
    """^\s*(?:\[([^\[\]\r\n]{1,40})\]|【([^【】\r\n]{1,40})】|［([^［］\r\n]{1,40})］|〔([^〔〕\r\n]{1,40})〕)\s*""",
)

internal fun String.titleAndTags(tags: List<String> = emptyList()): Pair<String, List<String>> {
    val provided = tags.map { it.trim().trim('[', ']', '【', '】', '［', '］', '〔', '〕').trim() }
        .filter(String::isNotBlank).distinct()
    val original = trim()
    var remaining = original
    val leading = mutableListOf<String>()
    for (index in 0 until 6) {
        val match = LEADING_TAG.find(remaining) ?: break
        val tag = match.groupValues.drop(1).firstOrNull(String::isNotBlank)?.trim() ?: break
        if (provided.isNotEmpty() && tag !in provided) break
        val title = remaining.substring(match.range.last + 1).trimStart()
        if (title.isBlank()) break
        leading.add(tag)
        remaining = title
    }
    return remaining.ifBlank { original.ifBlank { "无标题主题" } } to provided.ifEmpty { leading.distinct() }
}

internal fun safeAvatar(raw: String): String? {
    val url = raw.trim()
    return when {
        url.startsWith("/avatars/") -> safeImage("https://img.nga.cn$url")
        url.startsWith("avatars/") -> safeImage("https://img.nga.cn/$url")
        url.startsWith("./avatars/") -> safeImage("https://img.nga.cn/${url.removePrefix("./")}")
        else -> safeImage(url)
    }
}

internal fun safeLink(raw: String): String? {
    val value = raw.trim()
    val relative = value.removePrefix("./")
    val url = when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("/") -> "https://bbs.nga.cn$value"
        relative.substringBefore('?') in setOf("read.php", "thread.php", "nuke.php", "ucp.php") ->
            "https://bbs.nga.cn/$relative"
        else -> value
    }
    val uri = Uri.parse(url).normalizeScheme()
    return uri.toString().takeIf {
        uri.scheme in setOf("http", "https") && !uri.host.isNullOrEmpty() && uri.userInfo == null
    }
}

internal fun safeImage(raw: String): String? {
    val value = raw.trim()
    val url = when {
        value.startsWith("./mon_") -> "https://img.nga.cn/attachments/${value.removePrefix("./")}"
        value.startsWith("mon_") || value.startsWith("/mon_") -> "https://img.nga.cn/attachments/${value.removePrefix("/")}"
        value.startsWith("/attachments/") -> "https://img.nga.cn$value"
        value.startsWith("./attachments/") || value.startsWith("attachments/") -> "https://img.nga.cn/${value.removePrefix("./")}"
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://") -> "https://${value.removePrefix("http://")}"
        else -> value
    }
    val uri = Uri.parse(url)
    val host = uri.host.orEmpty().lowercase()
    if (uri.scheme != "https" || uri.userInfo != null || uri.port !in setOf(-1, 443)) return null
    return when {
        host.matches(Regex("img[0-9]*\\.nga\\.cn")) -> url
        host.matches(Regex("img[0-9]*\\.(nga\\.178\\.com|ngacn\\.cc|ngabbs\\.com)")) ->
            uri.buildUpon().encodedAuthority(if (uri.path?.startsWith("/ngabbs/") == true) "img4.nga.cn" else "img.nga.cn")
                .build().toString()
        else -> null
    }
}
