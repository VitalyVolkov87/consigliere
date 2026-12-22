package com.wolfpaw.consigliere.ui.widget

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.engine.v09Money
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.screens.money.monthName

/**
 * Что пишет виджет: две строки с подписями. Считает тот же движок, что и экраны, поэтому числа
 * виджета не расходятся с приложением.
 *
 * Три состояния различаются словами: пустой профиль, сбой чтения и обычные числа. Ноль вместо
 * отсутствия данных не подставляется: ноль это сумма, а не «не знаю».
 */
data class WidgetLines(
    val partLabel: String,
    val part: String,
    val secondLabel: String,
    val second: String,
)

/** Строки виджета для обычного профиля. */
fun widgetLines(profile: Profile, asOf: Date): WidgetLines {
    val engine = Engine(profile, asOf = asOf)
    // Движок всегда отдаёт вид денег на дату; проверка на null была мёртвой ветвью.
    val view = engine.v09Money(asOf.ym, asOf) ?: engine.money(asOf.ym, asOf)
    val end = view.parts.getOrNull(view.partIndex)?.end ?: asOf
    return WidgetLines(
        partLabel = "На жизнь до " + end.d + " " + monthName(end.m),
        part = rubRoundText(view.left(view.partIndex)) + "\u00A0₽",
        // Спецификация называет второе число «на месяц»: это остаток на месяц, а не сумма,
        // которой можно расплатиться. Путать их нельзя: числа разные.
        secondLabel = "На месяц",
        second = rubRoundText(view.monthLeft) + "\u00A0₽",
    )
}

/** Строки виджета, когда профиля нет или он не читается. */
fun widgetEmptyLines(emptyFile: Boolean): WidgetLines = if (emptyFile) {
    WidgetLines("Откройте приложение", "", "Данных пока нет", "")
} else {
    WidgetLines("Не удалось прочитать", "", "Проверьте профиль в приложении", "")
}
