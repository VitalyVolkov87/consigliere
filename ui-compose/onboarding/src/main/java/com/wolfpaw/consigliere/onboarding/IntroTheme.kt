package com.wolfpaw.consigliere.onboarding

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal object IntroColors {
    val Background = Color(0xFF0D1117)
    val Surface = Color(0xFF161B23)
    val Primary = Color(0xFF2A4FC2)
    val Accent = Color(0xFF8FA8FF)
    val Text = Color(0xFFE6EAF1)
    val Muted = Color(0xFF9AA3B2)
    val Body = Color(0xFFC9D2E3)
    val Success = Color(0xFF4CC38A)
    val Border = Color(0xFF2B3444)
}

@Composable
fun ConsigliereIntroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = IntroColors.Primary, onPrimary = Color.White,
            background = IntroColors.Background, onBackground = IntroColors.Text,
            surface = IntroColors.Surface, onSurface = IntroColors.Text,
        ), content = content,
    )
}
