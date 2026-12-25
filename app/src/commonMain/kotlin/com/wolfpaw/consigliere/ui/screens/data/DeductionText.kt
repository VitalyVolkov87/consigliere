package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.finance.FinanceDeductionLimit
import com.wolfpaw.consigliere.core.finance.FinanceDeductionYear
import com.wolfpaw.consigliere.core.model.MortgageDeduction
import com.wolfpaw.consigliere.ui.kit.Months
import com.wolfpaw.consigliere.ui.kit.rubText

/** Название месяца для чипа: номер от 1 до 12, всё остальное считается маем. */
fun deductionMonthLabel(month: Int): String = Months.nominative(month)

/** Месяц в родительном падеже для даты: 5 даёт «мая». */
fun deductionMonthOf(month: Int): String = Months.genitive(month)

/**
 * Правило словами: что за вычет, сколько и чем ограничен. Человеку не нужно помнить статью:
 * ставка, предел и ограничение по налогу названы здесь же.
 */
fun deductionHint(): String =
    "Возврат 13 процентов от процентов по ипотеке. Приходит раз в год за прошлый год, " +
        "не больше 390 000\u00A0₽ за всё время и не больше НДФЛ за год."

/**
 * Строка ближайшего возврата: дата, сумма и за какой год. День пятнадцатое, как в первой версии;
 * месяц выбирает человек, поэтому строка называет именно его.
 */
fun deductionForecastLine(row: FinanceDeductionYear, month: Int): String =
    "15 " + deductionMonthOf(month) + " " + (row.year + 1) + " года: " + rubText(row.refund) +
        "\u00A0₽ за " + row.year + " год"

/**
 * Из чего сложился возврат: проценты года, НДФЛ года и что ограничило сумму. Без этого человек
 * видел бы меньше 13 процентов и не понимал почему.
 */
fun deductionBasisLine(row: FinanceDeductionYear): String =
    "Проценты за " + row.year + " год: " + rubText(row.interest) + "\u00A0₽ · НДФЛ: " + rubText(row.ndfl) +
        "\u00A0₽ · ограничено: " + deductionLimitLabel(row.limit)

/** Чем ограничен возврат, словами. */
fun deductionLimitLabel(limit: FinanceDeductionLimit): String = when (limit) {
    FinanceDeductionLimit.INTEREST -> "13 процентов от процентов"
    FinanceDeductionLimit.NDFL -> "НДФЛ за год"
    FinanceDeductionLimit.RETURN_CAP -> "остаток предела 390 000\u00A0₽"
    FinanceDeductionLimit.NOTHING -> "возврата нет"
}

/** Пустой ответ, когда считать нечего: что сделать, а не молчание. */
fun deductionEmptyLine(): String =
    "Пока считать нечего: отметьте ипотеку в «Кредитах». Год, начавшийся до точки отсчёта, не считается."
