package ru.vitaly.budget.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object C {
    val pay = Color(0xFFE5484D)      // платежи по кредитам
    val bill = Color(0xFFC2410C)     // обязательные расходы
    val pre = Color(0xFF3E63DD)      // досрочка
    val big = Color(0xFFF2A516)      // крупные траты
    val live = Color(0xFF2FA36B)     // жизнь, доход
    val res = Color(0xFF9AA1AD)      // резерв
    val acc = Color(0xFF3E63DD)
    val yellow = Color(0xFFFFF4D1)
    val yellowDark = Color(0xFF3B3217)
    val tiles = listOf(
        Color(0xFF2E8B57), Color(0xFF58B07F), Color(0xFF3456C9), Color(0xFF6B86E8),
        Color(0xFF8A63D2), Color(0xFFD0592F), Color(0xFF0E7C86), Color(0xFF8D6E63),
    )
    val catColors = listOf(
        Color(0xFF2FA36B), Color(0xFFF2A516), Color(0xFF3E63DD), Color(0xFFE5484D),
        Color(0xFF8A63D2), Color(0xFF0E7C86), Color(0xFFD0592F), Color(0xFF8D6E63), Color(0xFF9AA1AD),
    )
    val loanShades = listOf(
        Color(0xFF2A47B0), Color(0xFF3E63DD), Color(0xFF5677DF), Color(0xFF7D9BEA),
        Color(0xFFA8BDF2), Color(0xFFC9D6F7), Color(0xFFE5484D), Color(0xFFF2A516),
    )
}

val LocalDark = androidx.compose.runtime.staticCompositionLocalOf { false }

/** mode: 0 — как в системе, 1 — светлая, 2 — тёмная */
@Composable
fun AppTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF8DA4F0), background = Color(0xFF0E1013), surface = Color(0xFF15181D),
        surfaceVariant = Color(0xFF1D2127), onSurfaceVariant = Color(0xFF9AA1AB), outlineVariant = Color(0xFF2B3037),
        surfaceContainer = Color(0xFF1D2127), surfaceContainerLow = Color(0xFF15181D), surfaceContainerHigh = Color(0xFF23272E),
    ) else lightColorScheme(
        primary = C.acc, background = Color(0xFFF2F4F7), surface = Color(0xFFF7F8FA),
        surfaceVariant = Color(0xFFFFFFFF), onSurfaceVariant = Color(0xFF6B7280), outlineVariant = Color(0xFFE6E8EC),
        surfaceContainer = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F8FA), surfaceContainerHigh = Color(0xFFFFFFFF),
    )
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        val w = (view.context as? android.app.Activity)?.window
        if (w != null) androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
