package com.wolfpaw.consigliere.claude.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Свои значки в стиле макетов: тонкий контур 24×24. Без библиотеки иконок. */
object Icons {
    private fun line(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (p in paths) addPath(
            pathData = PathParser().parsePathString(p).toNodes(),
            stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

    val Home = line("home", "M4 11l8-7 8 7v9H4z")
    val Plan = line("plan", "M5 19V10M12 19V5M19 19v-7")
    val Debts = line("debts", "M3 8a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM3 10h18")
    val More = line("more", "M6 12h.01M12 12h.01M18 12h.01")
    val Plus = line("plus", "M12 5v14M5 12h14")
    val Back = line("back", "M15 6l-6 6 6 6")
    val Forward = line("forward", "M9 6l6 6-6 6")
    val Close = line("close", "M6 6l12 12M18 6L6 18")
    val Warning = line("warning", "M12 4l9 16H3zM12 10v4M12 17v.5")
    val Flag = line("flag", "M5 21V4M5 4h11l-2 4 2 4H5")
    val Undo = line("undo", "M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3")
}
