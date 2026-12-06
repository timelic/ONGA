// Ported from Oolong ui/designsystem/PageAccent.kt (GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A page's own colour, taken from the avatar of whom or what it is about:
 * the header's wash and its action button use it.
 */
internal val LocalPageAccent = staticCompositionLocalOf { Color.Unspecified }

@Composable
internal fun rememberAvatarAccent(avatar: String): Color {
    val context = LocalContext.current
    val night = LocalOolongColors.current.dark
    val swatch by produceState<Int?>(initialValue = null, avatar) {
        if (avatar.isBlank()) {
            value = null
            return@produceState
        }
        value = runCatching {
            val request = ImageRequest.Builder(context)
                .data(avatar)
                .size(128)
                .allowHardware(false)
                .build()
            val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return@runCatching null
            val bitmap: Bitmap = result.image.toBitmap()
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).generate()
                palette.swatches
                    .filter { it.hsl[1] >= 0.3f && it.hsl[2] in 0.15f..0.85f }
                    .maxByOrNull { it.population }?.rgb
                    ?: palette.dominantSwatch?.rgb
            }
        }.getOrNull()
    }
    return remember(swatch, night) { swatch?.let { toned(it, night) } ?: Color.Unspecified }
}

@Composable
internal fun pageAccentOrPrimary(): Color = LocalPageAccent.current.takeOrElse { LocalOolongColors.current.emphasis }

@Composable
internal fun pageWash(): Color {
    val accent = LocalPageAccent.current
    return if (accent.isUnspecified) Color.Unspecified
    else accent.copy(alpha = if (LocalOolongColors.current.dark) WashNight else Wash)
}

private const val Wash = 0.18f
private const val WashNight = 0.28f

@Composable
internal fun onPageAccent(): Color = when {
    LocalPageAccent.current.isUnspecified -> LocalOolongColors.current.onAccent
    LocalOolongColors.current.dark -> Color.Black
    else -> Color.White
}

private fun toned(rgb: Int, night: Boolean): Color? {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rgb, hsl)
    if (hsl[1] < 0.2f) return null
    hsl[1] = hsl[1].coerceIn(0.35f, 0.75f)
    hsl[2] = if (night) 0.66f else 0.38f
    return Color(ColorUtils.HSLToColor(hsl))
}
