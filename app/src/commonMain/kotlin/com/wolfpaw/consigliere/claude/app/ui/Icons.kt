package com.wolfpaw.consigliere.claude.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Свои значки: тонкий контур 24×24, без библиотеки иконок. */
object Icons {
    private fun line(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (p in paths) addPath(
            pathData = PathParser().parsePathString(p).toNodes(),
            stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

    val Today = line("today", "M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM4 10h16M8 3v4M16 3v4M9 15h2")
    val Plan = line("plan", "M5 19V10M12 19V5M19 19v-7")
    val Spend = line("spend", "M4 5h2l2 10h10l2-7H7.2M9 19.5h.01M17 19.5h.01")
    val Capital = line("capital", "M12 20V11M12 11c0-4 3-6 7-6 0 4-3 6-7 6zM12 14c0-3-2-5-6-5 0 3 2 5 6 5zM7 20h10")
    val Debts = line("debts", "M3 8a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM3 10h18M7 15h3")
    val Plus = line("plus", "M12 5v14M5 12h14")
    val Back = line("back", "M15 6l-6 6 6 6")
    val Forward = line("forward", "M9 6l6 6-6 6")
    val Close = line("close", "M6 6l12 12M18 6L6 18")
    val Warning = line("warning", "M12 4l9 16H3zM12 10v4M12 17v.5")
    val Flag = line("flag", "M5 21V4M5 4h11l-2 4 2 4H5")
    val Undo = line("undo", "M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3")
    val Menu = line("menu", "M4 7h16M4 12h16M4 17h16")
    val Edit = line("edit", "M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4")
    val Lock = line("lock", "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    val Info = line("info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5M12 8v.5")
    val Down = line("down", "M6 9l6 6 6-6")
    val Up = line("up", "M6 15l6-6 6 6")
    val Swap = line("swap", "M7 4L4 7l3 3M4 7h14M17 14l3 3-3 3M20 17H6")
    val Bolt = line("bolt", "M13 3L5 14h6l-1 7 8-11h-6z")
    val Wallet = line("wallet", "M4 7a2 2 0 0 1 2-2h11v4M4 7v10a2 2 0 0 0 2 2h14V9H6a2 2 0 0 1-2-2zM16 14h.01")
    val Calendar = line("calendar", "M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM4 10h16M8 3v4M16 3v4")
    val Trash = line("trash", "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13")
    val Check = line("check", "M5 12l5 5 9-10")
    val Settings = line("settings", "M4 7h10M18 7h2M4 17h4M12 17h8M16 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM10 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4z")
    val Work = line("work", "M4 8h16v11H4zM9 8V5h6v3M4 13h16")
    val Target = line("target", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 12h.01")
    val Chart = line("chart", "M4 19h16M6 15l4-5 3 3 5-7")
    val List = line("list", "M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01")
    val Table = line("table", "M4 5h16v14H4zM4 10h16M4 15h16M10 5v14")
    val Card = line("card", "M3 7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM3 10h18")
    val Bank = line("bank", "M3 10l9-5 9 5M5 10v8M10 10v8M14 10v8M19 10v8M3 20h18")
    val Piggy = line("piggy", "M5 11a6 5 0 0 1 11-2h2l1 3-2 1v3h-2v2h-2v-2H9v2H7v-2.5A5 5 0 0 1 5 11zM9 9h3")
}
