package com.bugenzhao.mnga

import org.jsoup.Jsoup

data class ThreadPollOption(
    val id: Long,
    val label: String,
    val votes: Long?,
    val group: Int,
    val heading: Boolean,
)

data class ThreadPoll internal constructor(
    val options: List<ThreadPollOption>,
    val maxSelections: Int,
    val endsAt: Long,
    val voters: Long?,
    val chosen: Set<Long>,
    val hasVoted: Boolean,
    val afterVoting: Boolean,
    val afterClosing: Boolean,
    internal val encoded: String,
) {
    val totalVotes: Long get() = options.filterNot { it.heading }.sumOf { it.votes ?: 0 }
    fun resultsVisible(closed: Boolean): Boolean = (closed || !afterClosing) &&
        (closed || hasVoted || !afterVoting)

    val closed: Boolean get() = isClosedAt(System.currentTimeMillis() / 1_000)

    fun isClosedAt(now: Long): Boolean = endsAt > 0 && now >= endsAt

    fun allowsSelection(ids: Set<Long>): Boolean {
        if (ids.isEmpty()) return false
        val selected = options.filter { !it.heading && it.id in ids }
        return selected.size == ids.size && selected.groupingBy { it.group }.eachCount()
            .values.all { it <= maxSelections }
    }
}

internal fun parseThreadPoll(encoded: String, topicId: String): ThreadPoll? {
    if (encoded.isBlank()) return null
    val pieces = encoded.split('~')
    if (pieces.size % 2 != 0) return null
    val fields = pieces.chunked(2).associate { (key, value) -> key to value }
    // NGA also uses this encoding for betting, ratings and questionnaires.
    if (fields["type"]?.toIntOrNull()?.let { it != 0 } == true) return null
    var group = 0
    var voters: Long? = null
    val options = fields.entries.mapNotNull { (key, value) ->
        key.toLongOrNull()?.takeIf { it > 0 && it.toString() == key }?.let { it to value }
    }.sortedBy { it.first }
        .mapNotNull { (id, value) ->
            val label = Jsoup.parseBodyFragment(value.decodeNgaEmojiEntities()).text()
            if (label.isBlank()) return@mapNotNull null
            val stats = fields["_$id"]?.split(',', limit = 3).orEmpty()
            stats.getOrNull(2)?.toLongOrNull()?.takeIf { it >= 0 }?.let { voters = maxOf(voters ?: 0, it) }
            val heading = (topicId.toLongOrNull() ?: 0) > 38_056_407 && label.startsWith("===")
            if (heading) group++
            ThreadPollOption(id, label, stats.firstOrNull()?.toLongOrNull()?.takeIf { it >= 0 }, group, heading)
        }
    if (options.none { !it.heading }) return null
    val done = fields["done"].orEmpty().trim()
    val chosen = done.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
        .intersect(options.filterNot { it.heading }.map { it.id }.toSet())
    val visibility = fields["opt"]?.toIntOrNull() ?: 0
    return ThreadPoll(
        options, (fields["max_select"]?.toIntOrNull() ?: 1).coerceAtLeast(1),
        fields["end"]?.toLongOrNull()?.takeIf { it in 1..Long.MAX_VALUE / 1_000 } ?: 0,
        voters, chosen, done.isNotEmpty() && done != "0",
        afterVoting = visibility and 1 != 0,
        afterClosing = visibility and 2 != 0,
        encoded = encoded,
    )
}

private val PollRulesAtEnd = Regex(
    """(?:^|\n)[ \t]*投票规则[ \t]*[：:]?[ \t]*\n[ \t]*1[、.．]\s*每人投票一次[，,]\s*一次至多可选([0-9]+)个选项[；;。]?\s*\n[ \t]*2[、.．]\s*提交投票后不可修改[；;。]?\s*\n[ \t]*3[、.．]\s*提交后可查看结果[。.]?\s*$""",
)
private val StandalonePollPrompt = Regex("""为你喜欢的[^\s，。！？]{1,24}投票吧[！!。]?""")

internal fun PostItem.readerBody(): List<ContentBlock> {
    val poll = poll ?: return body
    fun tidy(blocks: List<ContentBlock>): List<ContentBlock> = blocks.mapNotNull { block ->
        when (block) {
            is ContentBlock.Text -> {
                val rules = PollRulesAtEnd.find(block.text)
                when {
                    StandalonePollPrompt.matches(block.text.trim()) -> null
                    rules == null || !poll.afterVoting || rules.groupValues[1].toIntOrNull() != poll.maxSelections -> block
                    else -> {
                        val prefix = block.text.substring(0, rules.range.first).trimEnd()
                        if (prefix.isEmpty()) null else ContentBlock.Text(prefix, block.spans.mapNotNull { span ->
                            span.takeIf { it.start < prefix.length }?.copy(end = minOf(span.end, prefix.length))
                        })
                    }
                }
            }
            is ContentBlock.Quote -> {
                if (block.title != "引用内容") block
                else tidy(block.body).takeIf { it.isNotEmpty() }?.let { block.copy(body = it) }
            }
            else -> block
        }
    }
    return tidy(body)
}
