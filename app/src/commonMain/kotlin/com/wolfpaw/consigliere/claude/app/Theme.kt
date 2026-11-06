package com.wolfpaw.consigliere.claude.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Смысловые цвета: каждый вид денег — свой цвет во всём приложении (таблица, графики, операции).
 * Фирменный — глубокий кобальт иконки.
 */
@Immutable
data class Palette(
    val brand: Color,
    val line: Color,
    val muted: Color,
    /** Доход и деньги на жизнь. */
    val live: Color,
    /** Платежи по кредитам. */
    val loan: Color,
    /** Постоянные обязательные платежи. */
    val bill: Color,
    /** Досрочка. */
    val prepay: Color,
    /** Траты по плану. */
    val planned: Color,
    /** Накопления и цели. */
    val savings: Color,
    /** Резерв. */
    val reserve: Color,
    val overspend: Color,
    val warningBg: Color,
    val warningInk: Color,
    val dangerBg: Color,
    val goodBg: Color,
    val nowBg: Color,
    val tiles: List<Color>,
)

private val LightPalette = Palette(
    brand = Color(0xFF1B3B6F),
    line = Color(0xFFE3E7EF),
    muted = Color(0xFF5F6878),
    live = Color(0xFF1E9A5F),
    loan = Color(0xFFDC3E46),
    bill = Color(0xFFD2600E),
    prepay = Color(0xFF3557D6),
    planned = Color(0xFFD79A00),
    savings = Color(0xFF7652D6),
    reserve = Color(0xFF8B93A1),
    overspend = Color(0xFFC8312F),
    warningBg = Color(0xFFFFF2E0),
    warningInk = Color(0xFF8A4A06),
    dangerBg = Color(0xFFFDE8E8),
    goodBg = Color(0xFFE6F5EC),
    nowBg = Color(0xFFE8EEFC),
    tiles = listOf(Color(0xFF1B3B6F), Color(0xFF3557D6), Color(0xFF1E9A5F), Color(0xFF7652D6), Color(0xFF0E8A8A), Color(0xFFD2600E)),
)

private val DarkPalette = Palette(
    brand = Color(0xFF8FA8E8),
    line = Color(0xFF262D38),
    muted = Color(0xFF9AA3B2),
    live = Color(0xFF4CC38A),
    loan = Color(0xFFFF6B70),
    bill = Color(0xFFF2913F),
    prepay = Color(0xFF8AA2FF),
    planned = Color(0xFFFFC53D),
    savings = Color(0xFFB59BFF),
    reserve = Color(0xFF8B93A1),
    overspend = Color(0xFFFF8A80),
    warningBg = Color(0xFF3A2C17),
    warningInk = Color(0xFFF6B76B),
    dangerBg = Color(0xFF3A1D1F),
    goodBg = Color(0xFF17301F),
    nowBg = Color(0xFF1C2742),
    tiles = listOf(Color(0xFF2B4A85), Color(0xFF3557D6), Color(0xFF1E7A4C), Color(0xFF5E43B0), Color(0xFF0E6E6E), Color(0xFFA9500F)),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2A4FC2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE5FB),
    onPrimaryContainer = Color(0xFF13285E),
    secondary = Color(0xFF1B3B6F),
    background = Color(0xFFF2F4F8),
    onBackground = Color(0xFF141821),
    surface = Color.White,
    onSurface = Color(0xFF141821),
    surfaceVariant = Color(0xFFE8ECF3),
    onSurfaceVariant = Color(0xFF5F6878),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF6F8FB),
    surfaceContainerHighest = Color(0xFFE8ECF3),
    outline = Color(0xFFD3D9E3),
    outlineVariant = Color(0xFFE3E7EF),
    error = Color(0xFFC8312F),
    inverseSurface = Color(0xFF1F2430),
    inverseOnSurface = Color(0xFFF2F4F8),
    inversePrimary = Color(0xFF9DB4FF),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF8FA8FF),
    onPrimary = Color(0xFF0E1D47),
    primaryContainer = Color(0xFF233A7A),
    onPrimaryContainer = Color(0xFFDDE5FB),
    secondary = Color(0xFF8FA8E8),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EAF1),
    surface = Color(0xFF161B23),
    onSurface = Color(0xFFE6EAF1),
    surfaceVariant = Color(0xFF1F2530),
    onSurfaceVariant = Color(0xFF9AA3B2),
    surfaceContainer = Color(0xFF161B23),
    surfaceContainerHigh = Color(0xFF1B212B),
    surfaceContainerHighest = Color(0xFF242B37),
    outline = Color(0xFF353D4A),
    outlineVariant = Color(0xFF262D38),
    error = Color(0xFFFF8A80),
    inverseSurface = Color(0xFFE6EAF1),
    inverseOnSurface = Color(0xFF161B23),
    inversePrimary = Color(0xFF2A4FC2),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }
val LocalDark = staticCompositionLocalOf { false }

/** Тема: 0 — как в системе, 1 — светлая, 2 — тёмная. */
@Composable
fun ConsigliereTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette, LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
    }
}
