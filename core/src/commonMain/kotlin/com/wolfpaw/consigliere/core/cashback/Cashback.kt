package com.wolfpaw.consigliere.core.cashback

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.of
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.rubEquivalent

/**
 * Кэшбэк карты за месяц покупок (решение владельца 28.11, `B-55`).
 *
 * Одно правило на весь проект: считает ядро, экран только печатает. База это записанные траты этой
 * карты (`Op` со счётом карты и видом «трата»), возвраты те же, что в отчёте по тратам, поэтому
 * кэшбэк и отчёт не расходятся в суммах. Ни план, ни оценка трат в расчёт не входят: приложение
 * не знает, чем человек заплатит в будущем, а выдуманная покупка дала бы выдуманные деньги.
 *
 * Записи в чужой валюте входят рублёвым эквивалентом по снимку курса записи, как в отчёте:
 * сегодняшний курс прошлое не переписывает.
 */

/** Строка месяца: категория, её траты после возвратов, процент и начисленный кэшбэк. */
data class CashbackRow(val categoryId: String, val name: String, val spent: Kop, val bp: Bp, val amount: Kop)

/**
 * Кэшбэк за месяц покупок [ym]. [accrued] это начислено по строкам, [total] это к выплате после
 * лимита: строки остаются полными, чтобы человек видел, сколько начислено и сколько срезал лимит.
 */
data class CashbackMonth(
    val ym: YearMonth,
    val rows: List<CashbackRow>,
    /** К выплате: начислено, но не больше лимита месяца покупок. */
    val total: Kop,
    val limit: Kop,
) {
    /** Начислено по строкам до лимита. */
    val accrued: Kop get() = Kop(rows.sumOf { it.amount.v })

    /** Сработал ли лимит: тогда в выплату пошла только его часть. */
    val capped: Boolean get() = limit.v > 0L && accrued.v > limit.v

    /** Кэшбэка нет: ни строк, ни денег. */
    val empty: Boolean get() = rows.isEmpty()
}

/**
 * Кэшбэк по карте [card] за календарный месяц [ym] покупок.
 *
 * Проценты: у категории со своим процентом он, у остальных базовый. Округление одно на категорию
 * и до копейки. Возвратов больше, чем трат: строка нулевая, а не отрицательная, кэшбэк не бывает
 * долгом. Траты до точки отсчёта профиля не считаются: их в модели нет.
 */
fun cashbackMonth(profile: Profile, card: Account, ym: YearMonth): CashbackMonth {
    val cb = card.cashbackOn(ym.last)
    if (cb == null || !cb.on) return CashbackMonth(ym, emptyList(), Kop(0), Kop(0))
    val byId = profile.ops.associateBy { it.id }
    val spent = LinkedHashMap<String, Long>()
    val labels = LinkedHashMap<String, String>()
    fun inMonth(op: Op): Boolean = op.account == card.id && op.date >= profile.startDate && op.date.ym == ym

    profile.ops.forEach { op ->
        if (!inMonth(op)) return@forEach
        when {
            op.kind == OpKind.SPEND && op.amount.v < 0L -> {
                val id = op.categoryId
                spent[id] = (spent[id] ?: 0L) + (-op.rubEquivalent(profile.accounts).v)
                if (op.category.isNotBlank()) labels.putIfAbsent(id, op.category)
            }
            op.refundOf != null && op.amount.v > 0L -> {
                val linked = op.refundOf?.let { byId[it] }
                val id = op.categoryId.ifBlank { linked?.categoryId.orEmpty() }
                spent[id] = (spent[id] ?: 0L) - op.rubEquivalent(profile.accounts).v
                val label = op.category.ifBlank { linked?.category.orEmpty() }
                if (label.isNotBlank()) labels.putIfAbsent(id, label)
            }
        }
    }

    val rows = spent.mapNotNull { (id, sum) ->
        if (sum <= 0L) return@mapNotNull null
        val bp = cb.bpOf(id)
        val amount = if (bp.v <= 0) Kop(0) else Kop(sum).of(bp)
        if (amount.v <= 0L) null else CashbackRow(id, categoryLabel(profile, id, labels[id].orEmpty()), Kop(sum), bp, amount)
    }.sortedWith(compareByDescending<CashbackRow> { it.amount.v }.thenBy { it.name })

    val accrued = Kop(rows.sumOf { it.amount.v })
    val total = if (cb.limit.v > 0L) minOf(accrued, cb.limit) else accrued
    return CashbackMonth(ym, rows, total, cb.limit)
}

/** Название категории кэшбэка: своя из профиля, иначе сохранённое в записи, иначе идентификатор. */
private fun categoryLabel(profile: Profile, categoryId: String, stored: String): String {
    if (categoryId.isBlank()) return "Без категории"
    profile.categories.firstOrNull { it.id == categoryId }?.name?.let { return it }
    if (stored.isNotBlank()) return stored
    return categoryId
}
