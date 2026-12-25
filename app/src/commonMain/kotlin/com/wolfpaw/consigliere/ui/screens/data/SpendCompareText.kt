package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.finance.FinanceSpendDiff
import com.wolfpaw.consigliere.core.finance.FinanceSpendReport
import com.wolfpaw.consigliere.ui.kit.rateText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.titleCase
import kotlin.math.abs

/**
 * Что с чем сравнивает отчёт (`B-57`): прошлый месяц или тот же месяц год назад.
 * Выбор живёт только в листе, в профиль не пишется: это взгляд, а не настройка.
 */
internal enum class SpendCompareMode { PREV, YEAR }

/** Подпись чипа: короткая, два слова. Полная формулировка живёт в подписи под чипами. */
internal fun spendCompareModeLabel(mode: SpendCompareMode): String = when (mode) {
    SpendCompareMode.PREV -> "Прошлый месяц"
    SpendCompareMode.YEAR -> "Год назад"
}

/** Месяц словами: «ноябрь 2026». */
internal fun compareMonthText(ym: YearMonth): String = monthTitle(ym.m) + " " + ym.y

/** Месяц словами с заглавной: «Ноябрь 2026»: с него начинается подпись, поэтому регистр важен. */
internal fun compareMonthTitle(ym: YearMonth): String = titleCase(compareMonthText(ym))

/**
 * Строка о том, с чем сравниваем. Три случая, и все три надо назвать словами, а не нулём:
 * профиля тогда ещё не было, записей не было вовсе, записи были и их сумма названа.
 * Молчаливый ноль человек прочитал бы как «потратил ноль», а это разные вещи.
 */
internal fun compareBeforeText(before: FinanceSpendReport, beforeStart: Boolean): String {
    val month = compareMonthTitle(before.ym)
    return when {
        beforeStart -> month + ": профиля ещё не было, сравнивать не с чем."
        before.empty -> month + ": записей о тратах нет, сравниваем с нулём."
        else -> month + ": записано " + rubText(before.total) + "\u00A0₽."
    }
}

/** Разница со знаком: «+12 000 ₽», «−9,85 ₽», «0 ₽» без знака. Копейки на месте. */
internal fun compareDiffText(change: FinanceSpendDiff): String =
    (if (change.diff.v > 0L) "+" else "") + rubText(change.diff) + "\u00A0₽"

/**
 * Изменение в процентах словами: «на 150% больше», «на 12,31% меньше», «столько же».
 * null значит процента нет: прошлая сумма ноль или минус, и процент от неё был бы враньём.
 */
internal fun comparePercentText(change: FinanceSpendDiff): String? {
    if (change.diff.v == 0L) return "столько же"
    val bp = change.changeBp ?: return null
    val word = if (bp > 0) "больше" else "меньше"
    return "на " + rateText(Bp(abs(bp))) + " " + word
}

/** Было и стало в строке категории: «было 0 ₽, стало 7 985 ₽». */
internal fun compareWasNowText(change: FinanceSpendDiff): String =
    "было " + rubText(change.before) + "\u00A0₽, стало " + rubText(change.now) + "\u00A0₽"
