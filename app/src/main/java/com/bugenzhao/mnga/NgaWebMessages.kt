package com.bugenzhao.mnga

import android.content.Context
import android.text.Html
import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// The repository serializes the local read-state updates and account changes.
internal class NgaWebMessages(private val web: NgaWebApi, context: Context) {
    private val saved = context.getSharedPreferences("nga-notices-v1", Context.MODE_PRIVATE)

    fun notifications(session: NgaSession): List<NoticeItem> {
        val data = web.request(
            "/nuke.php",
            mapOf("__lib" to "noti", "__act" to "get_all"),
            session,
        ).messageData()
        val fetched = (0..2).flatMap { slot ->
            data.member("0").member(slot.toString()).objects().mapNotNull { it.toNotice() }
        }
        val previous = savedNotices(session).associateBy(NoticeItem::id)
        val retained = (fetched.map { notice -> notice.copy(read = previous[notice.id]?.read == true) } + previous.values)
            .distinctBy(NoticeItem::id)
            .sortedByDescending(NoticeItem::publishedAt)
            .take(MaxSavedNotices)
        if (retained != previous.values.toList()) writeNotices(session, retained)
        return retained
    }

    fun markNoticeRead(session: NgaSession, id: String) {
        val notices = savedNotices(session)
        if (notices.any { it.id == id && !it.read }) {
            writeNotices(session, notices.map { if (it.id == id) it.copy(read = true) else it })
        }
    }

    fun conversations(session: NgaSession): List<NgaConversation> {
        val unread = savedNotices(session).filterNot(NoticeItem::read).mapNotNullTo(mutableSetOf(), NoticeItem::conversationId)
        val conversations = linkedMapOf<String, NgaConversation>()
        for (page in 1..MaxMessagePages) {
            val data = messageRequest(session, "list", page)
            val rows = data.member("0").objects()
            for (row in rows) {
                val id = row.string("mid").takeIf(RemoteId::matches) ?: continue
                val summary = participants(row.string("all_user")).filterKeys { it != session.uid }.values
                    .distinct().joinToString("、").ifBlank { row.string("from_username").displayName() }
                conversations.putIfAbsent(id, NgaConversation(
                    id = id,
                    title = row.string("subject").displayText().ifBlank { summary.ifBlank { "私信" } },
                    summary = summary,
                    unread = id in unread,
                ))
            }
            if (rows.isEmpty() || !data.member("nextPage").hasNextPage()) break
        }
        return conversations.values.toList()
    }

    fun conversation(session: NgaSession, id: String): List<NgaMessage> {
        require(RemoteId.matches(id))
        val messages = linkedMapOf<String, NgaMessage>()
        val names = mutableMapOf<String, String>()
        for (page in 1..MaxMessagePages) {
            val data = messageRequest(session, "read", page, id)
            val detail = data.member("0") as? JSONObject ?: invalidMessages()
            names.putAll(participants(detail.string("allUsers")))
            for (user in detail.opt("userInfo").objects()) {
                val uid = user.string("uid").takeIf(RemoteId::matches) ?: continue
                val name = user.string("username").displayName().takeIf(String::isNotBlank) ?: continue
                names[uid] = name
            }
            val rows = detail.opt("allmsgs").objects()
            for (row in rows) {
                val messageId = row.string("id").takeIf(RemoteId::matches) ?: continue
                val authorId = row.string("from")
                messages.putIfAbsent(messageId, NgaMessage(
                    id = messageId,
                    author = names[authorId] ?: if (authorId == session.uid) "我" else "论坛用户",
                    text = row.string("content").messageText().ifBlank { row.string("subject").displayText() },
                    publishedAt = row.optLong("time"),
                ))
            }
            if (rows.isEmpty() || !detail.opt("nextPage").hasNextPage()) break
        }
        return messages.values.sortedBy(NgaMessage::publishedAt)
    }

    private fun messageRequest(session: NgaSession, action: String, page: Int, id: String? = null): Any? {
        val parameters = mutableMapOf(
            "__lib" to "message", "__act" to "message", "act" to action, "page" to page.toString(),
        )
        if (id != null) parameters["mid"] = id
        return web.request("/nuke.php", parameters, session).messageData()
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

private const val MaxMessagePages = 4
private const val MaxSavedNotices = 300
private val RemoteId = Regex("[1-9][0-9]*")

private fun JSONObject.messageData(): Any? {
    if (!has("data")) invalidMessages()
    return when (val value = opt("data")) {
        is JSONObject, is JSONArray -> value
        null, JSONObject.NULL -> null
        else -> invalidMessages()
    }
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

private fun JSONObject.toNotice(): NoticeItem? {
    val type = optInt("0", -1)
    val postedAt = optLong("9").takeIf { it > 0 } ?: return null
    val name = string("2").displayName().ifBlank { "论坛用户" }
    val target = string("6")
    val postId = string("7").takeIf(RemoteId::matches) ?: "0"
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
        summary = string("5").displayText(),
        topicId = target.takeIf { kind == NoticeKind.Interaction && RemoteId.matches(it) },
        page = optInt("10", 1).coerceAtLeast(1),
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
