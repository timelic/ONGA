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

@Immutable
data class Appearance(
    val mode: ThemeMode = ThemeMode.System,
    val glass: GlassMode = GlassMode.Glass,
    val reduceMotion: Boolean = false,
    val readingScale: Float = 1f,
    val accent: Accent = Accent.Black,
    val darkBackground: DarkBackground = DarkBackground.Blue,
)

class AppearanceStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    var value by mutableStateOf(
        Appearance(
            mode = readEnum("mode", ThemeMode.System),
            glass = readEnum("glass", GlassMode.Glass),
            reduceMotion = preferences.getBoolean("reduceMotion", false),
            readingScale = preferences.getFloat("readingScale", 1f).let(::readingScale),
            accent = readEnum("accent", Accent.Black),
            darkBackground = readEnum("darkBackground", DarkBackground.Blue),
        ),
    )
        private set

    fun save(appearance: Appearance) {
        val updated = appearance.copy(readingScale = readingScale(appearance.readingScale))
        if (updated == value) return
        value = updated
        preferences.edit()
            .putString("mode", updated.mode.name)
            .putString("glass", updated.glass.name)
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
        if (scale.isFinite()) scale.coerceIn(0.85f, 1.4f) else 1f
}
