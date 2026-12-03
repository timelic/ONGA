// Adapted from Oolong's PageScroll.kt (caaa39ef, GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.util.lerp
import kotlin.math.abs

@Stable
internal class OolongPageScroll {
    private val sources = mutableStateListOf<Source>()
    var originX by mutableFloatStateOf(0f)

    internal class Source(private val list: LazyListState) {
        var start by mutableFloatStateOf(0f)

        fun reveal(distance: Float, start: Float): Float {
            val info = list.layoutInfo
            if (info.totalItemsCount == 0) return 0f
            // Offsets already include the space reserved for the floating top bar. The first item
            // remains in visibleItemsInfo while it passes under that bar.
            val first = info.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return 1f
            return ((-first.offset - start) / distance).coerceIn(0f, 1f)
        }
    }

    fun add(source: Source) {
        sources.add(source)
    }

    fun remove(source: Source) {
        sources.remove(source)
    }

    /** Use the list nearest the scaffold's start, blending between overlapping pages. */
    fun reveal(distance: Float, start: Float = 0f, fallback: Float = 1f): Float {
        // Almost every page is a single list. Only pagers need to order and blend their sources.
        sources.singleOrNull()?.let { return it.reveal(distance, start) }
        val near = sources.sortedBy { abs(it.start) }
        val a = near.firstOrNull() ?: return fallback
        val first = a.reveal(distance, start)
        val b = near.getOrNull(1)
        if (b == null || a.start == 0f) return first
        val span = abs(a.start) + abs(b.start)
        return if (span > 0f) lerp(first, b.reveal(distance, start), abs(a.start) / span) else first
    }
}

internal val LocalOolongPageScroll = staticCompositionLocalOf<OolongPageScroll?> { null }

/** Reports the scrolled part of a full-window lazy list to the scaffold's top bar. */
@Composable
fun Modifier.oolongPageScroll(state: LazyListState): Modifier {
    val page = LocalOolongPageScroll.current ?: return this
    val source = remember(page, state) { OolongPageScroll.Source(state) }
    DisposableEffect(page, source) {
        page.add(source)
        onDispose { page.remove(source) }
    }
    return onGloballyPositioned { source.start = it.positionInRoot().x - page.originX }
}
