package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
    var mode by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    val yrs = listOf(5, 10, 20)[years]
    val pts = c.points.take(yrs * 12 + 1)
    val now = c.points.first()
    val today = YearMonthNow(r)
    val hasDebts = s.loans.isNotEmpty()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        // 1. Итог
        item {
            Card {
                Muted("Мой капитал")
                Big(rub(now.net.roundToLong()), 30, if (now.net < 0) C.pay else C.live)
                KV("накопления и цели", "+" + money(c.startCapital))
                KV("деньги на счетах для трат", "+" + money(now.budget.roundToLong()))
                KV("все долги", "−" + money(now.debt.roundToLong()), vColor = C.pay)
                val cards = s.loans.filter { it.kind == ru.vitaly.budget.data.LoanKind.CARD && it.limit > 0 }
                if (cards.isNotEmpty()) KV("доступно по кредиткам", money(cards.sumOf { (it.limit - (r.cardNow[it.id] ?: 0)).coerceAtLeast(0) }), sub = "заёмные деньги — в капитал не входят")
                Muted("Капитал — всё, что у тебя есть, минус все долги. Пока долгов больше, он в минусе; цель — вывести его в плюс и растить.", Modifier.padding(bottom = 6.dp))
                Row(Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) { Muted("откладываю в этом месяце"); Text("${money(c.savingNow)} ₽", fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Muted("приносят в месяц"); Text("≈ ${money((c.startCapital * c.returnPct / 1200).roundToLong())} ₽", fontWeight = FontWeight.Bold, color = C.live)
                    }
                }
                Muted("Копить можно где угодно — хоть на зарплатной карте: заведи цель, и приложение будет держать эту сумму «не трогать» и не включать её в «на жизнь». Отдельный счёт накоплений не обязателен.", Modifier.padding(top = 6.dp))
            }
        }
        // 2. Дорожная карта
        item { Section("Путь к финансовой свободе") }
        item {
            Card {
                Muted("Текущий статус")
                Text(listOf("Погашение кредитов", "Создание подушки безопасности", "Рост капитала")[c.phase], fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.height(10.dp))
                Step(1, "Погасить кредиты", if (!hasDebts) "долгов нет" else c.debtsAt?.let { monthName(it) } ?: "нет плана досрочки",
                    if (!hasDebts || c.debtsAt != null && !c.debtsAt.isAfter(today)) 2 else if (c.phase == 0) 1 else 0,
                    if (hasDebts) "кредиты из плана досрочки. Потом ${money(c.savePerMonthAfterDebts)} ₽ в месяц " +
                        (if (s.capital.afterDebts) "идут в накопления" else "освобождаются — их можно направить в накопления в настройках прогноза") else "")
                val noSave = c.points.last().contributed <= c.points.first().contributed + 1
                val never = if (noSave) "не наступит" else "позже 25 лет"
                Step(2, "Подушка безопасности ${money(c.cushionTarget)} ₽", c.cushionAt?.let { monthName(it) } ?: never,
                    if (c.phase > 1) 2 else if (c.phase == 1) 1 else 0,
                    "${s.capital.cushionMonths} мес. × ${money(c.monthlyExpense)} ₽ расходов. Запас на случай потери дохода.")
                val m1 = c.points.firstOrNull { it.capital - it.debt >= 1_000_000 }?.ym
                Step(3, "Первый миллион", m1?.let { monthName(it) } ?: never,
                    if (m1 != null && !m1.isAfter(today)) 2 else if (c.phase == 2) 1 else 0, "накопления минус все оставшиеся долги, включая ипотеку")
                Step(4, "Жить на проценты", c.fiAt?.let { monthName(it) } ?: never,
                    if (c.fiAt != null && !c.fiAt.isAfter(today)) 2 else 0,
                    "капитал ${money(c.fiCapital)} ₽ при ${pct(c.returnPct)}% годовых даёт ${money(c.monthlyExpense)} ₽ в месяц — столько, сколько ты тратишь; пока идёт ипотека, проценты должны покрывать и её платёж", last = true)
                val perM = r.months.getOrNull(r.now.period.m)?.save ?: 0L
                if (noSave || c.cushionAt == null || c.fiAt == null) Muted((if (noSave) "В накопления сейчас не идёт ничего" else "В накопления идёт ${money(perM)} ₽ в месяц") +
                    " — с такими взносами ${if (noSave) "цели не наступят" else "часть целей не наберётся за 25 лет прогноза"}. Задай, сколько откладывать: фиксированную сумму, % от дохода или % от свободных денег, и/или направляй в накопления деньги кредитов после их закрытия — «Настройки прогноза» ниже.", Modifier.padding(top = 6.dp), color = C.big)
                Muted("Даты — прогноз по текущему плану. Расходы и доходность меняются в «Настройках прогноза».", Modifier.padding(top = 6.dp))
            }
        }
        // 3. Цели
        item { Section("Цели накоплений") }
        item { GoalsList(vm, s, r) }
        // 4. Прогноз
        item { Section("Прогноз") }
        item {
            Card {
                Segmented(listOf("5 лет", "10 лет", "20 лет"), years) { years = it }
                ProChart(listOf(
                    ChartSeries("Долги", pts.map { -it.debt }, C.pay, area = true),
                    ChartSeries("Накопления", pts.map { it.capital }, C.live, area = true),
                    ChartSeries("Капитал", pts.map { it.net }, MaterialTheme.colorScheme.onSurface, dashed = true),
                ), pts.map { it.ym })
                Spacer(Modifier.height(6.dp))
                val end = pts.last()
                KV("Капитал сейчас", rub(now.net.roundToLong()), vColor = if (now.net < 0) C.pay else C.live)
                c.points.firstOrNull { it.net >= 0 }?.let { KV("Выйдет в плюс", monthName(it.ym), bold = true) }
                KV("Через $yrs лет капитал", rub(end.net.roundToLong()), bold = true, vColor = if (end.net < 0) C.pay else C.live)
                KV("из них накоплений", rub(end.capital.roundToLong()))
                KV("накопления будут приносить", "${money((end.capital * c.returnPct / 1200).roundToLong())} ₽ в месяц")
                Muted("Долги показаны вниз от нуля, накопления — вверх. Пунктир — капитал: накопления + деньги на счетах − долги.")
            }
        }
        // 5. Где лежат
        val sav = s.accounts.filter { !it.inBudget }
        val snap = s.snapshots.maxByOrNull { it.date }
        item { Section("Счета для накоплений", "+ счёт", onRight = { vm.go(Route.AccountR(null)) }) }
        item {
            Card {
                if (sav.isEmpty()) Muted("Необязательно. Если деньги лежат на вкладе, накопительном или брокерском счёте — добавь его, он будет расти по своей ставке. Копить на обычной карте можно через цели выше.")
                sav.forEach { a ->
                    val bal = snap?.balances?.get(a.id) ?: 0L
                    val rubV = (bal * s.rate(a.currency)).roundToLong()
                    Row(Modifier.fillMaxWidth().clickable { vm.go(Route.AccountR(a.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(C.tiles[a.color % C.tiles.size], 12.dp); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontWeight = FontWeight.SemiBold)
                            Muted(listOfNotNull(if (a.ratePct > 0) "${pct(a.ratePct)}% · +${money((rubV * a.ratePct / 1200).roundToLong())} ₽/мес" else null,
                                if (a.currency != "RUB") "${money(bal)} ${Rates.sign(a.currency)}" else null).joinToString(" · "))
                        }
                        Text(rub(rubV), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // 6. Настройки прогноза
        item {
            Card(onClick = { showSettings = !showSettings }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("⚙ Настройки прогноза", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (showSettings) "▲" else "▼")
                }
                if (!showSettings) Muted("доходность ${pct(c.returnPct)}% · расходы ${money(c.monthlyExpense)} ₽/мес · подушка ${s.capital.cushionMonths} мес.")
            }
        }
        if (showSettings) item {
            Card {
                Text("Сколько откладывать в накопления", fontWeight = FontWeight.Bold)
                val cp = s.capital
                val mode = if (cp.saveMode >= 0) cp.saveMode else if (cp.monthly > 0) 1 else if (cp.pctIncome > 0) 2 else if (cp.pctFree > 0) 3 else 0
                fun setC(f: (ru.vitaly.budget.data.CapitalPlan) -> ru.vitaly.budget.data.CapitalPlan) = vm.update { it.copy(capital = f(it.capital)) }
                Segmented(listOf("Нет", "Сумма", "% дохода", "% свободных"), mode) { i -> setC { it.copy(saveMode = i) } }
                when (mode) {
                    1 -> FieldRow("₽ в месяц") { MoneyField(cp.monthly.takeIf { it > 0 }, { v -> setC { it.copy(monthly = v ?: 0) } }) }
                    2 -> { FieldRow("% от дохода") { NumField(cp.pctIncome, { v -> setC { it.copy(pctIncome = v.coerceIn(0.0, 100.0)) } }, 70.dp) }
                        Muted("от всего, что пришло за месяц: зарплата, отпускные, премии, другие доходы") }
                    3 -> { FieldRow("% от свободных денег") { NumField(cp.pctFree, { v -> setC { it.copy(pctFree = v.coerceIn(0.0, 100.0)) } }, 70.dp) }
                        Muted("свободные = доход минус кредиты, постоянные платежи, досрочка и покупки по плану — то, что иначе ушло бы на жизнь") }
                    else -> Muted("Ежемесячно в накопления ничего не откладывается.")
                }
                var fromT by remember { mutableStateOf(s.capital.from?.let { fmtMy(it) } ?: "") }
                FieldRow("начиная с (мм.гггг)") { DateText(fromT, { t -> fromT = t; vm.update { it.copy(capital = it.capital.copy(from = parseMy(t)?.toString())) } }, Modifier.width(118.dp), "сразу", TextAlign.End, month = true) }
                r.months.getOrNull(r.now.period.m)?.let { Muted("В этом месяце получится ${money(it.save)} ₽. Откладывается 26-го и уменьшает «на жизнь». На конкретную покупку к дате удобнее «Цели».", color = C.live) }
                if (hasDebts) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Плюс после погашения кредитов — их деньги")
                        Muted("${money(c.savePerMonthAfterDebts)} ₽ в месяц: досрочка + бывшие платежи")
                    }
                    Switch(s.capital.afterDebts, { v -> vm.update { it.copy(capital = it.capital.copy(afterDebts = v)) } })
                }
                Spacer(Modifier.height(8.dp))
                Text("Доходность", fontWeight = FontWeight.Bold)
                val accR = s.accounts.filter { !it.inBudget && it.ratePct > 0 }
                if (accR.isNotEmpty()) {
                    Muted("Берётся из ставок накопительных счетов (${accR.joinToString { "${it.name} ${pct(it.ratePct)}%" }}) — средняя по остаткам: ${pct(c.returnPct)}%. Поменять — в карточке счёта.")
                } else {
                    FieldRow("% годовых для прогноза") { NumField(s.capital.returnPct, { v -> vm.update { it.copy(capital = it.capital.copy(returnPct = v)) } }) }
                    Muted("Ориентир: вклады и накопительные счета — ставка банка; фонды акций — исторически выше, но с просадками. Можно указать ставку у накопительного счёта — тогда возьмётся она.")
                }
                FieldRow("Проценты без налога за год, ₽") { MoneyField(s.capital.taxFreeInterest, { v -> vm.update { it.copy(capital = it.capital.copy(taxFreeInterest = v ?: 0)) } }, width = 120.dp) }
                Muted("1 млн × максимальная ключевая ставка за год. Налог с процентов сверх этой суммы (13%) банк не удерживает — налоговая присылает уведомление, заплатить нужно до 1 декабря следующего года. Он стоит в обязательных платежах декабря и заранее уменьшает «на жизнь»; проценты за месяцы до начала учёта оценены по стартовому остатку.")
                Spacer(Modifier.height(8.dp))
                Text("Инфляция", fontWeight = FontWeight.Bold)
                FieldRow("% в год") { NumField(s.capital.inflationPct, { v -> vm.update { it.copy(capital = it.capital.copy(inflationPct = v)) } }) }
                Muted("Постоянные платежи дорожают раз в год на этот процент, расходы для «жить на проценты» тоже растут. 0 — без инфляции.")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) { Text("Показывать в сегодняшних деньгах"); Muted("сколько будущий капитал стоит по нынешним ценам") }
                    Switch(s.capital.realMoney, { v -> vm.update { it.copy(capital = it.capital.copy(realMoney = v)) } })
                }
                Spacer(Modifier.height(8.dp))
                Text("Расходы в месяц", fontWeight = FontWeight.Bold)
                if (!c.expenseManual) {
                    KV("на жизнь (среднее за 12 мес.)", money(c.expenseLive))
                    KV("обязательные расходы", money(c.expenseBills))
                }
                KV("итого", rub(c.monthlyExpense), bold = true)
                FieldRow("Задать вручную (0 — авто)") { MoneyField(s.capital.expense, { v -> vm.update { it.copy(capital = it.capital.copy(expense = v ?: 0)) } }, width = 120.dp) }
                Muted("Платежи по кредитам не входят — к этому времени их не будет. Если после кредитов планируешь тратить больше — впиши свою сумму.")
                Spacer(Modifier.height(8.dp))
                FieldRow("Подушка, месяцев расходов") {
                    NumField(s.capital.cushionMonths.toDouble(), { v -> vm.update { it.copy(capital = it.capital.copy(cushionMonths = v.toInt().coerceIn(1, 36))) } }, 60.dp)
                }
                Muted("Обычно советуют 3–6 месяцев.")
            }
        }
    }
}

/** Шаг дорожной карты: state 0 — впереди, 1 — сейчас, 2 — пройден. */
@Composable
fun Step(n: Int, title: String, date: String, state: Int, sub: String, last: Boolean = false) {
    val col = when (state) { 2 -> C.live; 1 -> C.acc; else -> MaterialTheme.colorScheme.outlineVariant }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(30.dp)) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).background(col), contentAlignment = Alignment.Center) {
                Text(if (state == 2) "✓" else n.toString(), color = if (state == 0) MaterialTheme.colorScheme.onSurface else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(bottom = if (last) 0.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = if (state == 1) FontWeight.Bold else FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(date, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (state == 2) C.live else MaterialTheme.colorScheme.onSurface)
            }
            if (sub.isNotEmpty()) Muted(sub)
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
    var f by remember { mutableStateOf(orig ?: ru.vitaly.budget.data.Fund(ru.vitaly.budget.data.newId(), "", "🎯", deadline = java.time.YearMonth.from(r.today).plusMonths(12).toString(), accountId = s.accounts.firstOrNull { it.inBudget && it.kind == ru.vitaly.budget.data.AccountKind.SAVINGS }?.id ?: s.accounts.firstOrNull()?.id ?: "")) }
    var fromT by remember { mutableStateOf(f.from?.let { fmtMy(it) } ?: "") }
    var dlT by remember { mutableStateOf(f.deadline?.let { fmtMy(it) } ?: "") }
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
            FieldRow("Сколько накопить, ₽") { MoneyField(f.target, { f = f.copy(target = it ?: 0) }, width = 130.dp) }
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("К дате", "По сумме в месяц"), if (f.deadline != null) 0 else 1) { i ->
                f = if (i == 0) f.copy(deadline = f.deadline ?: java.time.YearMonth.from(r.today).plusMonths(12).toString()) else f.copy(deadline = null)
                dlT = f.deadline?.let { fmtMy(it) } ?: ""
            }
            if (f.deadline != null) {
                FieldRow("К какому месяцу (мм.гггг)") { DateText(dlT, { t -> dlT = t; parseMy(t)?.let { f = f.copy(deadline = it.toString()) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
                val dl = f.deadline?.let { java.time.YearMonth.parse(it) }
                if (dl != null && f.target > 0) {
                    val cur = YearMonthNow(r)
                    val left = ((dl.year * 12 + dl.monthValue) - (cur.year * 12 + cur.monthValue) + 1).coerceAtLeast(1)
                    val have = (r.fundNow[f.id] ?: 0L) + (initial ?: 0L)
                    Muted("нужно откладывать ≈ ${money(((f.target - have).coerceAtLeast(0) + left - 1) / left)} ₽ в месяц, $left мес.", color = C.live)
                }
            } else {
                FieldRow("Откладывать в месяц (26-го)") { MoneyField(f.monthly, { f = f.copy(monthly = it ?: 0) }, width = 130.dp) }
                r.fundDone[f.id]?.let { Muted("наберётся к ${monthName(it).lowercase()}", color = C.live) }
            }
            FieldRow("начиная с (мм.гггг)") { DateText(fromT, { t -> fromT = t; f = f.copy(from = parseMy(t)?.toString()) }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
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
        if (orig != null) SecondaryButton("Удалить цель") { vm.remove("Цель удалена") { st -> st.copy(funds = st.funds.filter { it.id != orig.id }) }; vm.back() }
    }
}

fun YearMonthNow(r: Result): java.time.YearMonth = java.time.YearMonth.from(r.today)
