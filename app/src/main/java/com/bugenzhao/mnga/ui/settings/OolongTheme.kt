package com.bugenzhao.mnga.ui.settings

import android.content.Context
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Shapes
import androidx.compose.material.Surface
import androidx.compose.material.Typography
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import kotlin.math.hypot

// Adapted from Oolong caaa39ef, GPL-3.0, ui/designsystem/theme/{Palettes,Theme,Type,Shape}.kt.
@Immutable
data class OolongColors(
    val accent: Color,
    val onAccent: Color,
    val emphasis: Color,
    val onEmphasis: Color,
    val background: Color,
    val card: Color,
    val inset: Color,
    val chip: Color,
    val divider: Color,
    val text: Color,
    val textSecondary: Color,
    val topBarContent: Color,
    val searchField: Color,
    val dark: Boolean,
)

private val TiebaBlue = Color(0xFF4477E0)

val LocalAppearance = staticCompositionLocalOf { Appearance() }
val LocalOolongColors = staticCompositionLocalOf { light(Color.Black, Color.Black) }

@Composable
fun OolongTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = when (appearance.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colors = appearance.colors(LocalContext.current, dark)
    val materialColors = if (dark) {
        darkColors(
            primary = colors.accent, secondary = colors.emphasis, background = colors.background,
            surface = colors.card, onPrimary = colors.onAccent, onSecondary = colors.onEmphasis,
            onBackground = colors.text, onSurface = colors.text,
        )
    } else {
        lightColors(
            primary = colors.accent, secondary = colors.emphasis, background = colors.background,
            surface = colors.card, onPrimary = colors.onAccent, onSecondary = colors.onEmphasis,
            onBackground = colors.text, onSurface = colors.text,
        )
    }
    // The Oolong spring factories read this before child content creates animation specs.
    Motion.bounceless = appearance.reduceMotion
    CompositionLocalProvider(
        LocalAppearance provides appearance,
        LocalOolongColors provides colors,
        LocalReduceMotion provides appearance.reduceMotion,
    ) {
        MaterialTheme(colors = materialColors, typography = OolongTypography, shapes = OolongShapes) {
            CompositionLocalProvider(LocalIndication provides PressFeedback.Overlay) {
                Surface(color = colors.background, contentColor = colors.text, content = content)
            }
        }
    }
}

internal fun Appearance.colors(context: Context, dark: Boolean): OolongColors {
    val accentColor = accent.color(context)
    if (!dark) return light(accentColor, accentColor)
    val lifted = lifted(accentColor)
    return when (darkBackground) {
        DarkBackground.Blue -> night(0xFF17212B, 0xFF202B37, 0xFF242F3D, 0xFF242F3D, 0xFF242F3D, lifted)
        DarkBackground.Grey -> night(0xFF202020, 0xFF2A2A2A, 0xFF1E1E1E, 0xFF323232, 0xFF2C2C2C, lifted)
        DarkBackground.Black -> night(0xFF000000, 0xFF101010, 0xFF1E1E1E, 0xFF1E1E1E, 0xFF1E1E1E, lifted)
    }
}

private fun light(accent: Color, emphasis: Color) = OolongColors(
    accent = accent, onAccent = Color.White, emphasis = emphasis, onEmphasis = Color.White,
    background = Color.White, card = Color.White, inset = Color(0xFFF8F8F8), chip = Color(0xFFF8F8F8),
    divider = Color(0xFFF5F5F5), text = Color(0xDE000000), textSecondary = Color(0x99000000),
    topBarContent = Color.Black, searchField = Color(0xFFF8F8F8), dark = false,
)

private fun night(background: Long, card: Long, inset: Long, chip: Long, searchField: Long, accent: Color) = OolongColors(
    accent = accent, onAccent = Color(background), emphasis = accent, onEmphasis = Color(background),
    background = Color(background), card = Color(card), inset = Color(inset), chip = Color(chip),
    divider = Color(inset), text = Color(0xDEEEEEEE), textSecondary = Color(0x99EEEEEE),
    topBarContent = Color(0xFFEEEEEE), searchField = Color(searchField), dark = true,
)

private fun Accent.color(context: Context): Color = when (this) {
    Accent.Black -> Color.Black
    Accent.Blue -> TiebaBlue
    Accent.Purple -> Color(0xFF6E52C9)
    Accent.Pink -> Color(0xFFD9577A)
    Accent.Red -> Color(0xFFD6362C)
    Accent.Green -> Color(0xFF2F8F5B)
    Accent.System -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Color(context.getColor(android.R.color.system_accent1_600))
    } else TiebaBlue
}

private fun lifted(color: Color): Color {
    val lab = color.convert(ColorSpaces.CieLab)
    val (lightness, a, b) = Triple(lab.red, lab.green, lab.blue)
    return if (hypot(a, b) < 8f) Color(82f, 0f, 0f, 1f, ColorSpaces.CieLab).convert(ColorSpaces.Srgb)
    else Color(maxOf(lightness, 70f), a, b, 1f, ColorSpaces.CieLab).convert(ColorSpaces.Srgb)
}

private val OolongTypography = Typography(
    body1 = TextStyle.Default.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    subtitle1 = TextStyle.Default.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 0.15.sp),
    button = TextStyle.Default.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 0.15.sp),
)

private val OolongShapes = Shapes(
    small = SmoothCornerShape(4.dp),
    medium = SmoothCornerShape(12.dp),
    large = RoundedCornerShape(0.dp),
)
