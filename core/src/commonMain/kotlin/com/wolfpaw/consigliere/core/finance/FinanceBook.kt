package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.ClosedPart

/** Одна проекция на версию профиля и дату. Первые 13 месяцев разделяют строки,
 * части, долги и сверки с длинным журналом. Окно отображения не влияет на графики. */
class FinanceBook private constructor(val full: FinanceSnapshot) {
    val overview: FinanceSnapshot by lazy {
        val window = FinanceWindow()
        val end = full.asOf.ym.shiftBy(window.calculationMonths - 1)
        val months = full.months.take(window.months)
        val last = months.lastOrNull()?.ym ?: full.asOf.ym
        full.copy(
            window = window,
            months = months,
            calendar = FinanceCalendar(full.calendar.entries.filter { it.date.ym <= end }),
            capital = full.capital.take(window.months),
            remainder = full.remainder?.let { it.copy(free = it.free.filterKeys { ym -> ym <= last }) },
        )
    }

    companion object {
        fun calculate(profile: Profile, asOf: Date): FinanceBook {
            val notes = mutableListOf<String>()
            val input = profile.bookInput(asOf, notes)
            var book = FinanceEngine(FinanceWindow(FINANCE_PREPAY_COMPARE_MONTHS, 12)).calculate(input, asOf)
            if (book.blocked && book.gaps.any { it.month?.let { m -> m > asOf.ym } == true ||
                    it.code == FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE ||
                    it.code == FinanceGapCode.LOAN_OUT_OF_SLICE ||
                    it.code == FinanceGapCode.JOB_OUT_OF_SLICE }) {
                // Проверяем более короткий горизонт тем же ядром и без исключения операций.
                val short = FinanceEngine().calculate(input, asOf)
                if (!short.blocked) {
                    notes += "Прогноз доступен на 13 месяцев. Для более дальних дат проверьте условия договоров."
                    book = short
                }
            }
            if (book.availability?.onAccounts?.v?.let { it < 0 } == true) {
                notes += "На платёжных счетах дефицит. Проверьте последние списания и сверьте остатки."
            }
            return FinanceBook(if (notes.isEmpty()) book else book.copy(notices = notes))
        }
    }
}

/** Лимит периода и ликвидность до прихода. Утром даты выплаты первыми идут списания. */
enum class JournalHorizon { PAYDAY, INCOME, PERIOD_END }

data class JournalAvailability(
    val until: Date, val horizon: JournalHorizon, val amount: Kop, val plan: Kop,
    val floor: Kop, val opening: Kop, val before: Kop, val payments: Kop,
    val dayIncome: Kop, val dayPayments: Kop, val monthAvailable: Kop,
) {
    val shortfall: Kop get() = Kop((-floor.v).coerceAtLeast(0L))
}

fun FinanceSnapshot.spendingOn(day: Date = asOf): JournalAvailability? {
    if (blocked) return null
    val month = months.firstOrNull { it.ym == day.ym } ?: return null
    val part = month.parts.firstOrNull { day in it.start..it.end } ?: return null
    val cash = availability ?: return null
    val point = if (day > asOf) cash.points.firstOrNull { it.date == day } else null
    val opening = if (point == null) cash.onAccounts else point.reserve + point.guideShare
    val end = asOf.ym.shiftBy(FinanceWindow().calculationMonths - 1)
    val events = calendar.entries.filter { it.date > day && it.date.ym <= end && !it.ref.startsWith("financecheck:") }
    val payday = events.firstOrNull { it.isIncome && (it.ref.startsWith("advance:") || it.ref.startsWith("salary:")) }
    val next = payday ?: events.firstOrNull { it.isIncome }
    val until = next?.date ?: part.end
    val horizon = when {
        payday != null -> JournalHorizon.PAYDAY
        next != null -> JournalHorizon.INCOME
        else -> JournalHorizon.PERIOD_END
    }
    var running = opening.v
    var floor = running
    var dayIncome = 0L
    var dayPayments = 0L
    var incomes = 0L
    var payments = 0L
    var monthAvailable = running
    for ((date, group) in events.filter { it.date <= until || it.date.ym == day.ym }
        .groupBy { it.date }.entries.sortedBy { it.key }) {
        if (date.ym == day.ym) monthAvailable += group.sumOf { it.amount.v }
        if (date > until) continue
        running += group.sumOf { minOf(it.amount.v, 0L) }
        floor = minOf(floor, running)
        running += group.sumOf { maxOf(it.amount.v, 0L) }
        val pay = -group.sumOf { if (it.isPayment) it.amount.v else 0L }
        val income = group.sumOf { if (it.isIncome) it.amount.v else 0L }
        payments += pay
        if (date == until && next != null) {
            dayPayments = pay
            dayIncome = income
        } else incomes += income
    }
    val plan = minOf(part.working.working.v, month.row.left.v).coerceAtLeast(0L)
    return JournalAvailability(until, horizon, Kop(minOf(plan, floor.coerceAtLeast(0L))), Kop(plan),
        Kop(floor), opening, Kop(incomes), Kop(payments), Kop(dayIncome), Kop(dayPayments), Kop(monthAvailable))
}

val FinanceSnapshot.availableFromOwn: Kop get() = spendingOn()?.amount ?: Kop(0)
val FinanceSnapshot.cardBudgetLeft: Kop get() = Kop(cardAllowances().values.sumOf { it.v })
val FinanceSnapshot.availableForPurchases: Kop get() = availableFromOwn + cardBudgetLeft
val FinanceSnapshot.monthForPurchases: Kop? get() = remaining?.plus(cardBudgetLeft)

// Совместимость с сохранёнными профилями. Изменяем только вход расчёта, а не файл.
// Платежи, операции, наблюдения, ручные правки и ставки сохраняются.
private fun Profile.bookInput(day: Date, notes: MutableList<String>): Profile {
    val free = accounts.filterNot { it.savings }
    var balances = accounts
    var total = startMoney
    if (accounts.size > 1 && free.isNotEmpty()) {
        val sum = free.sumOf { it.balance.v }
        if (sum != startMoney.v) {
            val original = free.filter { it.kind != Account.Kind.CASH && it.kind != Account.Kind.CREDIT_CARD }
            if (free.all { it.balance.v == 0L } && original.size == 1) {
                // Старый профиль с одним счётом хранит начало в общем поле. При
                // добавлении «Наличных» не превращаем исходный остаток в ноль.
                balances = accounts.map { if (it.id == original.single().id) it.copy(balance = startMoney) else it }
                notes += "Начальный остаток взят из профиля для счёта «" + original.single().name + "»."
            } else if (free.any { it.balance.v != 0L }) {
                total = Kop(sum)
                notes += "Начало плана взято из остатков счетов. Сохранённая общая сумма отличалась."
            }
        }
    }
    if (balances.any { it.kind == Account.Kind.CREDIT_CARD && it.card == null }) {
        balances = balances.map {
            if (it.kind == Account.Kind.CREDIT_CARD && it.card == null) {
                notes += "«" + it.name + "» без условий. Уточните платёж и проценты по карте."
                it.copy(card = CardTerms())
            } else it
        }
    }
    val locked = mutableListOf<ClosedPart>()
    for (part in closedParts.sortedByDescending { it.closedAt }) {
        if (part.end >= day || part.start < startDate || part.start > part.end ||
            part.start.ym != part.end.ym || part.allotted.v < 0L ||
            locked.any { it.start <= part.end && it.end >= part.start }) continue
        locked += part
    }
    val changed = locked.size != closedParts.size
    if (changed) notes += "В истории есть повторные или незавершённые периоды. Использованы последние корректные записи."
    if (!changed && balances === accounts && total == startMoney) return this
    return copy(accounts = balances, startMoney = total, closedParts = if (changed) locked.sortedBy { it.start } else closedParts)
}
