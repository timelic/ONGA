package com.bugenzhao.mnga.ui.photo

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import coil3.memory.MemoryCache

@Immutable
data class PhotoItem(
    val id: String,
    val url: String,
    val author: String? = null,
    val text: String? = null,
    val floor: Int? = null,
    val postId: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

@Stable
interface PhotoFloors {
    fun floorOf(postId: String): Int?
    fun show(postId: String)
}

@Immutable
internal data class PhotoThumbnail(val bounds: Rect, val visible: Boolean)

internal data class PhotoOpening(
    val items: List<PhotoItem>,
    val index: Int,
    val from: Rect?,
    val thumbnail: MemoryCache.Key?,
    val aspect: Float,
    val floors: PhotoFloors?,
    val sequence: Long,
)

@Stable
class PhotoViewer {
    internal var opening by mutableStateOf<PhotoOpening?>(null)
        private set
    internal val thumbnails = mutableStateMapOf<String, PhotoThumbnail>()
    private var sequence = 0L

    fun open(
        items: List<PhotoItem>,
        index: Int = 0,
        from: Rect? = null,
        thumbnail: MemoryCache.Key? = null,
        aspect: Float = 0f,
        floors: PhotoFloors? = null,
    ) {
        if (items.isEmpty()) return
        opening = PhotoOpening(items.toList(), index.coerceIn(items.indices), from, thumbnail, aspect, floors, ++sequence)
    }

    fun place(picId: String, bounds: Rect?, visible: Boolean = true) {
        if (bounds == null) thumbnails.remove(picId) else thumbnails[picId] = PhotoThumbnail(bounds, visible)
    }

    fun closed() { opening = null }
}

val LocalPhotoViewer = staticCompositionLocalOf<PhotoViewer?> { null }

@androidx.compose.runtime.Composable
fun PhotoViewerHost(content: @androidx.compose.runtime.Composable () -> Unit) {
    val viewer = androidx.compose.runtime.remember { PhotoViewer() }
    var origin by androidx.compose.runtime.remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    androidx.compose.runtime.CompositionLocalProvider(LocalPhotoViewer provides viewer) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
            com.bugenzhao.mnga.ui.chrome.OolongMenuHost {
                content()
                viewer.opening?.let { opening ->
                    androidx.compose.runtime.key(opening.sequence) { PhotoViewerOverlay(viewer, opening, origin) }
                }
            }
        }
    }
}
