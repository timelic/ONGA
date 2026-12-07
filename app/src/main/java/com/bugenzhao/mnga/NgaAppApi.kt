package com.bugenzhao.mnga

import android.net.Uri
import android.text.Html
import android.util.Base64
import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** NGA's first-party read endpoints. The session stays on the NGA origin. */
internal class NgaAppApi {
    fun thread(
        session: NgaSession?, topic: TopicItem, page: Int, ownerId: String?, anonymousOnly: Boolean = false,
    ): JSONObject {
        if (!topic.id.matches(PositiveId)) invalidResponse()
        val form = mutableMapOf("tid" to topic.id, "page" to page.toString())
        if (topic.accessCode.matches(FavoriteAccessCode)) form["fav"] = topic.accessCode
        if (ownerId != null) form["uid"] = ownerId
        if (anonymousOnly) form["opt"] = "512"
        return request("/app_api.php?__lib=post&__act=list", form, session)
    }

    fun messageList(session: NgaSession, page: Int): JSONObject =
        request("/app_api.php?__lib=message&__act=list", mapOf("page" to page.toString()), session)

    fun messageDetail(session: NgaSession, id: String, page: Int): JSONObject {
        require(id.matches(PositiveId))
        return request("/app_api.php?__lib=message&__act=detail", mapOf("did" to id, "page" to page.toString()), session)
    }

    fun groups(): List<ForumGroup> {
        val envelope = request("/app_api.php?__lib=home&__act=category")
        val categories = envelope.optJSONArray("result") ?: invalidResponse()
        val directory = categories.objects().mapNotNull { category ->
            val name = category.string("name").htmlText()
            val forums = category.optJSONArray("groups")?.objects().orEmpty().flatMap { group ->
                group.optJSONArray("forums")?.objects().orEmpty().mapNotNull { it.toForum() }
            }.distinctBy(ForumItem::key)
            if (name.isBlank() || forums.isEmpty()) null else ForumGroup(name, forums)
        }
        return directory.ifEmpty { invalidResponse() }
    }

    fun avatar(id: String, session: NgaSession?): String? {
        require(id.matches(PositiveId))
        val response = request("/nuke.php?__lib=ucp&__act=get_avatar&__output=14&uid=$id", session = session)
        val result = response.optJSONArray("result") ?: invalidResponse()
        return (result.opt(0) as? String)?.let(::safeAvatar)
    }

    fun profile(id: String, session: NgaSession?): NgaProfile {
        if (!id.matches(PositiveId)) invalidResponse()
        val user = request("/nuke.php?__lib=ucp&__act=get&__output=14&uid=$id", session = session)
            .optJSONArray("result")?.optJSONObject(0) ?: invalidResponse()
        val name = user.string("username").htmlText()
        if (user.string("uid") != id || name.isBlank()) invalidResponse()
        val avatar = safeAvatar(user.string("avatar")) ?: try {
            avatar(id, session)
        } catch (error: NgaError) {
            if (error.signedOut) throw error
            null
        }
        val signature = user.string("signature").ifBlank { user.string("sign") }
            .replace("<br/>", "\n").replace(SignatureTag, "").htmlText()
        val info = user.optJSONArray("more_info")
        var likes = 0
        var gifts = 0
        if (info != null) for (i in 0 until info.length()) {
            val entry = info.optJSONObject(i) ?: continue
            when (entry.optInt("type")) {
                8 -> likes = entry.optInt("data").coerceAtLeast(0)
                9 -> gifts = entry.optInt("data").coerceAtLeast(0)
            }
        }
        return NgaProfile(id, name, avatar.orEmpty(), signature, user.optInt("posts", user.optInt("postnum")).coerceAtLeast(0),
            group = user.string("group").htmlText(),
            followingCount = user.optInt("follow_num", user.optInt("follow_to_num", 0)).coerceAtLeast(0),
            followersCount = user.optInt("follow_by_num", 0).coerceAtLeast(0), likesCount = likes, giftsCount = gifts,
            followed = user.optInt("follow", user.optInt("followed", 0)) > 0 || user.optBoolean("followed", false))
    }

    fun hotTopics(channel: HotChannel, page: Int, session: NgaSession?, forumName: (String) -> String): HotPage {
        return if (channel == HotChannel.Recommended) {
            recommendedTopics(page, session, forumName)
        } else {
            require(page == 1)
            val result = request("/nuke.php?__lib=load_topic&__act=load_topic_reply_ladder2&__output=14" +
                "&opt=6&catid=${channel.category}", session = session).optJSONArray("result") ?: invalidResponse()
            val rows = result.optJSONArray(0) ?: invalidResponse()
            val prefix = result.optJSONObject(3)?.string("attach_pre").orEmpty()
            val boards = result.optJSONObject(1)
            val topics = rows.topics(prefix, "") { id -> boards?.string(id).orEmpty().ifBlank { forumName(id) } }
            HotPage(topics.filter { it.destination == null }, hasMore = false)
        }
    }

    private fun recommendedTopics(page: Int, session: NgaSession?, forumName: (String) -> String): HotPage {
        val result = request("/nuke.php?__lib=app_inter&__act=recmd_topic&__output=14&opt=&page=$page",
            session = session).optJSONArray("result") ?: invalidResponse()
        val rows = result.optJSONArray(0) ?: invalidResponse()
        val boards = result.optJSONObject(1)
        val pagination = result.optJSONObject(2)
        if (rows.length() > 0 && pagination?.optInt("currentPage", page) != page) invalidResponse()
        val pageSize = pagination?.optInt("perPage", 20)?.coerceAtLeast(1) ?: 20
        val topics = rows.objects().mapNotNull { row ->
            val data = row.optJSONObject("topic") ?: return@mapNotNull null
            val topic = data.toTopic("", "") { id -> boards?.string(id).orEmpty().ifBlank { forumName(id) } }
                ?.takeIf { it.destination == null } ?: return@mapNotNull null
            val title = row.string("subject").htmlText().ifBlank { topic.title }
            val summary = Html.fromHtml(row.string("thread_abstract"), Html.FROM_HTML_MODE_LEGACY).toString().trim()
            val cover = safeImage(row.string("thread_icon"))
            topic.copy(
                title = title,
                summary = summary,
                previewImages = (listOfNotNull(cover) + topic.previewImages).distinct().take(3),
            )
        }.distinctBy(TopicItem::id)
        return HotPage(topics, hasMore = topics.isNotEmpty() && rows.length() >= pageSize)
    }

    fun topics(session: NgaSession, forum: ForumItem, page: Int, forumName: (String) -> String): TopicPage {
        val (kind, id) = forum.key.split(':', limit = 2)
        val list = subjectList(session, "list", mapOf(
            "fid" to if (kind == "f") id else "",
            "stid" to if (kind == "s") id else "",
            "page" to page.toString(),
            "order_by" to "lastpostdesc",
            "recommend" to "0",
        ))
        val rows = list.data.getJSONArrayOrEmpty("data")
        val subforumRows = list.data.optJSONArray("subForum")?.objects().orEmpty()
        val subforumIndex = buildAppSubforumIndex(subforumRows)
        val results = rows.topics(list.data.string("attachPrefix"), forum.name, subforumIndex, boardName = forumName)
        val current = list.envelope.optInt("currentPage", page).takeIf { it > 0 } ?: page
        val total = list.envelope.optLong("total", -1)
        if (current != page && rows.length() != 0) invalidResponse()
        // The app's list advances until it has consumed the total or the server returns an empty page.
        val pageSize = list.envelope.optInt("perPage", 0).takeIf { it > 0 }
        val more = rows.length() > 0 && when {
            total < 0 -> true
            pageSize != null -> current.toLong() * pageSize < total
            current == 1 -> rows.length() < total
            else -> true
        }
        val subforums = subforumRows.mapNotNull { it.toForum() }.distinctBy(ForumItem::key)
        return TopicPage(results, if (more) page + 1 else page, subforums)
    }

    fun searchTopics(
        session: NgaSession, query: String, forum: ForumItem?, forumName: (String) -> String,
    ): List<TopicItem> {
        val scope = forum?.searchScopeParameter()
        val parameters = mapOf("key" to query, "page" to "1", "table" to "7")
        val list = subjectList(session, "search", if (scope == null) parameters else parameters + scope)
        val raw = list.data.getJSONArrayOrEmpty("data")
        val rows = if (scope == null) raw else JSONArray(raw.objects().filter {
            scope.matchesSearchBoard(it.string(scope.first))
        })
        return rows.topics(list.data.string("attachPrefix"), forum?.name.orEmpty(), boardName = forumName)
    }

    fun searchForums(session: NgaSession, query: String): List<ForumItem> {
        val envelope = request("/app_api.php?__lib=forum&__act=search", mapOf("key" to query), session)
        val rows = envelope.optJSONArray("result") ?: invalidResponse()
        val forums = rows.objects().mapNotNull { it.toForum() }.distinctBy(ForumItem::key)
        if (forums.isEmpty() && rows.length() > 0) invalidResponse()
        return forums
    }

    fun favoriteForums(session: NgaSession): List<ForumItem> {
        val envelope = request("/nuke.php?__lib=forum_favor2&__act=get&__output=14", session = session)
        val groups = envelope.optJSONArray("result") ?: invalidResponse()
        return (0 until groups.length()).flatMap { index ->
            val rows = groups.optJSONArray(index) ?: invalidResponse()
            val forums = rows.objects().mapNotNull { it.toForum() }
            if (forums.isEmpty() && rows.length() > 0) invalidResponse()
            forums
        }.distinctBy(ForumItem::key)
    }

    private data class SubjectList(val envelope: JSONObject, val data: JSONObject)

    private fun subjectList(session: NgaSession, action: String, parameters: Map<String, String>): SubjectList {
        val envelope = request("/app_api.php?__lib=subject&__act=$action", parameters, session)
        return SubjectList(envelope, envelope.optJSONObject("result") ?: invalidResponse())
    }

    private fun request(path: String, form: Map<String, String>? = null, session: NgaSession? = null): JSONObject {
        val connection = URL("https://bbs.nga.cn$path").openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4_000
            connection.readTimeout = 5_000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (session != null) {
                val token = session.token
                if (!session.uid.matches(PositiveId) || token.isEmpty() || token.any { it <= ' ' || it == ';' || it == ',' || it >= '\u007f' }) {
                    invalidResponse()
                }
                connection.setRequestProperty("Cookie", "ngaPassportUid=${session.uid}; ngaPassportCid=$token")
            }
            if (form != null) {
                val encoded = form.entries.joinToString("&") { (key, value) ->
                    "$key=${URLEncoder.encode(value, "UTF-8")}"
                }.toByteArray(Charsets.UTF_8)
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                connection.setFixedLengthStreamingMode(encoded.size)
                connection.outputStream.use { it.write(encoded) }
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) invalidResponse()
            val json = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (output.size() + size > MaxBodyBytes) invalidResponse()
                    output.write(buffer, 0, size)
                }
                JSONObject(output.toString("UTF-8"))
            }
            if (json.optInt("code", -1) != 0) {
                val message = json.string("msg")
                if (session != null && (message.startsWith("未登录") || message.startsWith("请先登录") ||
                        message.startsWith("你必须先登录论坛") || message.startsWith("登录已失效"))) {
                    throw NgaError("App API", true, "NGA 登录已失效，请重新登录。")
                }
                invalidResponse()
            }
            return json
        } catch (_: IOException) {
            throw NgaError("Network Connection", false, "暂时无法连接 NGA，请检查网络后重试。")
        } catch (_: JSONException) {
            invalidResponse()
        } finally {
            connection.disconnect()
        }
    }
}

private const val MaxBodyBytes = 2 * 1024 * 1024
private val BoardId = Regex("-?[1-9][0-9]*")
private val PositiveId = Regex("[1-9][0-9]*")
internal fun ForumItem.searchScopeParameter(): Pair<String, String> {
    val id = key.substringAfter(':', "")
    return when (key.substringBefore(':')) {
        "s" -> "stid" to id.also { require(it.matches(PositiveId)) }
        "f" -> "fid" to id.also { require(it.matches(BoardId)) }
        else -> throw IllegalArgumentException("Invalid board key")
    }
}

/** NGA omits the subforum ID on some valid search rows. The search request remains scoped by stid. */
internal fun Pair<String, String>.matchesSearchBoard(returnedId: String): Boolean =
    returnedId == second || (first == "stid" && returnedId.isBlank())

private val FavoriteAccessCode = Regex("[A-Fa-f0-9]+")
private val SignatureTag = Regex("""\[/?(?:b|i|u|s|size|color|font|url|quote|align)(?:=[^\]\r\n]*)?\]""", RegexOption.IGNORE_CASE)
private const val AttachmentPrefix = "https://img.nga.cn/attachments/"
private val AttachmentExtension = Regex("""\.(?:jpe?g|png|gif|webp|avif|bmp|heic)$""", RegexOption.IGNORE_CASE)

private fun invalidResponse(): Nothing =
    throw NgaError("App API", false, "NGA 客户端接口暂时无法读取。")

private fun JSONObject.string(key: String): String = if (isNull(key)) "" else optString(key)

private fun JSONObject.getJSONArrayOrEmpty(key: String): JSONArray =
    optJSONArray(key) ?: if (has(key) && isNull(key)) JSONArray() else invalidResponse()

private fun JSONArray.objects(): List<JSONObject> = List(length(), ::optJSONObject).filterNotNull()

internal fun JSONObject.appFloorVotes(topicId: String): Map<String, PostVotes> =
    optJSONArray("result")?.objects().orEmpty().mapNotNull { row ->
        val pid = row.string("pid")
        if (row.string("tid") != topicId || pid != "0" && !PositiveId.matches(pid)) return@mapNotNull null
        pid to row.appVotes()
    }.toMap()

private fun JSONObject.appVotes() = PostVotes(
    likes = string("vote_good").toIntOrNull()?.coerceAtLeast(0),
    dislikes = string("vote_bad").toIntOrNull()?.coerceAtLeast(0),
)

private const val ForumIconBase = "https://img4.nga.cn/ngabbs/nga_classic/f/app/"

internal data class SubforumMeta(val forum: ForumItem, val description: String = "")

internal class SubforumIndex(
    val byKey: Map<String, SubforumMeta> = emptyMap(),
    val byMirrorTid: Map<String, SubforumMeta> = emptyMap(),
)

private fun buildAppSubforumIndex(rows: List<JSONObject>): SubforumIndex {
    if (rows.isEmpty()) return SubforumIndex()
    val byKey = LinkedHashMap<String, SubforumMeta>()
    val byMirrorTid = LinkedHashMap<String, SubforumMeta>()
    for (row in rows) {
        val forum = row.toForum() ?: continue
        val description = row.string("info").ifBlank { row.string("description") }.htmlText()
        val meta = SubforumMeta(forum, description)
        byKey.putIfAbsent(forum.key, meta)
        val mirrorTid = row.string("mirror_tid").ifBlank { row.string("tid") }
            .ifBlank { row.string("stid") }
            .takeIf(PositiveId::matches)
        if (mirrorTid != null) byMirrorTid.putIfAbsent(mirrorTid, meta)
    }
    return SubforumIndex(byKey, byMirrorTid)
}

/**
 * Decodes NGA's base64 `topic_misc` binary records (`[tag: u8][value: be i32]`).
 * Tag `3` stores the mirror target board `fid` (can be negative).
 */
internal fun decodeTopicMiscMirrorFid(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val bytes = try {
        val normalized = trimmed.replace('-', '+').replace('_', '/')
        Base64.decode(normalized, Base64.DEFAULT)
    } catch (_: IllegalArgumentException) {
        return null
    }
    var offset = 0
    while (offset + 5 <= bytes.size) {
        val tag = bytes[offset].toInt() and 0xFF
        val value = ((bytes[offset + 1].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 8) or
            (bytes[offset + 4].toInt() and 0xFF)
        if (tag == 3 && value != 0) return value.toString()
        offset += 5
    }
    return null
}

private fun JSONObject.extractMirrorFid(): String? {
    val array = optJSONArray("topic_misc_var")
    if (array != null && array.length() > 0) {
        val first = array.optString(0).trim()
        if (first.matches(BoardId)) return first
    }
    val obj = optJSONObject("topic_misc_var")
    if (obj != null) {
        for (key in listOf("0", "1")) {
            val candidate = obj.string(key).trim()
            if (candidate.matches(BoardId)) return candidate
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val candidate = obj.string(keys.next()).trim()
            if (candidate.matches(BoardId)) return candidate
        }
    }
    return decodeTopicMiscMirrorFid(string("topic_misc"))?.takeIf(BoardId::matches)
}

private fun JSONArray.topics(
    prefix: String, board: String,
    subforums: SubforumIndex = SubforumIndex(),
    boardName: (String) -> String,
): List<TopicItem> {
    val topics = objects().mapNotNull { it.toTopic(prefix, board, subforums, boardName) }.distinctBy(TopicItem::id)
    if (topics.isEmpty() && length() > 0) invalidResponse()
    return topics
}

private fun JSONObject.toTopic(
    prefix: String, board: String,
    subforums: SubforumIndex = SubforumIndex(),
    boardName: (String) -> String,
): TopicItem? {
    val id = string("quote_from").takeIf(PositiveId::matches) ?: string("tid").takeIf(PositiveId::matches) ?: return null
    val subject = string("subject").htmlText()
    if (subject.isBlank()) return null
    val (title, tags) = subject.titleAndTags()
    val rawAuthor = optJSONObject("author")
    val authorId = string("authorid").ifBlank { rawAuthor?.string("uid").orEmpty() }
    val authorName = rawAuthor?.string("username").orEmpty().ifBlank { string("author").takeIf { rawAuthor == null }.orEmpty() }
        .htmlText()
    val anonymous = authorId.startsWith('-') || authorName.startsWith("#anony_")
    val flags = optLong("type")
    val alias = when {
        flags and 0x8000L != 0L -> "s:$id"
        flags and 0x200000L != 0L -> extractMirrorFid()?.let { "f:$it" }
            ?: subforums.byMirrorTid[id]?.forum?.key
        else -> null
    }
    val destinationMeta = alias?.let { subforums.byKey[it] }
    val destination = alias?.let { key ->
        val icon = destinationMeta?.forum?.iconUrl?.takeIf(String::isNotBlank)
            ?: "$ForumIconBase${key.substringAfter(':')}.png"
        ForumItem(key, title, icon)
    }
    val parent = optJSONObject("parent")?.string("2").orEmpty()
        .ifBlank { optJSONArray("parent")?.optString(2).orEmpty() }
    val accessCode = Uri.parse(string("tpcurl")).takeIf { it.isHierarchical }
        ?.getQueryParameter("fav")?.takeIf(FavoriteAccessCode::matches).orEmpty()
    val media = optJSONArray("attachs") ?: optJSONObject("post")?.optJSONArray("attachs")
    val attachments = media?.objects().orEmpty()
        .mapNotNull { listImage(prefix, it.string("attachurl")) }.distinct().take(3)
    val postDate = optLong("postdate")
    val lastPost = optLong("lastpost")
    return TopicItem(
        id = id,
        title = title,
        author = if (authorName.startsWith("#anony_")) "匿名用户" else authorName.ifBlank { "论坛用户" },
        replies = optInt("replies").coerceAtLeast(0),
        summary = destinationMeta?.description.orEmpty(),
        accessCode = accessCode,
        destination = destination,
        favored = optInt("favored") != 0 || optBoolean("favored"),
        forumName = parent.htmlText().ifBlank { string("forumname").htmlText() }
            .ifBlank { board }.ifBlank { boardName(string("fid")).htmlText() },
        forumKey = ngaForumKey(string("fid"), string("stid")),
        publishedAt = if (destination != null && lastPost > 0L) lastPost else postDate,
        authorAvatar = if (anonymous) "" else sequenceOf(
            string("authoravatar"), string("author_avatar"), string("avatar"), rawAuthor?.string("avatar").orEmpty(),
        ).firstNotNullOfOrNull(::safeAvatar).orEmpty(),
        authorId = authorId.takeIf { !anonymous && it.matches(PositiveId) }.orEmpty(),
        anonymousAuthor = anonymous,
        tags = tags,
        previewImages = attachments,
    )
}

internal fun JSONObject.toForum(): ForumItem? {
    val stid = string("stid").takeIf(PositiveId::matches)
    val fid = string("fid").ifBlank { string("id") }.takeIf(BoardId::matches)
    val key = stid?.let { "s:$it" } ?: fid?.let { "f:$it" } ?: return null
    val name = string("name").ifBlank { string("forumname") }.htmlText()
    if (name.isBlank()) return null
    val icon = safeImage(string("icon")) ?: safeImage(string("icon_url"))
        ?: "https://img4.nga.cn/ngabbs/nga_classic/f/app/${string("id").takeIf(BoardId::matches) ?: key.substringAfter(':')}.png"
    return ForumItem(key, name, icon)
}

private fun listImage(prefix: String, path: String): String? {
    val source = path.trim()
    if (source.isEmpty()) return null
    val alreadyAbsolute = source.startsWith("https://") || source.startsWith("http://") || source.startsWith("//")
    val base = prefix.trim().ifBlank { AttachmentPrefix }.trimEnd('/') + "/"
    val url = safeImage(if (alreadyAbsolute) source else when {
        source.startsWith("/attachments/") -> source
        else -> base + source.removePrefix("./").trimStart('/')
    }) ?: return null
    return url.takeIf { AttachmentExtension.containsMatchIn(Uri.parse(it).path.orEmpty()) }
}

private fun String.htmlText(): String =
    if ('&' in this) Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim() else trim()


internal fun JSONObject.appAnonymousOwnerHint(): String? =
    string("tauthorid").takeIf { it.startsWith('-') && it.drop(1).matches(PositiveId) }

internal fun JSONObject.toAppThreadPage(
    source: TopicItem, requestedPage: Int, ownerId: String? = null, anonymousOnly: Boolean = false,
): ThreadPage {
    val rows = optJSONArray("result") ?: invalidResponse()
    val actualPage = optInt("currentPage")
    val totalPage = optInt("totalPage")
    if (actualPage < 1 || totalPage < actualPage) invalidResponse()
    val rootId = string("tauthorid")
    val rawName = string("tauthor").htmlText()
    val anonymous = anonymousOnly || source.anonymousAuthor || rootId.startsWith('-') || rawName.startsWith("#anony_")
    val rootAuthor = if (anonymous) {
        source.author.takeUnless { it.isBlank() || it.startsWith("#anony_") } ?: "匿名楼主"
    } else rawName.ifBlank { source.author }
    val prefix = string("attachPrefix")
    val authorAliases = mutableSetOf<String>()
    val posts = rows.objects().map { row ->
        val id = row.string("pid")
        val floor = row.optInt("lou", -1)
        if (row.string("tid") != source.id || floor < 0 || (id != "0" && !id.matches(PositiveId))) invalidResponse()
        val author = row.optJSONObject("author")
        val uid = author?.string("uid").orEmpty()
        val name = author?.string("username").orEmpty().htmlText()
        val hidden = uid.startsWith('-') || name.startsWith("#anony_") || (floor == 0 && anonymous)
        if (anonymousOnly) {
            if (!hidden) invalidResponse()
            if (name.isNotBlank()) authorAliases.add(name)
        } else if (ownerId != null && uid != ownerId) {
            invalidResponse()
        }
        val poll = parseThreadPoll(row.string("vote"), source.id)
        val blocks = ngaPostBody(row.string("content"), hasPoll = poll != null)
        val pictured = blocks.inlineImageUrls()
        val attachments = row.optJSONArray("attches")?.objects().orEmpty().mapNotNull { item ->
            listImage(prefix, item.string("attachurl"))?.takeIf(pictured::add)?.let(ContentBlock::Image)
        }
        PostItem(
            id = id,
            floor = floor,
            author = when {
                floor == 0 -> rootAuthor
                hidden -> name.takeUnless { it.isBlank() || it.startsWith("#anony_") } ?: "匿名用户"
                else -> name.ifBlank { "论坛用户" }
            },
            body = blocks + attachments,
            avatar = if (hidden) null else safeAvatar(author?.string("avatar").orEmpty()),
            postedAt = row.optLong("postdatetimestamp"),
            authorId = uid.takeIf { !hidden && it.matches(PositiveId) }.orEmpty(),
            votes = row.appVotes(),
            poll = poll,
        )
    }.distinctBy(PostItem::id)
    if (authorAliases.size > 1) invalidResponse()
    if (posts.isEmpty() && (ownerId == null && !anonymousOnly || rows.length() > 0)) invalidResponse()
    if (posts.isNotEmpty() && requestedPage == 1 && (ownerId == null || anonymousOnly) &&
        posts.none { it.floor == 0 }
    ) invalidResponse()
    val title = string("tsubject").htmlText()
    val root = posts.firstOrNull { it.floor == 0 }
    val rowCount = optInt("vrows", -1)
    val topic = source.copy(
        title = title.takeIf(String::isNotBlank)?.titleAndTags()?.first ?: source.title,
        author = rootAuthor,
        authorId = if (anonymous) "" else rootId.takeIf(PositiveId::matches) ?: root?.authorId.orEmpty().ifBlank { source.authorId },
        anonymousAuthor = anonymous,
        authorAvatar = if (anonymous) "" else root?.avatar ?: source.authorAvatar,
        forumName = string("forum_name").htmlText().ifBlank { source.forumName },
        forumKey = ngaForumKey(string("fid").ifBlank { string("forum_id") }, string("stid"))
            .ifBlank { source.forumKey },
        replies = if (ownerId == null && !anonymousOnly && rowCount > 0) rowCount - 1 else source.replies,
    )
    return ThreadPage(posts, totalPage, cached = false, topic = topic,
        requestedPage = requestedPage, actualPage = actualPage, rows = rowCount.coerceAtLeast(0))
}
