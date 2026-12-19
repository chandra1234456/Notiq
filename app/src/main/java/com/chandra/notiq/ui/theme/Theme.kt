package com.chandra.notiq.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.chandra.notiq.data.Prefs

/** Design tokens, mirroring the CSS variables of the prototype. */
class NColors(
    val dark: Boolean, val bg: Color, val s1: Color, val s2: Color, val bd: Color,
    val tx: Color, val tx2: Color, val tx3: Color, val card: Color, val sheet: Color, val glass: Color,
    val accent: Color, val accent2: Color,
) {
    val grad get() = Brush.linearGradient(listOf(accent, accent2))
    val onAccent = Color.White
}

val LocalN = staticCompositionLocalOf<NColors> { error("NotiqTheme missing") }
val LocalNoteFont = staticCompositionLocalOf<FontFamily> { FontFamily.SansSerif }
val LocalNoteScale = staticCompositionLocalOf { 1f }

fun buildColors(dark: Boolean, accent: Color): NColors {
    val a2 = lerp(accent, Color(0xFFFF6AC1), .45f)
    return if (dark) NColors(true, Color(0xFF0B0B11), Color.White.copy(.045f), Color.White.copy(.08f), Color.White.copy(.09f),
        Color(0xFFF3F2F8), Color(0xFFA3A2B3), Color(0xFF6D6C7D), Color(0xFF16161F), Color(0xFF14141C), Color(0xCC181822), accent, a2)
    else NColors(false, Color(0xFFF6F5FA), Color(0x0A141432), Color(0x12141432), Color(0x1A141432),
        Color(0xFF17151F), Color(0xFF5B596A), Color(0xFF8E8C9D), Color.White, Color.White, Color(0xCCFFFFFF), accent, a2)
}

val ACCENTS = listOf(0xFF8B7BFF, 0xFFFF6AC1, 0xFF4D9BFF, 0xFF2FD5C4, 0xFF3DDC97, 0xFFF5C542, 0xFFFF9A4D, 0xFFFF5D6C)

val NOTE_COLORS = linkedMapOf(
    "" to Color.Transparent, "red" to Color(0xFFFF5D6C), "orange" to Color(0xFFFF9A4D), "yellow" to Color(0xFFF5C542), "green" to Color(0xFF3DDC97),
    "teal" to Color(0xFF2FD5C4), "blue" to Color(0xFF4D9BFF), "purple" to Color(0xFF9B7BFF), "pink" to Color(0xFFFF6AC1),
)

class FontOpt(val id: String, val name: String, val desc: String, val family: FontFamily, val scale: Float)

val FONT_OPTS = listOf(
    FontOpt("sans", "Sans", "Clean & modern", FontFamily.SansSerif, 1f),
    FontOpt("serif", "Serif", "Editorial", FontFamily.Serif, 1.06f),
    FontOpt("mono", "Mono", "Code-friendly", FontFamily.Monospace, .9f),
    FontOpt("round", "Rounded", "Soft & friendly", FontFamily(Font(DeviceFontFamilyName("sans-serif-rounded"))), 1.02f),
    FontOpt("hand", "Handwritten", "Personal", FontFamily.Cursive, 1.2f),
)

@Composable
fun NotiqTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val dark = when (prefs.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val c = buildColors(dark, Color(prefs.accent.toInt()))
    val font = FONT_OPTS.firstOrNull { it.id == prefs.font } ?: FONT_OPTS[0]
    val scheme = if (dark) darkColorScheme(primary = c.accent, background = c.bg, surface = c.card, onSurface = c.tx, onBackground = c.tx)
    else lightColorScheme(primary = c.accent, background = c.bg, surface = c.card, onSurface = c.tx, onBackground = c.tx)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
    CompositionLocalProvider(LocalN provides c, LocalNoteFont provides font.family, LocalNoteScale provides font.scale) {
        MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
    }
}
