@file:OptIn(ExperimentalLayoutApi::class)

package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.shortName
import com.wolfpaw.consigliere.claude.app.ui.Chip
import com.wolfpaw.consigliere.claude.app.ui.DateField
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AmountChoice
import com.wolfpaw.consigliere.claude.core.AmountRange
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.YearMonth

/* Общие части форм ввода: суммы, даты, счета, «когда» для разовых и регулярных операций. */

/** Подпись над группой полей. */
@Composable
fun FormLabel(text: String) = Muted(text, Modifier.padding(top = 4.dp))

/** Чипы с переносом строк: счета, категории, кредиты. */
@Composable
fun <T> FlowChips(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> Chip(label, value == selected) { onSelect(value) } }
    }
}

/** Поле суммы: только цифры, пробелы и запятая. */
@Composable
fun MoneyField(text: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null, big: Boolean = false, allowMinus: Boolean = false) {
    val bad = text.isNotBlank() && parseMoney(text) == null
    Field(
        text, { t -> onChange(t.filter { it.isDigit() || it == ',' || it == '.' || it == ' ' || (allowMinus && it == '-') }.take(16)) },
        label, modifier, KeyboardType.Decimal, suffix = "₽", error = if (bad) "Сумма вида 1250 или 1250,50" else null, hint = hint, big = big,
    )
}

/** Поле процента: «27,9». */
@Composable
fun RateField(text: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null) {
    val bad = text.isNotBlank() && parseRate(text) == null
    Field(text, { t -> onChange(t.filter { it.isDigit() || it == ',' || it == '.' }.take(7)) }, label, modifier, KeyboardType.Decimal, suffix = "%",
        error = if (bad) "Число вида 12,5" else null, hint = hint)
}

/** Поле целого числа в пределах [range]. */
@Composable
fun IntField(text: String, onChange: (String) -> Unit, label: String, range: IntRange, modifier: Modifier = Modifier, hint: String? = null, suffix: String? = null) {
    val v = text.toIntOrNull()
    val bad = text.isNotBlank() && (v == null || v !in range)
    Field(text, { t -> onChange(t.filter { it.isDigit() }.take(5)) }, label, modifier, KeyboardType.Number, suffix = suffix,
        error = if (bad) "От ${range.first} до ${range.last}" else null, hint = hint)
}

/** Поле месяца «мм.гггг». Пусто — допустимо, если [emptyHint] задан. */
@Composable
fun MonthField(text: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, emptyHint: String? = null) {
    val bad = text.isNotBlank() && parseMy(text) == null
    Field(text, { t -> onChange(t.filter { it.isDigit() || it == '.' }.take(7)) }, label, modifier, KeyboardType.Number,
        error = if (bad) "Месяц вида 03.2027" else null, hint = if (text.isBlank()) emptyHint else null)
}

/** Счёт: чипы. [onlyBudget] — только счета бюджета. */
@Composable
fun AccountChips(profile: Profile, selected: String?, onSelect: (String) -> Unit, onlyBudget: Boolean = false, exclude: String? = null) {
    val list = profile.accounts.filter { (!onlyBudget || it.inBudget) && it.id != exclude }
    FlowChips(list.map { it.id to it.name }, selected, onSelect)
}

fun Profile.firstBudget(): Account = accounts.first { it.inBudget }

/** Как часто бывает регулярная операция. */
enum class Freq(val title: String) { MONTH("каждый месяц"), QUARTER("раз в квартал"), YEAR("раз в год") }

/** Когда: дата разовой операции или правило регулярной. Живёт в окне «+», чтобы вкладки делили одну дату. */
class WhenState(today: Date) {
    var date by mutableStateOf<Date?>(today)
    var day by mutableStateOf(today.day.toString())
    var freq by mutableStateOf(Freq.MONTH)
    var startMonth by mutableStateOf(today.month)
    var from by mutableStateOf("")
    var until by mutableStateOf("")

    fun months(): Set<Int> = when (freq) {
        Freq.MONTH -> emptySet()
        Freq.QUARTER -> (0..3).map { ((startMonth - 1 + it * 3) % 12) + 1 }.toSet()
        Freq.YEAR -> setOf(startMonth)
    }

    fun dayValue(): Int? = day.toIntOrNull()?.takeIf { it in 1..31 }
    fun fromDate(): Date? = parseMy(from)?.first
    fun untilDate(): Date? = parseMy(until)?.last

    /** Правило регулярной операции из полей; null — поля заполнены с ошибкой. */
    fun valid(): Boolean = dayValue() != null && (from.isBlank() || parseMy(from) != null) && (until.isBlank() || parseMy(until) != null)

    fun load(r: Recurring) {
        day = r.day.toString()
        freq = when (r.months.size) { 0 -> Freq.MONTH; 1 -> Freq.YEAR; else -> Freq.QUARTER }
        startMonth = r.months.minOrNull() ?: startMonth
        from = r.from?.yearMonth?.my() ?: ""
        until = r.until?.yearMonth?.my() ?: ""
    }
}

/** Блок «Когда». Разово — быстрые даты и любая дата в прошлом или будущем; регулярно — число, частота, с/по. */
@Composable
fun WhenBlock(regular: Boolean, w: WhenState, today: Date) {
    FormLabel("Когда")
    if (!regular) {
        val quick = listOf(-2 to "позавчера", -1 to "вчера", 0 to "сегодня", 1 to "завтра", 7 to "через неделю")
        FlowChips(quick.map { (d, t) -> today.plusDays(d) to t }, w.date) { w.date = it }
        DateField(w.date, { w.date = it }, "Дата", today,
            hint = w.date?.let { d -> if (d > today) "Будущая — деньги отложатся заранее" else if (d < today) "Прошлая дата: ${d.full()}" else null })
    } else {
        FlowChips(Freq.entries.map { it to it.title }, w.freq) { w.freq = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntField(w.day, { w.day = it }, "Число месяца", 1..31, Modifier.weight(1f))
            if (w.freq != Freq.MONTH) IntField(w.startMonth.toString(), { t -> t.toIntOrNull()?.takeIf { it in 1..12 }?.let { w.startMonth = it } },
                if (w.freq == Freq.YEAR) "Месяц (1–12)" else "Первый месяц", 1..12, Modifier.weight(1f))
        }
        if (w.freq == Freq.QUARTER) Muted("в " + w.months().sorted().joinToString { YearMonth(2000, it).shortName() })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonthField(w.from, { w.from = it }, "С месяца", Modifier.weight(1f), "сразу")
            MonthField(w.until, { w.until = it }, "По месяц", Modifier.weight(1f), "без конца")
        }
    }
}

/** Сумма постоянная или плавающая: минимум, максимум и что брать в расчёт. */
class AmountState(initial: Recurring? = null) {
    var floating by mutableStateOf(initial?.range != null)
    var amount by mutableStateOf(initial?.let { r -> if (r.range?.use ?: AmountChoice.CUSTOM == AmountChoice.CUSTOM) r.amount.input() else "" } ?: "")
    var min by mutableStateOf(initial?.range?.min?.input() ?: "")
    var max by mutableStateOf(initial?.range?.max?.input() ?: "")
    var use by mutableStateOf(initial?.range?.use ?: AmountChoice.AVERAGE)

    fun range(): AmountRange? {
        if (!floating) return null
        val lo = parseMoney(min) ?: return null
        val hi = parseMoney(max) ?: return null
        if (hi < lo || lo.isNegative) return null
        return AmountRange(lo, hi, use)
    }

    /** Сумма в расчёте; null — не заполнено. */
    fun effective(): Money? {
        if (!floating) return parseMoney(amount)?.takeIf { it.minor > 0 }
        val r = range() ?: return null
        return when (use) {
            AmountChoice.MIN -> r.min
            AmountChoice.MAX -> r.max
            AmountChoice.AVERAGE -> Money((r.min.minor + r.max.minor) / 2)
            AmountChoice.CUSTOM -> parseMoney(amount)
        }?.takeIf { it.minor > 0 }
    }

    /** Значение для [Recurring.amount]: своя сумма или та, что в расчёте. */
    fun stored(): Money? = if (floating && use == AmountChoice.CUSTOM) parseMoney(amount) else effective()
}

@Composable
fun AmountBlock(a: AmountState, label: String = "Сумма") {
    Segmented(listOf("Сумма постоянная", "Сумма плавает"), if (a.floating) 1 else 0, { a.floating = it == 1 }, compact = true)
    if (!a.floating) MoneyField(a.amount, { a.amount = it }, label, big = true)
    else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(a.min, { a.min = it }, "Минимум", Modifier.weight(1f))
            MoneyField(a.max, { a.max = it }, "Максимум", Modifier.weight(1f))
        }
        FormLabel("Считать в плане")
        FlowChips(AmountChoice.entries.map { it to it.title }, a.use) { a.use = it }
        if (a.use == AmountChoice.CUSTOM) MoneyField(a.amount, { a.amount = it }, "Своя сумма")
        else a.effective()?.let { Text("в расчёт идёт ${it.rub()}", fontSize = 13.sp, color = pal.live) }
    }
}

/** Пояснение под формой. */
@Composable
fun FormHint(text: String) = Column(Modifier.padding(top = 2.dp)) { Muted(text, size = 12) }
