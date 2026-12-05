package com.bugenzhao.mnga

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

private val BreakTag = Regex("""\[stripbr\]""", RegexOption.IGNORE_CASE)
private val PostTag = Regex("""\[(/?)([a-zA-Z*][a-zA-Z0-9_]*)(?:[= ]([^\[\]\r\n]*))?\]""")
private val FormatTags = mapOf(
    "b" to PostTextFormat.Bold, "i" to PostTextFormat.Italic, "u" to PostTextFormat.Underline,
    "s" to PostTextFormat.Strike, "del" to PostTextFormat.Strike, "sup" to PostTextFormat.Superscript,
    "sub" to PostTextFormat.Subscript, "code" to PostTextFormat.Code, "color" to PostTextFormat.Color,
    "size" to PostTextFormat.Size,
)
private val Tags = FormatTags.keys + setOf(
    "quote", "collapse", "img", "url", "uid", "pid", "tid", "table", "tr", "td", "th", "list", "*", "font", "align",
)
private val ReplyPrefix = Regex("""^(?:Reply\s+to\b|Post\s+by\b|(?:回复|引用自|引用|发表自)(?=[\s:：]))\s*[:：]?\s*""", RegexOption.IGNORE_CASE)
private val InlineReplyPrefix = Regex("""^(?:Reply\s+to\b|回复(?=[\s:：]))\s*[:：]?\s*""", RegexOption.IGNORE_CASE)
private val ReplyDate = Regex("""\s*[（(]\d{4}[-/]\d{1,2}[-/]\d{1,2}[^)）]*[)）].*$""")
private val BareUrl = Regex("""https?://[A-Za-z0-9%/._~?=&+#:@!;$'()*,-]+""", RegexOption.IGNORE_CASE)
private val NonStandaloneUrls = setOf(PostTextFormat.Code, PostTextFormat.Link)
private val Number = Regex("""[0-9]+""")
private val AnonymousAlias = Regex("""#anony_[a-f0-9]{32}""", RegexOption.IGNORE_CASE)
private const val MaxNesting = 36

private data class OpenTag(val name: String, val attribute: String, val start: Int, val body: Int)
private data class TagRange(val tag: OpenTag, val end: Int, val after: Int)
private data class Formatting(val format: PostTextFormat, val value: String)
private data class Reference(val author: String?, val link: ContentBlock.Link?, val end: Int)

internal fun ngaPostBody(raw: String): List<ContentBlock> = ngaPostBody(raw, hasPoll = false)

internal fun ngaPostBody(raw: String, hasPoll: Boolean): List<ContentBlock> =
    PostBodyParser(normalizePostHtml(raw, hasPoll).replace(BreakTag, "\n")).blocks()
        .ifEmpty { if (hasPoll) emptyList() else listOf(ContentBlock.Text("（空楼层）")) }

internal fun List<ContentBlock>.inlineImageUrls(): MutableSet<String> = buildSet {
    fun collect(blocks: List<ContentBlock>) {
        for (block in blocks) {
            when (block) {
                is ContentBlock.Image -> add(block.url)
                is ContentBlock.Quote -> collect(block.body)
                is ContentBlock.Fold -> collect(block.body)
                else -> Unit
            }
        }
    }
    collect(this@inlineImageUrls)
}.toMutableSet()

private class PostBodyParser(private val source: String) {
    private val paired = pairTags()

    private fun pairTags(): Map<Int, TagRange> {
        val open = mutableListOf<OpenTag>()
        val matched = mutableMapOf<Int, TagRange>()
        for (match in PostTag.findAll(source)) {
            val name = match.groupValues[2].lowercase()
            if (name !in Tags) continue
            val last = match.range.last + 1
            if (match.groupValues[1].isEmpty()) {
                if (name == "*") {
                    val previous = open.indexOfLast { it.name == "*" || it.name == "list" }
                    if (previous >= 0 && open[previous].name == "*") {
                        val item = open[previous]
                        open.subList(previous, open.size).clear()
                        matched[item.start] = TagRange(item, match.range.first, match.range.first)
                    }
                }
                if (open.size < MaxNesting) open.add(OpenTag(name, match.groupValues[3], match.range.first, last))
            } else {
                val previous = open.indexOfLast { it.name == name }
                if (previous == -1) continue
                val tag = open[previous]
                if (name == "list" && open.getOrNull(previous + 1)?.name == "*") {
                    val item = open[previous + 1]
                    matched[item.start] = TagRange(item, match.range.first, match.range.first)
                }
                open.subList(previous, open.size).clear()
                matched[tag.start] = TagRange(tag, match.range.first, last)
            }
        }
        return matched
    }

    fun blocks(start: Int = 0, end: Int = source.length, depth: Int = 0): List<ContentBlock> {
        val output = mutableListOf<ContentBlock>()
        val text = StringBuilder()
        val ranges = mutableListOf<PostTextSpan>()
        fun push(raw: String, styles: List<Formatting>, inlineLinks: Boolean = false) {
            val value = raw.decodedEntities()
            if (value.isEmpty()) return
            val offset = text.length
            text.append(value)
            styles.forEach { ranges += PostTextSpan(offset, text.length, it.format, it.value) }
            if (inlineLinks && styles.none { it.format == PostTextFormat.Code }) {
                for (match in BareUrl.findAll(value)) {
                    val link = match.value.bareLink() ?: continue
                    val start = offset + match.range.first
                    ranges += PostTextSpan(start, start + link.text.length, PostTextFormat.Link, link.url)
                }
            }
        }
        fun flush() {
            fun addText(from: Int, end: Int) {
                val value = text.substring(from, end)
                val first = value.indexOfFirst { !it.isWhitespace() }
                if (first < 0) return
                val start = from + first
                val last = from + value.indexOfLast { !it.isWhitespace() } + 1
                val spans = ranges.mapNotNull { span ->
                    val startOffset = maxOf(start, span.start)
                    val endOffset = minOf(last, span.end)
                    span.copy(start = startOffset - start, end = endOffset - start).takeIf { startOffset < endOffset }
                }
                output.add(ContentBlock.Text(text.substring(start, last), spans))
            }
            var from = 0
            for (match in BareUrl.findAll(text)) {
                val start = match.range.first
                if (ranges.any { it.format in NonStandaloneUrls && start in it.start until it.end }) continue
                val link = match.value.bareLink() ?: continue
                addText(from, start)
                output.add(link)
                from = start + link.text.length
            }
            addText(from, text.length)
            text.clear()
            ranges.clear()
        }

        fun visit(from: Int, to: Int, styles: List<Formatting>, inListItem: Boolean = false) {
            var boundary = from
            var i = from
            while (i < to) {
                val range = paired[i]
                if (range == null || range.after > to) {
                    i++
                    continue
                }
                push(source.substring(boundary, i), styles, inListItem)
                val (tag, close, after) = range
                val attribute = tag.attribute.decodedEntities().trim()
                val block = when (tag.name) {
                    "quote" -> {
                        val meta = reference(tag.body, close)
                        val name = meta?.author ?: cleanAuthor(attribute)
                        val title = name?.let { "回复 $it" } ?: "引用内容"
                        val nested = blocks(meta?.end ?: tag.body, close, depth + 1)
                        ContentBlock.Quote(title, nested + listOfNotNull(meta?.link))
                    }
                    "collapse" -> ContentBlock.Fold(
                        attribute.ifBlank { "折叠内容" },
                        blocks(tag.body, close, depth + 1),
                    )
                    "img" -> safeImage(plain(tag.body, close).trim().ifBlank { attribute })?.let(ContentBlock::Image)
                    "url" -> {
                        val label = plain(tag.body, close).trim()
                        safeLink(attribute.ifBlank { label })?.let { ContentBlock.Link(label.ifBlank { it }, it) }
                    }
                    "pid", "tid" -> referenceLink(i, after, plain(tag.body, close).trim())
                    "uid" -> attribute.takeIf(Number::matches)?.let { uid ->
                        val label = plain(tag.body, close).trim().ifBlank { "查看用户" }
                        ContentBlock.Link(label, "https://bbs.nga.cn/nuke.php?__lib=ucp&__act=get&uid=$uid")
                    }
                    "b" -> inlineReference(tag.body, close)
                    else -> null
                }

                if (block is ContentBlock.Link && inListItem) {
                    push(block.text.replace("&", "&amp;"), styles + Formatting(PostTextFormat.Link, block.url))
                } else if (block != null) {
                    flush()
                    output.add(block)
                } else if (tag.name == "code") {
                    push(source.substring(tag.body, close), styles + Formatting(PostTextFormat.Code, ""))
                } else {
                    val format = FormatTags[tag.name]
                    val next = if (format != null) styles + Formatting(format, attribute) else styles
                    val item = tag.name == "*"
                    if (item || tag.name == "list") {
                        val first = skipSpace(tag.body, close)
                        val last = if (item) {
                            (first until close).lastOrNull { !source[it].isWhitespace() }?.plus(1) ?: first
                        } else close
                        if (item) push("• ", styles)
                        visit(first, last, next, inListItem = item || inListItem)
                        if (text.lastOrNull() != '\n') push("\n", styles)
                    } else {
                        visit(tag.body, close, next, inListItem)
                        when (tag.name) {
                            "table", "tr" -> push("\n", styles)
                            "td", "th" -> push(" ", styles)
                        }
                    }
                }
                i = range.after
                boundary = i
            }
            push(source.substring(boundary, to), styles, inListItem)
        }

        if (depth >= MaxNesting) return listOf(ContentBlock.Text(plain(start, end)))
        visit(start, end, emptyList())
        flush()
        return output
    }

    private fun inlineReference(start: Int, end: Int): ContentBlock.Quote? {
        val header = plain(start, end).trim()
        if (!InlineReplyPrefix.containsMatchIn(header)) return null
        val link = referenceLink(start, end)
        val taggedAuthor = firstTag(start, end, "uid")?.let { cleanAuthor(plain(it.tag.body, it.end)) }
        if (link == null && taggedAuthor == null) return null
        val author = taggedAuthor ?: cleanAuthor(InlineReplyPrefix.replaceFirst(header, "").substringBefore(" Post by "))
        val detail = listOf(ContentBlock.Text(header.replace(AnonymousAlias, "匿名用户"))) + listOfNotNull(link)
        return ContentBlock.Quote(author?.let { "回复 $it" } ?: "回复楼层", detail)
    }

    private fun reference(start: Int, end: Int): Reference? {
        var first = skipSpace(start, end)
        val marker = paired[first]?.takeIf { it.tag.name in setOf("pid", "tid") && it.after <= end }
        if (marker != null) first = skipSpace(marker.after, end)
        val bold = paired[first]?.takeIf { it.tag.name == "b" && it.after <= end }
        val lineEnd = (first until end).firstOrNull { source[it] == '\n' } ?: end
        val headerEnd = bold?.after ?: lineEnd
        val headerStart = bold?.tag?.body ?: first
        val textEnd = bold?.end ?: lineEnd
        val header = plain(headerStart, textEnd).trim()
        if (!ReplyPrefix.containsMatchIn(header) && marker == null) return null
        val hasHeader = ReplyPrefix.containsMatchIn(header)
        val metadataEnd = if (hasHeader) headerEnd else marker?.after ?: start
        val user = firstTag(headerStart, textEnd, "uid")?.let { cleanAuthor(plain(it.tag.body, it.end)) }
            ?: if (hasHeader) cleanAuthor(ReplyPrefix.replaceFirst(header, "")) else null
        return Reference(user, referenceLink(start, metadataEnd), skipSpace(metadataEnd, end))
    }

    private fun referenceLink(start: Int, end: Int, label: String = ""): ContentBlock.Link? {
        val marker = firstTag(start, end, "pid", "tid") ?: return null
        val ids = marker.tag.attribute.split(',').map(String::trim)
        val pid = ids.firstOrNull()?.takeIf(Number::matches) ?: return null
        if (marker.tag.name == "tid") {
            return ContentBlock.Link(label.ifBlank { "查看原帖" }, "https://bbs.nga.cn/read.php?tid=$pid")
        }
        val tid = ids.getOrNull(1)?.takeIf(Number::matches)
        if (pid == "0" && tid == null) return null
        val query = if (tid == null) "pid=$pid" else "tid=$tid&pid=$pid"
        return ContentBlock.Link(label.ifBlank { OriginalFloorLabel }, "https://bbs.nga.cn/read.php?$query")
    }

    private fun firstTag(start: Int, end: Int, vararg names: String): TagRange? {
        for (offset in start until end) {
            val range = paired[offset] ?: continue
            if (range.after <= end && range.tag.name in names) return range
        }
        return null
    }

    private fun skipSpace(start: Int, end: Int): Int =
        (start until end).firstOrNull { !source[it].isWhitespace() } ?: end

    private fun plain(start: Int, end: Int): String = buildString {
        fun appendRange(from: Int, until: Int) {
            var offset = from
            while (offset < until) {
                val range = paired[offset]
                if (range == null || range.after > until) {
                    append(source[offset++])
                    continue
                }
                when (range.tag.name) {
                    "img" -> append("[图片]")
                    "pid", "tid" -> Unit
                    else -> appendRange(range.tag.body, range.end)
                }
                offset = range.after
            }
        }
        appendRange(start, end)
    }.decodedEntities()
}

private fun String.bareLink(): ContentBlock.Link? {
    var label = trimEnd('.', ',', ';', '!', '?', ':')
    while (label.endsWith(')') && label.count { it == ')' } > label.count { it == '(' }) {
        label = label.dropLast(1)
    }
    return safeLink(label)?.let { ContentBlock.Link(label, it) }
}

private fun cleanAuthor(raw: String): String? {
    val name = raw.replace(ReplyDate, "").trim().trimEnd(':', '：', ',', '，').trim()
    if (AnonymousAlias.matches(name)) return "匿名用户"
    return name.takeIf {
        it.isNotBlank() && it.length <= 60 && !Number.matches(it) &&
            it.none { char -> char == '\n' || char == '\r' || char in "<>[]" }
    }
}

private fun String.decodedEntities(): String = if ('&' in this) Parser.unescapeEntities(this, false) else this

private val HtmlInlineTags = mapOf(
    "b" to "b", "strong" to "b", "i" to "i", "em" to "i", "u" to "u", "ins" to "u",
    "s" to "s", "strike" to "s", "del" to "s", "sup" to "sup", "sub" to "sub", "code" to "code",
    "pre" to "code", "blockquote" to "quote", "quote" to "quote", "tr" to "tr", "td" to "td", "th" to "th",
    "li" to "*",
)
private val HtmlBlocks = setOf("p", "div", "section", "article", "ul", "ol", "pre", "table")
private val HtmlElements = (HtmlInlineTags.keys + HtmlBlocks + setOf(
    "br", "hr", "span", "font", "a", "img", "script", "style", "iframe", "details", "summary",
) + (1..6).map { "h$it" }).joinToString("|")
private val LiteralHtml = Regex("""</?(?:$HtmlElements)\b[^<>]*>""", RegexOption.IGNORE_CASE)
private val EncodedHtml = Regex("""&lt;/?(?:$HtmlElements)\b[^<>\r\n]*?&gt;""", RegexOption.IGNORE_CASE)
private val HtmlLineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val HtmlSticker = Regex("""\[s:[^\[\]\r\n]{1,100}\]""")

private val NumericEntityPair = Regex(
    """&(?:amp;)?#(xD[89AB][0-9A-F]{2}|5529[6-9]|55[3-9][0-9]{2}|56[0-2][0-9]{2}|563[01][0-9]);""" +
        """&(?:amp;)?#(xD[C-F][0-9A-F]{2}|563[2-9][0-9]|56[4-9][0-9]{2}|57[0-2][0-9]{2}|573[0-3][0-9]|5734[0-3]);""",
    RegexOption.IGNORE_CASE,
)

private val EscapedEmojiEntity = Regex("""&amp;#(x[0-9a-f]{1,6}|[0-9]{1,7});""", RegexOption.IGNORE_CASE)

private fun String.entityValue(): Int = if (startsWith("x", ignoreCase = true)) drop(1).toInt(16) else toInt()

// NGA serves both UTF-16 entity pairs and double-escaped numeric emoji references.
internal fun String.decodeNgaEmojiEntities(): String {
    if ('&' !in this) return this
    return replace(NumericEntityPair) { match ->
        val high = match.groupValues[1].entityValue()
        val low = match.groupValues[2].entityValue()
        String(charArrayOf(high.toChar(), low.toChar()))
    }.replace(EscapedEmojiEntity) { match ->
        val code = match.groupValues[1].entityValue()
        if (code in 0x1F000..0x1FAFF || code in 0x2600..0x27BF ||
            code in 0xFE0E..0xFE0F || code == 0x200D || code == 0x20E3
        ) String(Character.toChars(code)) else match.value
    }
}

private val RenderedPollId = Regex("votec[0-9]+")

private fun normalizePostHtml(source: String, hasPoll: Boolean): String {
    val html = source.decodeNgaEmojiEntities().replace(EncodedHtml) { it.value.decodedEntities() }.replace(HtmlLineBreak, "\n")
    if (!LiteralHtml.containsMatchIn(html)) return html
    val document = Jsoup.parseBodyFragment(html)
    if (hasPoll) {
        document.select("[id^=votec]").filter { RenderedPollId.matches(it.id()) }.forEach { it.remove() }
        document.select("table.voteBarTable").remove()
    }
    return buildString { document.body().childNodes().forEach { appendPostHtml(it, 0) } }
}

private fun StringBuilder.appendPostHtml(node: Node, depth: Int) {
    if (node is TextNode) {
        // Preserve entity-like literal text through the BBCode parser's decoding step.
        append(node.wholeText.replace("&", "&amp;"))
        return
    }
    if (node !is Element || depth >= MaxNesting) return
    val type = node.normalName()
    if (type == "span" && node.hasClass("urltip") && node.parent()?.normalName() == "a") return
    val foldedBody = if (type == "div" && node.hasClass("foldBox")) {
        node.children().firstOrNull { it.hasClass("collapse_content") }
    } else null
    if (foldedBody != null) {
        val title = node.children().firstOrNull { it.hasClass("collapse_btn") }?.text().orEmpty().trim()
        append("[collapse")
        if (title.isNotEmpty()) append('=').append(title.bbAttribute())
        append(']')
        foldedBody.childNodes().forEach { appendPostHtml(it, depth + 1) }
        append("[/collapse]")
        return
    }
    when (type) {
        "br", "hr" -> append('\n')
        "script", "style", "iframe" -> Unit
        "img" -> {
            val source = node.attr("src").ifBlank { node.attr("data-src") }
            val alt = node.attr("alt")
            val image = safeImage(source)
            when {
                HtmlSticker.matches(alt) -> append(alt)
                image != null -> append("[img]").append(image).append("[/img]")
                else -> append(alt)
            }
        }
        else -> {
            val tags = node.htmlTags()
            val block = type in HtmlBlocks || (type.length == 2 && type[0] == 'h' && type[1] in '1'..'6')
            if (block && isNotEmpty() && last() != '\n') append('\n')
            tags.forEach { (tag, value) ->
                append('[').append(tag)
                if (value.isNotBlank()) append('=').append(value.bbAttribute())
                append(']')
            }
            node.childNodes().filterNot { type == "details" && it is Element && it.normalName() == "summary" }
                .forEach { appendPostHtml(it, depth + 1) }
            tags.asReversed().forEach { (tag, _) -> append("[/").append(tag).append(']') }
            if (block && isNotEmpty() && last() != '\n') append('\n')
        }
    }
}

private fun Element.htmlTags(): List<Pair<String, String>> = buildList {
    val name = normalName()
    val htmlTag = HtmlInlineTags[name]
    if (htmlTag != null) add(htmlTag to "")
    if (name.length == 2 && name[0] == 'h' && name[1] in '1'..'6') add("b" to "")
    if (name == "div" && hasClass("quote")) add("quote" to "")
    if (name == "details") add("collapse" to (selectFirst("summary")?.text().orEmpty()))
    if (name == "a") {
        val raw = attr("href")
        val href = safeLink(raw)
        val target = href?.let(::ngaLink)
        val thread = target as? NgaLink.Thread
        val uid = (target as? NgaLink.User)?.id
            ?: raw.removePrefix("uid:").takeIf { raw.startsWith("uid:") && Number.matches(it) }
        val tid = thread?.topicId
        val pid = thread?.postId
        val marker = thread?.page == null && thread?.accessCode.isNullOrEmpty() &&
            text().lowercase() in setOf("reply", "topic", "回复", "主题", "原帖")
        when {
            uid != null -> add("uid" to uid)
            marker && pid != null -> add("pid" to if (tid == null) pid else "$pid,$tid")
            marker && tid != null -> add("tid" to tid)
            href != null -> add("url" to href)
        }
    }
    val color = attr("color")
    if (color.isNotBlank()) add("color" to color)
    for (declaration in attr("style").split(';')) {
        val property = declaration.substringBefore(':').trim().lowercase()
        val value = declaration.substringAfter(':', "").trim()
        when (property) {
            "color" -> add("color" to value)
            "font-size" -> add("size" to value)
            "font-weight" -> if (value == "bold" || (value.toIntOrNull() ?: 0) >= 600) add("b" to "")
            "font-style" -> if (value in setOf("italic", "oblique")) add("i" to "")
            "text-decoration" -> {
                if ("underline" in value) add("u" to "")
                if ("line-through" in value) add("s" to "")
            }
        }
    }
}

private fun String.bbAttribute(): String = replace("&", "&amp;").replace("[", "&#91;").replace("]", "&#93;")
    .replace('\n', ' ').replace('\r', ' ')
