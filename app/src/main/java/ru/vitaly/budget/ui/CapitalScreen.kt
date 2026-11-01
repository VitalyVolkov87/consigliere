package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Rates
import ru.vitaly.budget.engine.CapPoint
import ru.vitaly.budget.engine.CapitalOut
import ru.vitaly.budget.engine.Result
import kotlin.math.roundToLong

@Composable
fun CapitalScreen(vm: AppVM, s: AppState, r: Result, c: CapitalOut) {
    var years by remember { mutableIntStateOf(1) }
    val yrs = listOf(5, 10, 20)[years]
    val pts = c.points.take(yrs * 12 + 1)
    val now = c.points.first()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("1 · Долги", "2 · Подушка", "3 · Инвестиции").forEachIndexed { i, t ->
                        val on = i == c.phase; val done = i < c.phase
                        Text((if (done) "✓ " else "") + t, fontSize = 13.sp, textAlign = TextAlign.Center,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (on) C.live else if (done) C.live.copy(alpha = .18f) else MaterialTheme.colorScheme.outlineVariant)
                                .padding(vertical = 7.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val fin = r.strategyFinish.values.filterNotNull().maxOrNull()
                Muted(when (c.phase) {
                    0 -> "Сейчас главное — закрыть дорогие кредиты${fin?.let { " (план — ${monthName(it).lowercase()})" } ?: ""}. После этого платежи и досрочка " +
                        "(${money(c.savePerMonthAfterDebts)} ₽/мес) ${if (s.capital.afterDebts) "автоматически пойдут в накопления" else "освободятся — включи «направлять в накопления» ниже"}."
                    1 -> "Долги под досрочку закрыты. Копим подушку: ${money(c.cushionTarget)} ₽ — ${s.capital.cushionMonths} месяцев расходов."
                    else -> "Подушка есть. Всё, что откладываешь сверх неё, работает на доход."
                })
            }
        }
        item {
            Card {
                Row {
                    Column(Modifier.weight(1f)) { Muted("Накопления сейчас"); Big(rub(c.startCapital), 24) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Muted("Чистый капитал"); Big(rub(now.net.roundToLong()), 20, if (now.net < 0) C.pay else C.live)
                    }
                }
                Muted("Чистый капитал = накопления + деньги в бюджете − все долги. Цель пути — увести его из минуса и растить.")
            }
        }
        item {
            Card {
                Segmented(listOf("5 лет", "10 лет", "20 лет"), years) { years = it }
                CapitalChart(pts)
                Row(Modifier.fillMaxWidth()) {
                    for (k in 0..4) {
                        val p = pts[(pts.size - 1) * k / 4]
                        Text(p.ym.year.toString(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            textAlign = when (k) { 0 -> TextAlign.Start; 4 -> TextAlign.End; else -> TextAlign.Center })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Legend(listOf(Triple(C.pay, "Долги", now.debt.roundToLong()), Triple(C.live, "Накопления", now.capital.roundToLong()),
                    Triple(MaterialTheme.colorScheme.onSurface, "Чистый капитал", now.net.roundToLong())))
                val end = pts.last()
                Spacer(Modifier.height(6.dp))
                KV("Через $yrs лет накоплено", rub(end.capital.roundToLong()), bold = true, vColor = C.live)
                KV("из них внесено", rub(end.contributed.roundToLong()))
                KV("доход от процентов", rub((end.capital - end.contributed).roundToLong()))
                KV("пассивный доход тогда", "${money((end.capital * c.returnPct / 1200).roundToLong())} ₽/мес")
            }
        }
        item { Section("Вехи") }
        item {
            Card {
                c.milestones.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(m.emoji, fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.title, fontWeight = FontWeight.SemiBold)
                            if (m.sub.isNotEmpty()) Muted(m.sub)
                        }
                        Text(if (m.done) "✓" else m.ym?.let { monthShort(it) } ?: "> 25 лет", fontWeight = FontWeight.SemiBold,
                            color = if (m.done) C.live else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        item { Section("Отложено на цели", "+ цель", onRight = { vm.go(Route.FundR(null)) }) }
        item {
            Card {
                if (s.funds.isEmpty()) Muted("Подушка, отпуск, ремонт, машина… Деньги остаются на твоей карте или копилке, но в «на жизнь» больше не входят. Можно откладывать каждый месяц до нужной суммы.")
                s.funds.forEach { f ->
                    val now = r.fundNow[f.id] ?: 0L
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${f.emoji} ${f.name}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(rub(now) + if (f.target > 0) " из ${money(f.target)}" else "", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.FundR(f.id)) }
                        }
                        if (f.target > 0) ProgressBar(now.toFloat() / f.target, C.tiles[4], height = 6.dp)
                        Muted(listOfNotNull(if (f.monthly > 0) "+${money(f.monthly)} ₽ каждый месяц" else null,
                            if (f.target > 0) (r.fundDone[f.id]?.let { if (now >= f.target) "собрано" else "наберётся к ${monthName(it).lowercase()}" } ?: "при текущем темпе не наберётся") else null,
                            s.acc(f.accountId)?.name).joinToString(" · "))
                    }
                }
            }
        }
        val sav = s.accounts.filter { !it.inBudget }
        val snap = s.snapshots.maxByOrNull { it.date }
        item { Section("Накопительные счета", "+ счёт", onRight = { vm.go(Route.AccountR(null)) }) }
        item {
            Card {
                if (sav.isEmpty()) Muted("Пока нет. Добавь вклад, накопительный или брокерский счёт — или отметь существующий счёт как «не участвует в бюджете».")
                sav.forEach { a ->
                    val bal = snap?.balances?.get(a.id) ?: 0L
                    val rubV = (bal * s.rate(a.currency)).roundToLong()
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(C.tiles[a.color % C.tiles.size], 12.dp); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontWeight = FontWeight.SemiBold)
                            Muted(buildString {
                                if (a.ratePct > 0) append("${pct(a.ratePct)}% · +${money((rubV * a.ratePct / 1200).roundToLong())} ₽/мес")
                                if (a.currency != "RUB") { if (isNotEmpty()) append(" · "); append("${money(bal)} ${Rates.sign(a.currency)}") }
                            })
                        }
                        Text(rub(rubV), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.AccountR(a.id)) }
                    }
                }
            }
        }
        item { Section("Как пополняются накопления") }
        item {
            Card {
                FieldRow("Откладывать каждый месяц, ₽") {
                    MoneyField(s.capital.monthly, { v -> vm.update { it.copy(capital = it.capital.copy(monthly = v ?: 0)) } })
                }
                var fromT by remember { mutableStateOf(s.capital.from?.let { fmtMy(it) } ?: "") }
                FieldRow("начиная с (мм.гггг)") {
                    TextFieldY(fromT, { t -> fromT = t; vm.update { it.copy(capital = it.capital.copy(from = parseMy(t)?.toString())) } }, Modifier.width(100.dp), "сразу", TextAlign.End)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("После закрытия кредитов — в накопления")
                        Muted("${money(c.savePerMonthAfterDebts)} ₽/мес: досрочка + бывшие платежи «снежного кома»")
                    }
                    Switch(s.capital.afterDebts, { v -> vm.update { it.copy(capital = it.capital.copy(afterDebts = v)) } })
                }
                FieldRow("Доходность для прогноза, % годовых") {
                    NumField(s.capital.returnPct, { v -> vm.update { it.copy(capital = it.capital.copy(returnPct = v)) } })
                }
                FieldRow("Подушка, месяцев расходов") {
                    NumField(s.capital.cushionMonths.toDouble(), { v -> vm.update { it.copy(capital = it.capital.copy(cushionMonths = v.toInt().coerceIn(1, 36))) } }, 60.dp)
                }
                Muted("Расходы в месяц (на жизнь + обязательные, без кредитов): ~${money(c.monthlyExpense)} ₽. " +
                    "Взнос в накопления — строка «🌱 В накопления» 26-го числа; он уменьшает сумму «на жизнь» в бюджете. " +
                    "Прогноз без учёта инфляции и налога на проценты.")
            }
        }
    }
}

@Composable
fun CapitalChart(pts: List<CapPoint>) {
    val ink = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        if (pts.size < 2) return@Canvas
        val maxY = pts.maxOf { maxOf(it.debt, it.capital, it.net) }.coerceAtLeast(1.0)
        val minY = pts.minOf { minOf(0.0, it.net) }
        val step = size.width / (pts.size - 1)
        fun y(v: Double) = (size.height * (1 - (v - minY) / (maxY - minY))).toFloat()
        fun area(vals: List<Double>, color: Color) {
            val p = Path(); p.moveTo(0f, y(0.0))
            vals.forEachIndexed { i, v -> p.lineTo(i * step, y(v)) }
            p.lineTo((vals.size - 1) * step, y(0.0)); p.close()
            drawPath(p, color.copy(alpha = 0.22f))
            val l = Path(); vals.forEachIndexed { i, v -> if (i == 0) l.moveTo(0f, y(v)) else l.lineTo(i * step, y(v)) }
            drawPath(l, color, style = Stroke(2.dp.toPx()))
        }
        drawLine(grid, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
        area(pts.map { it.debt }, C.pay)
        area(pts.map { it.capital }, C.live)
        val n = Path(); pts.forEachIndexed { i, p -> if (i == 0) n.moveTo(0f, y(p.net)) else n.lineTo(i * step, y(p.net)) }
        drawPath(n, ink, style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))))
        val cross = pts.indexOfFirst { it.net >= 0 }
        if (cross > 0) drawCircle(ink, 5.dp.toPx(), Offset(cross * step, y(0.0)))
    }
}

fun pct(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale("ru"), "%.2f", v).trimEnd('0').trimEnd(',')

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FundEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.funds.firstOrNull { it.id == id }
    var f by remember { mutableStateOf(orig ?: ru.vitaly.budget.data.Fund(ru.vitaly.budget.data.newId(), "Подушка", "🛟", accountId = s.accounts.firstOrNull { it.inBudget && it.kind == ru.vitaly.budget.data.AccountKind.SAVINGS }?.id ?: s.accounts.firstOrNull()?.id ?: "")) }
    var fromT by remember { mutableStateOf(f.from?.let { fmtMy(it) } ?: "") }
    var initial by remember { mutableStateOf<Long?>(null) }
    var opAmount by remember { mutableStateOf<Long?>(null) }
    fun save(x: ru.vitaly.budget.data.Fund) = vm.update { st -> st.copy(funds = if (st.funds.any { it.id == x.id }) st.funds.map { if (it.id == x.id) x else it } else st.funds + x) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextFieldY(f.emoji, { f = f.copy(emoji = it.take(2)) }, Modifier.width(52.dp), align = TextAlign.Center)
                Spacer(Modifier.width(8.dp))
                TextFieldY(f.name, { f = f.copy(name = it) }, Modifier.weight(1f), placeholder = "На что")
            }
            FieldRow("Цель, ₽ (0 — без цели)") { MoneyField(f.target, { f = f.copy(target = it ?: 0) }, width = 130.dp) }
            FieldRow("Откладывать в месяц (26-го)") { MoneyField(f.monthly, { f = f.copy(monthly = it ?: 0) }, width = 130.dp) }
            FieldRow("начиная с (мм.гггг)") { TextFieldY(fromT, { t -> fromT = t; f = f.copy(from = parseMy(t)?.toString()) }, Modifier.width(100.dp), "сразу", TextAlign.Center) }
            if (orig == null) FieldRow("Уже отложено сейчас") { MoneyField(initial, { initial = it }, width = 130.dp) }
            Muted("Где лежат", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == f.accountId) { f = f.copy(accountId = a.id) } } }
            Muted("Деньги физически остаются на этом счёте, но приложение больше не считает их своими «на жизнь». Ежемесячный взнос идёт строкой «Отложить» 26-го и уменьшает «на жизнь».")
        }
        if (orig != null) {
            val now = r.fundNow[orig.id] ?: 0L
            Card {
                KV("Отложено сейчас", rub(now), bold = true)
                r.fundDone[orig.id]?.let { if (orig.target > 0) KV(if (now >= orig.target) "Цель собрана" else "Наберётся", monthName(it)) }
                FieldRow("Сумма") { MoneyField(opAmount, { opAmount = it }, width = 130.dp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("+ Отложить", Modifier.weight(1f)) { opAmount?.let { a -> save(f.copy(ops = f.ops + ru.vitaly.budget.data.FundOp(r.today.toString(), a))); f = f.copy(ops = f.ops + ru.vitaly.budget.data.FundOp(r.today.toString(), a)); opAmount = null } }
                    SecondaryButton("− Взять", Modifier.weight(1f)) { opAmount?.let { a -> save(f.copy(ops = f.ops + ru.vitaly.budget.data.FundOp(r.today.toString(), -a))); f = f.copy(ops = f.ops + ru.vitaly.budget.data.FundOp(r.today.toString(), -a)); opAmount = null } }
                }
                Muted("«Взять» возвращает деньги в «на жизнь» (например, потратил подушку на ремонт машины).")
                f.ops.sortedByDescending { it.date }.forEach { o ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(fmtDmy(o.date), modifier = Modifier.weight(1f))
                        Text((if (o.amount > 0) "+" else "") + money(o.amount), fontWeight = FontWeight.SemiBold, color = if (o.amount > 0) C.live else C.pay)
                        Spacer(Modifier.width(6.dp)); Pill("✕", C.res) { val x = f.copy(ops = f.ops - o); f = x; save(x) }
                    }
                }
            }
        }
        PrimaryButton("Сохранить") {
            var x = f.copy(name = f.name.ifBlank { "Цель" })
            if (orig == null && (initial ?: 0) > 0) x = x.copy(ops = listOf(ru.vitaly.budget.data.FundOp(r.today.toString(), initial!!)))
            save(x); vm.back()
        }
        if (orig != null) SecondaryButton("Удалить цель") { vm.update { st -> st.copy(funds = st.funds.filter { it.id != orig.id }) }; vm.back() }
    }
}
