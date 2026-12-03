package com.bugenzhao.mnga

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import com.bugenzhao.mnga.protos.datamodel.DataModel
import com.bugenzhao.mnga.protos.datamodel.DataModel.AuthInfo
import com.bugenzhao.mnga.protos.service.Service
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class NgaError(val category: String, val signedOut: Boolean, message: String) : Exception(message)

internal data class TopicPage(val items: List<TopicItem>, val pages: Int, val subforums: List<ForumItem>)
internal data class ThreadPage(
    val posts: List<PostItem>, val pages: Int, val cached: Boolean, val topic: TopicItem? = null,
)

internal class NgaRepository(private val context: Context) {
    private val calls = Mutex()
    private var defaultFavoriteFolder: String? = null
    private var currentUid = ""
    private val profiles = LruCache<String, ProfileCache>(128)
    private val imagePreviews = LruCache<String, PreviewCache>(120)
    private val previewProfileRequests = ArrayDeque<Long>()
    private val previewDetailRequests = ArrayDeque<Long>()
    private var unreadPrivateNotices: Map<String, String> = emptyMap()

    private data class ProfileCache(val result: NgaProfile?, val expiresAt: Long)
    private data class PreviewCache(val urls: List<String>, val expiresAt: Long)

    @Volatile
    private var forumDirectory: List<ForumGroup> = emptyList()

    suspend fun initialize(session: AuthInfo) = serialized {
        System.loadLibrary("logic")
        val folder = File(context.noBackupFilesDir, "reader-core-v1")
        check(folder.isDirectory || folder.mkdirs())
        sync(Service.SyncRequest.newBuilder().setConfigure(
            Service.ConfigureRequest.newBuilder().setConfig(
                DataModel.Configuration.newBuilder().setDocumentDirPath(folder.absolutePath),
            ),
        ))
        setAuth(session)
    }

    suspend fun validateNewSession(candidate: AuthInfo, save: () -> Unit) = serialized {
        setAuth(candidate)
        try {
            requestTopics(DataModel.ForumId.newBuilder().setFid("-7").build(), 1)
            clearNativeCache()
            save()
        } catch (failure: Exception) {
            setAuth(AuthInfo.getDefaultInstance())
            throw failure
        }
    }

    suspend fun signOut(remove: () -> Unit) = serialized {
        setAuth(AuthInfo.getDefaultInstance())
        try {
            clearNativeCache()
        } finally {
            remove()
        }
    }

    suspend fun groups(): List<ForumGroup> {
        val result = serialized {
            Service.ForumListResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setForumList(Service.ForumListRequest.getDefaultInstance()),
            ))
        }
        val directory = result.categoriesList.mapNotNull { category ->
            if (category.id == "mnga") return@mapNotNull null
            val forums = category.forumsList.mapNotNull(::forumItem).distinctBy(ForumItem::key)
            if (forums.isEmpty()) null else ForumGroup(category.name, forums)
        }
        forumDirectory = directory
        return directory
    }

    suspend fun topics(forum: ForumItem, page: Int): TopicPage {
        val itemsAndResult = serialized {
            val result = requestTopics(forum.nativeId(), page)
            val name = result.forum.name.ifBlank { forum.name }
            topicItems(result.topicsList, name) to result
        }
        val (items, result) = itemsAndResult
        return TopicPage(
            items,
            result.pages.coerceAtLeast(page),
            result.subforumsList.mapNotNull { forumItem(it.forum) }.distinctBy(ForumItem::key),
        )
    }

    suspend fun hotTopics(): List<TopicItem> {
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
                                val page = requestTopics(board.nativeId(), 1)
                                Pair(board.name, page.topicsList) to null
                            } catch (error: NgaError) {
                                null to error
                            }
                        }
                    }.forEach { request ->
                        val (entry, error) = request.await()
                        if (entry != null) {
                            topics += topicItems(entry.second, entry.first)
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
        Service.FavoriteForumListResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setFavoriteForumList(Service.FavoriteForumListRequest.getDefaultInstance()),
        )).forumsList.mapNotNull(::forumItem).distinctBy(ForumItem::key)
    }

    suspend fun setFavoriteForum(forum: ForumItem, favorite: Boolean) = serialized {
        val operation = if (favorite) Service.FavoriteForumModifyRequest.Operation.ADD
            else Service.FavoriteForumModifyRequest.Operation.DEL
        Service.FavoriteForumModifyResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setFavoriteForumModify(
                Service.FavoriteForumModifyRequest.newBuilder().setId(forum.nativeId()).setOperation(operation),
            ),
        ))
        Unit
    }

    suspend fun favoriteTopics(): List<TopicItem> = serialized {
        val folder = favoriteFolder()
        val items = mutableListOf<TopicItem>()
        for (page in 1..5) {
            val response = Service.FavoriteTopicListResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setFavoriteTopicList(
                    Service.FavoriteTopicListRequest.newBuilder().setFolderId(folder).setPage(page),
                ),
            ))
            items += topicItems(response.topicsList, forceFavorite = true)
            if (response.pages <= page || response.topicsCount == 0) break
        }
        items.distinctBy(TopicItem::id)
    }

    suspend fun setFavoriteTopic(topic: TopicItem, favorite: Boolean) = serialized {
        require(topic.id.matches(NGA_ID))
        val folder = favoriteFolder()
        val operation = if (favorite) Service.TopicFavorRequest.Operation.ADD else Service.TopicFavorRequest.Operation.DELETE
        Service.TopicFavorResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setTopicFavor(
                Service.TopicFavorRequest.newBuilder().setTopicId(topic.id).setOperation(operation).setFolderId(folder),
            ),
        ))
        Unit
    }

    suspend fun history(): List<TopicItem> = serialized {
        val history = Service.TopicHistoryResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setTopicHistory(
                Service.TopicHistoryRequest.newBuilder().setLimit(100),
            ),
        ))
        history.topicsList.mapNotNull { snapshot ->
            topicItem(snapshot.topicSnapshot)?.copy(publishedAt = snapshot.timestamp / 1000)
        }.distinctBy(TopicItem::id)
    }

    suspend fun notifications(): List<NoticeItem> = serialized {
        val notices = Service.FetchNotificationResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setFetchNotification(Service.FetchNotificationRequest.getDefaultInstance()),
        ))
        val items = notices.notisList.map { notice ->
            val name = notice.otherUser.name.displayName()
            val (kind, title) = when (notice.type) {
                DataModel.Notification.Type.REPLY_TOPIC -> NoticeKind.Interaction to "${name}回复了你的主题"
                DataModel.Notification.Type.REPLY_POST -> NoticeKind.Interaction to "${name}回复了你"
                DataModel.Notification.Type.AT_TOPIC, DataModel.Notification.Type.AT_POST ->
                    NoticeKind.Interaction to "${name}提到了你"
                DataModel.Notification.Type.SHORT_MESSAGE_START, DataModel.Notification.Type.SHORT_MESSAGE ->
                    NoticeKind.Private to "${name}发来私信"
                DataModel.Notification.Type.VOTE -> NoticeKind.Interaction to "${name}给你的帖子投了票"
                else -> null to "NGA 通知"
            }
            val topicId = if (kind == NoticeKind.Interaction) {
                sequenceOf(notice.otherPostId.tid, notice.postId.tid).firstOrNull(::validRemoteId)
            } else null
            NoticeItem(
                id = notice.id,
                title = title,
                summary = notice.topicSubject.content,
                topicId = topicId,
                page = notice.page.coerceAtLeast(1),
                postId = if (kind == NoticeKind.Interaction) notice.otherPostId.pid.takeIf(NGA_ID::matches) else null,
                read = notice.read,
                publishedAt = notice.timestamp,
                kind = kind,
                conversationId = if (kind == NoticeKind.Private) notice.otherPostId.tid.takeIf(::validRemoteId) else null,
            )
        }.distinctBy(NoticeItem::id)
        unreadPrivateNotices = items.filterNot(NoticeItem::read).mapNotNull { notice ->
            notice.conversationId?.let { notice.id to it }
        }.toMap()
        items
    }

    suspend fun markNoticeRead(id: String): Unit = serialized {
        if (id.isNotBlank()) {
            sync(Service.SyncRequest.newBuilder().setMarkNotiRead(
                Service.MarkNotificationReadRequest.newBuilder().addIds(id).setRead(true),
            ))
            unreadPrivateNotices = unreadPrivateNotices - id
        }
    }

    suspend fun conversations(): List<NgaConversation> = serialized {
        val conversations = linkedMapOf<String, NgaConversation>()
        val unread = unreadPrivateNotices.values.toSet()
        for (page in 1..4) {
            val response = Service.ShortMessageListResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setShortMessageList(
                    Service.ShortMessageListRequest.newBuilder().setPage(page),
                ),
            ))
            for (message in response.messagesList) {
                if (!validRemoteId(message.id)) continue
                val participants = message.idsList.zip(message.userNamesList)
                    .filter { (id, _) -> id != currentUid }
                    .map { (_, name) -> name.displayName() }
                    .distinct()
                val summary = participants.joinToString("、").ifBlank { message.fromName }
                conversations.putIfAbsent(message.id, NgaConversation(
                    id = message.id,
                    title = message.subject.ifBlank { summary.ifBlank { "私信" } },
                    summary = summary,
                    unread = message.id in unread,
                ))
            }
            if (!hasMoreMessages(response.pages, page) || response.messagesCount == 0) break
        }
        conversations.values.toList()
    }

    suspend fun conversation(id: String): List<NgaMessage> = serialized {
        require(validRemoteId(id))
        val messages = linkedMapOf<String, NgaMessage>()
        val names = mutableMapOf<String, String>()
        for (page in 1..4) {
            val response = Service.ShortMessageDetailsResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setShortMessageDetails(
                    Service.ShortMessageDetailsRequest.newBuilder().setId(id).setPage(page),
                ),
            ))
            response.usersList.associateTo(names) { user -> user.id to user.name.displayName() }
            for (post in response.postsList) {
                if (!validRemoteId(post.id)) continue
                messages.putIfAbsent(post.id, NgaMessage(
                    id = post.id,
                    author = names[post.authorId] ?: if (post.authorId == currentUid) "我" else "论坛用户",
                    text = post.content.asPlainText().ifBlank { post.subject },
                    publishedAt = post.postDate,
                ))
            }
            if (!hasMoreMessages(response.pages, page) || response.postsCount == 0) break
        }
        messages.values.sortedBy(NgaMessage::publishedAt)
    }

    suspend fun currentProfile(): NgaProfile? = serialized {
        currentUid.takeIf(::validRemoteId)?.let { requestProfile(it, background = false) }
    }

    suspend fun profile(id: String): NgaProfile? {
        if (!validRemoteId(id)) return null
        return serialized { requestProfile(id, background = false) }
    }

    suspend fun enrichTopic(topic: TopicItem, includeImages: Boolean): TopicItem {
        if (topic.destination != null) return topic
        return serialized {
            var avatar = topic.authorAvatar
            var images = topic.previewImages
            if (includeImages && validRemoteId(topic.id) && images.isEmpty()) {
                images = cachedPreview(topic)
            }
            if (avatar.isBlank() && validRemoteId(topic.authorId)) {
                avatar = try {
                    requestProfile(topic.authorId, background = true)?.avatar.orEmpty()
                } catch (error: NgaError) {
                    if (error.signedOut) throw error
                    ""
                }
            }
            topic.copy(authorAvatar = avatar, previewImages = images)
        }
    }

    private suspend fun requestProfile(id: String, background: Boolean): NgaProfile? {
        val now = SystemClock.elapsedRealtime()
        profiles.get(id)?.takeIf { it.expiresAt > now }?.let { return it.result }
        if (background && !reserveBackgroundRequest(previewProfileRequests, now, maximum = 6)) return null
        val response = try {
            Service.RemoteUserResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setRemoteUser(Service.RemoteUserRequest.newBuilder().setUserId(id)),
            ))
        } catch (error: NgaError) {
            if (background && !error.signedOut) profiles.put(id, ProfileCache(null, now + 60_000))
            throw error
        }
        val profile = if (response.hasUser()) {
            val user = response.user
            NgaProfile(user.id.ifBlank { id }, user.name.displayName(), safeAvatar(user.avatarUrl).orEmpty(),
                user.signature.asPlainText(), user.postNum.coerceAtLeast(0))
        } else null
        profiles.put(id, ProfileCache(profile, now + if (profile != null) 15 * 60_000L else 60_000L))
        return profile
    }

    private suspend fun cachedPreview(topic: TopicItem): List<String> {
        val now = SystemClock.elapsedRealtime()
        imagePreviews.get(topic.id)?.takeIf { it.expiresAt > now }?.let { return it.urls }
        val request = Service.TopicDetailsRequest.newBuilder()
            .setTopicId(topic.id).setFav(topic.accessCode).setPage(1)
            .setWebApiStrategy(Service.TopicDetailsRequest.WebApiStrategy.DISABLED)
        val local = try {
            requestDetail(request.setLocalCache(true)).previewImages()
        } catch (error: NgaError) {
            if (error.signedOut) throw error
            emptyList()
        }
        val urls = if (local.isNotEmpty() || !reserveBackgroundRequest(previewDetailRequests, now, maximum = 8)) local
            else {
                // The native preview request suppresses history and page-cache writes.
                try {
                    requestDetail(request.setLocalCache(false).setPreviewOnly(true)).previewImages()
                } catch (error: NgaError) {
                    if (error.signedOut) throw error
                    emptyList()
                }
            }
        imagePreviews.put(topic.id, PreviewCache(urls, now + if (urls.isEmpty()) 30_000L else 5 * 60_000L))
        return urls
    }

    private fun reserveBackgroundRequest(requests: ArrayDeque<Long>, now: Long, maximum: Int): Boolean {
        while (requests.firstOrNull()?.let { now - it >= 60_000 } == true) requests.removeFirst()
        if (requests.size >= maximum) return false
        requests.addLast(now)
        return true
    }

    suspend fun searchForums(query: String): List<ForumItem> {
        val key = query.trim()
        if (key.isEmpty()) return emptyList()
        return serialized {
            Service.ForumSearchResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setForumSearch(Service.ForumSearchRequest.newBuilder().setKey(key)),
            )).forumsList.mapNotNull(::forumItem).distinctBy(ForumItem::key)
        }
    }

    suspend fun searchTopics(query: String): List<TopicItem> {
        val key = query.trim()
        if (key.isEmpty()) return emptyList()
        return serialized {
            val response = Service.TopicSearchResponse.parseFrom(async(
                Service.AsyncRequest.newBuilder().setTopicSearch(
                    Service.TopicSearchRequest.newBuilder().setKey(key).setSearchContent(true).setPage(1),
                ),
            ))
            topicItems(response.topicsList)
        }
    }

    suspend fun reply(topic: TopicItem, content: String) = serialized {
        require(topic.id.matches(NGA_ID) && content.isNotBlank())
        val action = DataModel.PostReplyAction.newBuilder()
            .setOperation(DataModel.PostReplyAction.Operation.REPLY)
            .setPostId(DataModel.PostId.newBuilder().setTid(topic.id).setPid("0"))
        val editor = Service.PostReplyFetchContentResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setPostReplyFetchContent(
                Service.PostReplyFetchContentRequest.newBuilder().setAction(action),
            ),
        ))
        Service.PostReplyResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setPostReply(
                Service.PostReplyRequest.newBuilder().setAction(action.setVerbatim(editor.verbatim)).setContent(content),
            ),
        ))
        Unit
    }

    private suspend fun favoriteFolder(): String {
        defaultFavoriteFolder?.let { return it }
        val folders = Service.FavoriteFolderListResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setFavoriteFolderList(Service.FavoriteFolderListRequest.getDefaultInstance()),
        )).foldersList
        val folder = folders.firstOrNull { it.isDefault && it.id.isNotBlank() }
            ?: folders.firstOrNull { it.id == "1" }
            ?: throw NgaError("NGA", false, "未找到 NGA 的默认收藏夹。")
        return folder.id.also { defaultFavoriteFolder = it }
    }

    private fun topicItems(
        topics: List<DataModel.Topic>,
        forumName: String = "",
        forceFavorite: Boolean = false,
    ): List<TopicItem> = topics.mapNotNull { topicItem(it, forumName, forceFavorite) }.distinctBy(TopicItem::id)

    private fun topicItem(topic: DataModel.Topic, forumName: String = "", forceFavorite: Boolean = false): TopicItem? {
        if (topic.id.isBlank()) return null
        val folder = defaultFavoriteFolder
        val name = topic.parentForum.name.ifBlank { forumName }.ifBlank {
            forumDirectory.firstNotNullOfOrNull { group ->
                group.forums.firstOrNull { it.key == "f:${topic.fid}" }?.name
            }.orEmpty()
        }
        val (title, tags) = topic.subject.titleAndTags()
        return TopicItem(
            id = topic.id,
            title = title,
            author = topic.authorName.displayName(),
            replies = topic.repliesNum.coerceAtLeast(0),
            accessCode = topic.fav,
            destination = if (topic.hasShortcutForum()) forumItem(topic.shortcutForum) else null,
            favored = forceFavorite || if (folder != null) folder in topic.favorFolderIdsList else topic.isFavored,
            forumName = name,
            publishedAt = topic.postDate,
            authorId = topic.authorId.takeIf(::validRemoteId).orEmpty(),
            tags = tags,
        )
    }

    suspend fun clearReadingCache() = serialized { clearNativeCache() }

    suspend fun thread(topic: TopicItem, page: Int, preferWeb: Boolean): ThreadPage {
        val result = serialized {
            val xml = Service.TopicDetailsRequest.WebApiStrategy.DISABLED
            val web = Service.TopicDetailsRequest.WebApiStrategy.ONLY
            val request = Service.TopicDetailsRequest.newBuilder()
                .setTopicId(topic.id)
                .setPage(page)
                .setFav(topic.accessCode)
                .setWebApiStrategy(if (preferWeb) web else xml)
            val response = try {
                requestDetail(request)
            } catch (failure: NgaError) {
                if (failure.signedOut) throw failure
                if (preferWeb || failure.category in setOf("XML Parse", "Missing Field", "XPath Resolve")) {
                    try {
                        requestDetail(request.setWebApiStrategy(if (preferWeb) xml else web))
                    } catch (fallback: NgaError) {
                        if (fallback.signedOut) throw fallback
                        offlineDetail(request, failure)
                    }
                } else if (failure.category in setOf("Network Connection", "Error Response", "NGA")) {
                    offlineDetail(request, failure)
                } else {
                    throw failure
                }
            }
            if (response.isLocalCache && classify("NGA|${response.localReason}").signedOut) {
                throw classify("NGA|${response.localReason}")
            }
            if (page == 1) {
                val previews = response.previewImages()
                imagePreviews.put(topic.id, PreviewCache(previews, SystemClock.elapsedRealtime() + 5 * 60_000L))
            }
            response
        }
        val users = result.inPlaceUsersList.associateBy { it.id }
        val posts = result.repliesList.map { post ->
            val user = users[post.authorId]
            val author = user?.name?.displayName() ?: when {
                post.id.pid == "0" -> topic.author
                else -> "论坛用户"
            }
            PostItem(
                id = post.id.pid.ifBlank { "floor-${post.floor}" },
                floor = post.floor,
                author = author,
                body = post.content.toBlocks(),
                avatar = user?.avatarUrl?.let(::safeAvatar),
                postedAt = post.postDate,
                authorId = post.authorId.takeIf(::validRemoteId).orEmpty(),
            )
        }.distinctBy(PostItem::id)
        val mappedTopic = topicItem(result.topic, result.forumName)?.let { mapped ->
            val avatar = users[result.topic.authorId]?.avatarUrl?.let(::safeAvatar)
            mapped.copy(
                authorAvatar = avatar ?: topic.authorAvatar,
                previewImages = if (page == 1) result.previewImages() else topic.previewImages,
            )
        }
        return ThreadPage(posts, result.pages.coerceAtLeast(1), result.isLocalCache, mappedTopic)
    }

    private suspend fun requestTopics(id: DataModel.ForumId, page: Int): Service.TopicListResponse =
        Service.TopicListResponse.parseFrom(async(
            Service.AsyncRequest.newBuilder().setTopicList(
                Service.TopicListRequest.newBuilder().setId(id).setPage(page),
            ),
        ))

    private suspend fun offlineDetail(
        request: Service.TopicDetailsRequest.Builder,
        cause: NgaError,
    ): Service.TopicDetailsResponse = try {
        requestDetail(request.setLocalCache(true))
    } catch (_: NgaError) {
        throw cause
    }

    private suspend fun requestDetail(request: Service.TopicDetailsRequest.Builder): Service.TopicDetailsResponse =
        Service.TopicDetailsResponse.parseFrom(async(Service.AsyncRequest.newBuilder().setTopicDetails(request)))

    private suspend fun clearNativeCache() {
        imagePreviews.evictAll()
        async(Service.AsyncRequest.newBuilder().setCache(
            Service.CacheRequest.newBuilder().setType(DataModel.CacheType.ALL)
                .setOperation(DataModel.CacheOperation.CLEAR),
        ))
    }

    private fun setAuth(session: AuthInfo) {
        defaultFavoriteFolder = null
        profiles.evictAll()
        imagePreviews.evictAll()
        previewProfileRequests.clear()
        previewDetailRequests.clear()
        unreadPrivateNotices = emptyMap()
        sync(Service.SyncRequest.newBuilder().setAuth(Service.AuthRequest.newBuilder().setInfo(session)))
        currentUid = session.uid
    }

    private fun sync(request: Service.SyncRequest.Builder) {
        LogicKt.rustCall(request.build().toByteArray())
    }

    private suspend fun async(request: Service.AsyncRequest.Builder): ByteArray =
        suspendCancellableCoroutine { continuation ->
            LogicKt.rustCallAsync(request.build().toByteArray()) { bytes, error ->
                if (bytes != null && error == null) continuation.resume(bytes)
                else continuation.resumeWithException(classify(error))
            }
        }

    // The JNI contract has no native cancellation handle. Wait for the callback before changing
    // credentials or clearing the cache, even if the screen that started the request has gone away.
    private suspend fun <T> serialized(block: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            calls.withLock {
                withContext(NonCancellable) { block() }
            }
        }
}

private fun classify(error: String?): NgaError {
    val category = error.orEmpty().substringBefore('|')
    val expired = error?.substringAfter('|', "")?.let {
        it.startsWith("未登录") || it.startsWith("未登入") || it.startsWith("请先登录")
    } == true
    val message = when {
        expired -> "NGA 登录已失效，请重新登录。"
        category == "Network Connection" -> "暂时无法连接 NGA，请检查网络后重试。"
        category == "Error Response" -> "NGA 暂时无法响应，请稍后重试。"
        category == "NGA" -> "NGA 无法读取这项内容，可能需要相应的版面权限。"
        category in setOf("XML Parse", "JSON Parse", "Missing Field") -> "暂时无法解析 NGA 返回的内容。"
        else -> "读取失败，请重试。"
    }
    return NgaError(category, expired, message)
}

private val REMOTE_ID = Regex("[1-9][0-9]*")

private fun validRemoteId(id: String): Boolean = REMOTE_ID.matches(id)

private fun hasMoreMessages(pages: Int, page: Int): Boolean =
    Integer.compareUnsigned(pages, page) > 0

private val LEADING_TAG = Regex(
    """^\s*(?:\[([^\[\]\r\n]{1,40})\]|【([^【】\r\n]{1,40})】|［([^［］\r\n]{1,40})］|〔([^〔〕\r\n]{1,40})〕)\s*""",
)
private val IMAGE_EXTENSION = Regex("""\.(?:jpe?g|png|gif|webp|avif|bmp|heic)$""", RegexOption.IGNORE_CASE)

private fun DataModel.Subject.titleAndTags(): Pair<String, List<String>> {
    val provided = tagsList.map { it.trim().trim('[', ']', '【', '】', '［', '］', '〔', '〕').trim() }
        .filter(String::isNotBlank).distinct()
    val original = content.trim()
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

private fun DataModel.PostContent.asPlainText(): String =
    plainText(spansList).trim().ifBlank { raw.replace("<br/>", "\n").trim() }

private fun Service.TopicDetailsResponse.previewImages(): List<String> {
    val first = repliesList.firstOrNull { it.id.pid == "0" } ?: return emptyList()
    val embedded = first.content.toBlocks().filterIsInstance<ContentBlock.Image>().map { it.url }
    val attachments = first.attachmentsList.mapNotNull { attachment ->
        val path = Uri.parse(attachment.url).path.orEmpty()
        if (attachment.type.startsWith("image", ignoreCase = true) || IMAGE_EXTENSION.containsMatchIn(path)) {
            safeImage(attachment.url)
        } else null
    }
    return (embedded + attachments).distinct().take(3)
}

private fun safeAvatar(raw: String): String? {
    val url = raw.trim()
    return when {
        url.startsWith("/avatars/") -> safeImage("https://img.nga.cn$url")
        url.startsWith("avatars/") -> safeImage("https://img.nga.cn/$url")
        url.startsWith("./avatars/") -> safeImage("https://img.nga.cn/${url.removePrefix("./")}")
        else -> safeImage(url)
    }
}

private val NGA_ID = Regex("-?[0-9]+")

private fun ForumItem.nativeId(): DataModel.ForumId {
    val (kind, id) = key.split(':', limit = 2)
    require(id.matches(NGA_ID) && kind in setOf("f", "s"))
    return DataModel.ForumId.newBuilder().apply {
        if (kind == "s") stid = id else fid = id
    }.build()
}

private fun forumItem(forum: DataModel.Forum): ForumItem? {
    val key = when {
        forum.id.stid.matches(NGA_ID) -> "s:${forum.id.stid}"
        forum.id.fid.matches(NGA_ID) -> "f:${forum.id.fid}"
        else -> return null
    }
    return ForumItem(key, forum.name.ifBlank { "版面 ${key.substringAfter(':')}" }, safeImage(forum.iconUrl).orEmpty())
}

private fun DataModel.UserName.displayName(): String =
    anonymous.ifBlank { normal }.ifBlank { "论坛用户" }

private fun DataModel.PostContent.toBlocks(): List<ContentBlock> {
    val result = mutableListOf<ContentBlock>()
    val text = StringBuilder()
    fun flushText() {
        text.toString().trim().takeIf(String::isNotEmpty)?.let { result.add(ContentBlock.Text(it)) }
        text.clear()
    }

    fun appendSpan(span: DataModel.Span) {
        when {
            span.hasPlain() -> text.append(span.plain.text)
            span.hasBreakLine() -> text.append('\n')
            span.hasSticker() -> text.append(" [表情] ")
            span.hasTagged() -> {
                val tagged = span.tagged
                val body by lazy { plainText(tagged.spansList).trim() }
                when (tagged.tag) {
                    "quote", "collapse", "img", "url" -> {
                        val attribute = tagged.attributesList.firstOrNull().orEmpty()
                        val block = when (tagged.tag) {
                            "quote" -> ContentBlock.Quote(body)
                            "collapse" -> ContentBlock.Fold(attribute.ifBlank { "折叠内容" }, body)
                            "img" -> safeImage(body.ifBlank { attribute })?.let(ContentBlock::Image)
                            else -> safeLink(attribute.ifBlank { body })?.let {
                                ContentBlock.Link(body.ifBlank { it }, it)
                            }
                        }
                        if (block != null) {
                            flushText()
                            result.add(block)
                        } else if (body.isNotBlank()) {
                            text.append(body)
                        }
                    }
                    "table", "tr", "list", "*" -> {
                        tagged.spansList.forEach(::appendSpan)
                        text.append('\n')
                    }
                    "td", "th" -> {
                        tagged.spansList.forEach(::appendSpan)
                        text.append(' ')
                    }
                    else -> tagged.spansList.forEach(::appendSpan)
                }
            }
        }
    }

    spansList.forEach(::appendSpan)
    flushText()
    return result.ifEmpty { listOf(ContentBlock.Text(raw.replace("<br/>", "\n").ifBlank { "（空楼层）" })) }
}

private fun plainText(spans: List<DataModel.Span>): String = buildString {
    for (span in spans) {
        when {
            span.hasPlain() -> append(span.plain.text)
            span.hasBreakLine() -> append('\n')
            span.hasSticker() -> append("[表情]")
            span.hasTagged() && span.tagged.tag == "img" -> append("[图片]")
            span.hasTagged() -> append(plainText(span.tagged.spansList))
        }
    }
}

private fun safeLink(raw: String): String? {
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

private fun safeImage(raw: String): String? {
    val url = when {
        raw.startsWith("./mon_") -> "https://img.nga.cn/attachments/${raw.removePrefix("./")}"
        raw.startsWith("mon_") -> "https://img.nga.cn/attachments/$raw"
        raw.startsWith("/attachments/") -> "https://img.nga.cn$raw"
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("http://") -> "https://${raw.removePrefix("http://")}"
        else -> raw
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
