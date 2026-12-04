package com.bugenzhao.mnga

import android.net.Uri
import java.net.URI

internal sealed interface NgaLink {
    data class Thread(
        val topicId: String?,
        val page: Int? = null,
        val postId: String? = null,
        val accessCode: String = "",
    ) : NgaLink
    data class Forum(val key: String) : NgaLink
    data class User(val id: String) : NgaLink
}

private val NgaLinkHosts = setOf("nga.cn", "ngabbs.com", "nga.178.com", "ngacn.cc")
private val PositiveLinkId = Regex("[1-9][0-9]*")
private val BoardLinkId = Regex("-?[1-9][0-9]*")
private val PostAnchor = Regex("""pid([0-9]+)(?:Anchor)?""", RegexOption.IGNORE_CASE)

internal fun String?.isNgaLink(): Boolean {
    if (this == null) return false
    val url = runCatching { URI(this) }.getOrNull() ?: return false
    val host = url.host?.lowercase() ?: return false
    if (url.scheme !in setOf("https", "http") || url.userInfo != null ||
        url.port !in setOf(-1, if (url.scheme == "https") 443 else 80)) return false
    return NgaLinkHosts.any { host == it || host.endsWith(".$it") }
}

internal fun ngaLink(raw: String): NgaLink? {
    val url = safeLink(raw)
    if (!url.isNgaLink()) return null
    val uri = Uri.parse(url)
    fun query(key: String) = uri.getQueryParameter(key).orEmpty()
    return when (uri.path) {
        "/read.php" -> {
            val tid = query("tid").takeIf(PositiveLinkId::matches)
            val pid = query("pid").ifBlank {
                PostAnchor.matchEntire(uri.fragment.orEmpty())?.groupValues?.get(1).orEmpty()
            }.takeIf { it == "0" || PositiveLinkId.matches(it) }
            if (tid == null && (pid == null || pid == "0")) return null
            NgaLink.Thread(
                tid,
                query("page").toIntOrNull()?.takeIf { it > 0 },
                pid,
                query("fav").takeIf { it.isNotEmpty() && it.all { char -> char in "0123456789abcdefABCDEF" } }.orEmpty(),
            )
        }
        "/thread.php" -> {
            val stid = query("stid").takeIf(PositiveLinkId::matches)
            val fid = query("fid").takeIf(BoardLinkId::matches)
            when {
                stid != null -> NgaLink.Forum("s:$stid")
                fid != null -> NgaLink.Forum("f:$fid")
                else -> null
            }
        }
        "/nuke.php", "/ucp.php" -> query("uid").takeIf(PositiveLinkId::matches)?.let(NgaLink::User)
        else -> null
    }
}
