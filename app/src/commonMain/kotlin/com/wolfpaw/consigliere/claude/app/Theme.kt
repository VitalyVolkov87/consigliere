package com.wolfpaw.consigliere.claude.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Цвета, которых нет в Material: предупреждения, перерасход, линии таблиц. */
@Immutable
data class ExtraColors(
    val line: Color,
    val muted: Color,
    val warningBg: Color,
    val warningInk: Color,
    val overspend: Color,
    val nowBg: Color,
    val debt: Color,
    val savings: Color,
)

private val LightExtra = ExtraColors(
    line = Color(0xFFE3E7E5),
    muted = Color(0xFF5A6270),
    warningBg = Color(0xFFFDF0E6),
    warningInk = Color(0xFF8A3A06),
    overspend = Color(0xFFC0362C),
    nowBg = Color(0xFFEEF6F1),
    debt = Color(0xFFEB6834),
    savings = Color(0xFF2A78D6),
)

private val DarkExtra = ExtraColors(
    line = Color(0xFF2C3430),
    muted = Color(0xFFA3ADA8),
    warningBg = Color(0xFF3A2A1C),
    warningInk = Color(0xFFF2B27A),
    overspend = Color(0xFFFF8A80),
    nowBg = Color(0xFF1C2E24),
    debt = Color(0xFFD95926),
    savings = Color(0xFF3987E5),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1E7A46),
    onPrimary = Color.White,
    background = Color(0xFFF5F7F6),
    onBackground = Color(0xFF15181C),
    surface = Color.White,
    onSurface = Color(0xFF15181C),
    surfaceVariant = Color(0xFFE7ECE9),
    onSurfaceVariant = Color(0xFF5A6270),
    outline = Color(0xFFD5DBD8),
    error = Color(0xFFC0362C),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF5CC08A),
    onPrimary = Color(0xFF0B2416),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE8ECEA),
    surface = Color(0xFF1A1F1C),
    onSurface = Color(0xFFE8ECEA),
    surfaceVariant = Color(0xFF232A26),
    onSurfaceVariant = Color(0xFFA3ADA8),
    outline = Color(0xFF3A443F),
    error = Color(0xFFFF8A80),
)

val LocalExtraColors = staticCompositionLocalOf { LightExtra }

/** Тема по системной настройке: светлая или тёмная. */
@Composable
fun ConsigliereTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalExtraColors provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
    }
}
