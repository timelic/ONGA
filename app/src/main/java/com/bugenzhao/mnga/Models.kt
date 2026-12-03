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
)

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
)

data class NgaConversation(val id: String, val title: String, val summary: String, val unread: Boolean = false)
data class NgaMessage(val id: String, val author: String, val text: String, val publishedAt: Long = 0)

data class PostItem(
    val id: String,
    val floor: Int,
    val author: String,
    val body: List<ContentBlock>,
    val avatar: String? = null,
    val postedAt: Long = 0L,
    val authorId: String = "",
)

enum class PostTextFormat { Bold, Italic, Underline, Strike, Superscript, Subscript, Code, Color, Size }

data class PostTextSpan(val start: Int, val end: Int, val format: PostTextFormat, val value: String = "")

sealed interface ContentBlock {
    data class Text(val text: String, val spans: List<PostTextSpan> = emptyList()) : ContentBlock
    data class Quote(val title: String, val body: List<ContentBlock>) : ContentBlock
    data class Image(val url: String) : ContentBlock
    data class Link(val text: String, val url: String) : ContentBlock
    data class Fold(val title: String, val body: List<ContentBlock>) : ContentBlock
}
