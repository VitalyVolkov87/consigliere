package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import com.wolfpaw.consigliere.core.*

/** «15 ноября 2026». */
internal fun pointDate(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"

/** Остаток для поля: со знаком; у кредитки это долг (положительное число — долг). Пустой текст — не введено. */
internal fun fieldText(a: Account, balance: Kop): String {
    val v = if (a.kind == Account.Kind.CARD) -balance else balance
    return (if (v < 0L) "-" else "") + amountText(v)
}

/** Число из поля: null, если пусто или не число (пустое не ноль, его в профиль не передают). */
internal fun parseField(a: Account, text: String): Kop? {
    val t = text.replace(" ", "").trim()
    val neg = t.startsWith("-")
    val v = parseRub(t.removePrefix("-")) ?: return null
    val signed = if (neg) -v else v
    return if (a.kind == Account.Kind.CARD) -signed else signed
}

/** Остатки из полей формы: только заполненные и понятные; пустое поле не ноль, в запрос оно не попадает. */
internal fun startPointInput(accounts: List<Account>, texts: Map<String, String>): Map<String, Kop> =
    accounts.mapNotNull { a -> parseField(a, texts[a.name].orEmpty())?.let { a.name to it } }.toMap()

/**
 * «Считать с» в «Моих данных» (задача №36): точка отсчёта и остатки счетов на неё. Месяцы, зарплата и платежи по кредитам считаются от неё,
 * резерв на начало равен своим деньгам на эту дату. Записи и сверки остаются.
 * Остатки вводятся по всем своим счетам (и с минусом) и кредиткам с условиями. Точка назад: поля пустые и обязательны, пока не введены все
 * (сколько денег было в прошлом, приложение не знает). Точка вперёд: подставлен расчёт на эту дату, его можно поправить.
 */
@Composable
fun StartPointSheet(model: AppModel, onClose: () -> Unit, openCalendar: Boolean = false, preset: Date? = null) {
    val p = model.profile
    val today = model.today
    var date by remember { mutableStateOf(preset ?: StartPoint.of(p)) }
    var open by remember { mutableStateOf(openCalendar) }
    val accounts = StartPoint.inputAccounts(p)
    val back = date < StartPoint.of(p)
    // Для каждой даты свои числа: подсказка расчёта вперёд, нынешние остатки на той же дате, пусто назад.
    val values = remember(date) {
        val sug = StartPoint.suggested(p, date)
        mutableStateMapOf<String, String>().apply { accounts.forEach { a -> sug[a.name]?.let { put(a.name, fieldText(a, it)) } } }
    }
    val entered = startPointInput(accounts, values)
    val ready = StartPoint.missing(p, date, entered).isEmpty()
    Sheet(onClose, gap = 10) {
        Column { H1("Точка отсчёта"); Sub("день, с которого приложение ведёт учёт") }
        DateField(date, today, open, { open = !open }, "Считать с", year = true, max = today) { date = it; open = false }
        Sub("Месяцы, зарплата и платежи по кредитам считаются от этого дня. Что с тех пор должно было прийти и уйти по плану, считается случившимся. Траты берутся из записей и сверок.", size = 13)
        if (accounts.isNotEmpty()) {
            Lbl("ОСТАТКИ НА ${pointDate(date).uppercase()}")
            accounts.forEach { a ->
                val title = a.name + when (a.kind) { Account.Kind.SAVINGS -> ", накопления"; Account.Kind.CARD -> ", долг"; else -> "" }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Sub(title)
                    TextIn(values[a.name].orEmpty(), { t -> values[a.name] = t.filterIndexed { i, c -> c.isDigit() || c == ',' || c == '.' || c == ' ' || (c == '-' && i == 0) } },
                        if (back) "остаток на начало дня ${pointDate(date)}" else "", number = true, suffix = "₽")
                }
            }
            Sub(if (back) "Приложение не знает, сколько денег было в этот день: введите остатки всех счетов из банка, иначе нынешние деньги запишутся как прежние. Свои деньги станут резервом на начало. Долги по кредитам пересчитаются по графику."
            else "Подставлен расчёт на этот день по плану и записям, его можно поправить по банку. Свои деньги станут резервом на начало. Долги по кредитам пересчитаются по графику.", size = 13)
        }
        Sub("Записи не пропадут: записи до этого дня просто не входят в части месяца." + if (back) " Сверки позже этого дня сбросятся: остатки на него введены заново." else "", size = 13)
        Btn("Сохранить", ready) {
            model.setStartPoint(date, entered)
            onClose()
        }
    }
}
