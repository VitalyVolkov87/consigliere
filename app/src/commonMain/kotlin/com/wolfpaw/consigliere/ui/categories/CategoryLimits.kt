package com.wolfpaw.consigliere.ui.categories

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.ProfileCategory
import com.wolfpaw.consigliere.core.finance.FinanceSpendCategoryRow
import com.wolfpaw.consigliere.ui.kit.rubText

// ---------------------------------------------------------------------------------------------
// Лимит категории на календарный месяц (решение владельца 28.11, B-43, ответ Б)
//
// Здесь только слова и правка списка категорий. Вычитание остатка живёт в ядре, в строке отчёта
// (`FinanceSpendCategoryRow.limitLeft` и `limitOver`), поэтому экран и лист не могут посчитать по-разному.
// ---------------------------------------------------------------------------------------------

/** Подпись под названием категории: «Лимит 30 000 ₽ в месяц» или «Без лимита». */
fun categoryLimitText(limit: Kop): String =
    if (limit.v <= 0L) "Без лимита" else "Лимит " + rubText(limit) + "\u00A0₽ в месяц"

/**
 * Что стало с лимитом: «из 30 000 ₽ осталось 9 500 ₽», «из 30 000 ₽ перерасход 5 000 ₽»
 * или «из 30 000 ₽ всё израсходовано». Без лимита говорить нечего, поэтому пустая строка.
 */
fun limitRestText(amount: Kop, limit: Kop): String {
    if (limit.v <= 0L) return ""
    val row = FinanceSpendCategoryRow(
        categoryId = "",
        name = "",
        amount = amount,
        count = 0,
        ops = emptyList(),
        limit = limit,
    )
    val head = "из " + rubText(row.limit) + "\u00A0₽ "
    return when {
        row.limitOver.v > 0L -> head + "перерасход " + rubText(row.limitOver) + "\u00A0₽"
        row.limitLeft.v > 0L -> head + "осталось " + rubText(row.limitLeft) + "\u00A0₽"
        else -> head + "всё израсходовано"
    }
}

/**
 * Записывает лимит категории в профиль.
 *
 * Встроенная категория хранится отдельной записью только когда у неё есть отличие от каталога:
 * скрытие или лимит. Снятый лимит у встроенной категории убирает её запись целиком, чтобы профиль
 * не рос пустыми строками. У своей категории запись это и есть категория, поэтому она остаётся
 * на месте с нулевым лимитом.
 *
 * [target] это категория в том виде, в каком её показывает лист: у встроенной идентификатор равен
 * названию, у своей приходит из профиля.
 */
fun setCategoryLimit(categories: List<ProfileCategory>, target: ProfileCategory, limit: Kop): List<ProfileCategory> {
    require(limit.v >= 0L) { "лимит не бывает отрицательным: ${limit.v}" }
    val id = target.id.ifBlank { target.name }
    val stored = categories.firstOrNull { it.id.ifBlank { it.name } == id }
    val rest = categories.filterNot { it.id.ifBlank { it.name } == id }
    if (limit.v == 0L && !target.custom && !target.hidden) return rest
    val kept = stored ?: target
    return rest + kept.copy(id = id, limit = limit)
}
