package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import com.wolfpaw.consigliere.core.*

/** «15 ноября 2026». */
internal fun pointDate(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"

/**
 * «Считать с» в «Моих данных» (задача №36): точка отсчёта и остатки счетов на неё. Месяцы, зарплата и платежи по кредитам считаются от неё,
 * резерв на начало равен своим деньгам на эту дату. Записи и сверки остаются.
 */
@Composable
fun StartPointSheet(model: AppModel, onClose: () -> Unit, openCalendar: Boolean = false) {
    val p = model.profile
    val today = model.today
    var date by remember { mutableStateOf(StartPoint.of(p)) }
    var open by remember { mutableStateOf(openCalendar) }
    val accounts = p.accounts.filter { it.kind != Account.Kind.CARD && it.balance >= 0L }
    val values = remember { mutableStateMapOf<String, String>().apply { accounts.forEach { put(it.name, if (it.balance != 0L) amountText(it.balance) else "") } } }
    Sheet(onClose, gap = 10) {
        Column { H1("Точка отсчёта"); Sub("день, с которого приложение ведёт учёт") }
        DateField(date, today, open, { open = !open }, "Считать с", year = true, max = today) { date = it; open = false }
        Sub("Месяцы, зарплата и платежи по кредитам считаются от этого дня. Что с тех пор должно было прийти и уйти по плану, считается случившимся. Траты берутся из записей и сверок.", size = 13)
        if (accounts.isNotEmpty()) {
            Lbl("ОСТАТКИ НА ${pointDate(date).uppercase()}")
            accounts.forEach { a ->
                AmountInput(values[a.name].orEmpty(), { values[a.name] = it }, label = a.name + if (a.kind == Account.Kind.SAVINGS) ", накопления" else "", focus = false)
            }
            Sub("Приложение не знает, сколько денег было в этот день: введите остаток из банка. Свои деньги станут резервом на начало. Долги по кредитам пересчитаются по графику.", size = 13)
        }
        Sub("Записи и сверки не пропадут: записи до этого дня просто не входят в части месяца.", size = 13)
        Btn("Сохранить") {
            model.setStartPoint(date, accounts.associate { it.name to (parseRub((values[it.name] ?: "").replace(" ", "")) ?: 0L) })
            onClose()
        }
    }
}
