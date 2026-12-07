package com.bugenzhao.mnga

import android.net.Uri
import android.util.Log
import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.w3c.dom.Element

internal data class WebThreadAuthor(val uid: String = "", val anonymous: Boolean = false)

internal class NgaWebReader(private val web: NgaWebApi) {
    fun topics(session: NgaSession?, forum: ForumItem, page: Int): TopicPage {
        val id = forum.key.substringAfter(':')
        val parameter = when (forum.key.substringBefore(':')) {
            "s" -> "stid".also { require(id.matches(PositiveWebId)) }
            "f" -> "fid".also { require(id.matches(WebBoardId)) }
            else -> throw IllegalArgumentException("Invalid board key")
        }
        val root = web.requestXml(
            "/thread.php",
            mapOf(parameter to id, "page" to page.toString(), "order_by" to "lastpostdesc", "recommend" to "0"),
            session,
        )
        return root.toTopicPage(page, forum.name)
    }

    fun userTopics(session: NgaSession?, uid: String, page: Int): TopicPage {
        require(uid.matches(PositiveWebId) && page > 0)
        return web.requestXml("/thread.php", mapOf("authorid" to uid, "page" to page.toString()), session).toTopicPage(page)
    }

    fun userReplies(session: NgaSession?, uid: String, page: Int): MessagePage<UserReplyItem> {
        require(uid.matches(PositiveWebId) && page > 0)
        val root = web.requestXml("/thread.php", mapOf("searchpost" to "1", "authorid" to uid, "page" to page.toString()), session)
        val rows = root.child("__T")?.elements().orEmpty().filter { it.tagName == "item" }
        if (root.child("__T") == null && root.child("__ROWS") == null) webReaderError()
        val items = rows.mapNotNull { row ->
            val post = row.child("__P") ?: return@mapNotNull null
            val tid = row.value("tid").takeIf(PositiveWebId::matches) ?: return@mapNotNull null
            val pid = post.value("pid").takeIf(PositiveWebId::matches) ?: return@mapNotNull null
            val blocks = ngaPostBody(post.value("content"))
            val summary = buildList {
                for (block in blocks) {
                    when (block) {
                        is ContentBlock.Text -> if (block.text.isNotBlank()) add(block.text)
                        is ContentBlock.Image -> add("[图片]")
                        is ContentBlock.Link -> if (block.text.isNotBlank()) add(block.text)
                        is ContentBlock.Quote -> add(block.title)
                        is ContentBlock.Fold -> add(block.title)
                    }
                }
            }.joinToString(" ")
            UserReplyItem(pid, tid, Jsoup.parse(row.value("subject").decodeWebText()).text(),
                summary,
                post.value("postdate").toLongOrNull() ?: 0L,
                row.child("parent")?.elements()?.getOrNull(2)?.textContent.orEmpty().decodeWebText(),
                post.value("author").decodeWebText())
        }.distinctBy { it.postId }
        if (rows.isNotEmpty() && items.isEmpty()) webReaderError()
        val total = root.value("__ROWS").toIntOrNull()
        val perPage = root.value("__T__ROWS_PAGE").toIntOrNull()?.takeIf { it > 0 } ?: 35
        return MessagePage(items, if (total != null) page < totalPages(total, perPage) else rows.size >= perPage)
    }

    fun searchTopics(session: NgaSession?, query: String, forum: ForumItem? = null): List<TopicItem> {
        val scope = forum?.searchScopeParameter()
        val parameters = mapOf("key" to query, "page" to "1")
        val root = web.requestXml("/thread.php", if (scope == null) parameters else parameters + scope, session)
        if (root.child("__T") == null && root.child("__ROWS") == null && root.child("__MESSAGE") != null) {
            return emptyList()
        }
        return root.toTopicPage(1, forum?.name.orEmpty(), scope).items
    }

    fun searchForums(session: NgaSession?, query: String): List<ForumItem> =
        web.requestXml("/forum.php", mapOf("key" to query), session)
            .elements().filter { it.tagName == "item" }.mapNotNull(Element::toForum).distinctBy(ForumItem::key)

    fun favoriteTopics(session: NgaSession, folder: String, page: Int): TopicPage {
        require(folder.matches(WebFolderId))
        val root = web.requestXml("/thread.php", mapOf("favor" to folder, "page" to page.toString()), session)
        val result = root.toTopicPage(page)
        return result.copy(items = result.items.map { it.copy(favored = true) })
    }

    fun thread(
        session: NgaSession?,
        topic: TopicItem,
        page: Int,
        preferWeb: Boolean,
        author: WebThreadAuthor? = null,
    ): ThreadPage {
        require(topic.id.matches(PositiveWebId) && page > 0)
        val parameters = buildMap {
            put("tid", topic.id)
            put("page", page.toString())
            if (topic.accessCode.matches(WebFavoriteAccessCode)) put("fav", topic.accessCode)
            if (author?.anonymous == true) {
                put("opt", "512")
            } else if (author != null) {
                require(author.uid.matches(PositiveWebId))
                put("authorid", author.uid)
            }
        }
        // NGA's HTML pagination describes the unfiltered thread. The XML response carries the
        // filtered result count, so author-only pagination always uses XML.
        if (preferWeb && author == null) {
            try {
                val result = web.requestHtml("/read.php", parameters, session).toHtmlThread(topic, page)
                debugReaderRoute("web reader HTML")
                return result
            } catch (error: NgaError) {
                if (error.signedOut) throw error
            }
        }
        val xml = try {
            web.requestXml("/read.php", parameters, session)
        } catch (error: NgaError) {
            if (error.category != "XML Parse") throw error
            web.requestXml("/read.php", parameters + ("__output" to "10"), session)
        }
        val result = xml.toThread(topic, page, author)
        debugReaderRoute("web reader XML")
        return result
    }
}

private val PositiveWebId = Regex("[1-9][0-9]*")
private val WebBoardId = Regex("-?[1-9][0-9]*")
private val WebFloorId = Regex("0|[1-9][0-9]*")
private val WebFolderId = Regex("[0-9]+")
private val WebFavoriteAccessCode = Regex("[A-Fa-f0-9]+")
private const val WebIconPath = "https://img4.nga.cn/ngabbs/nga_classic/f/app/"
private val WebImageExtension = Regex("""\.(?:jpe?g|png|gif|webp|avif|bmp|heic)$""", RegexOption.IGNORE_CASE)

private fun webReaderError(message: String = "暂时无法读取 NGA 网页数据。"): Nothing =
    throw NgaError("Web Reader", false, message)

private fun debugReaderRoute(message: String) {
    if (Log.isLoggable("QitieNGA", Log.DEBUG)) Log.d("QitieNGA", message)
}

private fun Element.elements(): List<Element> = buildList {
    var child = firstChild
    while (child != null) {
        if (child is Element) add(child)
        child = child.nextSibling
    }
}

private fun Element.child(name: String): Element? = elements().firstOrNull { it.tagName == name }

private fun Element.value(name: String): String = child(name)?.textContent.orEmpty().trim()

private fun String.decodeWebText(): String = Parser.unescapeEntities(this, false).trim()

private fun Element.toForum(): ForumItem? {
    val stid = value("stid").takeIf(PositiveWebId::matches)
    val fid = value("fid").ifBlank { value("id") }.takeIf(WebBoardId::matches)
    val name = value("name").decodeWebText()
    if (name.isBlank()) return null
    val id = stid ?: fid ?: return null
    val key = if (stid != null) "s:$id" else "f:$id"
    val icon = value("id").takeIf(WebBoardId::matches) ?: id
    return ForumItem(key, name, "$WebIconPath$icon.png")
}

private fun Element.toTopicPage(
    page: Int, defaultForum: String = "", scope: Pair<String, String>? = null,
): TopicPage {
    val board = child("__F")
    val forumName = board?.value("name").orEmpty().decodeWebText().ifBlank { defaultForum }
    val rows = value("__ROWS").toIntOrNull()
    val topics = child("__T")?.elements().orEmpty().filter { row ->
        row.tagName == "item" && (scope == null || scope.matchesSearchBoard(row.value(scope.first)))
    }
    if (rows == null && child("__T") == null) webReaderError()
    val subforumByKey = LinkedHashMap<String, SubforumMeta>()
    val subforumByMirrorTid = LinkedHashMap<String, SubforumMeta>()
    val subforums = board?.child("sub_forums")?.elements().orEmpty().mapNotNull { sub ->
        val values = sub.elements()
        val id = values.firstOrNull()?.textContent.orEmpty().trim()
        val name = values.getOrNull(1)?.textContent.orEmpty().decodeWebText()
        val description = values.getOrNull(2)?.textContent.orEmpty().decodeWebText()
        val mirrorTid = values.getOrNull(3)?.textContent.orEmpty().trim().takeIf(PositiveWebId::matches)
        val isBoard = sub.tagName == "item"
        val valid = if (isBoard) id.matches(WebBoardId) else id.matches(PositiveWebId)
        if (valid && name.isNotBlank()) {
            val forum = ForumItem(if (isBoard) "f:$id" else "s:$id", name, "$WebIconPath$id.png")
            val meta = SubforumMeta(forum, description)
            subforumByKey.putIfAbsent(forum.key, meta)
            if (mirrorTid != null) subforumByMirrorTid.putIfAbsent(mirrorTid, meta)
            forum
        } else null
    }.distinctBy(ForumItem::key)
    val subforumIndex = SubforumIndex(subforumByKey, subforumByMirrorTid)
    val items = topics.mapNotNull { it.toTopic(forumName, subforumIndex) }.distinctBy(TopicItem::id)
    if (topics.isNotEmpty() && items.isEmpty()) webReaderError()
    return TopicPage(items, totalPages(rows ?: items.size, value("__T__ROWS_PAGE").toIntOrNull() ?: 35).coerceAtLeast(page), subforums)
}

private fun Element.toTopic(defaultForum: String = "", subforums: SubforumIndex = SubforumIndex()): TopicItem? {
    val id = value("quote_from").takeIf(PositiveWebId::matches) ?: value("tid").takeIf(PositiveWebId::matches) ?: return null
    val (title, tags) = value("subject").decodeWebText().titleAndTags()
    val uid = value("authorid")
    val name = value("author").decodeWebText()
    val anonymous = webAnonymous(uid, name)
    val type = value("type").toLongOrNull() ?: 0L
    val destinationKey = when {
        type and 0x8000L != 0L -> "s:$id"
        type and 0x200000L != 0L -> child("topic_misc_var")?.elements()?.firstOrNull()
            ?.textContent?.trim()?.takeIf(WebBoardId::matches)?.let { "f:$it" }
            ?: decodeTopicMiscMirrorFid(value("topic_misc"))?.takeIf(WebBoardId::matches)?.let { "f:$it" }
            ?: subforums.byMirrorTid[id]?.forum?.key
        else -> null
    }
    val destinationMeta = destinationKey?.let { subforums.byKey[it] }
    val destination = destinationKey?.let { key ->
        val icon = destinationMeta?.forum?.iconUrl?.takeIf(String::isNotBlank)
            ?: "$WebIconPath${key.substringAfter(':')}.png"
        ForumItem(key, title, icon)
    }
    val parent = child("parent")?.elements()?.getOrNull(2)?.textContent.orEmpty().decodeWebText()
    val access = Uri.parse(value("tpcurl")).takeIf(Uri::isHierarchical)?.getQueryParameter("fav")
        ?.takeIf(WebFavoriteAccessCode::matches).orEmpty()
    val pictures = child("attachs")?.elements().orEmpty().mapNotNull { webAttachment(it.value("attachurl")) }
        .distinct().take(3)
    val postDate = value("postdate").toLongOrNull() ?: 0L
    val lastPost = value("lastpost").toLongOrNull() ?: 0L
    return TopicItem(
        id = id,
        title = title,
        author = webDisplayName(name, anonymous, root = true),
        replies = value("replies").toIntOrNull()?.coerceAtLeast(0) ?: 0,
        summary = destinationMeta?.description.orEmpty(),
        accessCode = access,
        destination = destination,
        forumName = parent.ifBlank { defaultForum },
        forumKey = ngaForumKey(value("fid"), value("stid")),
        publishedAt = if (destination != null && lastPost > 0L) lastPost else postDate,
        authorId = uid.takeIf { !anonymous && it.matches(PositiveWebId) }.orEmpty(),
        tags = tags,
        previewImages = pictures,
        anonymousAuthor = anonymous,
    )
}

private data class WebUser(val name: String, val avatar: String)
private data class WebPost(
    val pid: String,
    val floor: Int,
    val uid: String,
    val time: Long,
    val body: String,
    val attachments: List<String>,
    val votes: PostVotes,
    val poll: ThreadPoll? = null,
)

private data class WebThread(
    val topic: TopicItem,
    val ownerId: String,
    val posts: List<WebPost>,
    val users: Map<String, WebUser>,
    val rows: Int,
    val pages: Int,
    val actualPage: Int,
    val ownerAlias: String = "",
)

private fun Element.toThread(source: TopicItem, requestedPage: Int, author: WebThreadAuthor?): ThreadPage {
    val data = child("__T") ?: webReaderError()
    if (data.value("tid") != source.id) webReaderError()
    val forum = child("__F")
    val forumName = forum?.let { it.value("name").ifBlank { it.textContent.trim() } }.orEmpty().decodeWebText()
    val parsed = data.toTopic(forumName) ?: webReaderError()
    val topic = parsed.copy(forumKey = parsed.forumKey.ifBlank { forum?.toForum()?.key.orEmpty() })
    val rows = value("__ROWS").toIntOrNull()?.coerceAtLeast(0) ?: webReaderError()
    val pages = totalPages(rows, value("__R__ROWS_PAGE").toIntOrNull() ?: 20)
    val users = child("__U")?.elements().orEmpty().mapNotNull {
        val uid = it.value("uid").ifBlank { it.tagName.removePrefix("_").takeIf(WebBoardId::matches).orEmpty() }
        if (uid.isBlank()) null else uid to WebUser(it.value("username").decodeWebText(), it.value("avatar"))
    }.toMap()
    val posts = child("__R")?.elements().orEmpty().map {
        val id = it.value("pid")
        val floor = it.value("lou").toIntOrNull() ?: webReaderError()
        if (it.value("tid") != source.id || floor < 0 || !id.matches(WebFloorId)) webReaderError()
        WebPost(id, floor, it.value("authorid"), it.value("postdatetimestamp").toLongOrNull() ?: 0,
            it.child("content")?.textContent.orEmpty(),
            it.child("attachs")?.elements().orEmpty().mapNotNull { node -> webAttachment(node.value("attachurl")) },
            PostVotes(netScore = it.value("score").toIntOrNull()),
            parseThreadPoll(it.value("vote"), source.id))
    }
    return WebThread(topic, data.value("authorid"), posts, users, rows, pages, requestedPage.coerceAtMost(pages),
        data.value("author").decodeWebText()).toThreadPage(source, requestedPage, author)
}

private fun WebThread.toThreadPage(source: TopicItem, wanted: Int, author: WebThreadAuthor?): ThreadPage {
    val root = posts.firstOrNull { it.floor == 0 }
    val leadId = ownerId.ifBlank { root?.uid.orEmpty() }
    val lead = root?.let { users[it.uid] } ?: users[leadId]
    val hiddenRoot = topic.anonymousAuthor || source.anonymousAuthor || author?.anonymous == true ||
        webAnonymous(leadId, lead?.name.orEmpty())
    if (author == null && (posts.isEmpty() || actualPage == 1 && root == null)) webReaderError()
    val anonymousOnly = author?.anonymous == true
    if (anonymousOnly) {
        // In opt=512 results the site can use a distinct pseudonym per post.
        // The server selects the floors; reject any response containing a visible identity.
        if ((actualPage == 1 && root == null) || posts.any { !webAnonymous(it.uid, users[it.uid]?.name.orEmpty()) }) {
            webReaderError("NGA 未返回仅匿名楼主的结果。")
        }
    } else if (author != null && posts.any { it.uid != author.uid }) {
        webReaderError("NGA 未返回仅楼主的结果。")
    }
    val ownerName = if (anonymousOnly) {
        webDisplayName(ownerAlias.ifBlank { lead?.name.orEmpty() }, hidden = true, root = true)
    } else null
    val mappedPosts = posts.map {
        val user = users[it.uid]
        val name = user?.name.orEmpty()
        val hidden = webAnonymous(it.uid, name) || (it.floor == 0 && hiddenRoot)
        val body = ngaPostBody(it.body, hasPoll = it.poll != null)
        val included = body.inlineImageUrls()
        PostItem(
            id = it.pid,
            floor = it.floor,
            author = ownerName ?: if (it.floor == 0 && name.isBlank() && !hidden) topic.author
                else webDisplayName(name, hidden, it.floor == 0),
            body = body + it.attachments.filter(included::add).map(ContentBlock::Image),
            avatar = user?.avatar?.let(::safeAvatar)?.takeUnless { hidden },
            postedAt = it.time,
            authorId = it.uid.takeIf { id -> !hidden && id.matches(PositiveWebId) }.orEmpty(),
            votes = it.votes,
            poll = it.poll,
        )
    }.distinctBy(PostItem::id).sortedBy(PostItem::floor)
    val merged = source.copy(
        title = topic.title.ifBlank { source.title },
        tags = topic.tags.ifEmpty { source.tags },
        author = ownerName ?: if (lead != null) webDisplayName(lead.name, hiddenRoot, root = true)
            else if (hiddenRoot) topic.author.takeIf { topic.anonymousAuthor } ?: "匿名楼主"
            else topic.author.takeUnless { it == "论坛用户" } ?: source.author,
        replies = if (author == null) topic.replies else source.replies,
        accessCode = source.accessCode.ifBlank { topic.accessCode },
        forumName = topic.forumName.ifBlank { source.forumName },
        forumKey = topic.forumKey.ifBlank { source.forumKey },
        publishedAt = topic.publishedAt.takeIf { it > 0 } ?: source.publishedAt,
        authorAvatar = if (hiddenRoot) "" else lead?.avatar?.let(::safeAvatar) ?: source.authorAvatar,
        authorId = if (hiddenRoot) "" else leadId.takeIf(PositiveWebId::matches) ?: source.authorId,
        anonymousAuthor = hiddenRoot,
    )
    return ThreadPage(mappedPosts, pages, false, merged, wanted, actualPage, rows)
}

private fun totalPages(rows: Int, perPage: Int): Int {
    val size = perPage.coerceAtLeast(1)
    return ((rows.toLong() + size - 1) / size).toInt().coerceAtLeast(1)
}

private fun webAttachment(path: String): String? = safeImage(path)?.takeIf {
    WebImageExtension.containsMatchIn(Uri.parse(it).path.orEmpty())
}

private fun webAnonymous(uid: String, name: String): Boolean = uid.startsWith('-') || name.startsWith("#anony_")

private fun webDisplayName(name: String, hidden: Boolean, root: Boolean): String {
    if (!hidden) return name.ifBlank { "论坛用户" }
    return webAnonymousAlias(name) ?: if (root) "匿名楼主" else "匿名用户"
}

private const val AliasStems = "甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥"
private const val AliasNames =
    "王李张刘陈杨黄吴赵周徐孙马朱胡林郭何高罗郑梁谢宋唐许邓冯韩曹曾彭萧蔡潘田董袁于余叶蒋杜苏魏程吕丁沈任姚卢傅钟姜崔谭廖范汪陆金石戴贾韦夏邱方侯邹熊孟秦白江阎薛尹段雷黎史龙陶贺顾毛郝龚邵万钱严赖覃洪武莫孔汤向常温康施文牛樊葛邢安齐易乔伍庞颜倪庄聂章鲁岳翟殷詹申欧耿关兰焦俞左柳甘祝包宁尚符舒阮柯纪梅童凌毕单季裴霍涂成苗谷盛曲翁冉骆蓝路游辛靳管柴蒙鲍华喻祁蒲房滕屈饶解牟艾尤阳时穆农司卓古吉缪简车项连芦麦褚娄窦戚岑景党宫费卜冷晏席卫米柏宗瞿桂全佟应臧闵苟邬边卞姬师和仇栾隋商刁沙荣巫寇桑郎甄丛仲虞敖巩明佘池查麻苑迟邝"

private fun webAnonymousAlias(name: String): String? {
    if (!name.startsWith("#anony_")) return null
    val hex = name.removePrefix("#anony_")
    if (hex.length != 32) return null
    val chars = CharArray(6)
    for (i in chars.indices) {
        val isStem = i == 0 || i == 3
        val alphabet = if (isStem) AliasStems else AliasNames
        val offset = 2 * i
        val index = hex.substring(if (isStem) offset else offset - 1, offset + 1).toIntOrNull(16) ?: return null
        chars[i] = alphabet[index.coerceIn(alphabet.indices)]
    }
    return chars.concatToString()
}

private fun String.toHtmlThread(source: TopicItem, requestedPage: Int): ThreadPage {
    val document = Jsoup.parse(decodeNgaEmojiEntities(), "https://bbs.nga.cn/read.php")
    document.outputSettings().prettyPrint(false)
    val script = document.select("script").joinToString("\n") { it.data() }
    val tid = script.assignment("__CURRENT_TID")
    val actualPage = script.assignment("__CURRENT_PAGE")?.toIntOrNull()?.takeIf { it > 0 } ?: webReaderError()
    if (tid != source.id) webReaderError()
    val defaults = script.jsCalls("commonui.postArg.setDefault").firstOrNull() ?: webReaderError()
    val owner = defaults.getOrNull(3).orEmpty().jsLiteral()
    val replies = defaults.getOrNull(11)?.jsLiteral()?.toIntOrNull()?.coerceAtLeast(0) ?: webReaderError()
    val perPage = defaults.getOrNull(13)?.jsLiteral()?.toIntOrNull()?.takeIf { it > 0 } ?: 20
    val rows = (replies.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val pages = totalPages(rows, perPage).coerceAtLeast(actualPage)
    val users = script.htmlUsers()
    val metadata = script.jsCalls("commonui.postArg.proc").mapNotNull { args ->
        val floor = args.firstOrNull()?.jsLiteral()?.toIntOrNull() ?: return@mapNotNull null
        if (args.size < 15) return@mapNotNull null
        floor to args
    }.toMap()
    val polls = script.jsCalls("commonui.vote").mapNotNull { args ->
        val floor = Regex("""\$\(['"]votec(\d+)['"]\)""").matchEntire(args.firstOrNull().orEmpty())
            ?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
        if (args.getOrNull(1)?.jsLiteral() != source.id) return@mapNotNull null
        floor to parseThreadPoll(args.getOrNull(2).orEmpty().jsLiteral(), source.id)
    }.toMap()
    val posts = document.select("tr.postrow").map { row ->
        val floor = row.selectFirst("a[name^=l]")?.attr("name")?.removePrefix("l")?.toIntOrNull()
            ?: webReaderError()
        val args = metadata[floor] ?: webReaderError()
        val id = args[10].jsLiteral()
        if (!id.matches(WebFloorId) || floor < 0) webReaderError()
        val body = row.getElementById("postcontent$floor")?.html().orEmpty()
        val attachments = row.select("script").asSequence().map { it.data() }
            .filter { "ubbcode.attach.load" in it && "postattach$floor" in it }
            .flatMap { AttachmentUrl.findAll(it) }
            .mapNotNull { webAttachment(it.groupValues[2].jsUnescape()) }.toList()
        val scores = args.getOrNull(15)?.jsLiteral().orEmpty().split(',')
        WebPost(id, floor, args[13].jsLiteral(), args[14].jsLiteral().toLongOrNull() ?: 0, body, attachments,
            PostVotes(netScore = scores.getOrNull(1)?.trim()?.toIntOrNull()), polls[floor])
    }
    val subject = document.getElementById("currentTopicName")?.text().orEmpty().ifBlank {
        document.getElementById("postsubject0")?.text().orEmpty()
    }
    val forumLink = document.getElementById("currentForumName")
    val forumName = forumLink?.text().orEmpty()
    val forumKey = forumLink?.selectFirst("a[href]")?.absUrl("href").orEmpty()
        .ifBlank { forumLink?.absUrl("href").orEmpty() }
        .let { (ngaLink(it) as? NgaLink.Forum)?.key.orEmpty() }
        .ifBlank { ngaForumKey(script.assignment("__CURRENT_FID").orEmpty(), script.assignment("__CURRENT_STID").orEmpty()) }
    val (title, tags) = subject.takeIf(String::isNotBlank)?.titleAndTags() ?: (source.title to source.tags)
    val root = posts.firstOrNull { it.floor == 0 }
    val name = (users[owner] ?: root?.let { users[it.uid] })?.name.orEmpty()
    val anonymous = webAnonymous(owner, name)
    val topic = TopicItem(
        id = source.id,
        title = title,
        author = webDisplayName(name, anonymous, root = true),
        replies = replies,
        forumName = forumName,
        forumKey = forumKey,
        publishedAt = root?.time ?: source.publishedAt,
        tags = tags,
        anonymousAuthor = anonymous,
    )
    return WebThread(topic, owner, posts, users, rows, pages, actualPage).toThreadPage(source, requestedPage, null)
}

private val AttachmentUrl = Regex("""\burl\s*:\s*(['"])(.*?)\1""")
private fun String.assignment(name: String): String? =
    Regex("""\b$name\s*=\s*(?:parseInt\(\s*)?['"]?(-?[0-9]+)['"]?""").find(this)?.groupValues?.get(1)

private fun String.htmlUsers(): Map<String, WebUser> {
    val args = jsCalls("commonui.userInfo.setAll").firstOrNull() ?: return emptyMap()
    val source = args.firstOrNull() ?: return emptyMap()
    val users = try {
        JSONObject(source)
    } catch (_: JSONException) {
        return emptyMap()
    }
    return users.keys().asSequence().filterNot { it.startsWith("__") }.mapNotNull { key ->
        val item = users.optJSONObject(key) ?: return@mapNotNull null
        key to WebUser(item.optString("username").decodeWebText(), item.optString("avatar"))
    }.toMap()
}

private fun String.jsCalls(function: String): Sequence<List<String>> {
    val marker = "$function("
    return Regex(Regex.escape(marker)).findAll(this).mapNotNull { match -> jsArguments(match.range.last + 1) }
}

private fun String.jsArguments(start: Int): List<String>? {
    val values = mutableListOf<String>()
    var quote: Char? = null
    var escaped = false
    var depth = 0
    var argument = start
    for (index in start until length) {
        val char = this[index]
        if (quote != null) {
            when {
                escaped -> escaped = false
                char == '\\' -> escaped = true
                char == quote -> quote = null
            }
            continue
        }
        when (char) {
            '\'', '"', '\u0060' -> quote = char
            '(', '[', '{' -> depth++
            ')' -> if (depth == 0) {
                values.add(substring(argument, index).trim())
                return values
            } else depth--
            ']', '}' -> if (depth == 0) return null else depth--
            ',' -> if (depth == 0) {
                values.add(substring(argument, index).trim())
                argument = index + 1
            }
        }
    }
    return null
}

private fun String.jsUnescape(): String = replace("\\'", "'").replace("\\\"", "\"").replace("\\/", "/")

private fun String.jsLiteral(): String = when {
    length >= 2 && (first() == '\'' || first() == '"') && last() == first() -> substring(1, length - 1).jsUnescape()
    this == "null" || this == "undefined" -> ""
    else -> this
}
