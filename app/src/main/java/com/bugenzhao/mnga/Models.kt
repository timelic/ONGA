package com.bugenzhao.mnga

data class ForumItem(val key: String, val name: String, val iconUrl: String = "")
data class ForumGroup(val name: String, val forums: List<ForumItem>)

data class TopicItem(
    val id: String,
    val title: String,
    val author: String,
    val replies: Int,
    val summary: String = "",
    internal val accessCode: String = "",
    internal val destination: ForumItem? = null,
    val favored: Boolean = false,
    val forumName: String = "",
    val authorAvatar: String = "",
    val publishedAt: Long = 0L,
    val authorId: String = "",
    val tags: List<String> = emptyList(),
    val previewImages: List<String> = emptyList(),
    val anonymousAuthor: Boolean = false,
    internal val forumKey: String = "",
)

internal enum class HotChannel(val label: String, val category: Int) {
    Recommended("推荐", 0),
    Blizzard("暴雪", 1),
    Console("主机", 2),
    Mobile("手游", 3),
    Players("玩家", 4),
}

enum class NoticeKind { Interaction, System, Private }

data class NoticeItem(
    val id: String,
    val title: String,
    val summary: String,
    val topicId: String? = null,
    val page: Int = 1,
    val postId: String? = null,
    val read: Boolean = false,
    val publishedAt: Long = 0L,
    val kind: NoticeKind? = null,
    val conversationId: String? = null,
)

data class NgaProfile(
    val id: String,
    val name: String,
    val avatar: String,
    val signature: String = "",
    val postCount: Int = 0,
    val group: String = "",
    val followingCount: Int = 0,
    val followersCount: Int = 0,
    val likesCount: Int = 0,
    val giftsCount: Int = 0,
    val followed: Boolean = false,
)

data class UserReplyItem(
    val postId: String, val topicId: String, val topicTitle: String, val content: String,
    val postedAt: Long = 0L, val forumName: String = "", val author: String = "",
    val authorAvatar: String = "",
)

data class NgaConversation(
    val id: String,
    val title: String,
    val summary: String,
    val unread: Boolean = false,
    val publishedAt: Long = 0,
    val system: Boolean = false,
)

data class NgaMessage(
    val id: String,
    val author: String,
    val text: String,
    val publishedAt: Long = 0,
    val subject: String = "",
)

internal data class MessagePage<T>(val items: List<T>, val hasMore: Boolean)

internal data class MessageDraft(
    val conversationId: String? = null,
    val recipients: String = "",
    val subject: String = "",
    val body: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    internal val recipientNames: List<String>
        get() = recipients.split(',', '，').map(String::trim).filter(String::isNotEmpty).distinct()

    internal val canSend: Boolean
        get() = (conversationId != null || recipientNames.isNotEmpty()) && subject.isNotBlank() && body.isNotBlank()
}

enum class PostVote(internal val value: Int) { None(0), Like(1), Dislike(-1) }

data class PostVotes(
    val likes: Int? = null,
    val dislikes: Int? = null,
    val mine: PostVote = PostVote.None,
    val netScore: Int? = null,
)

internal fun PostVotes.afterVote(vote: PostVote, delta: Int): PostVotes {
    val removed = delta == -vote.value
    val switched = delta == vote.value * 2
    val change = if (removed) -1 else 1
    return PostVotes(
        likes = likes?.let { (it + if (vote == PostVote.Like) change else if (switched) -1 else 0).coerceAtLeast(0) },
        dislikes = dislikes?.let { (it + if (vote == PostVote.Dislike) change else if (switched) -1 else 0).coerceAtLeast(0) },
        mine = if (removed) PostVote.None else vote,
        netScore = netScore?.plus(delta),
    )
}

internal data class PostVoteKey(val topicId: String, val postId: String)

data class PostItem(
    val id: String,
    val floor: Int,
    val author: String,
    val body: List<ContentBlock>,
    val avatar: String? = null,
    val postedAt: Long = 0L,
    val authorId: String = "",
    val votes: PostVotes = PostVotes(),
    val poll: ThreadPoll? = null,
)

enum class PostTextFormat { Bold, Italic, Underline, Strike, Superscript, Subscript, Code, Color, Size, Link }

data class PostTextSpan(val start: Int, val end: Int, val format: PostTextFormat, val value: String = "")

internal const val OriginalFloorLabel = "查看原楼层"

sealed interface ContentBlock {
    data class Text(val text: String, val spans: List<PostTextSpan> = emptyList()) : ContentBlock
    data class Quote(val title: String, val body: List<ContentBlock>) : ContentBlock
    data class Image(val url: String) : ContentBlock
    data class Link(val text: String, val url: String) : ContentBlock {
        internal val isOriginalFloor: Boolean get() = text == OriginalFloorLabel
    }
    data class Fold(val title: String, val body: List<ContentBlock>) : ContentBlock
}
