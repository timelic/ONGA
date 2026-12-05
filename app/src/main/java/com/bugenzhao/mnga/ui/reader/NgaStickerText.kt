package com.bugenzhao.mnga.ui.reader

import android.content.res.AssetManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.MaterialTheme
import androidx.compose.material.LocalContentColor
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.bugenzhao.mnga.ContentBlock
import com.bugenzhao.mnga.safeLink
import com.bugenzhao.mnga.PostTextFormat
import com.bugenzhao.mnga.PostTextSpan

private const val StickerDirectory = "nga_stickers"
private val StickerCode = Regex("""\[s:([^\[\]\r\n]{1,80})\]""")
private val StickerSize = Placeholder(1.35.em, 1.3.em, PlaceholderVerticalAlign.TextCenter)

private object StickerAssets {
    private var names: Set<String>? = null

    @Synchronized
    fun names(assets: AssetManager): Set<String> = names ?: assets.list(StickerDirectory).orEmpty().toSet()
        .also { names = it }
}

@Composable
internal fun NgaStickerText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    spans: List<PostTextSpan> = emptyList(),
    onLink: ((ContentBlock.Link) -> Unit)? = null,
) {
    val hasStickers = "[s:" in text
    if (!hasStickers && spans.isEmpty()) {
        Text(text, modifier = modifier, style = style, color = color)
        return
    }

    val files = if (hasStickers) {
        val assets = LocalContext.current.assets
        remember(assets) { StickerAssets.names(assets) }
    } else emptySet()
    val ink = if (color == Color.Unspecified) LocalContentColor.current.copy(alpha = LocalContentAlpha.current) else color
    val accent = MaterialTheme.colors.primary
    val currentOnLink by rememberUpdatedState(onLink)
    val (annotated, images) = remember(text, files, ink, spans, accent, onLink != null) {
        val images = mutableMapOf<String, InlineTextContent>()
        val annotated = buildAnnotatedString {
            val offsets = IntArray(text.length + 1)
            var consumed = 0
            fun appendPlain(end: Int) {
                val base = length
                for (from in consumed..end) offsets[from] = base + from - consumed
                append(text.substring(consumed, end))
                consumed = end
            }
            for (match in StickerCode.findAll(text)) {
                val start = match.range.first
                appendPlain(start)
                val code = match.groupValues[1]
                val name = code.substringAfter(':').substringAfter('|')
                val filename = code.replace(':', '|') + ".png"
                val label = "[$name]"
                if (filename in files) {
                    appendInlineContent(filename, label)
                    images.getOrPut(filename) {
                        val uri = Uri.Builder().scheme("file").authority("").appendPath("android_asset")
                            .appendPath(StickerDirectory).appendPath(filename).build().toString()
                        val tint = ink.takeIf { code.startsWith("ac:") || code.startsWith("a2:") }
                        InlineTextContent(StickerSize) { InlineSticker(uri, tint) }
                    }
                } else {
                    append(label)
                }
                val after = match.range.last + 1
                for (from in start + 1 until after) offsets[from] = offsets[start]
                offsets[after] = length
                consumed = after
            }
            appendPlain(text.length)
            for (span in spans) {
                if (span.start !in text.indices || span.end !in (span.start + 1)..text.length) continue
                val from = offsets[span.start]
                val to = offsets[span.end]
                if (from >= to) continue
                if (span.format == PostTextFormat.Link && onLink != null) {
                    val url = safeLink(span.value) ?: continue
                    val link = ContentBlock.Link(text.substring(span.start, span.end), url)
                    addLink(LinkAnnotation.Clickable(url, TextLinkStyles(
                        style = SpanStyle(color = accent, textDecoration = TextDecoration.Underline),
                    )) { currentOnLink?.invoke(link) }, from, to)
                } else {
                    span.toComposeStyle()?.let { addStyle(it, from, to) }
                }
            }
        }
        annotated to images
    }
    Text(annotated, modifier = modifier, style = style, color = color, inlineContent = images)
}

private fun PostTextSpan.toComposeStyle(): SpanStyle? = when (format) {
    PostTextFormat.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
    PostTextFormat.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
    PostTextFormat.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    PostTextFormat.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    PostTextFormat.Superscript -> SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Superscript)
    PostTextFormat.Subscript -> SpanStyle(fontSize = 0.75.em, baselineShift = BaselineShift.Subscript)
    PostTextFormat.Code -> SpanStyle(fontFamily = FontFamily.Monospace)
    PostTextFormat.Color -> parsePostColor(value)?.let { SpanStyle(color = it) }
    PostTextFormat.Link -> null
    PostTextFormat.Size -> postSizeScale(value)?.let { SpanStyle(fontSize = it.em) }
}

private fun parsePostColor(value: String): Color? {
    val normalized = if (value.length == 4 && value.startsWith('#')) {
        "#" + value.drop(1).map { "$it$it" }.joinToString("")
    } else value
    return runCatching { Color(AndroidColor.parseColor(normalized)) }.getOrNull()
}

private fun postSizeScale(value: String): Float? {
    val size = value.trim().lowercase()
    val ratio = when {
        size.endsWith('%') -> size.dropLast(1).toFloatOrNull()?.div(100)
        size.endsWith("rem") -> size.dropLast(3).toFloatOrNull()
        size.endsWith("em") -> size.dropLast(2).toFloatOrNull()
        size.endsWith("px") || size.endsWith("pt") -> size.dropLast(2).toFloatOrNull()?.div(16)
        else -> size.toFloatOrNull()?.let { if (it <= 7) it / 4 else it / 16 }
    }
    return ratio?.takeIf(Float::isFinite)?.coerceIn(0.7f, 2f)
}

@Composable
private fun InlineSticker(uri: String, tint: Color?) {
    var failed by remember(uri) { mutableStateOf(false) }
    if (failed) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("☺", fontSize = 0.9.em) }
    } else {
        AsyncImage(
            model = uri,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            colorFilter = tint?.let { ColorFilter.tint(it) },
            onError = { failed = true },
        )
    }
}
