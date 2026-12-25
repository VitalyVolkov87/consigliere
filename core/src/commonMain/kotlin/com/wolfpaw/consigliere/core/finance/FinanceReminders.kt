package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import kotlin.math.abs

/**
 * Вид напоминания: платёж сегодня и завтра, поступление сегодня, остатки в конце периода,
 * догадка о сверке. Порядок видов не меняется: номер вида это номер уведомления в шторке,
 * и новый вид дописывается в конец, чтобы старые уведомления не подменяли друг друга.
 */
enum class FinanceNotifyKind { PAYMENT, INCOME, PERIOD_END, RECONCILE, PAYMENT_TODAY }

/** Готовая строка уведомления: заголовок и текст. Суммы с копейками. */
data class FinanceNotifyLine(val kind: FinanceNotifyKind, val title: String, val text: String)

/**
 * Что напомнить в день [today] в выбранное человеком время (решение владельца 28.11, `B-46`).
 *
 * Расчёт идёт по тому же [FinanceSnapshot], что показывает приложение: второго расчёта нет,
 * и напоминание не может назвать сумму, которой в плане нет. Заблокированный снимок не даёт
 * напоминаний совсем: неизвестное число не показывается ни нулём, ни прежней суммой.
 *
 * 1. Платёж сегодня и завтра. Берутся только обязательства: счёт (`bill:`), платёж кредита
 *    (`loan:`), налог (`tax:`), удержание из выплаты (`withhold:`), вхождение серии с минусом
 *    (`series:`). Досрочка (`loanprepay:`), взнос в цель, разовая покупка (`oneoff:`,
 *    `financebuy:`, `oneoff:op:`) и операции карты в напоминание не входят: это добровольные
 *    траты, напоминать о них нечего. День платежа нужен отдельно от кануна: в день списания
 *    человек решает, хватит ли денег на счёте, а вчерашнее напоминание к этому моменту уже
 *    пролистано.
 * 2. Поступление сегодня: деньги уже по плану, но человек ждёт их в конкретный день (зарплата,
 *    аванс, премия, отпускные, больничный, доход, пенсия, кэшбэк, разовый доход, серия с плюсом).
 * 3. Остатки в конце периода: последний день части месяца, по которой считается лимит.
 * 4. Сверки не было дольше порога. Это напоминание уступает третьему: два вопроса об остатках
 *    в один день не задаются.
 *
 * [today] это день снимка: [FinanceSnapshot.asOf]. Платёж 1-го числа следующего месяца виден
 * по календарю снимка. [daysSinceReconcile] null значит «считать нечего»: напоминание о сверке
 * не показывается. [reconcileAfterDays] ноль и меньше выключают напоминание о сверке совсем.
 * [showAmounts] false убирает деньги из текста: настройка «Показывать суммы» (решение владельца
 * 29.11, `B-129`). Заголовки и виды напоминаний от неё не зависят.
 */
fun financeNotifyLines(
    snapshot: FinanceSnapshot,
    today: Date = snapshot.asOf,
    daysSinceReconcile: Long? = null,
    reconcileAfterDays: Long = 7L,
    showAmounts: Boolean = true,
): List<FinanceNotifyLine> {
    if (snapshot.blocked) return emptyList()
    val next = today.plusDays(1)
    val out = ArrayList<FinanceNotifyLine>(4)

    val due = snapshot.calendar.on(today).filter { it.isObligation() }
    if (due.isNotEmpty()) {
        out += FinanceNotifyLine(
            FinanceNotifyKind.PAYMENT_TODAY,
            titleOf("Сегодня", due.size, paymentWord(due.size)),
            flowText(due, showAmounts),
        )
    }

    val payments = snapshot.calendar.on(next).filter { it.isObligation() }
    if (payments.isNotEmpty()) {
        out += FinanceNotifyLine(
            FinanceNotifyKind.PAYMENT,
            titleOf("Завтра", payments.size, paymentWord(payments.size)),
            flowText(payments, showAmounts),
        )
    }

    val incomes = snapshot.calendar.on(today).filter { it.isIncome() }
    if (incomes.isNotEmpty()) {
        out += FinanceNotifyLine(
            FinanceNotifyKind.INCOME,
            titleOf("Сегодня", incomes.size, incomeWord(incomes.size)),
            flowText(incomes, showAmounts),
        )
    }

    // Конец периода это последний день части, в которой сегодня. У последней части месяца
    // это последний день месяца, у остальных день перед следующей выплатой.
    val part = snapshot.months.firstOrNull { it.ym == today.ym }
        ?.parts
        ?.firstOrNull { today >= it.start && today <= it.end }
    val periodEnd = part != null && part.end == today
    if (periodEnd) {
        out += FinanceNotifyLine(
            FinanceNotifyKind.PERIOD_END,
            "Последний день периода",
            "Сверьте остатки, пока период не кончился.",
        )
    }

    if (!periodEnd && reconcileAfterDays > 0L && daysSinceReconcile != null &&
        daysSinceReconcile >= reconcileAfterDays
    ) {
        out += FinanceNotifyLine(
            FinanceNotifyKind.RECONCILE,
            "Сверьте остатки",
            "Разница покажет, сколько ушло без категории. Это не обязательно.",
        )
    }
    return out
}

/**
 * Обязательство, о котором стоит напомнить: счёт, платёж кредита, налог, удержание или серия
 * с минусом. Сумма у платежа в календаре отрицательная, наружу она выходит положительной.
 * Карточные покупки, снятия и переводы с карты, разовые покупки и досрочки сюда не входят.
 */
private fun FinanceCalendarEntry.isObligation(): Boolean =
    amount.v < 0L && (
        ref.startsWith("bill:") || ref.startsWith("loan:") || ref.startsWith("tax:") ||
            ref.startsWith("withhold:") || ref.startsWith("series:")
        )

/** Поступление, которое человек ждёт в свой день. Разница сверки и служебные строки не в счёт. */
private fun FinanceCalendarEntry.isIncome(): Boolean =
    amount.v > 0L && (
        ref.startsWith("salary:") || ref.startsWith("advance:") || ref.startsWith("bonus:") ||
            ref.startsWith("vacation:") || ref.startsWith("sick:") || ref.startsWith("income:") ||
            ref.startsWith("pension:") || ref.startsWith("cashback:") || ref.startsWith("series:") ||
            (ref.startsWith("oneoff:") && !ref.startsWith("oneoff:op:"))
        )

/**
 * Сколько дней прошло без сверки остатков: от последней сверки, а если сверок не было, от точки отсчёта.
 * Сверка, датированная вперёд (человек ввёл остаток на завтрашний день), даёт ноль, а не минус.
 */
fun daysSinceReconcile(start: Date, lastObservation: Date?, today: Date): Long =
    (today.epochDay - (lastObservation ?: start).epochDay).coerceAtLeast(0L)

/** «платёж», «платежа», «платежей». */
fun paymentWord(n: Int): String = plural(n, "платёж", "платежа", "платежей")

/** «поступление», «поступления», «поступлений». */
fun incomeWord(n: Int): String = plural(n, "поступление", "поступления", "поступлений")

private fun plural(n: Int, one: String, few: String, many: String): String {
    val tail = n % 100
    return when {
        tail in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
}

/** «Завтра платёж» при одном, «Завтра 2 платежа» при нескольких. */
private fun titleOf(prefix: String, n: Int, word: String): String =
    if (n == 1) "$prefix $word" else "$prefix $n $word"

/**
 * Сумма с копейками: один платёж называется целиком, несколько только суммой.
 * Названий не перечисляем: две длинные строки не влезают в строку на экране блокировки (снимок `w80-03`),
 * а названия и так видны в ленте месяца. Число платежей называет заголовок.
 *
 * [showAmounts] выключен человеком (решение владельца 29.11, `B-129`): на экране блокировки сумму
 * видит любой, кто взял телефон. Тогда у одного платежа остаётся название без денег, а у нескольких
 * текст пустой: число платежей уже сказано в заголовке, и выдумывать вместо суммы слова незачем.
 */
private fun flowText(entries: List<FinanceCalendarEntry>, showAmounts: Boolean): String {
    if (!showAmounts) return if (entries.size == 1) "«" + entries[0].title + "»" else ""
    if (entries.size == 1) return "«" + entries[0].title + "» " + exactText(Kop(abs(entries[0].amount.v))) + "\u00A0₽"
    val total = Kop(entries.sumOf { abs(it.amount.v) })
    return "Всего " + exactText(total) + "\u00A0₽"
}

/** Сумма в рублях с копейками, если они есть: «50 000», «50 646,66». Разряды через U+202F. */
private fun exactText(k: Kop): String {
    val rub = k.v / 100L
    val kop = k.v % 100L
    val whole = rub.toString().reversed().chunked(3).joinToString("\u202F").reversed()
    return if (kop == 0L) whole else whole + "," + kop.toString().padStart(2, '0')
}
