package com.wolfpaw.consigliere3.core.remind

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.Flow
import com.wolfpaw.consigliere3.core.engine.FlowKind
import com.wolfpaw.consigliere3.core.engine.MoneyView
import com.wolfpaw.consigliere3.core.payroll.fmtExact

/** Вид напоминания: платёж завтра, поступление сегодня, остатки в конце периода, догадка о сверке. */
enum class ReminderKind { PAYMENT, INCOME, PERIOD_END, RECONCILE }

/** Готовая строка уведомления: заголовок и текст. Суммы с копейками. */
data class ReminderLine(val kind: ReminderKind, val title: String, val text: String)

/**
 * Что напомнить в день [today] в выбранное человеком время (решение владельца 28.11, `B-46`).
 *
 * Расчёт идёт по тому же [MoneyView], что показывает главный экран: второго расчёта нет, и напоминание
 * не может назвать сумму, которой в плане нет.
 *
 * 1. Платёж завтра. Берутся только обязательства ([FlowKind.PAYMENT]). Досрочка, взнос в цель
 *    и разовая покупка в напоминание не входят: это добровольные траты, напоминать о них нечего.
 * 2. Поступление сегодня: деньги уже по плану, но человек ждёт их в конкретный день.
 * 3. Остатки в конце периода: последний день части месяца, по которой считается лимит.
 * 4. Сверки не было дольше порога. Это напоминание уступает третьему: два вопроса об остатках
 *    в один день не задаются.
 *
 * [tomorrow] это вид месяца, в котором завтра: платёж 1-го числа следующего месяца тоже виден.
 * [daysSinceReconcile] null значит «считать нечего»: напоминание о сверке не показывается.
 * [reconcileAfterDays] ноль и меньше выключают напоминание о сверке совсем.
 * [showAmounts] false убирает деньги из текста: настройка «Показывать суммы» (решение владельца
 * 29.11, `B-129`). Заголовки и виды напоминаний от неё не зависят.
 */
fun reminderLines(
    today: MoneyView,
    tomorrow: MoneyView,
    daysSinceReconcile: Long? = null,
    reconcileAfterDays: Long = 7L,
    showAmounts: Boolean = true,
): List<ReminderLine> {
    val day = today.today
    val next = day.plusDays(1)
    val out = ArrayList<ReminderLine>(3)

    val payments = tomorrow.flows.filter { it.kind == FlowKind.PAYMENT && it.date == next }
    if (payments.isNotEmpty()) {
        out += ReminderLine(
            ReminderKind.PAYMENT,
            titleOf("Завтра", payments.size, paymentWord(payments.size)),
            flowText(payments, showAmounts),
        )
    }

    val incomes = today.flows.filter { it.kind == FlowKind.INCOME && it.date == day }
    if (incomes.isNotEmpty()) {
        out += ReminderLine(
            ReminderKind.INCOME,
            titleOf("Сегодня", incomes.size, incomeWord(incomes.size)),
            flowText(incomes, showAmounts),
        )
    }

    // Конец периода это последний день части, в которой сегодня. У последней части месяца
    // это последний день месяца, у остальных день перед следующей выплатой.
    val partEnd = today.parts.getOrNull(today.partIndex)?.end
    val periodEnd = partEnd != null && partEnd == day
    if (periodEnd) {
        out += ReminderLine(
            ReminderKind.PERIOD_END,
            "Последний день периода",
            "Сверьте остатки, пока период не кончился.",
        )
    }

    if (!periodEnd && reconcileAfterDays > 0L && daysSinceReconcile != null &&
        daysSinceReconcile >= reconcileAfterDays
    ) {
        out += ReminderLine(
            ReminderKind.RECONCILE,
            "Сверьте остатки",
            "Разница покажет, сколько ушло без категории. Это не обязательно.",
        )
    }
    return out
}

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
private fun flowText(flows: List<Flow>, showAmounts: Boolean): String {
    if (!showAmounts) return if (flows.size == 1) "«" + flows[0].title + "»" else ""
    if (flows.size == 1) return "«" + flows[0].title + "» " + fmtExact(flows[0].amount) + "\u00A0₽"
    val total = Kop(flows.sumOf { it.amount.v })
    return "Всего " + fmtExact(total) + "\u00A0₽"
}
