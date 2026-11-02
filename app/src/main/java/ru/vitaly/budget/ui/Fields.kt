package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Snapshot
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val myF = DateTimeFormatter.ofPattern("MM.yyyy")
private val dmyF2 = DateTimeFormatter.ofPattern("dd.MM.yyyy")
fun parseMy(t: String): YearMonth? = runCatching { YearMonth.parse(t.trim(), myF) }.getOrNull()
fun fmtMy(iso: String): String = runCatching { YearMonth.parse(iso).format(myF) }.getOrDefault(iso)
fun fmtDmy(iso: String?): String = iso?.let { runCatching { LocalDate.parse(it).format(dmyF2) }.getOrNull() } ?: ""
fun numText(v: Double): String = if (v == 0.0) "" else pct(v)

/** Поле дробного числа (ставка, коэффициент). */
@Composable
fun NumField(value: Double, onChange: (Double) -> Unit, width: Dp = 90.dp) {
    var t by remember { mutableStateOf(numText(value)) }
    TextFieldY(t, { x -> t = x; (if (x.isBlank()) 0.0 else x.replace(" ", "").replace(",", ".").toDoubleOrNull())?.let(onChange) }, Modifier.width(width), align = TextAlign.End, keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal)
}

/** Поле целого числа. */
@Composable
fun IntField(value: Int, onChange: (Int) -> Unit, width: Dp = 60.dp) {
    var t by remember { mutableStateOf(value.toString()) }
    TextFieldY(t, { x -> t = x; x.trim().toIntOrNull()?.let(onChange) }, Modifier.width(width), align = TextAlign.End, keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
}

/** Остаток счёта вне бюджета: правится в последнем снимке (на бюджет не влияет). */
fun withSavingBalance(s: AppState, today: LocalDate, accId: String, v: Long): AppState {
    val last = s.snapshots.maxByOrNull { it.date }
    if (last == null) return s.copy(snapshots = listOf(Snapshot(today.toString(), mapOf(accId to v), created = System.currentTimeMillis(), id = ru.vitaly.budget.data.newId())))
    return s.copy(snapshots = s.snapshots.map { if (it === last) it.copy(balances = it.balances + (accId to v)) else it })
}

/** Выбор валюты из списка пользователя + переход к настройке валют. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurrencyChips(vm: AppVM, s: AppState, selected: String, onSelect: (String) -> Unit) {
    FlowRow {
        (listOf("RUB") + s.currencies + listOf(selected)).distinct().forEach { c -> ChipSel("${ru.vitaly.budget.data.Rates.sign(c)} $c", c == selected) { onSelect(c) } }
        ChipSel("+ валюта", false) { vm.go(Route.Currencies) }
    }
}

/** Свайп влево/вправо по области: onNext — палец влево (следующий), onPrev — вправо (предыдущий). */
fun Modifier.swipe(onPrev: () -> Unit, onNext: () -> Unit): Modifier = this.pointerInput(Unit) {
    var dx = 0f
    detectHorizontalDragGestures(
        onDragStart = { dx = 0f },
        onDragEnd = { if (dx > 120f) onPrev() else if (dx < -120f) onNext(); dx = 0f },
    ) { ch, d -> dx += d; ch.consume() }
}
