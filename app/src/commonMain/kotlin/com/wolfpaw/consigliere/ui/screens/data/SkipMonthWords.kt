package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

// ---------------------------------------------------------------------------------------------
// Месяц без платежа: отсрочка платежа (решение владельца 28.11, B-36) и льготный период (B-38)
//
// Слова и разбор месяца живут здесь, а не в экране: их проверяет тест числами, а экран только
// показывает. Денег здесь не считается: сумму платежа и проценты даёт ядро, экран их печатает.
// ---------------------------------------------------------------------------------------------

/** Месяц для поля ввода: «03.2027». */
internal fun skipMonthField(ym: YearMonth): String = ym.m.toString().padStart(2, '0') + "." + ym.y

/** Месяц словами для списка: «март 2027». */
internal fun skipMonthTitle(ym: YearMonth): String = monthTitle(ym.m) + " " + ym.y

/**
 * «03.2027», «3.2027», «2027-03» или «03 / 2027» в месяц отсрочки.
 * Кривой ввод даёт null, а не случайный месяц: месяц решает, в каком месяце не будет платежа.
 */
internal fun parseSkipMonth(text: String): YearMonth? {
    val pieces = text.trim().split('.', ',', '/', '-', ' ', '\u202F', '\u00A0').filter { it.isNotBlank() }
    if (pieces.size != 2) return null
    val a = pieces[0].trim().toIntOrNull() ?: return null
    val b = pieces[1].trim().toIntOrNull() ?: return null
    return when {
        a in 1..12 && b in 1900..2200 -> YearMonth(b, a)
        b in 1..12 && a in 1900..2200 -> YearMonth(a, b)
        else -> null
    }
}

/**
 * Что человек получит от отсрочки, словами. Сумма это платёж, который не спишут: её знает карточка.
 * Проценты в долг и сдвиг срока это правило ядра, а не расчёт экрана.
 */
internal fun skipMonthRule(payment: Kop): String =
    "В этом месяце платежа нет: " + rubText(payment) + "\u00A0₽ останутся у вас. " +
        "Проценты уйдут в долг, месяц закрытия сдвинется."

/**
 * Почему месяц отсрочки не берётся, или null, если берётся.
 *
 * Прошлый месяц это не ошибка ввода, а граница правила «прошлое не пересчитывается»: в уже прожитом
 * месяце платёж был или не был, и переписывать его задним числом нельзя. Текущий месяц берётся:
 * человек знает, что платежа в нём не будет.
 */
internal fun skipMonthProblem(
    month: YearMonth,
    today: Date,
    already: List<YearMonth>,
    closedAt: Date?,
    inGrace: Boolean = false,
): String? {
    if (month in already) return "Этот месяц уже в отсрочке."
    if (inGrace) return "Этот месяц в льготном периоде: платежа в нём и так нет."
    if (month < today.ym) return "Месяц отсрочки уже прошёл. Прошлые месяцы не пересчитываются."
    if (closedAt != null && month > closedAt.ym) return "Кредит закрыт раньше. Отсрочка не нужна."
    return null
}

/** Чем месяц без платежа объясняется: отсрочка одного месяца или льготный период. */
enum class LoanPauseKind { SKIP, GRACE }

/** Что стоит в строке истории платежей: при отсрочке и льготе платежа нет, и ноль вместо суммы не годится. */
internal fun payLineMoney(pause: LoanPauseKind?, payment: Kop): String = when (pause) {
    LoanPauseKind.SKIP -> "отсрочка"
    LoanPauseKind.GRACE -> "льготный период"
    null -> rubText(payment) + "\u00A0₽"
}

/**
 * Подпись строки истории платежей. Обычный месяц печатается как раньше: проценты, досрочка, остаток.
 * В месяце отсрочки проценты не уплачены, а ушли в долг, поэтому так и написано.
 */
internal fun payLineCaption(pause: LoanPauseKind?, interest: Kop, prepay: Kop, balance: Kop): String {
    val prepayWords = when {
        prepay.v > 0L -> " · досрочно " + rubText(prepay) + "\u00A0₽"
        pause != null -> ""
        else -> " · досрочно нет"
    }
    val interestWords = "проценты " + rubText(interest) + "\u00A0₽" + if (pause != null) " в долг" else ""
    return interestWords + prepayWords + " · остаток " + rubText(balance) + "\u00A0₽"
}

/** Строка карточки кредита: «отсрочка: март 2027, апрель 2027». Пустой список даёт пустую строку. */
internal fun skipLine(months: List<YearMonth>): String =
    if (months.isEmpty()) "" else "отсрочка: " + months.sorted().joinToString(", ") { skipMonthTitle(it) }
