package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.transferBreakdown

/**
 * Наличные со снятия: куда они пришли и что видно в ленте (FIN-CARD-CASH).
 *
 * Снятие это не доход и не трата на жизнь: человек занял деньги у банка. Поэтому у записи два движения,
 * и оба видны человеку:
 * - долг карты растёт на выданное и комиссию в дату записи ([Engine.cardDebtOn]);
 * - наличные приходят на счёт получателя ([cashCredits]).
 *
 * Счёт получателя необязателен: человек мог не сказать, куда положил наличные. Тогда запись сохраняется,
 * долг карты растёт, а на счёт они не приходят: приложение не выдумывает счёт, а показывает подсказку
 * [CASH_RECEIVER_HINT]. Выдуманное зачисление было бы вторым числом на один вопрос.
 */

/** Подсказка записи снятия, у которой не выбран счёт получателя. */
const val CASH_RECEIVER_HINT = "Куда пришли наличные"

/**
 * Подсказка под записью снятия: без счёта получателя человек видит, что наличные на счёт не пришли.
 * null значит, что говорить нечего: счёт выбран или это не снятие.
 */
fun cashHint(op: Op): String? =
    if (op.kind == OpKind.CARD_CASH && op.amount.v > 0L && op.to == null) CASH_RECEIVER_HINT else null

/** Строка ленты записи снятия: подпись и сумма в валюте карты. */
data class CashLine(val title: String, val amount: Kop)

/**
 * Строки ленты записи снятия: полученные наличные и комиссия отдельно.
 *
 * Комиссия не входит в сумму на руки и в расход на жизнь: она уже сидит в долге карты. Одна строка
 * «комиссия 390, долг вырос» заставляла человека складывать два числа в уме, поэтому строк две.
 * У остальных видов записи строк нет: их показывает обычная строка ленты.
 */
fun cashLines(op: Op): List<CashLine> {
    if (op.kind != OpKind.CARD_CASH || op.amount.v <= 0L) return emptyList()
    return buildList {
        add(CashLine("Снятие", op.amount))
        if (op.fee.v > 0L) add(CashLine("Комиссия", op.fee))
    }
}

/** Наличные со снятия, пришедшие на счёт получателя: дата, счёт и сумма в рублях. */
data class CashCredit(val account: AccountId, val date: Date, val amount: Kop)

/**
 * Наличные, пришедшие на счета. Одна запись даёт одно зачисление: эффект считается по самой записи,
 * поэтому повторный расчёт не зачисляет деньги второй раз.
 *
 * Сумма пересчитывается в рубли по курсу на день снятия тем же [transferBreakdown], что и перевод:
 * счёт получателя в чужой валюте получает сумму в своей валюте, а рубли не берутся из воздуха.
 *
 * Зачисление бывает только вместе с ростом долга: источник это кредитная карта, получатель это обычный
 * счёт или наличные. Запись раньше точки отсчёта не учитывается (`Engine.cashAdvances`), без счёта
 * получателя зачисления нет вовсе.
 */
internal fun cashCredits(profile: Profile): List<CashCredit> {
    if (profile.ops.none { it.kind == OpKind.CARD_CASH }) return emptyList()
    val byId = profile.accounts.associateBy { it.id }
    return profile.ops
        .mapNotNull { op ->
            if (op.kind != OpKind.CARD_CASH || op.amount.v <= 0L || op.date < profile.startDate) return@mapNotNull null
            val card = byId[op.account] ?: return@mapNotNull null
            if (card.kind != Account.Kind.CREDIT_CARD) return@mapNotNull null
            val target = op.to?.let { byId[it] } ?: return@mapNotNull null
            if (target.id == card.id || target.kind == Account.Kind.CREDIT_CARD) return@mapNotNull null
            val cut = transferBreakdown(card, target, op.amount, profile.rates, op.date) ?: return@mapNotNull null
            CashCredit(target.id, op.date, cut.rubCredited)
        }
        .sortedWith(compareBy({ it.date }, { it.account.v }))
}
