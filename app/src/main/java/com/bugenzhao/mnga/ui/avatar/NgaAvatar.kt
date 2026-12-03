package com.bugenzhao.mnga.ui.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

@Composable
internal fun NgaAvatar(
    url: String?,
    name: String,
    userId: String,
    modifier: Modifier = Modifier,
    anonymousScope: String = "",
    shape: Shape = CircleShape,
    description: String? = null,
) {
    val source = url.orEmpty()
    var remoteLoaded by remember(source) { mutableStateOf(false) }
    val identity = if (userId.isNotBlank()) "nga-user:$userId" else "nga-label:$anonymousScope:$name"
    Box(modifier.clip(shape).background(MaterialTheme.colors.primary.copy(alpha = 0.12f))
        .then(if (description == null) Modifier else Modifier.semantics {
            contentDescription = description
            stateDescription = if (remoteLoaded) "已加载" else "默认头像"
        }), contentAlignment = Alignment.Center) {
        if (!remoteLoaded) {
            key(identity) { RingsAvatar(identity, name, Modifier.matchParentSize()) }
        }
        if (source.isNotBlank()) {
            AsyncImage(
                model = source,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                onLoading = { remoteLoaded = false },
                onSuccess = { remoteLoaded = true },
                onError = { remoteLoaded = false },
            )
        }
    }
}

@Composable
private fun RingsAvatar(identity: String, name: String, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val variant = Math.floorMod(identity.hashCode(), Rings.count)
    val bitmap by produceState(Rings.cached(variant), variant, context) {
        value = Rings.image(context, variant)
    }
    val image = bitmap
    if (image == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).ifBlank { "·" }, color = MaterialTheme.colors.primary)
        }
    } else {
        Image(image.asImageBitmap(), contentDescription = null, modifier = modifier.background(Color(0xfff4f5f7)))
    }
}

private object Rings {
    const val count = 1024
    private const val headerSize = (count + 1) * Int.SIZE_BYTES
    private val cache = LruCache<Int, Bitmap>(96)
    private var pack: ByteArray? = null

    fun cached(variant: Int): Bitmap? = cache.get(variant)

    suspend fun image(context: Context, variant: Int): Bitmap = withContext(Dispatchers.IO) {
        cached(variant) ?: run {
            val bytes = readPack(context)
            val offsets = ByteBuffer.wrap(bytes)
            val start = offsets.getInt(variant * Int.SIZE_BYTES)
            val end = offsets.getInt((variant + 1) * Int.SIZE_BYTES)
            require(start >= 0 && end > start && end <= bytes.size - headerSize)
            checkNotNull(BitmapFactory.decodeByteArray(bytes, headerSize + start, end - start))
                .also { cache.put(variant, it) }
        }
    }

    // Official DiceBear Rings tiles, with a big-endian offset table before the image bytes.
    @Synchronized
    private fun readPack(context: Context): ByteArray =
        pack ?: context.assets.open("dicebear/rings-11.2.0.pack").use { it.readBytes() }.also { pack = it }
}
