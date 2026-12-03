package com.bugenzhao.mnga

import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element

internal class NgaWebActions(private val web: NgaWebApi) {
    fun favoriteForums(session: NgaSession): List<ForumItem> {
        val result = web.request("/nuke.php", ForumFavorite, session, mapOf("action" to "get"))
        val rows = result.favoriteRows()
        val forums = rows.mapNotNull(JSONObject::toForum).distinctBy(ForumItem::key)
        if (rows.isNotEmpty() && forums.isEmpty()) invalidFavorites()
        return forums
    }

    fun setFavoriteForum(session: NgaSession, forum: ForumItem, favorite: Boolean) {
        val id = forum.key.substringAfter(':', "")
        require(when (forum.key.substringBefore(':')) {
            "f" -> id.matches(BoardId)
            "s" -> id.matches(PositiveId)
            else -> false
        })
        val form = mapOf("action" to if (favorite) "add" else "del", "fid" to id)
        web.request("/nuke.php", ForumFavorite, session, form)
    }

    fun favoriteFolder(session: NgaSession): String {
        val result = web.request("/nuke.php", topicFavorite("list_folder") + ("page" to "1"), session)
        val folders = result.favoriteRows().filter { it.optString("id").matches(PositiveId) }
        val folder = folders.firstOrNull { it.has("default") }
            ?: folders.firstOrNull { it.optString("id") == "1" }
            ?: throw NgaError("NGA", false, "未找到 NGA 的默认收藏夹。")
        return folder.optString("id")
    }

    fun setFavoriteTopic(session: NgaSession, folder: String, topic: TopicItem, favorite: Boolean) {
        require(folder.matches(PositiveId) && topic.id.matches(PositiveId))
        val action = if (favorite) "add" else "del"
        val idKey = if (favorite) "tid" else "tidarray"
        web.request("/nuke.php", topicFavorite(action), session, mapOf(idKey to topic.id, "folder" to folder))
    }

    fun reply(session: NgaSession, topic: TopicItem, content: String) {
        require(topic.id.matches(PositiveId) && content.isNotBlank())
        val editor = mapOf("action" to "reply", "tid" to topic.id, "pid" to "0")
        web.requestXml("/post.php", editor, session)

        // This endpoint accepts the reply settings and UTF-8 content as query parameters.
        // After submission, a connection or parsing error cannot establish whether NGA posted the reply.
        val submit = editor + mapOf("step" to "2", "post_content" to encodeReply(content))
        val response = try {
            web.requestXml("/post.php", submit, session)
        } catch (failure: NgaError) {
            if (failure.signedOut || failure.category == "NGA") throw failure
            replyOutcomeUnknown()
        }
        val message = response.childText("__MESSAGE").ifBlank { response.childText("error") }
        val confirmed = ReplySuccess.any { it in message } ||
            (response.childText("tid") == topic.id && response.childText("pid").matches(PositiveId))
        if (!confirmed) replyOutcomeUnknown()
    }

    private fun topicFavorite(action: String) = mapOf("__lib" to "topic_favor_v2", "__act" to action)

    private companion object {
        val PositiveId = Regex("[1-9][0-9]*")
        val BoardId = Regex("-?[1-9][0-9]*")
        val ForumFavorite = mapOf("__lib" to "forum_favor2", "__act" to "forum_favor")
        val ReplySuccess = listOf("完毕", "发帖成功", "回帖成功", "回复成功")
    }
}

private fun JSONObject.favoriteRows(): List<JSONObject> {
    val collection: Any? = when (val data = opt("data")) {
        is JSONArray -> if (data.length() == 0) return emptyList() else data.opt(0)
        is JSONObject -> if (data.length() == 0) return emptyList() else data.opt("0")
        else -> invalidFavorites()
    }
    return when (collection) {
        is JSONArray -> List(collection.length()) { collection.optJSONObject(it) }.filterNotNull()
        is JSONObject -> collection.keys().asSequence().mapNotNull(collection::optJSONObject).toList()
        else -> invalidFavorites()
    }
}

private fun invalidFavorites(): Nothing = throw NgaError("Web API", false, "暂时无法读取 NGA 收藏。")

private fun replyOutcomeUnknown(): Nothing =
    throw NgaError("Reply Outcome Unknown", false, "无法确认回帖是否已发出。请先查看帖子，再决定是否重试。")

private fun Element.childText(name: String): String {
    for (index in 0 until childNodes.length) {
        val child = childNodes.item(index) as? Element ?: continue
        if (child.tagName == name) return child.textContent.trim()
    }
    return ""
}

private fun encodeReply(content: String): String = buildString(content.length) {
    for (unit in content) {
        // Legacy NGA interprets numeric entities as UTF-16 code units.
        val escaped = unit.isSurrogate() || unit == '\u200D' || unit in '\uFE00'..'\uFE0F' || unit in '\u2600'..'\u27BF'
        if (escaped) append("&#").append(unit.code).append(';') else append(unit)
    }
}
