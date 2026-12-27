package com.wolfpaw.consigliere.ui.widget

import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.core.finance.availableForPurchases
import com.wolfpaw.consigliere.core.finance.monthForPurchases
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.screens.money.monthName

/**
 * Что пишет виджет: две строки с подписями. Считает тот же чистый FinanceSnapshot, что и экраны,
 * поэтому числа виджета не расходятся с приложением: своего расчёта у виджета нет.
 *
 * Четыре состояния различаются словами: пустой профиль, сбой чтения, неполный расчёт (blocking
 * FinanceGap) и обычные числа. Ноль вместо отсутствия данных не подставляется: ноль это сумма,
 * а не «не знаю».
 */
data class WidgetLines(
    val partLabel: String,
    val part: String,
    val secondLabel: String,
    val second: String,
)

/**
 * Строки виджета для обычного профиля: остаток текущей части по рабочим остаткам снимка и
 * остаток месяца по строке месячного бюджета. unknown и blocking gap дают [widgetBlockedLines],
 * а не ноль.
 */
fun widgetLines(profile: Profile, asOf: Date): WidgetLines {
    val snapshot = try {
        FinanceBook.calculate(profile, asOf).overview
    } catch (error: IllegalArgumentException) {
        return widgetBlockedLines()
    }
    return widgetLines(snapshot)
}

/** Строки виджета по уже посчитанному снимку: второй расчёт не создаётся. */
fun widgetLines(snapshot: FinanceSnapshot): WidgetLines {
    if (snapshot.blocked) return widgetBlockedLines()
    val month = snapshot.months.firstOrNull() ?: return widgetBlockedLines()
    if (month.parts.isEmpty()) return widgetBlockedLines()
    val today = snapshot.asOf
    // Часть внутри сегодняшнего дня; если такой нет, последняя начавшаяся, иначе первая.
    val index = month.parts.indexOfFirst { today >= it.start && today <= it.end }
        .takeIf { it >= 0 }
        ?: month.parts.indexOfLast { it.start <= today }.takeIf { it >= 0 }
        ?: 0
    val part = month.parts[index]
    return WidgetLines(
        partLabel = "На жизнь до " + part.end.d + " " + monthName(part.end.m),
        part = rubRoundText(snapshot.availableForPurchases) + "\u00A0₽",
        // Спецификация называет второе число «на месяц»: это остаток на месяц, а не сумма,
        // которой можно расплатиться. Путать их нельзя: числа разные.
        secondLabel = "На месяц",
        second = rubRoundText(snapshot.monthForPurchases ?: month.row.left) + "\u00A0₽",
    )
}

/** Строки виджета, когда профиля нет или он не читается. */
fun widgetEmptyLines(emptyFile: Boolean): WidgetLines = if (emptyFile) {
    WidgetLines("Откройте приложение", "", "Данных пока нет", "")
} else {
    WidgetLines("Не удалось прочитать", "", "Проверьте профиль в приложении", "")
}

/** Строки виджета, когда снимок заблокирован gap: числа не показываются, ноль не подставляется. */
fun widgetBlockedLines(): WidgetLines =
    WidgetLines("Расчёт неполный", "", "Проверьте данные в приложении", "")
