package com.bugenzhao.mnga.ui.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { System, Light, Dark }

enum class GlassMode { Glass, Blur, Solid }

enum class DarkBackground { Blue, Grey, Black }

enum class Accent { Black, Blue, Purple, Pink, Red, Green, System }

internal const val DefaultGlassClarity = 0.4f
private const val DefaultReadingScale = 0.9f

@Immutable
data class Appearance(
    val mode: ThemeMode = ThemeMode.System,
    val glass: GlassMode = GlassMode.Glass,
    val glassClarity: Float = DefaultGlassClarity,
    val reduceMotion: Boolean = false,
    val readingScale: Float = DefaultReadingScale,
    val accent: Accent = Accent.Black,
    val darkBackground: DarkBackground = DarkBackground.Blue,
)

class AppearanceStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    var value by mutableStateOf(
        Appearance(
            mode = readEnum("mode", ThemeMode.System),
            glass = readEnum("glass", GlassMode.Glass),
            glassClarity = glassClarity(preferences.getFloat("glassClarity", DefaultGlassClarity)),
            reduceMotion = preferences.getBoolean("reduceMotion", false),
            readingScale = preferences.getFloat("readingScale", DefaultReadingScale).let(::readingScale),
            accent = readEnum("accent", Accent.Black),
            darkBackground = readEnum("darkBackground", DarkBackground.Blue),
        ),
    )
        private set

    fun save(appearance: Appearance) {
        val updated = appearance.copy(
            readingScale = readingScale(appearance.readingScale),
            glassClarity = glassClarity(appearance.glassClarity),
        )
        if (updated == value) return
        value = updated
        preferences.edit()
            .putString("mode", updated.mode.name)
            .putString("glass", updated.glass.name)
            .putFloat("glassClarity", updated.glassClarity)
            .putBoolean("reduceMotion", updated.reduceMotion)
            .putFloat("readingScale", updated.readingScale)
            .putString("accent", updated.accent.name)
            .putString("darkBackground", updated.darkBackground.name)
            .apply()
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T {
        val name = preferences.getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }

    private fun readingScale(scale: Float): Float =
        if (scale.isFinite()) scale.coerceIn(0.85f, 1.4f) else DefaultReadingScale

    private fun glassClarity(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else DefaultGlassClarity
}

fun Accent.displayName(): String = when (this) {
    Accent.Black -> "墨黑"
    Accent.Blue -> "海蓝"
    Accent.Purple -> "堇紫"
    Accent.Pink -> "樱粉"
    Accent.Red -> "朱红"
    Accent.Green -> "竹青"
    Accent.System -> "随壁纸"
}
