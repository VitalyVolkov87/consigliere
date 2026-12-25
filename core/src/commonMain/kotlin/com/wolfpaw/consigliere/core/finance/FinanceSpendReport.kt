package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.rubEquivalent

/** Строка месячного отчёта: категория, её сумма, число записей и сами записи для открытия. */
data class FinanceSpendCategoryRow(
    val categoryId: String,
    val name: String,
    /** Положительная сумма расхода: возврат её уже уменьшил. */
    val amount: Kop,
    /** Сколько записей-трат дали эту строку; возвраты в число строк не входят. */
    val count: Int,
    /** Записи-траты этой категории по дате: нажатие на строку открывает их. */
    val ops: List<OpId>,
    /** Возвраты этой категории по дате: они уже вычтены из суммы строки. */
    val refunds: List<OpId> = emptyList(),
    /** Лимит категории на календарный месяц; ноль значит «лимита нет». */
    val limit: Kop = Kop(0),
) {
    /**
     * Сколько осталось от лимита. Ноль, если лимита нет или он уже выбран. Возвраты сумму строки
     * уменьшают, поэтому они возвращают деньги и в лимит.
     */
    val limitLeft: Kop
        get() {
            if (limit.v <= 0L) return Kop(0)
            // Траты могут быть и отрицательными: возвратов больше, чем покупок. Тогда остаток
            // равен лимиту, а не больше него: больше человек себе не разрешал.
            return Kop(limit.v - amount.v.coerceIn(0L, limit.v))
        }

    /** На сколько категория вышла за лимит; ноль, если лимита нет или он не выбран. */
    val limitOver: Kop
        get() = if (limit.v <= 0L) Kop(0) else Kop((amount.v - limit.v).coerceAtLeast(0L))
}

/**
 * Отчёт «Записано расходов» за локальный календарный месяц.
 *
 * В отчёт входят только записи-траты человека: то, что действительно записано в дневнике. Повторяющиеся
 * условия без записанной траты сюда не попадают, как и даты в будущем: отчёт говорит о том, что уже было,
 * а не о том, что предполагается.
 *
 * Возврат с явной связью (`Op.refundOf`) уменьшает расход своей категории на свою дату: это деньги,
 * которые вернулись. Обычный доход возвратом не считается, даже если сумма пришла в том же месяце.
 * Категория берётся у возврата, а если она не заполнена, у связанной покупки: иначе возврат ушёл бы
 * в «Без категории» и исказил бы обе строки.
 */
data class FinanceSpendReport(
    val ym: YearMonth,
    val rows: List<FinanceSpendCategoryRow>,
    /** Итог отчёта: траты минус возвраты. */
    val total: Kop,
    /** Сколько записано трат до возвратов. */
    val spent: Kop,
    /** Сколько вернулось возвратами с явной связью. */
    val refunded: Kop,
) {
    /** В месяце нет ни одной записи отчёта: ни трат, ни возвратов. */
    val empty: Boolean get() = spent.v == 0L && refunded.v == 0L && rows.isEmpty()
}

/** Месячный отчёт по записям человека; [today] отсекает будущее. */
fun financeSpendReport(profile: Profile, ym: YearMonth, today: Date): FinanceSpendReport {
    val sums = categorySums(profile, ym.first, ym.last, today)
    return FinanceSpendReport(
        ym = ym,
        rows = sums.rows,
        total = Kop(sums.rows.sumOf { it.amount.v }),
        spent = Kop(sums.spent),
        refunded = Kop(sums.refunded),
    )
}

/**
 * Отчёт за отрезок дней: карточка «Куда ушёл период» на «Деньгах» (решение владельца 28.11, B-06).
 *
 * Считает тот же разбор записей, что и месячный отчёт, отличается только отрезок дат: второго расчёта
 * сумм по категориям нет. Поэтому карточка периода и месячный отчёт не могут разойтись в числах.
 * [from] и [to] включаются оба: это дни периода, а не границы между ними.
 */
data class FinancePeriodSpend(
    val from: Date,
    val to: Date,
    val rows: List<FinanceSpendCategoryRow>,
    /** Траты минус возвраты: то, что карточка печатает целым. */
    val total: Kop,
    val spent: Kop,
    val refunded: Kop,
)

/** Отчёт за отрезок [from]..[to]; [today] отсекает будущее, как и в месячном отчёте. */
fun financePeriodSpend(profile: Profile, from: Date, to: Date, today: Date): FinancePeriodSpend {
    val sums = categorySums(profile, from, to, today)
    return FinancePeriodSpend(
        from = from,
        to = to,
        rows = sums.rows,
        total = Kop(sums.rows.sumOf { it.amount.v }),
        spent = Kop(sums.spent),
        refunded = Kop(sums.refunded),
    )
}

/** Суммы по категориям за отрезок: строки от большей к меньшей, траты до возвратов и возвраты. */
private class CategorySums(val rows: List<FinanceSpendCategoryRow>, val spent: Long, val refunded: Long)

private fun categorySums(profile: Profile, from: Date, to: Date, today: Date): CategorySums {
    val byId = profile.ops.associateBy { it.id }
    val spends = profile.ops.filter {
        it.kind == OpKind.SPEND && it.date in from..to && it.date <= today && it.amount.v < 0L
    }
    val refunds = profile.ops.filter {
        it.refundOf != null && it.date in from..to && it.date <= today && it.amount.v > 0L
    }

    val sums = LinkedHashMap<String, Long>()
    val counts = LinkedHashMap<String, Int>()
    val rowsOps = LinkedHashMap<String, MutableList<Op>>()
    val rowsRefunds = LinkedHashMap<String, MutableList<Op>>()
    val labels = LinkedHashMap<String, String>()
    spends.forEach { op ->
        // Запись в чужой валюте входит рублёвым эквивалентом по снимку курса, а не по сегодняшнему.
        sums[op.categoryId] = (sums[op.categoryId] ?: 0L) + (-op.rubEquivalent(profile.accounts).v)
        counts[op.categoryId] = (counts[op.categoryId] ?: 0) + 1
        rowsOps.getOrPut(op.categoryId) { ArrayList() }.add(op)
        if (op.category.isNotBlank()) labels.putIfAbsent(op.categoryId, op.category)
    }
    refunds.forEach { refund ->
        val linked = refund.refundOf?.let { byId[it] }
        val id = refund.categoryId.ifBlank { linked?.categoryId.orEmpty() }
        sums[id] = (sums[id] ?: 0L) - refund.rubEquivalent(profile.accounts).v
        rowsOps.getOrPut(id) { ArrayList() }
        rowsRefunds.getOrPut(id) { ArrayList() }.add(refund)
        val label = refund.category.ifBlank { linked?.category.orEmpty() }
        if (label.isNotBlank()) labels.putIfAbsent(id, label)
    }

    val rows = sums.map { (id, sum) ->
        val list = rowsOps[id].orEmpty()
        FinanceSpendCategoryRow(
            categoryId = id,
            name = financeCategoryNameOf(profile, id, labels[id].orEmpty()),
            amount = Kop(sum),
            count = counts[id] ?: 0,
            ops = list.sortedBy { it.date }.map { it.id },
            refunds = rowsRefunds[id].orEmpty().sortedBy { it.date }.map { it.id },
            limit = financeCategoryLimitOf(profile.categories, id),
        )
    }.sortedWith(compareByDescending<FinanceSpendCategoryRow> { it.amount.v }.thenBy { it.name })

    return CategorySums(
        rows = rows,
        spent = spends.sumOf { -it.rubEquivalent(profile.accounts).v },
        refunded = refunds.sumOf { it.rubEquivalent(profile.accounts).v },
    )
}

/**
 * Название категории по идентификатору. Своя категория ищется в профиле; если её удалили, берётся
 * сохранённое в записи название, а не номер. Пустой идентификатор это «Без категории».
 */fun financeCategoryNameOf(profile: Profile, categoryId: String, stored: String = ""): String {
    if (categoryId.isBlank()) return "Без категории"
    profile.categories.firstOrNull { it.id == categoryId }?.name?.let { return it }
    if (stored.isNotBlank()) return stored
    return categoryId
}
