package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Profile
import kotlin.math.abs

/**
 * Разница двух сумм: сколько стало, сколько было, насколько изменилось и на сколько процентов.
 *
 * Суммы в целых копейках, изменение в процентах в базисных пунктах (1 процент это 100): `Double`
 * в расчёте нет. Процент не считается от нуля и от отрицательной прошлой суммы: рост от ничего
 * процентом не описать, а деление на ноль дало бы бесконечность.
 */
data class FinanceSpendDiff(val now: Kop, val before: Kop) {

    /** Насколько стало больше: минус значит стало меньше, это экономия. */
    val diff: Kop get() = Kop(now.v - before.v)

    /**
     * Изменение в процентах от прошлой суммы: 200,00 против 80,00 это 15 000 базисных пунктов,
     * то есть плюс 150 процентов. null там, где процента нет: прошлая сумма ноль или минус.
     */
    val changeBp: Int? get() = if (before.v <= 0L) null else bpOf(now.v - before.v, before.v)
}

/**
 * Предел изменения в базисных пунктах: сто тысяч процентов. Суммы такого роста не дают, но потолок
 * держит переполнение в минус, как `MONEY_CEIL` в [com.wolfpaw.consigliere.core.inflated].
 */
private const val BP_CEIL = 10_000_000

/** Изменение [diff] от [before] в базисных пунктах с округлением половины от нуля. */
private fun bpOf(diff: Long, before: Long): Int {
    // divRound удваивает числитель и прибавляет делитель: запас берём вчетверо от него.
    val room = Long.MAX_VALUE / 20_000
    if (diff > room) return BP_CEIL
    if (diff < -room) return -BP_CEIL
    return divRound(diff * 10_000, before).toInt()
}

/** Строка сравнения по категории: как называлась и что с суммой стало. */
data class FinanceSpendCompareRow(val categoryId: String, val name: String, val change: FinanceSpendDiff)

/**
 * Сравнение месячного отчёта с прошлым месяцем и с тем же месяцем год назад (`B-57`, решение
 * владельца 28.11, ответ Б: сравнение под итогом отчёта, по категориям тоже).
 *
 * Считается тем же [financeSpendReport], что печатает отчёт: своей арифметики у сравнения нет, поэтому
 * итог сравнения и итог месяца разойтись не могут. Прошлое только читается: ни одна запись
 * не пересчитывается и не переписывается.
 *
 * [prevBeforeStart] и [yearBeforeStart] отвечают на вопрос «а было ли с чем сравнивать»: месяц,
 * который целиком лежит раньше начала профиля, сравнивать не с чем, и процент по нему был бы враньём.
 * [nowInFuture] отмечает месяц, который ещё не наступил: записей в нём быть не может, сравнение
 * с прошлым ничего не говорит.
 */
data class FinanceSpendCompare(
    val now: FinanceSpendReport,
    val prev: FinanceSpendReport,
    val year: FinanceSpendReport,
    val prevBeforeStart: Boolean,
    val yearBeforeStart: Boolean,
    val nowInFuture: Boolean,
) {
    /** Итог отчётного месяца против прошлого месяца. */
    val prevTotal: FinanceSpendDiff = FinanceSpendDiff(now.total, prev.total)

    /** Итог отчётного месяца против того же месяца год назад. */
    val yearTotal: FinanceSpendDiff = FinanceSpendDiff(now.total, year.total)

    /** Строки категорий против прошлого месяца: только те, где сумма изменилась. */
    val prevRows: List<FinanceSpendCompareRow> = compareRows(now, prev)

    /** Строки категорий против того же месяца год назад. */
    val yearRows: List<FinanceSpendCompareRow> = compareRows(now, year)
}

/** Сравнение месяца [ym] на дату [today]; [today] отсекает будущее так же, как в отчёте. */
fun financeSpendCompare(profile: Profile, ym: YearMonth, today: Date): FinanceSpendCompare {
    val prev = ym.prev()
    // Год назад есть не у каждого месяца: у января первого года его просто нет.
    val year = if (ym.y > 1) YearMonth(ym.y - 1, ym.m) else ym
    return FinanceSpendCompare(
        now = financeSpendReport(profile, ym, today),
        prev = financeSpendReport(profile, prev, today),
        year = financeSpendReport(profile, year, today),
        prevBeforeStart = prev.last < profile.startDate,
        yearBeforeStart = year.last < profile.startDate || ym.y <= 1,
        nowInFuture = ym.first > today,
    )
}

/**
 * Строки обеих сторон по категориям. Категория, которая была и кончилась, остаётся строкой
 * с нулём в этом месяце: человеку важно видеть, что «Такси» не исчезло, а перестало тратиться.
 * Порядок от большего изменения к меньшему: сверху то, что сильнее всего сдвинуло итог.
 */
private fun compareRows(now: FinanceSpendReport, before: FinanceSpendReport): List<FinanceSpendCompareRow> {
    val was = before.rows.associateBy { it.categoryId }
    val rows = LinkedHashMap<String, FinanceSpendCompareRow>()
    now.rows.forEach { row ->
        val old = was[row.categoryId]
        rows[row.categoryId] = FinanceSpendCompareRow(row.categoryId, row.name, FinanceSpendDiff(row.amount, old?.amount ?: Kop(0)))
    }
    before.rows.forEach { row ->
        if (rows.containsKey(row.categoryId)) return@forEach
        rows[row.categoryId] = FinanceSpendCompareRow(row.categoryId, row.name, FinanceSpendDiff(Kop(0), row.amount))
    }
    return rows.values
        .filter { it.change.diff.v != 0L }
        .sortedWith(compareByDescending<FinanceSpendCompareRow> { abs(it.change.diff.v) }.thenBy { it.name })
}
