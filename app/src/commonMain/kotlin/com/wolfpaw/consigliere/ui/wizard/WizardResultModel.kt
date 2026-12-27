package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceCalendarEntry
import com.wolfpaw.consigliere.core.finance.FinanceCardScheduleRow
import com.wolfpaw.consigliere.core.finance.FinanceCardSummary
import com.wolfpaw.consigliere.core.finance.FinanceMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot

/**
 * Следующие деньги итога мастера: дата, название и сумма первой положительной строки
 * календаря снимка после даты расчёта.
 */
data class WizardNextMoney(val date: Date, val title: String, val amount: Kop)

/**
 * Готовые числа и строки итога мастера (1.22) из одного [FinanceSnapshot].
 *
 * Второго расчёта нет: главное число это минимум остатка бюджета месяца ([FinanceSnapshot.remaining])
 * и календарной доступности ([FinanceSnapshot.availableNow]); превышение бюджета показывается
 * отдельно, а само главное число при нём равно нулю (ТЗ 7.4 и 11.1). Следующие деньги берутся
 * из положительных строк календаря после [FinanceSnapshot.asOf], закрытие карты из сводок карт
 * и их месячного графика, тонкий месяц из месяцев снимка по концу месяца. Свободные траты месяца,
 * обязательства и нехватка обязательных платежей читаются из строки текущего месяца.
 */
data class WizardResultModel(
    /** До какого дня считается главное число: ближайшая выплата, иной доход или конец текущей части. */
    val until: Date,
    /** Общая с главным экраном сумма до ближайшей выплаты. */
    val spendable: Kop,
    /** Превышение бюджета месяца: max(0, used - cap), отдельно от главного числа. */
    val over: Kop,
    /** Первая положительная строка календаря после asOf или null, если доходов впереди нет. */
    val nextMoney: WizardNextMoney?,
    /** Есть ли в календаре вообще положительные строки: различает «пока нет» и «впереди нет». */
    val hasAnyIncome: Boolean,
    /** Месяц, в котором закрывается последняя карта с долгом; null, если карт с долгом нет или не закрыть. */
    val cardClose: YearMonth?,
    /** Тонкий месяц окна снимка: минимум конца месяца, если месяцы различаются. */
    val thinMonth: FinanceMonth?,
    /** Лимит свободных трат месяца: row.cap. */
    val monthCap: Kop,
    /** Остаток свободных трат месяца: row.left = max(0, cap - used). */
    val monthLeft: Kop,
    /** Обязательные платежи месяца: row.payments. */
    val monthPayments: Kop,
    /** Уже занято в бюджете месяца: row.used. */
    val monthUsed: Kop,
    /** Нехватка обязательных платежей при нулевых тратах: max(0, payments - opening - income). */
    val shortage: Kop,
)

/**
 * Собрать итог мастера из снимка. null значит, что снимок заблокирован или в нём нет текущего
 * месяца и его доступности: тогда экран показывает причину из gaps, а не выдуманные числа.
 */
internal fun wizardResultModel(snapshot: FinanceSnapshot, asOf: Date): WizardResultModel? {
    if (snapshot.blocked) return null
    val month = snapshot.months.firstOrNull() ?: return null
    val remaining = snapshot.remaining ?: return null
    if (snapshot.availability == null) return null
    val row = month.row
    // Обязательства не покрываются даже при нулевых тратах: доходы и вход месяца меньше платежей.
    val x = row.opening.v + row.income.v + row.otherCash.v - row.payments.v
    val shortage = if (row.cap.v == 0L && x < 0L) Kop(-x) else Kop(0)
    return WizardResultModel(
        until = spendableUntil(snapshot, month, asOf),
        spendable = com.wolfpaw.consigliere.ui.screens.money.spendableToday(snapshot),
        over = row.over,
        nextMoney = nextMoney(snapshot.calendar.entries, asOf),
        hasAnyIncome = snapshot.calendar.entries.any { it.isIncome && wizardIncomeRef(it.ref) },
        cardClose = cardCloseMonth(snapshot.cards, snapshot.cardSchedule),
        thinMonth = thinMonth(snapshot.months, asOf.ym),
        monthCap = row.cap,
        monthLeft = row.left,
        monthPayments = row.payments,
        monthUsed = row.used,
        shortage = shortage,
    )
}

/**
 * До какого дня действует главное число. Как у «Денег»: ближайшая зарплата или аванс после
 * расчёта, иначе любой будущий доход, иначе конец текущей части месяца.
 */
internal fun spendableUntil(snapshot: FinanceSnapshot, month: FinanceMonth, asOf: Date): Date {
    val future = snapshot.calendar.entries.filter { it.date > asOf && it.isIncome }
    val payday = future
        .filter { it.ref.startsWith("advance:") || it.ref.startsWith("salary:") }
        .minOfOrNull { it.date }
    if (payday != null) return payday
    val income = future.minOfOrNull { it.date }
    if (income != null) return income
    val part = month.parts.firstOrNull { asOf >= it.start && asOf <= it.end }
        ?: month.parts.firstOrNull { it.end >= asOf }
    if (part != null) return part.end
    return asOf
}

/** Первая положительная строка календаря после [asOf]: дата, название и сумма как в снимке. */
internal fun nextMoney(entries: List<FinanceCalendarEntry>, asOf: Date): WizardNextMoney? {
    val entry = entries
        .filter { it.date > asOf && it.isIncome && wizardIncomeRef(it.ref) }
        .minByOrNull { it.date }
        ?: return null
    return WizardNextMoney(entry.date, entry.title, entry.amount)
}

/** Доходные строки календаря: разница сверки, налог и досрочка доходом не считаются. */
internal fun wizardIncomeRef(ref: String): Boolean =
    ref.startsWith("advance:") || ref.startsWith("salary:") || ref.startsWith("bonus:") ||
        ref.startsWith("vacation:") || ref.startsWith("sick:") || ref.startsWith("income:") ||
        ref.startsWith("pension:") || ref.startsWith("cashback:") || ref.startsWith("interest:") ||
        ref.startsWith("deduction:") || ref.startsWith("series:") ||
        (ref.startsWith("oneoff:") && !ref.startsWith("oneoff:op:"))

/**
 * Месяц закрытия последней карты с долгом по графику снимка: месяц, где долг карты впервые
 * (и в последний раз) становится нулём. Карты без долга и карты, которые в окне не закрылись,
 * даты не дают: если хоть одна карта с долгом не закрылась, строки про кредитку не будет.
 */
internal fun cardCloseMonth(
    cards: List<FinanceCardSummary>,
    schedule: List<FinanceCardScheduleRow>,
): YearMonth? {
    val withDebt = cards.filter { it.debt.v > 0L }
    if (withDebt.isEmpty()) return null
    var last: YearMonth? = null
    for (card in withDebt) {
        val rows = schedule.filter { it.cardId == card.id }.sortedBy { it.ym }
        if (rows.isEmpty()) return null
        val lastDebt = rows.indexOfLast { it.closing.v > 0L }
        val closed = if (lastDebt < 0) {
            // Долг есть на дату расчёта, а конец первого месяца уже нулевой: карта закрывается в нём.
            if (rows.first().closing.v == 0L) rows.first().ym else null
        } else {
            if (lastDebt == rows.lastIndex) return null
            val next = rows[lastDebt + 1]
            if (next.closing.v == 0L) next.ym else null
        }
        if (closed == null) return null
        val current = last
        if (current == null || closed > current) last = closed
    }
    return last
}

/**
 * Тонкий месяц по снимку: среди месяцев с [from] и позже берётся месяц с наименьшим концом
 * ([FinanceMonth.row] -> closing). Строка не выводится, если месяцев меньше двух или у всех
 * одинаковый конец: выделять тогда нечего.
 */
internal fun thinMonth(months: List<FinanceMonth>, from: YearMonth): FinanceMonth? {
    val window = months.filter { it.ym >= from }
    if (window.size < 2) return null
    val thin = window.minByOrNull { it.row.closing.v } ?: return null
    if (window.all { it.row.closing.v == thin.row.closing.v }) return null
    return thin
}
