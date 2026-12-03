package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.engine.IncomeScenarioResult
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Ответ сценария словами и числами: то, что человек читает в листе.
 *
 * Падежи здесь, а не на экране: месяц после «в» идёт предложным («в ноябре»), после «на конец» и «с»
 * родительным («на конец ноября»). Ошибка в падеже видна только на снимке, а тест ловит её сразу.
 */
data class ScenarioText(
    /** Тихая подсказка под числами. */
    val note: String? = null,
    /** Подсказка на подложке: важное следствие, которого в строках не видно. */
    val info: String? = null,
)

/**
 * Отличается ли месяц сценария от обычного плана (решение владельца 01.12, `B-212`).
 *
 * Таблица на горизонте отмечает такие месяцы: без отметки человек не найдёт, где сценарий начал
 * действовать, а где всё как было. Доход, жизнь и деньги на конец сравниваются вместе: сценарий
 * может не менять доход, но менять жизнь.
 */
fun scenarioRowMarked(month: com.wolfpaw.consigliere3.core.engine.ScenarioMonth): Boolean =
    month.incomeChanged || month.lifeChanged || month.endChanged

/** Ответ сценария целиком: строки, подсказки и два случая, когда сравнивать нечего. */
/**
 * Слова сценария (решение владельца 01.12, `B-212`).
 *
 * Чисел по месяцам здесь больше нет: их показывает таблица на горизонте, а по короткому ответу
 * владелец сказал, что не видно, что человека ждёт. Остались два вывода, которых в таблице нет:
 * хватает ли денег до конца плана и с какого месяца их не станет хватать.
 */
fun scenarioText(answer: IncomeScenarioResult): ScenarioText {
    if (!answer.applicable) return ScenarioText(note = answer.note)
    if (answer.changesNothing) return ScenarioText(note = "Сценарий ничего не меняет: числа останутся прежними.")
    val outAfter = answer.runsOutAfter
    val outBefore = answer.runsOutBefore
    val info = when {
        outAfter != null && outBefore == null ->
            "Денег на конец месяца не станет хватать с " + monthOf(outAfter.y, outAfter.m) + "."
        outAfter != null && outBefore != null ->
            "Денег не хватает с " + monthOf(outBefore.y, outBefore.m) +
                ", а со сценарием с " + monthOf(outAfter.y, outAfter.m) + "."
        else -> null
    }
    val note = if (info == null) {
        "Денег хватает до конца плана: сумма на жизнь подстраивается под доход."
    } else {
        null
    }
    return ScenarioText(note = note, info = info)
}

/** Месяц после «в»: «в ноябре 2026». */
internal fun monthIn(year: Int, month: Int): String = monthTitlePrepositional(month) + " " + year

/** Месяц после «на конец» и «с»: «ноября 2026». */
internal fun monthOf(year: Int, month: Int): String = monthTitleGenitive(month) + " " + year

private fun amount(k: com.wolfpaw.consigliere3.core.Kop): String = rubText(k) + "\u00A0₽"
