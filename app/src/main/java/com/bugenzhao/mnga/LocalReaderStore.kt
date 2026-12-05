package com.bugenzhao.mnga

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Used under the repository lock. The reader cache and history are scoped to the current NGA account. */
internal class LocalReaderStore(private val root: File) {
    fun history(account: String): List<TopicItem> {
        val entries = read(File(accountDir(account), "history.json"))?.optJSONArray("topics") ?: return emptyList()
        return (0 until entries.length()).mapNotNull { entries.optJSONObject(it)?.historyTopic() }
    }

    fun writeHistory(account: String, history: List<TopicItem>) {
        val topics = JSONArray()
        history.distinctBy(TopicItem::id).take(100).forEach { topics.put(it.historyJson()) }
        write(File(accountDir(account), "history.json"), JSONObject().put("topics", topics))
    }

    fun threadPage(account: String, topic: TopicItem, page: Int): ThreadPage? {
        val payload = read(pageFile(account, topic.id, page)) ?: return null
        return try {
            val thread = if (payload.optInt("webCacheVersion") == 1) payload.webCachePage(topic, page)
                else payload.toAppThreadPage(topic, page)
            thread?.copy(cached = true)
        } catch (_: NgaError) {
            null
        } catch (_: JSONException) {
            null
        }
    }

    fun writeWebPage(account: String, id: String, thread: ThreadPage) {
        val posts = JSONArray()
        thread.posts.forEach { post ->
            posts.put(JSONObject()
                .put("id", post.id).put("floor", post.floor).put("author", post.author)
                .put("avatar", post.avatar.orEmpty()).put("at", post.postedAt).put("authorId", post.authorId)
                .put("likes", post.votes.likes).put("dislikes", post.votes.dislikes).put("netScore", post.votes.netScore)
                .put("poll", post.poll?.encoded)
                .put("body", JSONArray(post.body.map(ContentBlock::webCacheJson))))
        }
        val payload = JSONObject().put("webCacheVersion", 1).put("posts", posts)
            .put("pages", thread.pages).put("rows", thread.rows).put("topic", thread.topic?.historyJson())
        writePage(account, id, thread.actualPage, payload)
    }

    fun writePage(account: String, id: String, page: Int, payload: JSONObject) {
        val file = pageFile(account, id, page)
        write(file, payload)
        var bytes = 0L
        file.parentFile?.listFiles { item -> item.isFile && item.extension == "json" }?.sortedByDescending(File::lastModified)
            ?.forEachIndexed { index, item ->
                bytes += item.length()
                if (index >= 100 || bytes > 32L * 1024 * 1024) AtomicFile(item).delete()
            }
    }

    fun clear(account: String) {
        if (!accountDir(account).deleteRecursively()) throw IOException("Could not clear the local reader cache")
    }

    fun clearPages(account: String) {
        if (!File(accountDir(account), "pages").deleteRecursively()) throw IOException("Could not clear the local reader pages")
    }

    private fun accountDir(account: String) = File(root, account.takeIf { it.matches(ReaderId) } ?: "guest")

    private fun pageFile(account: String, id: String, page: Int): File {
        require(id.matches(ReaderId) && page > 0)
        return File(File(accountDir(account), "pages"), "$id-$page.json")
    }

    private fun read(file: File): JSONObject? = try {
        JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8))
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun write(file: File, payload: JSONObject) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(payload.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: IOException) {
            atomic.failWrite(stream)
            throw error
        }
    }
}

private val ReaderId = Regex("[1-9][0-9]*")

private fun JSONObject.historyTopic(): TopicItem? {
    val id = optString("id").takeIf(ReaderId::matches) ?: return null
    return TopicItem(
        id, optString("title"), optString("author"), optInt("replies"),
        accessCode = optString("access"),
        favored = optBoolean("favored"),
        forumName = optString("forum"),
        forumKey = optString("forumKey"),
        authorAvatar = optString("avatar"),
        publishedAt = optLong("at"),
        authorId = optString("authorId"),
        tags = optJSONArray("tags")?.let { array -> List(array.length()) { array.optString(it) } }.orEmpty(),
        anonymousAuthor = optBoolean("anonymous"),
    )
}

private fun TopicItem.historyJson(): JSONObject = JSONObject()
    .put("id", id).put("title", title).put("author", author).put("replies", replies)
    .put("access", accessCode).put("favored", favored).put("forum", forumName).put("forumKey", forumKey).put("avatar", authorAvatar)
    .put("at", publishedAt).put("authorId", authorId).put("anonymous", anonymousAuthor).put("tags", JSONArray(tags))

private fun ContentBlock.webCacheJson(): JSONObject = when (this) {
    is ContentBlock.Text -> JSONObject().put("kind", "text").put("text", text).apply {
        if (spans.isNotEmpty()) put("spans", JSONArray(spans.map { span ->
            JSONObject().put("start", span.start).put("end", span.end)
                .put("format", span.format.name).put("value", span.value)
        }))
    }
    is ContentBlock.Quote -> JSONObject().put("kind", "quote").put("title", title)
        .put("body", JSONArray(body.map(ContentBlock::webCacheJson)))
    is ContentBlock.Image -> JSONObject().put("kind", "image").put("url", url)
    is ContentBlock.Link -> JSONObject().put("kind", "link").put("text", text).put("url", url)
    is ContentBlock.Fold -> JSONObject().put("kind", "fold").put("title", title)
        .put("body", JSONArray(body.map(ContentBlock::webCacheJson)))
}

private fun JSONObject.webCacheBlock(depth: Int = 0): ContentBlock? {
    if (depth >= 36) return null
    fun nestedBody(): List<ContentBlock> {
        val nested = optJSONArray("body")
        return if (nested == null) optString("text").takeIf(String::isNotBlank)?.let(::ngaPostBody).orEmpty()
        else (0 until nested.length()).mapNotNull { nested.optJSONObject(it)?.webCacheBlock(depth + 1) }
    }
    return when (optString("kind")) {
        "text" -> {
            val text = optString("text")
            val rawSpans = optJSONArray("spans")
            val spans = if (rawSpans == null) emptyList() else (0 until rawSpans.length()).mapNotNull { index ->
                val span = rawSpans.optJSONObject(index) ?: return@mapNotNull null
                val start = span.optInt("start", -1)
                val end = span.optInt("end", -1)
                val format = PostTextFormat.entries.firstOrNull { it.name == span.optString("format") }
                if (start !in text.indices || end !in start + 1..text.length || format == null) return@mapNotNull null
                PostTextSpan(start, end, format, span.optString("value"))
            }
            ContentBlock.Text(text, spans)
        }
        "quote" -> ContentBlock.Quote(optString("title").ifBlank { "引用内容" }, nestedBody())
        "image" -> safeImage(optString("url"))?.let(ContentBlock::Image)
        "link" -> safeLink(optString("url"))?.let { ContentBlock.Link(optString("text"), it) }
        "fold" -> ContentBlock.Fold(optString("title"), nestedBody())
        else -> null
    }
}

private fun JSONObject.webCachePage(source: TopicItem, page: Int): ThreadPage? {
    val pages = optInt("pages")
    if (page > pages) return null
    val rawPosts = optJSONArray("posts") ?: return null
    val posts = (0 until rawPosts.length()).mapNotNull { index ->
        val post = rawPosts.optJSONObject(index) ?: return@mapNotNull null
        val id = post.optString("id")
        val floor = post.optInt("floor", -1)
        if (floor < 0 || (id != "0" && !ReaderId.matches(id))) return@mapNotNull null
        val body = post.optJSONArray("body") ?: return@mapNotNull null
        PostItem(id, floor, post.optString("author"),
            (0 until body.length()).mapNotNull { body.optJSONObject(it)?.webCacheBlock() },
            safeAvatar(post.optString("avatar")), post.optLong("at"), post.optString("authorId"),
            PostVotes(
                likes = post.optString("likes").toIntOrNull(),
                dislikes = post.optString("dislikes").toIntOrNull(),
                netScore = post.optString("netScore").toIntOrNull(),
            ), poll = parseThreadPoll(post.optString("poll"), source.id))
    }
    if (posts.isEmpty()) return null
    val cachedTopic = optJSONObject("topic")?.historyTopic()?.takeIf { it.id == source.id } ?: source
    return ThreadPage(posts, pages, cached = true, cachedTopic, page, page, optInt("rows"))
}
