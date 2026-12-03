package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.LoanId
import com.wolfpaw.consigliere3.core.model.OneOff
import com.wolfpaw.consigliere3.core.model.OneOffId
import com.wolfpaw.consigliere3.core.model.OneOffKind
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Заданная проверка «что будет, если» (решение владельца 30.11, `B-206`).
 *
 * Покупка или досрочка, которую человек проверил и оставил в списке: пока переключатель включён,
 * она считается в плане ровно как настоящая запланированная трата, а выключенная не считается.
 * В профиль она не пишется: список живёт отдельным файлом и при переносе телефона теряется
 * (ответ владельца 3.3), поэтому схема профиля и миграции не меняются.
 *
 * [loan] заполнен только у досрочки: она уменьшает долг того кредита, который выбрал человек.
 */
data class PlannedCheck(
    val id: String,
    val title: String,
    val amount: Kop,
    val date: Date,
    val kind: PlannedKind = PlannedKind.SPEND,
    val loan: LoanId? = null,
) {
    init {
        require(id.isNotBlank()) { "у проверки нет номера" }
        require(amount.v > 0L) { "проверка с нулём ничего не проверяет" }
    }
}

/** Что проверяем: покупку или досрочку по кредиту. */
enum class PlannedKind { SPEND, PREPAY }

/**
 * Номер разовой в плане. Свой префикс: заданная проверка не сталкивается с настоящими записями
 * профиля, даже если человек назвал её так же.
 */
internal fun plannedOneOffId(check: PlannedCheck): OneOffId = OneOffId("check-" + check.id)

/** Заданная проверка в виде разовой операции профиля: тот же расчёт, что у настоящей траты. */
internal fun plannedOneOff(check: PlannedCheck): OneOff = OneOff(
    id = plannedOneOffId(check),
    date = check.date,
    amount = check.amount,
    kind = if (check.kind == PlannedKind.PREPAY) OneOffKind.PREPAY else OneOffKind.SPEND,
    title = check.title.ifBlank { "Проверка" },
    loan = check.loan,
)

/**
 * Профиль с заданными проверками: когда переключатель включён, они входят в план как разовые.
 *
 * Копия, а не правка: сам профиль остаётся тем же, что в файле, и выключение переключателя
 * возвращает ровно прежние числа.
 */
fun Profile.withChecks(items: List<PlannedCheck>): Profile =
    if (items.isEmpty()) this else copy(oneOffs = oneOffs + items.map { plannedOneOff(it) })
