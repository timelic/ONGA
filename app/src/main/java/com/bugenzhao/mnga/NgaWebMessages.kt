package com.bugenzhao.mnga

import android.content.Context
import android.text.Html
import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// The repository serializes the local read-state updates and account changes.
internal class NgaWebMessages(private val web: NgaWebApi, private val app: NgaAppApi, context: Context) {
    private val saved = context.getSharedPreferences("nga-notices-v1", Context.MODE_PRIVATE)

    fun notifications(session: NgaSession): List<NoticeItem> {
        val data = web.request(
            "/nuke.php",
            mapOf("__lib" to "noti", "__act" to "get_all"),
            session,
        ).messageData()
        val groups = data.member("0") ?: data
        val fetched = listOf("reply", "msg", "sys").flatMapIndexed { slot, label ->
            (groups.member(label) ?: groups.member(slot.toString())).rows().mapNotNull { it.toNotice() }
        }
        val previous = savedNotices(session).associateBy(NoticeItem::id)
        val retained = (fetched.map { notice -> notice.copy(read = previous[notice.id]?.read == true) } + previous.values)
            .distinctBy(NoticeItem::id)
            .sortedByDescending(NoticeItem::publishedAt)
            .take(MaxSavedNotices)
        if (retained != previous.values.toList()) writeNotices(session, retained)
        return retained
    }

    fun markRead(session: NgaSession, noticeId: String? = null, conversationId: String? = null): List<NoticeItem> {
        val notices = savedNotices(session)
        val updated = notices.map { notice ->
            val matches = when {
                noticeId != null -> notice.id == noticeId
                conversationId != null -> notice.conversationId == conversationId
                else -> true
            }
            if (matches && !notice.read) notice.copy(read = true) else notice
        }
        if (notices != updated) writeNotices(session, updated)
        return updated
    }

    fun conversations(session: NgaSession, page: Int): MessagePage<NgaConversation> {
        val unread = savedNotices(session).filterNot(NoticeItem::read).mapNotNullTo(mutableSetOf(), NoticeItem::conversationId)
        return appOrWeb(
            appRead = {
                val data = app.messageList(session, page)
                val result = data.opt("result").messageCollection()
                val next = data.opt("nextPage")
                MessagePage(result.mapNotNull { it.toConversation(session.uid, unread) },
                    result.isNotEmpty() && (next == null || next.hasNextPage()))
            },
            webRead = {
                val data = messageRequest(session, mapOf("act" to "list", "page" to page.toString())).messageData()
                val raw = data.member("0")
                val rows = if (raw == null && data.member("nextPage") == null) data.emptyWebRows() else raw.messageCollection()
                MessagePage(rows.mapNotNull { it.toConversation(session.uid, unread) },
                    rows.isNotEmpty() && data.member("nextPage").hasNextPage())
            },
        )
    }

    fun conversation(session: NgaSession, id: String, page: Int): MessagePage<NgaMessage> {
        require(RemoteId.matches(id))
        return appOrWeb(
            appRead = {
                val data = app.messageDetail(session, id, page)
                val rows = data.opt("result").messageCollection()
                val users = data.opt("userInfo").messageUsers() + participants(data.string("allUsers"))
                val next = data.opt("nextPage")
                MessagePage(rows.mapNotNull { it.toMessage(session.uid, users) },
                    rows.isNotEmpty() && (next == null || next.hasNextPage()))
            },
            webRead = {
                val data = messageRequest(session, mapOf("act" to "read", "mid" to id, "page" to page.toString())).messageData()
                val detail = data.member("0") as? JSONObject ?: invalidMessages()
                val users = participants(detail.string("allUsers")) + detail.opt("userInfo").messageUsers()
                val rows = detail.opt("allmsgs")?.messageCollection().orEmpty()
                MessagePage(rows.mapNotNull { it.toMessage(session.uid, users) },
                    rows.isNotEmpty() && detail.opt("nextPage").hasNextPage())
            },
        )
    }

    fun send(session: NgaSession, draft: MessageDraft) {
        require(draft.canSend)
        val fields = mapOf(
            "subject" to encodeNgaSubmitText(draft.subject.trim()),
            "content" to encodeNgaSubmitText(draft.body),
        )
        val target = if (draft.conversationId == null) {
            mapOf("act" to "new", "to" to draft.recipientNames.joinToString(" "))
        } else {
            require(RemoteId.matches(draft.conversationId))
            mapOf("act" to "reply", "mid" to draft.conversationId)
        }
        // A submission is attempted once. A connection failure can occur after NGA accepted it.
        web.request("/nuke.php", MessageEndpoint + target, session, form = fields, allowEmptyResult = false)
    }

    private fun messageRequest(session: NgaSession, fields: Map<String, String>): JSONObject =
        web.request("/nuke.php", MessageEndpoint + fields, session)

    private inline fun <T> appOrWeb(appRead: () -> T, webRead: () -> T): T = try {
        appRead()
    } catch (failure: NgaError) {
        if (failure.category == "Network Connection") throw failure
        webRead()
    }

    private fun savedNotices(session: NgaSession): List<NoticeItem> {
        require(RemoteId.matches(session.uid))
        val encoded = saved.getString(session.uid, null) ?: return emptyList()
        return try {
            JSONArray(encoded).objects().mapNotNull { it.savedNotice() }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun writeNotices(session: NgaSession, notices: List<NoticeItem>) {
        require(RemoteId.matches(session.uid))
        val array = JSONArray()
        notices.forEach { array.put(it.savedJson()) }
        saved.edit().putString(session.uid, array.toString()).apply()
    }
}

private val MessageEndpoint = mapOf("__lib" to "message", "__act" to "message")
private const val MaxSavedNotices = 300
private val RemoteId = Regex("[1-9][0-9]*")

private fun JSONObject.messageData(): Any? {
    if (!has("data")) invalidMessages()
    val value = opt("data")
    if (value == null || value == JSONObject.NULL) return null
    return if (value is JSONObject || value is JSONArray) value else invalidMessages()
}

private fun invalidMessages(): Nothing =
    throw NgaError("NGA", false, "暂时无法读取 NGA 消息。")

private fun Any?.member(name: String): Any? = when (this) {
    is JSONObject -> opt(name)
    is JSONArray -> name.toIntOrNull()?.let(::opt)
    else -> null
}

private fun Any?.objects(): List<JSONObject> = when (this) {
    is JSONObject -> keys().asSequence().mapNotNull(::optJSONObject).toList()
    is JSONArray -> List(length(), ::optJSONObject).filterNotNull()
    else -> emptyList()
}

private fun JSONObject.string(name: String): String = if (isNull(name)) "" else optString(name)

private fun Any?.hasNextPage(): Boolean = when (this) {
    null, JSONObject.NULL, false -> false
    is Number -> toLong() > 0
    is String -> isNotBlank() && this != "0" && this != "false"
    else -> true
}

private fun participants(raw: String): Map<String, String> =
    raw.split('\t').chunked(2).mapNotNull { pair ->
        val id = pair.firstOrNull()?.takeIf(RemoteId::matches) ?: return@mapNotNull null
        val name = pair.getOrNull(1)?.displayName()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        id to name
    }.toMap()

private fun Any?.rows(): List<Any> = when (this) {
    is JSONArray -> (0 until length()).mapNotNull { opt(it).takeIf { row -> row is JSONArray || row is JSONObject } }
    is JSONObject -> keys().asSequence().mapNotNull { opt(it).takeIf { row -> row is JSONArray || row is JSONObject } }.toList()
    else -> emptyList()
}

private fun Any?.messageCollection(): List<JSONObject> = when (this) {
    JSONObject.NULL -> emptyList()
    is JSONArray -> objects().also { if (length() != it.size) invalidMessages() }
    is JSONObject -> objects().also { if (length() != it.size) invalidMessages() }
    else -> invalidMessages()
}

private fun Any?.emptyWebRows(): List<JSONObject> =
    if (this == null || this == JSONObject.NULL || this is JSONObject && length() == 0 ||
        this is JSONArray && length() == 0) emptyList() else invalidMessages()

private fun Any?.messageUsers(): Map<String, String> = objects().mapNotNull {
    val id = it.string("uid").takeIf { uid -> uid == "0" || RemoteId.matches(uid) } ?: return@mapNotNull null
    val name = it.string("username").displayName().takeIf(String::isNotBlank) ?: return@mapNotNull null
    id to name
}.toMap()

private fun JSONObject.toConversation(uid: String, unread: Set<String>): NgaConversation? {
    val id = string("did").ifBlank { string("mid") }.takeIf(RemoteId::matches) ?: return null
    val fromId = string("from_uid").ifBlank { string("from") }
    val sender = string("last_from_username").ifBlank { string("from_username") }.displayName()
    val participants = participants(string("all_user")).filterKeys { it != uid }.values
    val system = fromId == "0" || fromId.isBlank() && sender.isBlank() && participants.isEmpty()
    val subject = string("subject").displayText()
    return NgaConversation(
        id = id,
        title = if (system) "系统消息" else sender.ifBlank { participants.joinToString("、").ifBlank { subject.ifBlank { "私信" } } },
        summary = subject,
        unread = id in unread,
        publishedAt = optLong("last_modify").takeIf { it > 0 } ?: optLong("addTime", optLong("time")),
        system = system,
    )
}

private fun JSONObject.toMessage(uid: String, names: Map<String, String>): NgaMessage? {
    val id = string("id").takeIf(RemoteId::matches) ?: return null
    val user = optJSONObject("user")
    val from = string("from").ifBlank { user?.string("uid").orEmpty() }
    val author = user?.string("username").orEmpty().displayName().ifBlank { names[from].orEmpty() }
    return NgaMessage(
        id = id,
        author = author.ifBlank {
            when (from) {
                uid -> "我"
                "0" -> "系统"
                else -> "论坛用户"
            }
        },
        text = string("content").messageText(),
        publishedAt = optLong("addTime", optLong("time")),
        subject = string("subject").displayText(),
    )
}

private fun Any.toNotice(): NoticeItem? {
    fun field(index: Int, name: String): String =
        (member(name) ?: member(index.toString()))?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
    val type = field(0, "type").toIntOrNull() ?: return null
    val postedAt = field(9, "time").toLongOrNull()?.takeIf { it > 0 } ?: return null
    val name = field(2, "from_uname").displayName().ifBlank { "论坛用户" }
    val target = field(6, "about_id")
    val postId = field(7, "about_id2").takeIf(RemoteId::matches) ?: "0"
    val (kind, title) = when (type) {
        1 -> NoticeKind.Interaction to "${name}回复了你的主题"
        2 -> NoticeKind.Interaction to "${name}回复了你"
        3 -> NoticeKind.Interaction to "${name}评论了你的主题"
        4 -> NoticeKind.Interaction to "${name}评论了你的回复"
        7, 8 -> NoticeKind.Interaction to "${name}提到了你"
        10, 11 -> NoticeKind.Private to "${name}发来私信"
        13 -> NoticeKind.System to "举报通知"
        14 -> NoticeKind.System to "举报处理结果"
        17 -> NoticeKind.Interaction to "${name}给你的帖子投了票"
        else -> null to "NGA 通知"
    }
    return NoticeItem(
        id = "$postedAt-$type-$target-$postId",
        title = title,
        summary = field(5, "text").messageText(),
        topicId = target.takeIf { kind == NoticeKind.Interaction && RemoteId.matches(it) },
        page = field(10, "about_id4").toIntOrNull()?.coerceAtLeast(1) ?: 1,
        postId = postId.takeIf { kind == NoticeKind.Interaction },
        publishedAt = postedAt,
        kind = kind,
        conversationId = target.takeIf { kind == NoticeKind.Private && RemoteId.matches(it) },
    )
}

private fun NoticeItem.savedJson() = JSONObject()
    .put("id", id).put("title", title).put("summary", summary)
    .put("topicId", topicId).put("page", page).put("postId", postId).put("read", read)
    .put("publishedAt", publishedAt).put("kind", kind?.name).put("conversationId", conversationId)

private fun JSONObject.savedNotice(): NoticeItem? {
    val id = string("id").takeIf(String::isNotBlank) ?: return null
    return NoticeItem(
        id = id,
        title = string("title"),
        summary = string("summary"),
        topicId = string("topicId").takeIf(RemoteId::matches),
        page = optInt("page", 1).coerceAtLeast(1),
        postId = string("postId").takeIf { it == "0" || RemoteId.matches(it) },
        read = optBoolean("read"),
        publishedAt = optLong("publishedAt"),
        kind = NoticeKind.entries.firstOrNull { it.name == string("kind") },
        conversationId = string("conversationId").takeIf(RemoteId::matches),
    )
}

private fun String.displayName(): String =
    if (startsWith("#anony_")) "匿名用户" else displayText()

private fun String.displayText(): String =
    if ('&' in this) Html.fromHtml(replace("<", "&lt;").replace(">", "&gt;"), Html.FROM_HTML_MODE_LEGACY)
        .toString().trim()
    else trim()

private fun String.messageText(): String =
    if (isBlank()) "" else ngaPostBody(this).messageText().trim()

private fun List<ContentBlock>.messageText(): String = joinToString("\n") { block ->
    when (block) {
        is ContentBlock.Text -> block.text
        is ContentBlock.Quote -> listOf(block.title, block.body.messageText()).filter(String::isNotBlank).joinToString("\n")
        is ContentBlock.Fold -> listOf(block.title, block.body.messageText()).filter(String::isNotBlank).joinToString("\n")
        is ContentBlock.Link -> block.text
        is ContentBlock.Image -> "[图片]"
    }
}
