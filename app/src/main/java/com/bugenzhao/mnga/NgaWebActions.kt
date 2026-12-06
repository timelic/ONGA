package com.bugenzhao.mnga

import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.parser.Parser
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

    fun setFollowUser(session: NgaSession, uid: String, follow: Boolean) {
        require(uid.matches(PositiveId))
        val act = if (follow) "follow" else "unfollow"
        web.request("/nuke.php", mapOf("__lib" to "follow_v2", "__act" to act), session, mapOf("type" to "1", "id" to uid))
    }

    fun vote(session: NgaSession, key: PostVoteKey, vote: PostVote): Int {
        require(key.topicId.matches(PositiveId) && (key.postId == "0" || key.postId.matches(PositiveId)))
        require(vote != PostVote.None)
        val response = web.request("/nuke.php", mapOf(
            "__lib" to "topic_recommend", "__act" to "add",
            "tid" to key.topicId, "pid" to key.postId, "value" to vote.value.toString(),
        ), session)
        return postVoteDelta(response, vote)
    }

    fun submitPoll(session: NgaSession, topicId: String, selected: Set<Long>) {
        require(topicId.matches(PositiveId) && selected.isNotEmpty() && selected.all { it > 0 })
        val response = try {
            web.request("/nuke.php", mapOf("__lib" to "vote", "__act" to "vote"), session, mapOf(
                "tid" to topicId, "voteid" to selected.sorted().joinToString(","), "raw" to "3",
            ), allowEmptyResult = false)
        } catch (failure: NgaError) {
            if (failure.signedOut || failure.category == "NGA") throw failure
            pollOutcomeUnknown()
        }
        if (response.isNull("data") && response.isNull("result")) pollOutcomeUnknown()
    }

    fun reply(session: NgaSession, topic: TopicItem, postId: String, content: String) {
        require(topic.id.matches(PositiveId) && content.isNotBlank())
        require(postId == "0" || postId.matches(PositiveId))
        val editor = mapOf("action" to "reply", "tid" to topic.id, "pid" to postId)
        val context = web.requestXml("/post.php", editor, session)
        val body = replyBody(postId, context.childText("content"), content)

        // After submission, a connection or parsing error cannot establish whether NGA posted the reply.
        val submit = editor + mapOf("step" to "2", "post_content" to encodeNgaSubmitText(body))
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

internal fun postVoteDelta(response: JSONObject, vote: PostVote): Int {
    val data = response.opt("data")
    fun number(index: Int): Int? = when (data) {
        is JSONObject -> data.optString(index.toString()).toIntOrNull()
        is JSONArray -> data.optString(index).toIntOrNull()
        else -> null
    }
    val delta = number(1) ?: number(0)
    return delta?.takeIf { it == vote.value || it == -vote.value || it == vote.value * 2 }
        ?: throw NgaError("Vote Outcome Unknown", false, "暂时无法确认投票结果，请重新打开帖子查看。")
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

private fun pollOutcomeUnknown(): Nothing =
    throw NgaError("Poll Outcome Unknown", false, "暂时无法确认投票是否成功，请刷新帖子后查看。")

private fun replyOutcomeUnknown(): Nothing =
    throw NgaError("Reply Outcome Unknown", false, "无法确认回帖是否已发出。请先查看帖子，再决定是否重试。")

private fun Element.childText(name: String): String {
    for (index in 0 until childNodes.length) {
        val child = childNodes.item(index) as? Element ?: continue
        if (child.tagName == name) return child.textContent.trim()
    }
    return ""
}

internal fun replyBody(postId: String, editorContent: String, draft: String): String {
    if (postId == "0") return draft
    if (editorContent.isBlank()) throw NgaError("NGA", false, "暂时无法读取此楼层的回复信息，请重试。")
    val header = Parser.unescapeEntities(editorContent.decodeNgaEmojiEntities(), false)
    return header.trimEnd() + "\n\n" + draft
}

internal fun encodeNgaSubmitText(content: String): String = buildString(content.length) {
    for (unit in content) {
        // Legacy NGA interprets numeric entities as UTF-16 code units.
        val escaped = unit.isSurrogate() || unit == '\u200D' || unit in '\uFE00'..'\uFE0F' || unit in '\u2600'..'\u27BF'
        if (escaped) append("&#").append(unit.code).append(';') else append(unit)
    }
}
