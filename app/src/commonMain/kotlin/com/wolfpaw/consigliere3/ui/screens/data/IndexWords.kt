package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.payroll.fmtBp
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.monthName
import com.wolfpaw.consigliere3.ui.screens.money.monthTitleGenitive

/*
 * Слова второго способа повышения оклада (`B-60`, решение владельца 28.11: повышение суммой с даты
 * или индексация процентом с месяца). Денег здесь нет: новую сумму считает ядро, здесь ввод и подписи.
 */

internal const val RAISE_LABEL = "Как повышаем оклад"

/** Первый способ: новая сумма и дата. Он был и раньше, подпись нужна для выбора между двумя. */
internal const val RAISE_BY_SUM = "Суммой с даты"

/** Второй способ: процент и месяц. */
internal const val RAISE_BY_PERCENT = "Процентом с месяца"

internal const val RAISE_RULE =
    "Оклад повышается двумя способами: новой суммой с даты или процентом с месяца. " +
        "Процент считается от оклада на первое число месяца, прошлые месяцы не меняются."

internal const val INDEX_PERCENT_LABEL = "Процент индексации, %"
internal const val INDEX_PERCENT_HINT = "Процент индексации"
internal const val INDEX_MONTH_LABEL = "С какого месяца"
internal const val INDEX_MONTH_HINT = "Месяц индексации, например 03.2027"

/** Пометка в истории условий: видно, каким способом подняли оклад. */
internal const val INDEX_MARK = "индексация"

private val MONTH_PATTERN = Regex("""^(\d{1,2})[.\-/\s](\d{4})$""")
private val PERCENT_PATTERN = Regex("""^\d{1,4}(\.\d{0,2})?$""")

/** Месяц из поля: `03.2027`, `3.2027`, `03/2027`, `03 2027`. null значит «не разобрать». */
internal fun parseIndexMonth(text: String): YearMonth? {
    val found = MONTH_PATTERN.find(text.trim()) ?: return null
    val month = found.groupValues[1].toIntOrNull() ?: return null
    val year = found.groupValues[2].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    if (year !in 2000..2100) return null
    return YearMonth(year, month)
}

/** Причина, по которой месяц не принимается, словами. null значит «принимается». */
internal fun indexMonthProblem(text: String): String? = when {
    text.isBlank() -> "Укажите месяц индексации, например 03.2027."
    parseIndexMonth(text) == null -> "Месяц это число от 1 до 12 и год: например 03.2027."
    else -> null
}

/** Процент из поля в базисные пункты: 8 значит 800, 7,5 значит 750. null значит «не разобрать». */
internal fun parseIndexPercent(text: String): Int? {
    if (text.isBlank()) return null
    if (text.contains('-') || text.contains('\u2212')) return null
    val cleaned = text.trim().replace(',', '.')
    if (!PERCENT_PATTERN.matches(cleaned)) return null
    val parts = cleaned.split('.')
    val whole = parts[0].toLongOrNull() ?: return null
    val frac = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
    return (whole * 100 + frac).toInt()
}

/** Причина, по которой процент не принимается, словами. null значит «принимается». */
internal fun indexPercentProblem(text: String): String? {
    val bp = parseIndexPercent(text)
        ?: return if (text.isBlank()) {
            "Укажите процент индексации, например 8."
        } else {
            "Процент индексации пишется числом: например 8 или 7,5."
        }
    return when {
        bp <= 0 -> "Процент индексации должен быть больше нуля."
        bp > 10_000 -> "Индексация не больше 100%."
        else -> null
    }
}

/** Подпись до сохранения: что станет с окладом. Обе суммы приходят из ядра, здесь только слова. */
internal fun indexationWords(ym: YearMonth, bp: Bp, before: Kop, after: Kop): String =
    "С 1 " + monthName(ym.m) + " " + ym.y + " оклад вырастет на " + fmtBp(bp) + ": " +
        rubText(before) + "\u00A0₽ станет " + rubText(after) + "\u00A0₽."

/** Индексация возможна только месяцем после прежнего условия: подпись называет эту дату. */
internal fun indexTooEarlyWords(lastFrom: Date): String =
    "Индексация может быть только после " + dayWords(lastFrom) + ": с этой даты уже действует прежний оклад."

/** Правило под пустыми полями: какие числа принимаются и с какого месяца. */
internal fun indexMonthRuleWords(lastFrom: Date): String =
    "Процент от 1 до 100, месяц позже " + dayWords(lastFrom) + "."

/**
 * Сообщение в списке работ после сохранения индексации. Название без внешних кавычек: у работы
 * «ООО «Ромашка»» кавычки уже есть, и вторые дали бы «ООО «Ромашка»».
 */
internal fun indexSavedWords(name: String, ym: YearMonth, bp: Bp, before: Kop, after: Kop): String =
    "Оклад работы " + name + " вырос на " + fmtBp(bp) + " с 1 " + monthTitleGenitive(ym.m) + " " + ym.y + ": " +
        rubText(before) + "\u00A0₽ стало " + rubText(after) + "\u00A0₽."

/** Пометка строки истории: индексация это повышение для всех, у суммы с даты пометки нет. */
internal fun indexHistoryMark(raiseForAll: Boolean, raiseBp: Int = 0): String = when {
    !raiseForAll -> ""
    // Процент стоит рядом со словом (решение владельца 01.12, `B-110`): человек видит число,
    // которым получен оклад. У старого файла процента нет, и остаётся слово без числа.
    raiseBp > 0 -> " · " + INDEX_MARK + " " + (raiseBp / 100).toString() + piece(raiseBp % 100) + " %"
    else -> " · " + INDEX_MARK
}

/** Дробная часть процента: 8,5 это «,5», а 8 это пусто. */
private fun piece(frac: Int): String =
    if (frac == 0) "" else "," + frac.toString().padStart(2, '0').trimEnd('0')

/** Текст процента для подсказок: 850 базисных пунктов это «8,5 %». */
internal fun raisePercentText(bp: Int): String =
    (bp / 100).toString() + piece(bp % 100) + " %"

/** Дата словами: «1 марта 2027». Год нужен: условия живут годами. */
private fun dayWords(d: Date): String = d.d.toString() + " " + monthName(d.m) + " " + d.y
