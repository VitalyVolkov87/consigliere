package com.wolfpaw.consigliere3.ui.cashback

import com.wolfpaw.consigliere3.core.cashback.CashbackMonth
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.Cashback
import com.wolfpaw.consigliere3.core.model.CashbackCategory
import com.wolfpaw.consigliere3.ui.kit.rateText
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle
import com.wolfpaw.consigliere3.ui.screens.money.monthTitleGenitive

/*
 * Слова кэшбэка (решение владельца 28.11, B-55).
 *
 * Здесь только подписи и правка условий. Сумму считает ядро (core/cashback), экран её печатает:
 * второй расчёт в экране разошёлся бы с планом на копейку, и человек увидел бы два числа на один вопрос.
 */

/** Подсказка под полями кэшбэка: почему день выплаты это день следующего месяца. */
const val CASHBACK_HINT: String =
    "Кэшбэк считается по записанным тратам этой карты за прожитый месяц и приходит в свой день " +
        "следующего месяца: за ноябрь деньги придут в декабре. Плановые платежи в кэшбэк не входят: " +
        "банк платит за покупку, которую человек уже сделал. Повышенный процент действует " +
        "на свою категорию, остальные траты идут по базовому."

/**
 * Куда идёт кэшбэк у кредитной карты (`B-108`): сначала в долг, потом в свои деньги. Отдельная
 * подсказка, потому что у дебетовой карты долга не бывает и правило её не касается.
 */
const val CASHBACK_DEBT_HINT: String =
    "У кредитной карты кэшбэк сначала гасит долг карты. Своими деньгами на карте становится " +
        "только сумма сверх долга."

/**
 * Условия кэшбэка одной строкой: «Кэшбэк 1% с покупок, «Продукты» 5%, до 3 000 ₽ в месяц,
 * выплата 10 числа». Выключенный кэшбэк называется коротко: «Кэшбэк выключен».
 *
 * [names] это названия категорий по идентификатору: категория хранится номером, поэтому
 * переименование своей категории не теряет повышенный процент.
 */
fun cashbackSummary(cb: Cashback?, names: Map<String, String>): String {
    if (cb == null || !cb.on) return "Кэшбэк выключен"
    val parts = ArrayList<String>()
    if (cb.rateBp.v > 0) parts += "Кэшбэк " + rateText(cb.rateBp) + " с покупок"
    cb.categories.filter { it.bp.v > 0 }.forEach { c ->
        parts += "«" + (names[c.categoryId] ?: c.categoryId) + "» " + rateText(c.bp)
    }
    parts += if (cb.limit.v > 0L) "до " + rubText(cb.limit) + "\u00A0₽ в месяц" else "без лимита"
    parts += "выплата " + cb.day + " числа"
    return parts.joinToString(", ")
}

/**
 * Итог месяца покупок: «За ноябрь начислено 1 100 ₽, выплата 10 декабря».
 *
 * Лимит сработал: «За ноябрь начислено 1 100 ₽, к выплате 500 ₽: сработал лимит». Покупок по карте
 * не было: «За ноябрь покупок по карте нет». [day] это день выплаты из условий карты; в коротком
 * месяце он сжимается до последнего дня, поэтому декабрь с тридцать первым числом и апрель
 * с тридцатым называют разные дни.
 */
fun cashbackMonthText(m: CashbackMonth, day: Int): String {
    val bought = "За " + monthTitle(m.ym.m)
    if (m.empty) return bought + " покупок по карте нет"
    val accrued = bought + " начислено " + rubText(m.accrued) + "\u00A0₽"
    if (m.capped) return accrued + ", к выплате " + rubText(m.total) + "\u00A0₽: сработал лимит"
    val pay = m.ym.next().day(day)
    return accrued + ", выплата " + pay.d + " " + monthTitleGenitive(pay.m)
}

/**
 * Записывает повышенный процент категории. Ноль убирает категорию из списка: у неё снова базовый
 * процент. Порядок категорий сохраняется, повторной записи по той же категории не появляется.
 */
fun withCategoryRate(cb: Cashback, categoryId: String, bp: Bp): Cashback {
    require(categoryId.isNotBlank()) { "у повышенного процента нет категории" }
    val rest = cb.categories.filterNot { it.categoryId == categoryId }
    val next = if (bp.v <= 0) rest else rest + CashbackCategory(categoryId, bp)
    return cb.copy(categories = next)
}

/** День выплаты из поля ввода: от 1 до 31; всё остальное не день, и человеку говорится об ошибке. */
fun parseCashbackDay(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..31 }
