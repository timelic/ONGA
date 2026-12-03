package com.bugenzhao.mnga

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import com.bugenzhao.mnga.auth.NgaSession
import java.io.File
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class NgaError(val category: String, val signedOut: Boolean, message: String) : Exception(message)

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
    private val messages = NgaWebMessages(web, context)
    private val retiredReaderCache = File(context.noBackupFilesDir, "reader-core-v1")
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

    suspend fun hotTopics(): List<TopicItem> {
        serialized { appList("hot") { appApi.hotTopics(::forumName) } }?.let { return it }
        val directory = forumDirectory.ifEmpty { groups() }
        val boards = directory.mapNotNull { it.forums.firstOrNull() }.distinctBy(ForumItem::key).take(6)
        if (boards.isEmpty()) return emptyList()

        return serialized {
            val topics = mutableListOf<TopicItem>()
            var successfulBoards = 0
            var failure: NgaError? = null
            for (batch in boards.chunked(3)) {
                coroutineScope {
                    batch.map { board ->
                        async {
                            try {
                                val page = webReader.topics(liveSession, board, 1)
                                page.items to null
                            } catch (error: NgaError) {
                                null to error
                            }
                        }
                    }.forEach { request ->
                        val (entry, error) = request.await()
                        if (entry != null) {
                            topics += entry
                            successfulBoards++
                        } else if (failure == null || error?.signedOut == true) {
                            failure = error
                        }
                    }
                }
            }
            if (successfulBoards == 0) failure?.let { throw it }
            val cutoff = System.currentTimeMillis() / 1000 - 7 * 86_400
            topics.filter { it.publishedAt >= cutoff && it.destination == null }
                .distinctBy(TopicItem::id)
                .sortedWith(compareByDescending<TopicItem> { it.replies }.thenByDescending { it.publishedAt })
                .take(40)
        }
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

    suspend fun markNoticeRead(id: String): Unit = serialized {
        if (id.isNotBlank()) messages.markNoticeRead(requireSession(), id)
    }

    suspend fun conversations(): List<NgaConversation> = serialized { messages.conversations(requireSession()) }

    suspend fun conversation(id: String): List<NgaMessage> = serialized { messages.conversation(requireSession(), id) }

    suspend fun currentProfile(): NgaProfile? = serialized {
        currentUid.takeIf(::validRemoteId)?.let { requestProfile(it) }
    }

    suspend fun profile(id: String): NgaProfile? {
        if (!validRemoteId(id)) return null
        return serialized { requestProfile(id) }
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

    private fun requestProfile(id: String): NgaProfile {
        val now = SystemClock.elapsedRealtime()
        profiles.get(id)?.takeIf { it.expiresAt > now }?.let { return it.result }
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

    suspend fun reply(topic: TopicItem, content: String) = serialized {
        require(content.isNotBlank())
        webActions.reply(requireSession(), topic, content)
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
            loaded
        }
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
        val hint = if (anonymousOnly) {
            anonymousOwnerHints.get(topic.id)
                ?: appApi.thread(account, topic, 1, null).appAnonymousOwnerHint()?.also {
                    anonymousOwnerHints.put(topic.id, it)
                }
                ?: throw NgaError("App API", false, "暂时无法确认这篇帖子的匿名楼主。")
        } else owner?.uid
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

    private fun webThread(
        account: NgaSession?, topic: TopicItem, page: Int, preferWeb: Boolean, owner: WebThreadAuthor?,
    ): ThreadPage {
        val thread = webReader.thread(account, topic, page, preferWeb, owner)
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
    val url = when {
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("/") -> "https://bbs.nga.cn$raw"
        else -> raw
    }
    val uri = Uri.parse(url)
    return url.takeIf {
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
