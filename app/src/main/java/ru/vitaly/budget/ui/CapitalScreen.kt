package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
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
