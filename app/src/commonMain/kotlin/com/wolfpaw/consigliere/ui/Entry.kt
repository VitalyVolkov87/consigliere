package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

private val WD_FULL = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")
fun dateLong(d: Date, today: Date) = when (d.epochDay - today.epochDay) { 0L -> "Сегодня"; -1L -> "Вчера"; 1L -> "Завтра"; else -> WD_FULL[d.dayOfWeek - 1] } + ", " + dayMonth(d)

/** Сумма для поля ввода: «12 000», «860,5». */
fun amountText(k: Long): String { val a = kotlin.math.abs(k); return group("${a / 100}" + if (a % 100 != 0L) "," + (a % 100).toString().padStart(2, '0').trimEnd('0') else "") }

private fun clean(s: String) = s.filter { it.isDigit() || it == ',' || it == '.' }
/** «12 000» при вводе: разряды через пробел. */
private fun group(s: String): String {
    val (a, b) = s.replace('.', ',').split(',', limit = 2).let { it[0] to it.getOrNull(1) }
    val g = a.reversed().chunked(3).joinToString(" ").reversed()
    return if (b != null) "$g,$b" else g
}

// ---------- Общие части листа записи ----------

@Composable
fun EntryTiles(active: String, onPick: (String) -> Unit) {
    val t = listOf(Triple("spend", "cart", "Трата") to C.muted, Triple("income", "up", "Доход") to C.green, Triple("transfer", "swap", "Перевод") to C.accent, Triple("payoff", "bolt", "Погасить") to Color(0xFF8AA2FF))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        t.forEach { (x, c) ->
            val (k, ic, n) = x; val on = k == active
            Column(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.primary else C.raised).clickable { onPick(k) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                Ic(ic, if (on) Color.White else c, 22); T(n, 13, if (on) 700 else 400, if (on) Color.White else C.text)
            }
        }
    }
}

@Composable
fun AmountInput(text: String, onText: (String) -> Unit, color: Color = C.text, label: String = "Сумма", focus: Boolean = true) {
    val fr = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Column {
        Sub(label)
        Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(text, { onText(group(clean(it))) }, Modifier.weight(1f).focusRequester(fr), singleLine = true, cursorBrush = SolidColor(C.accent),
                textStyle = TextStyle(color = color, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, fontFamily = LocalInter.current, fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                decorationBox = { inner -> Box { if (text.isEmpty()) T("0", 38, 800, C.faint); inner() } })
            T("₽", 26, color = C.muted)
            Spacer(Modifier.width(8.dp))
            IBtn("x", 36, 16, C.muted, stroke = 2.4f) { onText("") }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(C.accent))
    }
}

@Composable
fun TextIn(value: String, onChange: (String) -> Unit, placeholder: String = "", number: Boolean = false, modifier: Modifier = Modifier, suffix: String = "", active: Boolean = false) {
    Row(modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)
        .border(if (active) 2.dp else 1.dp, if (active) C.accent else C.line2, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(value, onChange, Modifier.weight(1f), singleLine = true, cursorBrush = SolidColor(C.accent),
            textStyle = TextStyle(color = C.text, fontSize = 15.sp, fontFamily = LocalInter.current, fontFeatureSettings = "tnum"),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            decorationBox = { inner -> Box { if (value.isEmpty()) T(placeholder, 15, color = C.faint, lines = 1); inner() } })
        if (suffix.isNotEmpty()) T(suffix, 14, color = C.muted)
    }
}

fun accIcon(a: Account): Pair<String, Color> = when (a.kind) {
    Account.Kind.CARD -> "card" to C.red
    Account.Kind.SAVINGS -> (if (a.name.contains("Подуш", true)) "shield" else "safe") to C.violet
    Account.Kind.OWN -> if (a.name.contains("Налич", true)) "cash" to C.green else "card" to C.accent
}

@Composable
fun AccChips(label: String, accounts: List<Account>, sel: String?, onPick: (String) -> Unit) {
    Column {
        Lbl(label); Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.take(3).forEach { a -> val (ic, c) = accIcon(a); Chip(a.name, sel == a.name, Modifier.weight(1f), ic, c, pad = 8) { onPick(a.name) } }
        }
    }
}

@Composable
fun CatGrid(sel: String, onPick: (String) -> Unit, onAll: () -> Unit) {
    Column {
        Row { Lbl("Категория"); Lbl(" · можно не выбирать", Modifier) }
        Spacer(Modifier.height(6.dp))
        val defs = LocalCats.current
        val quick = LocalQuick.current
        val items = quick.map { it to false } + (Cat("more", C.muted, "Все") to true)
        // Выбранная не из быстрых — вместо «Одежды».
        val extra = sel.takeIf { s -> s.isNotEmpty() && quick.none { it.name == s } }?.let { catOf(it, defs) }
        val shown = if (extra != null) items.dropLast(2) + (extra to false) + items.last() else items
        shown.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (c, all) ->
                    val on = c.name == sel
                    Column(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.selected else C.raised)
                        .then(if (on) Modifier.border(2.dp, C.accent, RoundedCornerShape(12.dp)) else Modifier)
                        .clickable { if (all) onAll() else onPick(if (on) "" else c.name) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                        Ic(c.icon, c.color, 20); T(c.name, 11, if (on) 700 else 400, align = TextAlign.Center, lines = 2, modifier = Modifier.padding(horizontal = 2.dp))
                    }
                }
            }
        }
    }
}

/** Все категории по группам (макет «Категории»). */
@Composable
fun CatPicker(sel: String, onPick: (String) -> Unit, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { IBtn("back", 36, 16, onClick = onBack); H1("Категория") }
    catGroups(LocalCats.current).forEach { (g, items) ->
        Lbl(g.uppercase())
        items.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { c ->
                    val on = c.name == sel
                    Column(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.selected else C.raised)
                        .then(if (on) Modifier.border(2.dp, C.accent, RoundedCornerShape(12.dp)) else Modifier).clickable { onPick(c.name) }.padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                        Ic(c.icon, c.color, 20); T(c.name, 11, if (on) 700 else 400, align = TextAlign.Center, lines = 2)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Поле даты (класс field) и календарь под ним. */
@Composable
fun DateField(date: Date, today: Date, open: Boolean, onToggle: () -> Unit, label: String = "Дата", year: Boolean = false, min: Date? = null, max: Date? = null, onPick: (Date) -> Unit) {
    Column {
        Lbl(label); Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)
            .border(if (open) 2.dp else 1.dp, if (open) C.accent else C.line2, RoundedCornerShape(12.dp)).clickable(onClick = onToggle).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("cal", C.accent, 18); T(dateLong(date, today) + if (year) " ${date.y}" else "", 15, modifier = Modifier.weight(1f), lines = 1); Ic(if (open) "chevu" else "chevd", C.muted, 16)
        }
        if (open) { Spacer(Modifier.height(8.dp)); CalendarGrid(date, today, onPick, min, max) }
    }
}

@Composable
fun CalendarGrid(sel: Date, today: Date, onPick: (Date) -> Unit, min: Date? = null, max: Date? = null) {
    var ym by remember { mutableStateOf(sel.ym) }
    Well(gap = 4) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IBtn("back", 32, 16) { ym = ym.prev() }
            T(monthTitle(ym), 15, 700, modifier = Modifier.weight(1f), align = TextAlign.Center)
            IBtn("chev", 32, 16) { ym = ym.next() }
        }
        Row(Modifier.fillMaxWidth()) { WD_LOW.forEach { T(it, 11, 600, C.muted, Modifier.weight(1f), TextAlign.Center) } }
        val lead = ym.first.dayOfWeek - 1
        val cells = List(lead) { null } + (1..ym.days).map { ym.day(it) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    Box(Modifier.weight(1f).height(36.dp).padding(2.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (d == sel) C.primary else Color.Transparent).then(if (d == today && d != sel) Modifier.border(1.dp, C.accent, RoundedCornerShape(10.dp)) else Modifier)
                        .then(if (d != null && (min == null || d >= min) && (max == null || d <= max)) Modifier.clickable { onPick(d) } else Modifier), contentAlignment = Alignment.Center) {
                        if (d != null) T("${d.d}", 14, if (d == sel) 700 else 400, if (d == sel) Color.White else if ((min != null && d < min) || (max != null && d > max)) C.faint else if (d.isWeekend) C.red else C.text)
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- Лист записи ----------

/**
 * «+ Операция» (макеты AddSpend, AddIncome, AddTransfer): плитки Трата · Доход · Перевод · Погасить.
 * [date0], [acc0] — если запись начата с дня в ленте или со счёта.
 */
@Composable
fun EntrySheet(model: AppModel, now: Now, start: String, date0: Date?, acc0: String?, onClose: () -> Unit, text0: String = "", src0: String? = null, yes0: Boolean = true,
               rep0: Int = 0, repEnd0: Date? = null, split0: List<Pair<String, String>>? = null, ask0: ReconAsk? = null, to0: String? = null) {
    var kind by remember { mutableStateOf(start) }
    var text by remember { mutableStateOf(text0) }
    var date by remember { mutableStateOf(date0 ?: model.today) }
    var calOpen by remember { mutableStateOf(false) }
    var allCats by remember { mutableStateOf(false) }
    val amount = parseRub(text.replace(" ", "")) ?: 0L
    var ask by remember { mutableStateOf(ask0) }
    Sheet(onClose, height = 760) {
        if (allCats) { var c by remember { mutableStateOf("") }; CatPicker(c, { c = it; allCats = false; pickedCat = it }) { allCats = false }; return@Sheet }
        EntryTiles(kind) { kind = it }
        when (kind) {
            "spend" -> SpendBody(model, now, amount, text, { text = it }, date, { date = it }, calOpen, { calOpen = !calOpen }, acc0, { allCats = true }, onClose, rep0, repEnd0, { ask = it }, split0)
            "income" -> IncomeBody(model, now, amount, text, { text = it }, date, { date = it }, calOpen, { calOpen = !calOpen }, onClose, src0, yes0, rep0, repEnd0)
            "transfer" -> TransferBody(model, now, amount, text, { text = it }, date, { date = it }, calOpen, { calOpen = !calOpen }, acc0, onClose, rep0, repEnd0, to0)
            else -> PayoffBody(model, now, amount, text, { text = it }, date, { date = it }, calOpen, { calOpen = !calOpen }, onClose)
        }
    }
    ask?.let { a -> ReconAskDialog(model, a, { ask = null }) { inBalance ->
        model.addPurchase(a.amount, a.account, a.category, a.note, a.date, a.split, inBalance); ask = null; onClose()
    } }
}

/** Трата рядом со сверкой ждёт ответа «уже в остатке или после сверки» (макет 2.12). */
class ReconAsk(val amount: Kop, val account: String, val category: String, val note: String, val date: Date, val split: List<SplitLine>)

/** Вопрос рядом со сверкой: остаток счёта мог уже учесть эту трату. По умолчанию «уже в остатке». */
@Composable
private fun ReconAskDialog(model: AppModel, a: ReconAsk, onClose: () -> Unit, onAnswer: (Boolean) -> Unit) {
    var inBalance by remember { mutableStateOf(true) }
    val rec = model.profile.reconciledOn[a.account] ?: model.today
    Dialog(onClose) {
        T("Трата ${dayMonth(a.date)} до сверки", 18, 700)
        Sub("Остаток «${a.account}» вы сверили ${relDay(rec, model.today)}. Если эти ${money(a.amount)} ₽ уже списались, они уже есть в остатке: второй раз вычитать их нельзя.", size = 14)
        AnswerRow("Да, уже учтена в остатке", "запишется для истории и категорий, остаток не изменится", inBalance, "check") { inBalance = true }
        AnswerRow("Нет, ещё не списалась", "остаток «${a.account}» уменьшится на ${money(a.amount)} ₽", !inBalance, "down") { inBalance = false }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Отмена", height = 52, onClick = onClose)
            Box(Modifier.weight(1f)) { Btn("Записать") { onAnswer(inBalance) } }
        }
    }
}

@Composable
private fun AnswerRow(title: String, sub: String, on: Boolean, icon: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) C.selected else C.raised2)
        .then(if (on) Modifier.border(2.dp, C.accent, RoundedCornerShape(14.dp)) else Modifier).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ic(icon, if (on) C.accent else C.muted, 18)
        Column(Modifier.weight(1f)) { T(title, 15, if (on) 700 else 600); Sub(sub, size = 13) }
    }
}

/** Категория, выбранная в полном списке (лист пересобирается при возврате). */
private var pickedCat by mutableStateOf("")

/**
 * Строки разбивки чека: категория и сумма в каждой, «Ещё категория», подсказка, сходится ли сумма строк с суммой записи [amount].
 * Одна форма для новой траты и для правки записи с разбивкой.
 */
@Composable
private fun ColumnScope.SplitLines(lines: MutableList<Pair<String, String>>, names: List<String>, amount: Kop) {
    var pick by remember { mutableStateOf(-1) }
    Lbl("Чек по категориям")
    lines.forEachIndexed { k, (c, t) ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Drop(null, c, Modifier.weight(1f)) { pick = if (pick == k) -1 else k }
            TextIn(t, { v -> lines[k] = c to v }, "Сумма", number = true, modifier = Modifier.width(120.dp), suffix = "₽")
            if (k >= 2) IBtn("x", 36, 14, onClick = { lines.removeAt(k); pick = -1 })
        }
        if (pick == k) Column(Modifier.clip(RoundedCornerShape(12.dp)).background(C.bg)) {
            names.forEach { n -> Row(Modifier.fillMaxWidth().clickable { lines[k] = n to t; pick = -1 }.padding(10.dp)) { T(n, 14, if (n == c) 700 else 400) } }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { lines += (names.firstOrNull() ?: OpCat.NONE) to "" }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("plus", C.accent, 16); T("Ещё категория", 14, 600, C.accent) }
    val left = amount - lines.sumOf { parseRub(it.second.replace(" ", "")) ?: 0L }
    if (amount > 0) Note(if (left == 0L) "Чек разнесён целиком" else if (left > 0) "Осталось разнести ${money(left)} ₽" else "Лишние ${money(-left)} ₽", if (left == 0L) "ok" else "warn")
}

@Composable
private fun ColumnScope.SpendBody(model: AppModel, now: Now, amount: Kop, text: String, onText: (String) -> Unit, date: Date, onDate: (Date) -> Unit,
                                  calOpen: Boolean, onCal: () -> Unit, acc0: String?, onAll: () -> Unit, onClose: () -> Unit, rep0: Int = 0, repEnd0: Date? = null,
                                  onAsk: (ReconAsk) -> Unit = {}, split0: List<Pair<String, String>>? = null) {
    val payable = now.accounts.filter { it.kind != Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(acc0?.takeIf { a -> payable.any { it.name == a } } ?: payable.firstOrNull()?.name ?: "") }
    var cat by remember { mutableStateOf("") }
    LaunchedEffect(pickedCat) { if (pickedCat.isNotEmpty()) { cat = pickedCat; pickedCat = "" } }
    var more by remember { mutableStateOf(rep0 > 0 || split0 != null) }
    var name by remember { mutableStateOf("") }
    val rep = remember { RepeatState(rep0, repEnd0) }
    val main = now.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
    var splitOn by remember { mutableStateOf(split0 != null) }
    val lines = remember { mutableStateListOf<Pair<String, String>>().also { l -> if (split0 != null) l.addAll(split0) } }
    val names = CategoryEdits.visible(model.profile).map { it.name }
    AmountInput(text, onText)
    AccChips("С какого счёта", payable, acc) { acc = it }
    CatGrid(cat, { cat = it }, onAll)
    if (!more) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).clickable { more = true }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic("cal", C.accent, 18)
            Column(Modifier.weight(1f)) { T(dateLong(date, model.today) + (name.ifBlank { cat }.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), 14, lines = 1); Sub("дата, название, повтор, если нужно") }
            Ic("chevd", C.muted, 16)
        }
    } else {
        DateField(date, model.today, calOpen, onCal) { onDate(it); onCal() }
        Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }, cat.ifEmpty { "Например, обед" }) }
        RepeatPicker(rep, date, model.today, withOnce = true)
        if (rep.repeats) Note(repeatNote(rep, date, RecKind.SPEND), "info")
        if (!rep.repeats) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { T("Разбить чек по категориям", 15, 600); Sub("одна запись, несколько категорий") }
                Toggle(splitOn) {
                    splitOn = !splitOn; lines.clear()
                    if (splitOn) { lines += (cat.ifEmpty { names.firstOrNull() ?: OpCat.NONE }) to ""; lines += (names.firstOrNull { it != cat } ?: OpCat.NONE) to "" }
                }
            }
        }
    }
    val parts = if (splitOn && !rep.repeats) lines.map { SplitLine(it.first, parseRub(it.second.replace(" ", "")) ?: 0L) } else emptyList()
    if (parts.isNotEmpty()) SplitLines(lines, names, amount)
    Spacer(Modifier.weight(1f))
    val i = now.partIndex
    if (amount > 0 && !rep.repeats && date.ym == now.month.ym && !now.isPast) {
        val pi = now.parts.indexOfFirst { it.contains(date) }.takeIf { it >= 0 } ?: i
        T("После записи на ${monthLow(now.month.ym).let { PREP[now.month.ym.m - 1] }} останется ${money(now.monthLeft - amount)} ₽, до ${now.parts[pi].end.d}-го: ${money(now.partLeft(pi) - amount)} ₽",
            13, color = C.muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    if (amount > 0 && date > model.today && !rep.repeats) {
        Note("Покупка заранее: деньги части уменьшатся уже сейчас, со счёта спишется ${dayMonth(date)}", "info")
    }
    val splitOk = parts.isEmpty() || Purchases.splitValid(amount, parts)
    Btn(if (amount > 0) "Записать ${money(amount)} ₽" else "Записать", amount > 0 && acc.isNotEmpty() && rep.valid && splitOk) {
        val c = parts.maxByOrNull { it.amount }?.category ?: cat.ifEmpty { "Без категории" }
        if (rep.repeats) model.addRecurring(rep.rule(name.ifBlank { c }, RecKind.SPEND, amount, date, acc.takeIf { it != main }, category = c))
        else if (Purchases.needsReconQuestion(model.profile, acc, date, model.today)) onAsk(ReconAsk(amount, acc, c, name.ifBlank { c }, date, parts))
        else { model.addPurchase(amount, acc, c, name.ifBlank { c }, date, parts); onClose() }
    }
}

@Composable
private fun ColumnScope.IncomeBody(model: AppModel, now: Now, amount: Kop, text: String, onText: (String) -> Unit, date: Date, onDate: (Date) -> Unit,
                                   calOpen: Boolean, onCal: () -> Unit, onClose: () -> Unit, src0: String? = null, yes0: Boolean = true, rep0: Int = 0, repEnd0: Date? = null) {
    val p = model.profile
    val sources = p.side.map { "side:${it.id}" to "${it.name}" + if (it.rateBp > 0) " · самозанятость" else "" } + listOf("once" to "Разовый доход: подарок, возврат, продажа", "new" to "Новый постоянный доход")
    var src by remember { mutableStateOf(src0 ?: sources.first().first) }
    var srcOpen by remember { mutableStateOf(false) }
    val to = now.accounts.filter { it.kind != Account.Kind.CARD }
    var acc by remember { mutableStateOf(to.firstOrNull()?.name ?: "") }
    var name by remember { mutableStateOf("") }
    var range by remember { mutableStateOf(false) }
    var maxText by remember { mutableStateOf("") }
    // Новый постоянный доход повторяется всегда: «Раз» нет, по умолчанию каждый месяц.
    val rep = remember { RepeatState(if (rep0 > 0) rep0 else 1, repEnd0) }
    val main = now.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
    val side = p.side.firstOrNull { "side:${it.id}" == src }
    // Разовый доход, похожий на плановый в пределах 3 дней (макет AddIncomeMatch): спросить, не он ли это.
    val match = if (src == "once") Reconcile.matchPlan(model.engine, acc, date, amount) else null
    var isPlan by remember(match) { mutableStateOf(yes0) }
    LaunchedEffect(src) { if (side != null && text.isEmpty()) onDate(date.ym.day(side.day)) }
    AmountInput(text, onText, C.green, if (range) "Сумма от" else "Сумма")
    if (range) Column { Lbl("до"); Spacer(Modifier.height(6.dp)); TextIn(maxText, { maxText = group(clean(it)) }, "наибольшая", true, suffix = "₽") }
    Column {
        Lbl("Откуда"); Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).clickable { srcOpen = !srcOpen }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("up", C.green, 16); T(sources.first { it.first == src }.second, 14, modifier = Modifier.weight(1f), lines = 1); Ic(if (srcOpen) "chevu" else "chevd", C.muted, 16)
        }
        if (srcOpen) Column(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)) {
            sources.forEach { (k, n) -> Row(Modifier.fillMaxWidth().clickable { src = k; srcOpen = false }.padding(12.dp)) { T(n, 14, if (k == src) 700 else 400, if (k == src) C.accent else C.text) } }
        }
    }
    if (src == "new" || src == "once") Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }, if (src == "new") "Например, аренда квартиры" else "Например, вернули долг") }
    DateField(date, model.today, calOpen, onCal) { onDate(it); onCal() }
    if (src == "new") RepeatPicker(rep, date, model.today, withOnce = false)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (src != "new") Drop("Повтор", if (src == "once") "Один раз" else "Каждый месяц", Modifier.weight(1f))
        Column(Modifier.weight(1f)) {
            Lbl("На счёт"); Spacer(Modifier.height(6.dp))
            var open by remember { mutableStateOf(false) }
            Drop(null, acc) { open = !open }
            if (open) Column(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)) { to.forEach { a -> Row(Modifier.fillMaxWidth().clickable { acc = a.name; open = false }.padding(10.dp)) { T(a.name, 14) } } }
        }
    }
    if (src == "new") Column { Lbl("Сумма каждый раз"); Spacer(Modifier.height(6.dp)); Seg(listOf("Одинаковая", "Разная: от–до"), if (range) 1 else 0) { range = it == 1 } }
    if (match != null) PlanMatchBox(match, amount, date, isPlan) { isPlan = it }
    else if (side != null) Note("Это плановый доход: сумма заменит расчётную ${money(model.engine.sideAmount(side, date.ym))} за ${monthLow(date.ym)}, налог пересчитается.", "info")
    else if (src == "new") Note(repeatNote(rep, date, RecKind.INCOME, onSavings = to.any { it.name == acc && it.kind == Account.Kind.SAVINGS }), "info")
    else Note("Зарплату и аванс сюда записывать не нужно: они считаются сами по данным о работе.", "info")
    Spacer(Modifier.weight(1f))
    Btn("Записать доход", amount > 0 && (src != "new" || rep.valid)) {
        when {
            side != null -> model.setOverride("side:${side.id}@${date.ym}", amount)
            src == "new" -> model.addRecurring(rep.rule(name.ifBlank { "Доход" }, RecKind.INCOME, amount, date, acc.takeIf { it != main },
                max = if (range) parseRub(maxText.replace(" ", "")) ?: 0 else 0))
            match != null && isPlan -> model.executePlanned(match, date, amount, acc)
            else -> model.addIncome(amount, acc, name.ifBlank { "Доход" }, date)
        }
        onClose()
    }
}

/** «По плану в этот день: аванс. Это он пришёл?» (макет AddIncomeMatch): да правит плановую строку, нет добавляет доход. */
@Composable
private fun PlanMatchBox(plan: Flow, amount: Kop, date: Date, yes: Boolean, onPick: (Boolean) -> Unit) {
    val diff = amount - plan.amount
    val yesSub = if (diff == 0L && date == plan.date) "плановая строка исполнена, второго дохода не будет"
    else listOfNotNull("строка плана станет ${money(amount)}\u00A0₽".takeIf { diff != 0L }, "разница ${money(diff, true)}\u00A0₽ учтётся в плане".takeIf { diff != 0L },
        "дата ${dayMonth(date)}".takeIf { date != plan.date }).joinToString(", ")
    InfoBox {
        T("По плану ${dayMonth(plan.date)}: ${plan.title}, ${money(plan.amount)} ₽", 16, 700)
        Sub("Это он пришёл?", size = 14)
        listOf(true to ("Да, это он" to yesSub), false to ("Нет, это отдельный доход" to "премия или доплата: плановая строка останется")).forEach { (v, t) ->
            val on = yes == v
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) C.primary else C.raised).clickable { onPick(v) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ic(if (on) "check" else "plus", if (on) Color.White else C.muted, 18)
                Column(Modifier.weight(1f)) { T(t.first, 14, 700, if (on) Color.White else C.text); T(t.second, 12, color = if (on) Color.White else C.muted) }
            }
        }
    }
}

@Composable
private fun ColumnScope.TransferBody(model: AppModel, now: Now, amount: Kop, text: String, onText: (String) -> Unit, date: Date, onDate: (Date) -> Unit,
                                     calOpen: Boolean, onCal: () -> Unit, acc0: String?, onClose: () -> Unit, rep0: Int = 0, repEnd0: Date? = null, to0: String? = null) {
    val accs = now.accounts
    val rep = remember { RepeatState(rep0, repEnd0) }
    var name by remember { mutableStateOf("") }
    var from by remember { mutableStateOf(acc0 ?: accs.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: "") }
    // Строки плана, которые этот перевод может закрыть. Платёж по кредитке с льготой — одна строка из обеих частей.
    val all = now.flows.filter { (it.kind == Flow.Kind.PREPAY || it.kind == Flow.Kind.LOAN || it.kind == Flow.Kind.GOAL) && it.date >= model.today && !model.engine.done(it) }
    val plan = all.filter { !CardLedger.isCard(it) } + all.filter { CardLedger.isCard(it) }.groupBy { CardLedger.eventRef(it.ref) }.values
        .map { g -> g.first().copy(amount = g.sumOf { x -> x.amount }, ref = CardLedger.eventRef(g.first().ref)) }
    // Перевод на карту с льготой по умолчанию закрывает её ближайший платёж из плана, а не меняет долг мимо плана.
    fun cardMatch(to: String): String? {
        val id = accs.firstOrNull { it.name == to }?.card?.id ?: return null
        return plan.filter { CardLedger.isCard(it) && it.ref.split(':').getOrNull(1) == id }.minByOrNull { it.date }?.ref
    }
    var to by remember { mutableStateOf(to0 ?: accs.firstOrNull { it.name != from && it.card != null && cardMatch(it.name) != null }?.name
        ?: accs.firstOrNull { it.name != from && it.kind != Account.Kind.OWN }?.name ?: accs.firstOrNull { it.name != from }?.name ?: "") }
    var match by remember { mutableStateOf(cardMatch(to)) }
    LaunchedEffect(match) { if (match != null && text.isBlank()) plan.firstOrNull { it.ref == match }?.let { onText(amountText(it.amount)) } }
    AmountInput(text, onText)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccDrop("Откуда", accs, from, Modifier.weight(1f)) { from = it }
        IBtn("swap", 40, 18, C.accent) { val t = from; from = to; to = t; match = cardMatch(to) }
        AccDrop("Куда", accs, to, Modifier.weight(1f)) { to = it; match = cardMatch(it) }
    }
    DateField(date, model.today, calOpen, onCal) { onDate(it); onCal() }
    RepeatPicker(rep, date, model.today, withOnce = true)
    val toCard = accs.firstOrNull { it.name == to }?.kind == Account.Kind.CARD
    val fromCard = accs.firstOrNull { it.name == from }?.kind == Account.Kind.CARD
    // Снятие и перевод с кредитки (задача №14): комиссия и проценты по условиям карты, показываем, сколько это стоит.
    if (fromCard && !rep.repeats) CardCashCost(accs.first { it.name == from }, amount, date, toSavings = accs.firstOrNull { it.name == to }?.kind == Account.Kind.SAVINGS,
        before = model.engine.cards[from]?.at(date))
    if (rep.repeats) {
        Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }, "Например, откладываю") }
        if (toCard) Note("Погашение кредитки идёт по плану карты, повторять перевод на неё не нужно.", "warn")
        else if (fromCard) Note("Повторять переводы с кредитки нельзя: у каждого своя комиссия и проценты. Запишите разовый перевод.", "warn")
        else {
            val fromSave = accs.firstOrNull { it.name == from }?.kind == Account.Kind.SAVINGS
            val toSave = accs.firstOrNull { it.name == to }?.kind == Account.Kind.SAVINGS
            Note(repeatNote(rep, date, RecKind.TRANSFER, if (toSave && !fromSave) -1 else if (fromSave && !toSave) 1 else 0), "info")
        }
    }
    if (plan.isNotEmpty() && !rep.repeats && !fromCard) {
        Sub("Это что-то из плана?")
        Column {
            (plan.map { it.ref to "${titleOf(it)}, ${dayMonth(it.date)} · ${money(it.amount)}" } + (null to "Нет, отдельный перевод")).forEachIndexed { k, (ref, t) ->
                val on = match == ref
                Li(48, divider = k < plan.size, onClick = { match = ref; plan.firstOrNull { it.ref == ref }?.let { onText(amountText(it.amount)) } }) {
                    Dot(if (on) C.accent else C.line2)
                    Column(Modifier.weight(1f)) {
                        T(t, 14, if (on) 700 else 400)
                        if (on && ref != null) Sub("закроет это напоминание, деньги на жизнь не изменятся", size = 12)
                    }
                    if (on) Ic("check", C.accent, 18)
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Btn("Записать перевод", amount > 0 && from != to && rep.valid && !(rep.repeats && (toCard || fromCard))) {
        val f = plan.firstOrNull { it.ref == match }
        val main = accs.firstOrNull { it.kind == Account.Kind.OWN }?.name
        if (rep.repeats) model.addRecurring(rep.rule(name.ifBlank { "$from → $to" }, RecKind.TRANSFER, amount, date, from.takeIf { it != main }, to))
        else if (f != null) model.markDone(f) else model.addTransfer(amount, from, to, date)
        onClose()
    }
}

/**
 * Сколько стоит снять или перевести [amount] с кредитки [card] (задача №14): комиссия, проценты, что спишется с карты.
 * Это заём: деньги на жизнь не меняются, расходом становится только комиссия. Без условий снятия перевод считается покупкой.
 */
@Composable
private fun ColumnScope.CardCashCost(card: Account, amount: Kop, date: Date, toSavings: Boolean, before: CardState? = null) {
    val t = card.card
    val q = if (t == null || amount <= 0) null else CardCash.quote(t, amount, date)
    when {
        t == null -> Note("У карты нет условий льготы и снятия: долг растёт на сумму перевода, комиссии и процентов нет.", "info")
        t.cash == null -> Note("Условия снятия не заданы, перевод считается обычной покупкой по карте. Задайте их в условиях карты.", "info")
        q == null -> Sub("Введите сумму, и здесь появится, сколько это стоит: комиссия и проценты.", size = 13)
        else -> {
            val c = t.cash
            InfoBox {
                T("Это заём: сумма перевода деньги на жизнь не меняет.", 14, 700)
                val rows = ArrayList<Pair<String, String>>()
                rows += "Долг карты вырастет на" to money(q.amount + q.fee) + " ₽"
                rows += (if (c != null && c.feePctBp > 0) "Комиссия ${pctShort(c.feePctBp)}" + (if (c.feeMin > 0) ", не меньше ${money(c.feeMin)} ₽" else "") else "Комиссия") to money(q.fee) + " ₽"
                rows += (q.graceUntil?.let { "Без процентов до ${dayMonth(it)}" } ?: "Проценты ${pctShort(q.rateBp)}") to
                    (if (q.graceUntil != null) "0 ₽" else "≈ ${money(q.monthInterest)} ₽ в месяц")
                rows += "Обойдётся в первый месяц" to money(q.firstMonth) + " ₽"
                Kv(rows, total = true)
                Sub("Комиссия уменьшит деньги на жизнь части." + (if (q.graceUntil != null) " После срока проценты ${pctShort(q.rateBp)}." else "") + (if (toSavings) " Деньги пойдут на накопления: на жизнь их не прибавится." else ""), size = 12)
            }
            // Платя только минимум, снятие без льготы не уменьшится: проценты за месяц больше минимума (с учётом долга карты до перевода).
            if (q.graceUntil == null && t.minBelowCashInterest((before?.principal ?: 0L) + q.amount + q.fee,
                    (before?.groups?.filter { it.lost && it.cash }?.sumOf { it.principal } ?: 0L) + q.amount + q.fee, date))
                Note("Минимальный платёж меньше процентов: долг снятия не уменьшается.", "warn")
        }
    }
}

/** Ставка: 5990 → «59,9%». */
private fun pctShort(bp: Int): String = "${bp / 100}" + (if (bp % 100 == 0) "" else "," + (bp % 100).toString().padStart(2, '0').trimEnd('0')) + "%"

private fun titleOf(f: Flow) = if (CardLedger.isCard(f) || f.ref.startsWith(Recurring.REF) || f.ref.startsWith("loanclose:") || f.ref.startsWith("loanin:") || f.ref.startsWith("loanbuy:")) f.title else when (f.kind) {
    Flow.Kind.PREPAY -> "Досрочно в «${f.title.substringAfter(": ")}»"
    Flow.Kind.LOAN -> "Обязательный платёж «${f.title.substringAfter(": ")}»"
    Flow.Kind.GOAL -> "В цель «${f.title.removePrefix("Цель «").removeSuffix("»")}»"
    else -> f.title
}

@Composable
fun AccDrop(label: String, accs: List<Account>, sel: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val a = accs.firstOrNull { it.name == sel }
    Column(modifier) {
        Drop(label, if (a == null) "не выбран" else if (a.kind == Account.Kind.CARD) a.name else "${a.name} · ${money(a.balance)}") { open = !open }
        if (open) Column(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)) {
            accs.forEach { x -> Row(Modifier.fillMaxWidth().clickable { onPick(x.name); open = false }.padding(10.dp)) { T(x.name, 14, if (x.name == sel) 700 else 400) } }
        }
    }
}

/** «Погасить»: разовое досрочное погашение выбранного кредита. */
@Composable
private fun ColumnScope.PayoffBody(model: AppModel, now: Now, amount: Kop, text: String, onText: (String) -> Unit, date: Date, onDate: (Date) -> Unit,
                                   calOpen: Boolean, onCal: () -> Unit, onClose: () -> Unit) {
    val loans = model.profile.loans
    val lm = model.engine.loanMonths
    var loan by remember { mutableStateOf(0) }
    val own = now.accounts.filter { it.kind == Account.Kind.OWN }
    var from by remember { mutableStateOf(own.firstOrNull()?.name ?: "") }
    if (loans.isEmpty()) { Note("Кредитов нет. Добавить можно в «Целях» или в «Моих данных».", "info"); return }
    AmountInput(text, onText)
    Column {
        Lbl("Какой кредит"); Spacer(Modifier.height(6.dp))
        loans.forEachIndexed { i, l ->
            if (!l.openOn(date)) return@forEachIndexed
            val bal = lm.lastOrNull { it.ym < date.ym }?.balances?.get(i) ?: l.balance
            Li(52, divider = i < loans.lastIndex, onClick = { loan = i }) {
                Dot(if (loan == i) C.accent else C.line2)
                Column(Modifier.weight(1f)) { T(l.name, 15, if (loan == i) 700 else 400); Sub("остаток ${money(bal)} · ${l.rateBp / 100},${(l.rateBp % 100).toString().padStart(2, '0')}%") }
                if (loan == i) Ic("check", C.accent, 18)
            }
        }
    }
    AccDrop("Со счёта", own, from) { from = it }
    DateField(date, model.today, calOpen, onCal) { onDate(it); onCal() }
    Note("Досрочка уменьшит долг и проценты. Деньги на жизнь в этом месяце уменьшатся на эту сумму, если она не из резерва.", "info")
    Spacer(Modifier.weight(1f))
    Btn("Погасить ${if (amount > 0) money(amount) + " ₽" else ""}", amount > 0) { model.addPrepayOnce(loan, amount, date, from); onClose() }
}

// ---------- Запись и плановая строка ----------

/** Запись (макет OpRegular / OpDelete): правка суммы, даты, счёта, категории; удаление с подтверждением. */
@Composable
fun OpSheet(model: AppModel, op: Op, onClose: () -> Unit, refund0: Boolean = false, text0: String? = null) {
    var text by remember { mutableStateOf(text0 ?: amountText(op.amount)) }
    var date by remember { mutableStateOf(op.date) }
    var cal by remember { mutableStateOf(false) }
    var cat by remember { mutableStateOf(op.category) }
    var allCats by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(op.note) }
    var ask by remember { mutableStateOf(false) }
    var refunding by remember { mutableStateOf(refund0) }
    var rText by remember { mutableStateOf(if (refund0) amountText(Purchases.remaining(model.profile, op.id)) else "") }
    var rDate by remember { mutableStateOf(model.today) }
    var rCal by remember { mutableStateOf(false) }
    // Строки разбивки чека правятся вместе с суммой: сохранить можно, только когда они сходятся (задача №19).
    val lines = remember { mutableStateListOf<Pair<String, String>>().also { l -> op.split.forEach { l += it.category to amountText(it.amount) } } }
    val names = CategoryEdits.visible(model.profile).map { it.name }
    val buyOf = op.refundOf.takeIf { it.isNotEmpty() }?.let { id -> model.profile.ops.firstOrNull { it.id == id } }
    val now = model.now()
    val c = catOf(op.category, model.profile.cats)
    val left = Purchases.remaining(model.profile, op.id)
    val back = if (op.amount < 0) -op.amount - left else 0L
    Sheet(onClose) {
        if (refunding) {
            val buyPart = now.parts.firstOrNull { it.contains(op.date) }
            val amt = parseRub(rText.replace(" ", "")) ?: 0L
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { IBtn("back", 36, 16, onClick = { refunding = false }); H1("Возврат") }
            Sub("${op.note.ifBlank { op.category }} · ${dayMonth(op.date)} · можно вернуть до ${money(left)} ₽")
            AmountInput(rText, { rText = it }, C.green)
            DateField(rDate, model.today, rCal, { rCal = !rCal }, label = "Когда вернули", min = op.date) { rDate = it; rCal = false }
            if (amt > left) Note("Можно вернуть не больше ${money(left)} ₽", "warn")
            Note(if (buyPart != null) "Деньги вернутся в часть покупки, ${partLong(buyPart)}, а на счёт «${op.account}» придут в день возврата" else "Деньги вернутся в часть покупки", "info")
            Spacer(Modifier.weight(1f))
            Btn(if (amt > 0) "Вернуть ${money(amt)} ₽" else "Вернуть", amt in 1..left && rDate >= op.date) { model.addRefund(op.id, amt, rDate); onClose() }
            return@Sheet
        }
        if (allCats) { CatPicker(cat, { cat = it; allCats = false }) { allCats = false }; return@Sheet }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tint(c.color)), contentAlignment = Alignment.Center) { Ic(c.icon, c.color, 18) }
            Column { T(op.note.ifBlank { op.category }, 18, 700); Sub("${dayMonth(op.date)} · ${op.account}" + if (op.inBalance) " · уже в остатке" else if (op.date > model.today) " · ещё не списана" else "") }
        }
        if (op.refundOf.isNotEmpty()) Sub("Возврат по покупке «${model.profile.ops.firstOrNull { it.id == op.refundOf }?.let { it.note.ifBlank { it.category } } ?: ""}»")
        if (back > 0L) Sub("Возвращено ${money(back)} ₽ из ${money(-op.amount)} ₽")
        val amt = parseRub(text.replace(" ", "")) ?: 0L
        AmountInput(text, { text = it }, if (op.amount > 0) C.green else C.text, focus = false)
        if (op.split.isNotEmpty()) SplitLines(lines, names, amt)
        DateField(date, model.today, cal, { cal = !cal }, min = buyOf?.date) { date = it; cal = false }
        if (op.amount < 0 && op.category != "Перевод" && op.split.isEmpty()) CatGrid(cat, { cat = it }) { allCats = true }
        Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }) }
        if (left > 0L && op.account !in model.profile.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name } && op.category != "Перевод" && op.category != OpCat.NONE) {
            Row { Btn2("Вернуть деньги", "rotate") { rText = amountText(left); refunding = true } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Удалить", "trash", red = true) { ask = true }
            Btn2("Копировать") { model.addSpend(kotlin.math.abs(op.amount), op.account, op.category, op.note, model.today); onClose() }
        }
        val parts = lines.map { SplitLine(it.first, parseRub(it.second.replace(" ", "")) ?: 0L) }
        val splitOk = op.split.isEmpty() || Purchases.splitValid(amt, parts)
        val edited = op.copy(amount = if (op.amount < 0) -amt else amt, date = date, note = name,
            category = if (op.split.isNotEmpty()) parts.maxByOrNull { it.amount }?.category ?: op.category else cat.ifEmpty { op.category },
            split = if (op.split.isNotEmpty()) parts else emptyList())
        // Ошибку разбивки показывает сама разбивка; остальное (лишний возврат, покупка меньше возвратов) — здесь.
        val err = if (amt > 0 && splitOk) Purchases.editError(model.profile, edited) else null
        if (err != null) Note(err, "warn")
        Btn("Сохранить", amt > 0 && splitOk && err == null) { model.updateOp(edited); onClose() }
    }
    if (ask) Dialog({ ask = false }) {
        T("Удалить «${op.note.ifBlank { op.category }}»?", 18, 700)
        Sub("${dayMonth(op.date)} · ${money(kotlin.math.abs(op.amount))} ₽ · ${op.account}", size = 14)
        if (op.pair.isNotEmpty()) Sub("Удалится весь перевод: обе записи и комиссия", size = 14)
        Row { Btn2("Удалить", red = true, bg = C.raised2) { model.deleteOp(op.id); ask = false; onClose() } }
        Row(Modifier.fillMaxWidth().height(44.dp).clickable { ask = false }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Отмена", 15, 600) }
    }
}

/**
 * Плановая строка: платёж, подработка (макеты OpRegular, OpDelete). Сумму можно поменять только в этом месяце
 * или во всех следующих; удалить — только эту дату или эту и все следующие.
 */
@Composable
fun FlowSheet(model: AppModel, f: Flow, onClose: () -> Unit, onSalary: (Flow) -> Unit) {
    val p = model.profile
    val bill = p.bills.firstOrNull { f.ref == "bill:${it.id}" }
    val side = p.side.firstOrNull { f.ref == "side:${it.id}" }
    val cat = flowCat(f)
    var text by remember { mutableStateOf(amountText(f.amount)) }
    var scope by remember { mutableStateOf(0) }
    var ask by remember { mutableStateOf(false) }
    // Доход исполнен записанным («да, это он»): сумма и дата из факта; вернуть можно одним нажатием.
    val executed = model.engine.executed(f)
    Sheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tint(cat.color)), contentAlignment = Alignment.Center) { Ic(cat.icon, cat.color, 18) }
            Column(Modifier.weight(1f)) {
                T(f.title, 18, 700)
                Sub(when {
                    bill != null -> "каждый месяц ${bill.day}-го · ${bill.category}"
                    side != null -> "каждый месяц ${side.day}-го · доход" + if (side.rateBp > 0) " · налог ${side.rateBp / 100}%" else ""
                    f.ref.startsWith("loanin:") || f.ref.startsWith("loanbuy:") -> "новый кредит"
                    f.kind == Flow.Kind.INCOME -> "по расчёту из данных о работе"
                    else -> "по плану"
                })
            }
        }
        if (executed) {
            Note("Пришло по факту: сумма и дата взяты из записанного дохода.", "info")
            Row { Btn2("Вернуть как по плану", "back") { model.revertPlanned(f); onClose() } }
        }
        if (bill == null && side == null) {
            when {
                f.ref.startsWith("salary:") || f.ref.startsWith("advance:") || f.ref.startsWith("vacation:") || f.ref.startsWith("bonus:") -> {
                    Note("Сумма считается по окладу, премиям, надбавкам и НДФЛ. Если пришло другое, запишите доход с этой выплатой, и расчёт подстроится.", "info")
                    Row { Btn2("Как посчитано", "info") { onSalary(f) } }
                }
                CardLedger.isCard(f) -> Note("Платёж по условиям кредитки. Условия и строки банка: «Цели» → кредитная карта. Если платёж не прошёл, ответьте на вопрос при сверке.", "info")
                f.ref.startsWith("loanin:") -> Note("Деньги нового кредита придут в день получения. Сумма и дата заданы в кредите: «Цели» → кредит.", "info")
                f.ref.startsWith("loanbuy:") -> Note("Покупка на деньги нового кредита в тот же день: деньги на жизнь не меняются. Сумма и категория заданы в кредите.", "info")
                f.ref.startsWith("loanclose:") -> Note("Кредит закрыт этой датой: гасится весь долг на неё. Вернуть кредит можно из архива в «Моих данных».", "info")
                f.kind == Flow.Kind.PREPAY || f.kind == Flow.Kind.LOAN -> Note("Сумма из графика погашения. Поменять досрочку можно в «Целях» → «Кредиты».", "info")
                f.kind == Flow.Kind.GOAL -> Note("Взнос в цель. Поменять сумму и срок можно в «Целях».", "info")
                else -> Note("Налог считается сам по сумме подработки.", "info")
            }
            Btn("Закрыть") { onClose() }
            return@Sheet
        }
        AmountInput(text, { text = it }, if (side != null) C.green else C.text, focus = false)
        Column { Lbl("Что поменять"); Spacer(Modifier.height(6.dp)); Seg(listOf("Только эту", "Эту и дальше"), scope) { scope = it } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Удалить", "trash", red = true) { ask = true } }
        val amt = parseRub(text.replace(" ", "")) ?: 0L
        Btn("Сохранить", amt > 0) {
            val ym = f.planDate.ym
            if (executed) model.revertPlanned(f)
            when {
                scope == 0 && bill != null -> model.setOverride("bill:${bill.id}@$ym", amt)
                scope == 0 && side != null -> model.setOverride("side:${side.id}@$ym", amt)
                bill != null -> { model.updateBill(bill.copy(until = ym.prev())); model.addBill(bill.copy(id = model.newKey("b"), amount = amt, from = ym, until = bill.until)) }
                side != null -> { model.updateSide(side.copy(until = ym.prev())); model.addSide(side.copy(id = model.newKey("s"), amount = amt, from = ym, until = side.until)) }
            }
            onClose()
        }
    }
    if (ask) Dialog({ ask = false }) {
        T("Удалить «${f.title}»?", 18, 700)
        Sub("Это повторяющийся ${if (side != null) "доход" else "платёж"}, каждый месяц ${f.date.d}-го.", size = 14)
        val ym = f.planDate.ym
        Row { Btn2("Только ${dayMonth(f.date)}", bg = C.raised2) {
            if (executed) model.revertPlanned(f)
            if (bill != null) model.setOverride("bill:${bill.id}@$ym", 0) else if (side != null) model.setOverride("side:${side.id}@$ym", 0); ask = false; onClose() } }
        Row { Btn2("${dayMonth(f.date)} и все следующие", red = true, bg = C.raised2) {
            if (bill != null) model.updateBill(bill.copy(until = ym.prev())) else if (side != null) model.updateSide(side.copy(until = ym.prev())); ask = false; onClose() } }
        Row(Modifier.fillMaxWidth().height(44.dp).clickable { ask = false }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Отмена", 15, 600) }
    }
}

// ---------- Счета ----------

/** «На счетах» (макет MainAccounts). */
@Composable
fun AccountsSheet(model: AppModel, now: Now, onClose: () -> Unit, onReconcile: () -> Unit, onTransfer: () -> Unit, onAdd: (String) -> Unit) {
    Sheet(onClose, gap = 8) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            H1("На счетах", Modifier.weight(1f))
            Row(Modifier.clickable(onClick = onClose), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { Sub("свернуть"); Ic("chevd", C.muted, 14) }
        }
        Well(gap = 4) {
            Row(verticalAlignment = Alignment.CenterVertically) { T("Можно расплатиться сейчас", 15, modifier = Modifier.weight(1f)); T(money(now.canPayNow), 18, 700) }
            Sub("свои деньги ${money(now.ownMoney)}" + (if (now.freeCredit > 0) " + свободный лимит кредитки ${money(now.freeCredit)}" else "") + ". Накопления сюда не входят.")
        }
        fun sub(a: Account) = Reconcile.lastDate(model.profile, a.name).let { r -> if (r == null) "не сверялось" else "сверено ${relDay(r, now.today)}" }
        val groups = listOf(
            Triple("СВОИ ДЕНЬГИ · ${money(now.ownMoney)}", now.accounts.filter { it.kind == Account.Kind.OWN }, C.text),
            Triple("НАКОПЛЕНИЯ · ${money(now.savings)}", now.accounts.filter { it.kind == Account.Kind.SAVINGS }, C.violet),
            Triple("КРЕДИТНЫЕ КАРТЫ", now.accounts.filter { it.kind == Account.Kind.CARD }, C.text),
        )
        groups.filter { it.second.isNotEmpty() }.forEach { (label, list, col) ->
            Lbl(label)
            Column {
                list.forEachIndexed { k, a ->
                    val (ic, c) = accIcon(a)
                    Li(divider = k < list.lastIndex) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(ic, c, 18) }
                        Column(Modifier.weight(1f)) {
                            T(a.name, 15, 600)
                            Sub(if (a.kind == Account.Kind.CARD) "долг ${money(-a.balance)} · свободно ${money(a.freeCredit)} из ${money(a.limit)}" else if (a.kind == Account.Kind.SAVINGS) "накопления" else sub(a))
                        }
                        T(money(if (a.kind == Account.Kind.CARD) a.freeCredit else a.balance), 15, 700, col)
                        PlusBtn { onAdd(a.name) }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Сверить остатки", "check", onClick = onReconcile)
            Btn2("Перевод", "swap", onClick = onTransfer)
        }
    }
}
