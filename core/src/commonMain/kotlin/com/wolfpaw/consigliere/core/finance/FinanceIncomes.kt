package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.pct
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Cashback
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Pension
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.cashAccountId

/** Вид строки поступления в снимке: источник дохода, пенсия, разовый доход или налог источника. */
enum class FinanceReceiptKind {
    /** Источник дохода сверх работы ([Profile.incomes]). */
    SOURCE,

    /** Пенсия ([Profile.pensions]). */
    PENSION,

    /** Разовый доход ([OneOffKind.INCOME]). */
    ONE_OFF,

    /** Налог источника дохода: удержан отдельной строкой 28-го числа следующего месяца. */
    TAX,

    /** Кэшбэк дебетовой карты: приходит на её счёт в день выплаты следующего месяца. */
    CASHBACK,

    /** Налоговый вычет по ипотеке: возврат за прошлый год в выбранном месяце. */
    DEDUCTION,
}

/**
 * Одна сторона поступления или его налога в снимке. [amount] со знаком: приход положительный,
 * налог отрицательный. [ref] совпадает с ключом строки календаря и операции книги.
 */
data class FinanceReceipt(
    val ref: String,
    val title: String,
    val kind: FinanceReceiptKind,
    val date: Date,
    val amount: Kop,
    val account: AccountId,
)

/** Внутренний итог генератора доходов: строки для календаря, проводки и поступления для снимка. */
internal data class FinanceProfileReceipts(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val receipts: List<FinanceReceipt> = emptyList(),
)

/**
 * Чистый генератор доходов сверх работы из [Profile] без старого Engine:
 * источники дохода [Profile.incomes], пенсии [Profile.pensions] и разовые доходы
 * [OneOffKind.INCOME]. Путь: Profile -> строки календаря, операции книги и снимок.
 *
 * ## Источник дохода
 *
 * Действует в месяце, где он активен ([IncomeSource.active]); сумма и ставка месяца берутся
 * по истории изменений ([IncomeSource.plannedOn], [IncomeSource.taxOn], [IncomeSource.dayOn],
 * [IncomeSource.accountOn]). Приходит полной суммой в свой день месяца на свой счёт: налог
 * внутри суммы не прячется. Диапазон старых файлов считается той же моделью ([IncomeSource.plannedOn]).
 * Налог за месяц приходит отдельной строкой 28-го числа следующего месяца, если он больше нуля:
 * сумма налога это разница между полной суммой и суммой на руки (`netAfterTax`, округление до
 * целого рубля), как в проверенных числах RentIncomeTest и IncomeNetTest. Налог платится со
 * счёта источника, действующего в месяце налога. Ссылки: `income:<id>:<гггг-мм>`,
 * `tax:<id>:<гггг-мм прошлого месяца>`. Название источника без имени берётся из вида.
 *
 * ## Пенсия
 *
 * Приходит каждый месяц в свой день, 31-е в коротком месяце зажимается к последнему дню;
 * сумма растёт индексациями с их дат и округляется до копеек ([Pension.amountOn]), дата
 * окончания включительна ([Pension.paydayIn]). Нулевая сумма не создаёт строки, налога у пенсии нет.
 * Ссылка `pension:<id>:<гггг-мм>`, название «Пенсия · <вид>».
 *
 * ## Разовый доход
 *
 * [OneOffKind.INCOME] приходит на счёт `to` в свою дату, название по умолчанию «Разовый доход»,
 * ссылка `oneoff:<id>`. Без `to` доход падает на «Наличные» ([Profile.cashAccountId]), как в
 * старом движке (`B-314`); если счёта «Наличные» в профиле нет, это blocking gap, а не пропуск.
 * Записи раньше первого числа месяца старта в план не входят. Налогом сумма не облагается:
 * она задана человеком.
 *
 * ## Кэшбэк дебетовой карты
 *
 * [Account.cashback] обычной карты (не кредитной) и его история в `Account.changes` считаются
 * по записанным покупкам её счёта за календарный месяц: условия берутся на последний день месяца
 * покупок (`cashbackOn`), процент категории или базовый, возвраты уменьшают траты своей категории,
 * лимит месяца режет итог, округление одно на категорию. Выплата приходит на счёт карты в день
 * кэшбэка следующего месяца, ссылка `cashback:<счёт>:<месяц выплаты>`.
 *
 * Доходы до начала окна расчёта не теряются: их операции входят в книгу и сверки, а в календарь
 * попадают строки с месяца [walkStart]. Всё, что вне границ (нет счёта, счёт не из среза или
 * кредитная карта, отрицательная сумма, ставка или день вне допустимых значений), даёт блокирующий
 * [FinanceGapCode.INCOME_OUT_OF_SLICE], а не ноль и не пропуск строки.
 */
internal fun profileReceipts(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    calcLast: YearMonth,
): FinanceProfileReceipts {
    val hasOneOff = profile.oneOffs.any { it.kind == OneOffKind.INCOME }
    val cashbackAccounts = profile.accounts.filter {
        it.kind != Account.Kind.CREDIT_CARD &&
            (it.cashback?.on == true || it.changes.any { change -> change.cashback?.on == true })
    }
    if (profile.incomes.isEmpty() && profile.pensions.isEmpty() && !hasOneOff && cashbackAccounts.isEmpty()) {
        return FinanceProfileReceipts()
    }

    val gaps = ArrayList<FinanceGap>()
    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.INCOME_OUT_OF_SLICE, blocking = true, detail = detail)
    }

    val plainAccounts = profile.accounts
        .filter { it.kind != Account.Kind.CREDIT_CARD }
        .mapTo(HashSet()) { it.id.v }
    val windowLast = calcLast.last
    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    val receipts = ArrayList<FinanceReceipt>()

    fun checkAccount(owner: String, account: AccountId?): AccountId? {
        if (account == null) {
            gap("$owner: счёт не задан")
            return null
        }
        if (account.v !in plainAccounts) {
            gap("$owner: счёт ${account.v} не входит в срез или является кредитной картой")
            return null
        }
        return account
    }

    fun addLine(
        ref: String,
        title: String,
        kind: FinanceReceiptKind,
        date: Date,
        amount: Kop,
        account: AccountId,
    ) {
        operations += FinanceOperation(
            id = ref,
            kind = if (amount.v >= 0L) FinanceOperationKind.INCOME else FinanceOperationKind.EXPENSE,
            date = date,
            postings = listOf(FinancePosting(account.v, own = amount)),
            purpose = title,
        )
        if (date.ym >= walkStart && date <= windowLast) {
            entries += FinanceCalendarEntry(date, amount, ref, date.ym, title)
        }
        receipts += FinanceReceipt(ref, title, kind, date, amount, account)
    }

    val seenIncome = HashSet<String>()
    for (source: IncomeSource in profile.incomes) {
        val key = source.id.v
        if (key.isBlank()) {
            gap("источник дохода: пустой идентификатор")
            continue
        }
        if (!seenIncome.add(key)) {
            gap("источник дохода $key: повтор идентификатора")
            continue
        }
        val title = source.name.ifBlank { source.kind.label }
        val generatedTaxMonths = ArrayList<YearMonth>()
        var month = planStart
        while (month <= calcLast) {
            if (source.active(month)) {
                val owner = "источник дохода $key, $month"
                val day = source.dayOn(month)
                if (day !in 1..31) gap("$owner: день $day")
                val taxBp = source.taxOn(month)
                if (taxBp.v !in 0..10_000) gap("$owner: ставка налога ${taxBp.v}")
                val planned = source.plannedOn(month)
                if (planned.v < 0L) gap("$owner: сумма ${planned.v}")
                val amountTo = source.amountToOn(month)
                if (amountTo != null && amountTo.v < source.amountOn(month).v) {
                    gap("$owner: верхняя граница меньше нижней")
                }
                if (day in 1..31 && taxBp.v in 0..10_000 && planned.v >= 0L &&
                    (amountTo == null || amountTo.v >= source.amountOn(month).v)
                ) {
                    val date = month.day(day)
                    if (planned.v > 0L && date >= profile.startDate) {
                        val account = checkAccount(owner, source.accountOn(month))
                        if (account != null) {
                            val ref = "income:$key:$month"
                            addLine(ref, title, FinanceReceiptKind.SOURCE, date, planned, account)
                            generatedTaxMonths += month
                        }
                    }
                }
            }
            month = month.next()
        }
        for (incomeMonth in generatedTaxMonths) {
            val taxMonth = incomeMonth.next()
            if (taxMonth > calcLast) continue
            val planned = source.plannedOn(incomeMonth)
            val tax = Kop(planned.v - source.netOn(incomeMonth).v)
            if (tax.v <= 0L) continue
            val owner = "налог источника дохода $key, $taxMonth"
            val account = checkAccount(owner, source.accountOn(taxMonth)) ?: continue
            val date = taxMonth.day(28)
            if (date < profile.startDate) continue
            val ref = "tax:$key:$incomeMonth"
            val name = source.name.ifBlank { "доход" }
            addLine(ref, "Налог: $name", FinanceReceiptKind.TAX, date, Kop(-tax.v), account)
        }
    }

    val seenPension = HashSet<String>()
    for (pension: Pension in profile.pensions) {
        val key = pension.id.v
        if (key.isBlank()) {
            gap("пенсия: пустой идентификатор")
            continue
        }
        if (!seenPension.add(key)) {
            gap("пенсия $key: повтор идентификатора")
            continue
        }
        val account = checkAccount("пенсия $key", pension.account) ?: continue
        val title = "Пенсия · ${pension.kind.label}"
        var month = planStart
        while (month <= calcLast) {
            val date = pension.paydayIn(month)
            if (date != null && date >= profile.startDate) {
                val amount = pension.amountOn(date)
                if (amount.v > 0L) {
                    val ref = "pension:$key:$month"
                    addLine(ref, title, FinanceReceiptKind.PENSION, date, amount, account)
                }
            }
            month = month.next()
        }
    }

    for (oneOff in profile.oneOffs) {
        if (oneOff.kind != OneOffKind.INCOME) continue
        if (oneOff.date < planStart.first) continue
        val to = oneOff.to ?: profile.cashAccountId()
        if (to.v !in plainAccounts) {
            // Проверку счёта и лишних полей уже дала projectFinance; здесь страховка от пропуска.
            gap("разовый доход ${oneOff.id.v}: счёт ${to.v}")
            continue
        }
        val title = oneOff.title.ifBlank { "Разовый доход" }
        val ref = "oneoff:${oneOff.id.v}"
        addLine(ref, title, FinanceReceiptKind.ONE_OFF, oneOff.date, oneOff.amount, to)
    }

    for (account in cashbackAccounts) {
        val opsByMonth = profile.ops
            .filter {
                it.account == account.id && it.date >= profile.startDate && it.to == null &&
                    it.fee.v == 0L &&
                    (
                        (it.kind == OpKind.SPEND && it.amount.v < 0L) ||
                            (it.kind == OpKind.REFUND && it.amount.v > 0L)
                        )
            }
            .groupBy { it.date.ym }
        val opsById = profile.ops.associateBy { it.id }
        for (bought in opsByMonth.keys.sortedWith(compareBy({ it.y }, { it.m }))) {
            val payoutMonth = bought.next()
            if (payoutMonth > calcLast) continue
            val cb: Cashback = account.cashbackOn(bought.last)?.takeIf { it.on } ?: continue
            val spentByCategory = HashMap<String, Long>()
            for (op in opsByMonth.getValue(bought)) {
                if (op.kind == OpKind.SPEND && op.amount.v < 0L) {
                    spentByCategory[op.categoryId] = (spentByCategory[op.categoryId] ?: 0L) - op.amount.v
                } else if (op.kind == OpKind.REFUND && op.amount.v > 0L) {
                    val linked = op.refundOf?.let { opsById[it] }
                    val category = op.categoryId.ifBlank { linked?.categoryId.orEmpty() }
                    spentByCategory[category] = (spentByCategory[category] ?: 0L) - op.amount.v
                }
            }
            var accrued = 0L
            for ((category, sum) in spentByCategory) {
                if (sum <= 0L) continue
                val bp = cb.bpOf(category).v
                if (bp <= 0) continue
                accrued += pct(Kop(sum), bp).v
            }
            val total = if (cb.limit.v > 0L) minOf(accrued, cb.limit.v) else accrued
            if (total <= 0L) continue
            val date = payoutMonth.day(cb.day)
            if (date < profile.startDate) continue
            val ref = "cashback:${account.id.v}:$payoutMonth"
            addLine(ref, "Кэшбэк: ${account.name}", FinanceReceiptKind.CASHBACK, date, Kop(total), account.id)
        }
    }

    if (gaps.isNotEmpty()) return FinanceProfileReceipts(gaps = gaps.toList())
    return FinanceProfileReceipts(
        entries = entries.sortedWith(compareBy({ it.date }, { it.ref })),
        operations = operations,
        receipts = receipts.sortedWith(compareBy({ it.date }, { it.ref })),
    )
}
