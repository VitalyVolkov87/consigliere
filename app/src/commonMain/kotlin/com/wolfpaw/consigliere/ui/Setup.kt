package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

/** Поле ввода с подписью. [number] — цифровая клавиатура. */
@Composable
fun Field(label: String, value: String, number: Boolean = true, suffix: String = "", modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Column(modifier) {
        Muted(label, 13)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.bg).padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value, onChange, Modifier.weight(1f), singleLine = true, cursorBrush = SolidColor(C.accent),
                textStyle = TextStyle(color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default)
            if (suffix.isNotEmpty()) Text(suffix, color = C.muted, fontSize = 14.sp)
        }
    }
}

private fun pctBp(s: String): Int = ((parseRub(s) ?: 0L)).toInt()      // «16» → 1600 bp, «27,9» → 2790 bp
private fun day(s: String, def: Int) = s.trim().toIntOrNull()?.coerceIn(1, 31) ?: def

/** «23.11.2026» или «23.11» (ближайшая такая дата не раньше [today] минус год). */
internal fun parseDay(s: String, today: Date): Date? {
    val p = s.trim().split('.', '/', '-').filter { it.isNotEmpty() }
    if (p.size !in 2..3) return null
    val d = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
    val y = p.getOrNull(2)?.toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: today.y
    if (d !in 1..Date.daysIn(y, m)) return null
    return Date(y, m, d)
}
private fun dayText(d: Date) = "${d.d.toString().padStart(2, '0')}.${d.m.toString().padStart(2, '0')}.${d.y}"

private class Row3(var name: String = "", var a: String = "", var b: String = "", var c: String = "", var extra: String = "")

/** 1600 bp → «16», 2790 → «27,9». */
private fun bpText(bp: Int): String = if (bp == 0) "" else if (bp % 100 == 0) "${bp / 100}" else "${bp / 100}," + (bp % 100).toString().padStart(2, '0').trimEnd('0')
/** Копейки → «12345» или «12345,5». */
private fun rubText(k: Kop): String = if (k == 0L) "" else if (k % 100 == 0L) "${k / 100}" else "${k / 100}," + (k % 100).toString().padStart(2, '0').trimEnd('0')

/**
 * Первый запуск со своими данными. Разделы: Доходы · Платежи · Долги · Счета.
 * С [edit] — правка своих данных: те же разделы, кроме «Счетов» (остатки правятся сверкой);
 * записанные операции, цели и счета сохраняются.
 */
@Composable
fun SetupScreen(today: Date, edit: Profile? = null, onCancel: () -> Unit, onDone: (Profile) -> Unit) {
    var step by remember { mutableStateOf(0) }
    val sections = if (edit != null) listOf("Доходы", "Платежи", "Долги") else listOf("Доходы", "Платежи", "Долги", "Счета")
    val last = sections.lastIndex
    val job0 = edit?.jobs?.firstOrNull()
    val t0 = job0?.termsAt(today)
    val side0 = edit?.side?.firstOrNull()
    // Работа
    var salary by remember { mutableStateOf(t0?.let { rubText(it.salary) } ?: "") }
    var bonus by remember { mutableStateOf(t0?.bonuses?.firstOrNull()?.let { bpText(it.bp) } ?: "") }
    var district by remember { mutableStateOf(t0?.let { bpText(it.districtBp) } ?: "") }
    var north by remember { mutableStateOf(t0?.let { bpText(it.northBp) } ?: "") }
    var advDay by remember { mutableStateOf((t0?.advanceDay ?: 25).toString()) }
    var salDay by remember { mutableStateOf((t0?.salaryDay ?: 10).toString()) }
    val vac0 = job0?.vacations?.lastOrNull()
    var vacStart by remember { mutableStateOf(vac0?.let { dayText(it.start) } ?: "") }
    var vacEnd by remember { mutableStateOf(vac0?.let { dayText(it.end) } ?: "") }
    var earn12 by remember { mutableStateOf(job0?.earnings12?.let { rubText(it) } ?: "") }
    var sideAmt by remember { mutableStateOf(side0?.let { rubText(it.amount) } ?: "") }
    var sideDay by remember { mutableStateOf(side0?.day?.toString() ?: "") }
    var sideRate by remember { mutableStateOf(side0?.rateBp ?: 400) }
    // Платежи, кредиты, счета — списки строк
    val bills = remember {
        if (edit != null) (edit.bills.map { Row3(it.name, rubText(it.amount), it.day.toString(), extra = it.category) } + Row3()).toMutableStateList()
        else mutableStateListOf(Row3(), Row3(), Row3())
    }
    val loans = remember {
        if (edit != null) (edit.loans.map { Row3(it.name, rubText(it.balance), bpText(it.rateBp), rubText(it.payment)) } + Row3()).toMutableStateList()
        else mutableStateListOf(Row3(), Row3())
    }
    var prepay by remember { mutableStateOf(edit?.let { rubText(it.prepay) } ?: "") }
    var card by remember { mutableStateOf("") }
    var cash by remember { mutableStateOf("") }
    var savings by remember { mutableStateOf("") }
    var creditDebt by remember { mutableStateOf("") }
    var creditLimit by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }   // перерисовать после правки строки списка

    Column(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sections.forEachIndexed { i, s ->
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i <= step) C.accent else C.line))
                    Text(s, color = if (i == step) C.text else C.muted, fontSize = 11.sp, fontWeight = if (i == step) FontWeight.ExtraBold else FontWeight.Normal)
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            key(tick) {}
            when (step) {
                0 -> {
                    Title("Основная работа", if (edit != null) "Новые условия начнут действовать с ${monthTitle(today.ym).lowercase()}; прошлые месяцы считаются по старым." else "Как в расчётном листке. Если работы по найму нет — оставьте оклад пустым.")
                    Field("Оклад в месяц, до налога", salary, suffix = "₽") { salary = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Ежемесячная премия", bonus, suffix = "%", modifier = Modifier.weight(1f)) { bonus = it }
                        Field("Северная надбавка", north, suffix = "%", modifier = Modifier.weight(1f)) { north = it }
                    }
                    Muted("Районный коэффициент")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("" to "нет", "15" to "1,15", "20" to "1,2", "30" to "1,3", "50" to "1,5", "70" to "1,7").forEach { (v, t) ->
                            Chip(t, district == v, Modifier.weight(1f)) { district = v }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Аванс, число", advDay, modifier = Modifier.weight(1f)) { advDay = it }
                        Field("Зарплата, число след. месяца", salDay, modifier = Modifier.weight(1f)) { salDay = it }
                    }
                    Muted("Выплата в выходной придёт в рабочий день до него. НДФЛ — с аванса и с зарплаты, двумя базами, как в бухгалтерии.", 12)
                    Title("Отпуск", "Если он уже запланирован. Отпускные придут за 3 дня до начала, зарплата месяца станет меньше.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("С (дд.мм.гггг)", vacStart, modifier = Modifier.weight(1f)) { vacStart = it }
                        Field("По", vacEnd, modifier = Modifier.weight(1f)) { vacEnd = it }
                    }
                    Field("Заработок за 12 месяцев до отпуска", earn12, suffix = "₽") { earn12 = it }
                    Muted("Из справки или расчётных листков. Если пусто — посчитаю как 12 месяцев по нынешнему окладу с премией и надбавками.", 12)
                    Title("Подработка", "Самозанятость. Если нет — оставьте пустым.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Сумма в месяц", sideAmt, suffix = "₽", modifier = Modifier.weight(1f)) { sideAmt = it }
                        Field("Число", sideDay, modifier = Modifier.weight(1f)) { sideDay = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Физлица · 4%", sideRate == 400, Modifier.weight(1f)) { sideRate = 400 }
                        Chip("Компании · 6%", sideRate == 600, Modifier.weight(1f)) { sideRate = 600 }
                    }
                }
                1 -> {
                    Title("Обязательные платежи", "Каждый месяц: коммуналка, связь, интернет, подписки. Кредиты — на следующем шаге." + if (edit != null) " Чтобы убрать платёж, сотрите сумму." else "")
                    bills.forEachIndexed { i, r ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Field("Название", r.name, number = false, modifier = Modifier.weight(1.4f)) { r.name = it; tick++ }
                            Field("Сумма", r.a, suffix = "₽", modifier = Modifier.weight(1f)) { r.a = it; tick++ }
                            Field("Число", r.b, modifier = Modifier.weight(0.6f)) { r.b = it; tick++ }
                        }
                    }
                    AddLine("Ещё платёж") { bills += Row3() }
                }
                2 -> {
                    Title("Кредиты", "Остаток долга, ставка и платёж — из приложения банка. Кредитную карту тоже сюда — с минимальным платежом. Порядок — какой гасить первым.")
                    loans.forEachIndexed { i, r ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Field("Название", r.name, number = false) { r.name = it; tick++ }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Field("Остаток", r.a, suffix = "₽", modifier = Modifier.weight(1.2f)) { r.a = it; tick++ }
                                Field("Ставка", r.b, suffix = "%", modifier = Modifier.weight(0.8f)) { r.b = it; tick++ }
                                Field("Платёж", r.c, suffix = "₽", modifier = Modifier.weight(1f)) { r.c = it; tick++ }
                            }
                        }
                    }
                    AddLine("Ещё кредит") { loans += Row3() }
                    Field("Досрочно в месяц, сверх платежей", prepay, suffix = "₽") { prepay = it }
                }
                else -> {
                    Title("Сколько денег сейчас", "На сегодня, ${dayMonth(today)}. Кредитную карту — долг и лимит.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Карта", card, suffix = "₽", modifier = Modifier.weight(1f)) { card = it }
                        Field("Наличные", cash, suffix = "₽", modifier = Modifier.weight(1f)) { cash = it }
                    }
                    Field("Накопления (вклад, накопительный)", savings, suffix = "₽") { savings = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Кредитка: долг" + if (loans.any { (parseRub(it.a) ?: 0) > 0 && it.name.lowercase().let { n -> "кредитк" in n || "карт" in n } }) " (из кредитов)" else "", creditDebt, suffix = "₽", modifier = Modifier.weight(1f)) { creditDebt = it }
                        Field("Кредитка: лимит", creditLimit, suffix = "₽", modifier = Modifier.weight(1f)) { creditLimit = it }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Muted(if (edit != null) "✓ Записанные траты, цели и счета не меняются" else "✓ Можно прерваться: всё правится потом в «Моих данных»", 12)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(16.dp)).background(C.raised).clickable { if (step == 0) onCancel() else step-- }, contentAlignment = Alignment.Center) {
                    Text(if (step == 0) "Отмена" else "Назад", color = C.text, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.weight(2f)) {
                    BigButton(if (step < last) "Дальше" else if (edit != null) "Сохранить" else "Готово") {
                        if (step < last) { step++; return@BigButton }
                        val ym = today.ym
                        val jobs = (parseRub(salary) ?: 0).takeIf { it > 0 }?.let { s ->
                            val terms = JobTerms(
                                from = ym.first, salary = s, bonuses = pctBp(bonus).takeIf { it > 0 }?.let { listOf(Bonus("Ежемесячная", it)) } ?: emptyList(),
                                districtBp = pctBp(district), northBp = pctBp(north), advanceDay = day(advDay, 25), salaryDay = day(salDay, 10),
                            )
                            val vs = parseDay(vacStart, today); val ve = parseDay(vacEnd, today)
                            val vac = if (vs != null && ve != null && ve >= vs) Vacation(vs, ve) else null
                            val gross = Payroll(ProductionCalendar.russia(), terms).month(ym).gross
                            val e12 = (parseRub(earn12) ?: 0).takeIf { it > 0 } ?: (gross * 12)
                            val keepVac = job0?.vacations?.dropLast(1) ?: emptyList()
                            if (job0 == null) listOf(Job("job1", "Основная работа", listOf(terms), listOfNotNull(vac), e12))
                            else {
                                val same = t0 != null && t0.salary == terms.salary && t0.districtBp == terms.districtBp && t0.northBp == terms.northBp &&
                                    t0.advanceDay == terms.advanceDay && t0.salaryDay == terms.salaryDay && (t0.bonuses.firstOrNull()?.bp ?: 0) == (terms.bonuses.firstOrNull()?.bp ?: 0)
                                val older = job0.terms.filter { it.from < ym.first }
                                listOf(job0.copy(terms = if (same) job0.terms else older + terms, vacations = keepVac + listOfNotNull(vac), earnings12 = e12)) + (edit?.jobs?.drop(1) ?: emptyList())
                            }
                        } ?: emptyList()
                        val side = (parseRub(sideAmt) ?: 0).takeIf { it > 0 }?.let { listOf(SideIncome(side0?.id ?: "side1", side0?.name ?: "Подработка", it, day(sideDay, 27), sideRate)) + (edit?.side?.drop(1) ?: emptyList()) } ?: emptyList()
                        val billList = bills.filter { (parseRub(it.a) ?: 0) > 0 }.mapIndexed { i, r -> Bill("b$i", r.name.ifBlank { "Платёж ${i + 1}" }, parseRub(r.a)!!, day(r.b, 10), r.extra.ifBlank { "Дом" }) }
                        val loanList = loans.filter { (parseRub(it.a) ?: 0) > 0 }.mapIndexed { i, r -> Loan(r.name.ifBlank { "Кредит ${i + 1}" }, parseRub(r.a)!!, pctBp(r.b), parseRub(r.c) ?: 0) }
                        if (edit != null) {
                            onDone(edit.copy(jobs = jobs, side = side, bills = billList, loans = loanList, prepay = parseRub(prepay) ?: 0))
                            return@BigButton
                        }
                        val accounts = buildList {
                            add(Account("Карта", Account.Kind.OWN, parseRub(card) ?: 0))
                            add(Account("Наличные", Account.Kind.OWN, parseRub(cash) ?: 0))
                            (parseRub(savings) ?: 0).takeIf { it > 0 }?.let { add(Account("Накопления", Account.Kind.SAVINGS, it)) }
                            (parseRub(creditLimit) ?: 0).takeIf { it > 0 }?.let { lim ->
                                // Если кредитка есть и в кредитах — счёт связан с ней по названию, долг — оттуда.
                                val linked = loanList.firstOrNull { l -> l.name.lowercase().let { "кредитк" in it || "карт" in it } }
                                add(Account(linked?.name ?: "Кредитка", Account.Kind.CARD, -(linked?.balance ?: parseRub(creditDebt) ?: 0), lim))
                            }
                        }
                        onDone(Profile(
                            demo = false, startMonth = ym, reserveStart = (parseRub(card) ?: 0) + (parseRub(cash) ?: 0), planFrom = today,
                            jobs = jobs, side = side, bills = billList,
                            loans = loanList,
                            prepay = parseRub(prepay) ?: 0, accounts = accounts, balancesAt = today,
                        ))
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(t: String, sub: String) {
    Column {
        Text(t, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Muted(sub, 14)
    }
}

@Composable
private fun AddLine(t: String, onClick: () -> Unit) {
    Text("+ $t", color = C.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.clickable { onClick() }.padding(vertical = 6.dp))
}
