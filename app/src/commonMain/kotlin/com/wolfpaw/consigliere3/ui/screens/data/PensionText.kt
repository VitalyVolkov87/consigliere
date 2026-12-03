package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.model.Pension
import com.wolfpaw.consigliere3.core.model.PensionIndexation
import com.wolfpaw.consigliere3.ui.kit.rateText
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.monthName

/**
 * Слова для блока «Пенсия» (макет 4.16). Денег здесь нет: сумму и индексации считает ядро
 * (`Pension.amountOn`), а это только подписи к готовым числам.
 */

/** Подпись пенсии: вид словами, как он назван в модели. */
internal fun pensionTitle(p: Pension): String = "Пенсия · " + p.kind.label

/** Сколько приходит и какого числа. Сумма берётся на дату, поэтому индексации в ней уже учтены. */
internal fun pensionRowText(p: Pension, on: Date): String =
    rubText(p.amountOn(on)) + "\u00A0₽ · " + p.day + " числа"

/** Индексации словами: «8% с 1 марта 2027 · 5% с 1 апреля 2028». Пусто значит «без индексации». */
internal fun indexationsText(list: List<PensionIndexation>): String =
    list.sortedBy { it.from }.joinToString(" · ") { rateText(it.bp) + " с " + dateWords(it.from) }

/** Дата словами: «1 марта 2027». */
internal fun dateWords(d: Date): String = "${d.d} ${monthName(d.m)} ${d.y}"

/**
 * Подпись блока: что здесь факт, а что прогноз. Сумма из выписки это факт, индексация прогноз,
 * потому что процент каждый год утверждает закон, и приложение его не угадывает.
 */
internal const val PENSION_CAPTION =
    "Сумма берётся из выписки СФР: это факт. Индексация это прогноз: процент каждый год утверждает закон. " +
        "Если дату индексации ещё не объявили, оставьте её пустой, и план посчитает без повышения."
