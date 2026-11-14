package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** Столбец таблицы плана: [key] нужен листу «как посчитано»; значения считаются по периоду ([Per]): месяц или год. */
class PlanCol(val key: String, val title: String, val text: (Per) -> String, val color: (Per) -> Color = { C.text }, val bold: Boolean = false) {
    /** Ширина: столбцы с длинным названием счёта или кредита шире, чтобы подпись не рвалась. */
    val width = if (title.substringBefore('\n').length > 10) 116 else 88
}

private fun signed(k: Kop) = (if (k < 0) "−" else "") + thou(kotlin.math.abs(k))

/** Столбцы, по которым нажатие показывает перечень (кредиты, покупки, цели и т. д.). */
val LIST_KEYS = setOf("loans", "prepay", "purchases", "bills", "goals")

/** Все столбцы набора [set] (номера — как в [PLAN_SETS]); числа те же, что в диаграммах. */
fun planCols(d: PlanData, set: Int): List<PlanCol> {
    val savAcc = d.now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    val life = PlanCol("life", "Жизнь", { money(d.lifeOf(it)) }, { C.green }, true)
    val delta = PlanCol("delta", "Резерв ±", { money(it.delta, true) }, { resColor(it.delta) })
    val reserve = PlanCol("reserve", "Резерв", { money(it.last.reserveEnd) })
    val income = PlanCol("income", "Доход", { money(it.income) }, { C.green })
    val loans = PlanCol("loans", "Кредиты", { money(d.sum(it) { ym -> d.loans(ym) }) })
    val prepay = PlanCol("prepay", "Досрочно", { money(d.sum(it) { ym -> d.prepay(ym) }) }, { C.accent })
    val buys = PlanCol("purchases", "Покупки,\nтраты", { money(d.sum(it) { ym -> d.purchases(ym) }) }, { C.orange })
    val bills = PlanCol("bills", "Платежи", { money(d.sum(it) { ym -> d.bills(ym) }) })
    val goals = PlanCol("goals", "Цели,\nоткладываю", { money(d.sum(it) { ym -> d.goals(ym) }) }, { C.violet })
    return when (set) {
        1 -> listOf(life, delta, reserve, income, loans, prepay, buys, bills, goals,
            PlanCol("debt", "Долг,\nтыс. ₽", { thou(d.debt(it.last.ym).sum()) }, { C.red }),
            PlanCol("sav", "Накопл.,\nтыс. ₽", { thou(d.savings(it.last.ym).values.sum()) }, { C.violet }),
            PlanCol("cap", "Капитал,\nтыс. ₽", { signed(capital(d, it.last).third) }, bold = true))
        0 -> listOf(life, delta, reserve, income, PlanCol("fixed", "Расходы\nпо плану", { money(it.fixed) }))
        2 -> listOf(PlanCol("loans", "Платежи", { money(d.sum(it) { ym -> d.loans(ym) }) }), prepay) +
            d.debtNames.mapIndexed { i, n -> PlanCol("debt:$i", "$n,\nтыс. ₽", { thou(d.debt(it.last.ym)[i]) }, { LOAN_COLORS[i % LOAN_COLORS.size] }) }
        3 -> savAcc.map { a -> PlanCol("sav:${a.name}", "${a.name},\nтыс. ₽", { thou(d.savings(it.last.ym)[a.name] ?: 0) }, { C.violet }) } +
            PlanCol("sav", "Всего,\nтыс. ₽", { thou(d.savings(it.last.ym).values.sum()) }, bold = true)
        4 -> listOf(PlanCol("money", "Деньги,\nтыс. ₽", { thou(capital(d, it.last).first) }, { C.green }), PlanCol("debt", "Долги,\nтыс. ₽", { thou(capital(d, it.last).second) }, { C.red }),
            PlanCol("cap", "Капитал,\nтыс. ₽", { signed(capital(d, it.last).third) }, bold = true))
        else -> listOf(PlanCol("inc:0", "Зарплата", { money(d.inc(it, 0)) }, { C.green }), PlanCol("inc:1", "Аванс", { money(d.inc(it, 1)) }, { C.green }),
            PlanCol("inc:2", "Другое", { money(d.inc(it, 2)) }, { C.green }), PlanCol("income", "Всего", { money(it.income) }, bold = true))
    }
}

/** Столбцы набора без скрытых; если скрыты все — показываем все (таблица не бывает пустой). */
fun planColsShown(d: PlanData, set: Int, hidden: List<String>): List<PlanCol> =
    planCols(d, set).let { all -> all.filter { it.key !in hidden }.ifEmpty { all } }

/**
 * Альбомный «План»: без нижней панели, колонка месяцев закреплена, остальные столбцы листаются вбок.
 * Нажатие на ячейку — «как посчитано» ([onCell]: месяц и ключ столбца).
 */
@Composable
fun PlanLandscape(engine: Engine, now: Now, set: Int, onSet: (Int) -> Unit, onCell: (YearMonth, String) -> Unit, scrollX: Int = 0,
                  order: List<Int> = PLAN_ORDER, hidden: List<String> = emptyList(), onCols: () -> Unit = {}) {
    val d = remember(engine, now) { PlanData(engine, now) }
    val cols = remember(d, set, hidden) { planColsShown(d, set, hidden) }
    val h = rememberScrollState()
    // Для снимков: начальная прокрутка вбок.
    LaunchedEffect(scrollX) { if (scrollX > 0) h.scrollTo(scrollX) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            T("План · ${PLAN_SETS[set].lowercase()}", 18, 800, lines = 1)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                order.forEach { i ->
                    Box(Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (i == set) C.primary else C.raised).clickable { onSet(i) }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        T(PLAN_SETS[i], 13, if (i == set) 700 else 400, if (i == set) Color.White else C.text, lines = 1)
                    }
                }
            }
            IBtn("gear", 32, 14, C.muted, onClick = onCols)
        }
        Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface)) {
            Row(Modifier.fillMaxWidth().height(38.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                T("Месяц", 11, 600, C.muted, Modifier.width(80.dp).padding(start = 12.dp), lines = 1)
                Row(Modifier.weight(1f).horizontalScroll(h)) { cols.forEach { T(it.title, 11, 600, C.muted, Modifier.width(it.width.dp).padding(end = 8.dp), TextAlign.End, 2) } }
            }
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Column(Modifier.width(80.dp)) {
                    d.months.forEach { pm ->
                        Box(Modifier.height(40.dp).fillMaxWidth().background(if (pm.ym == d.cur) C.selected else Color.Transparent).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) { T(monthShort(pm.ym), 14, 700, lines = 1) }
                    }
                }
                Column(Modifier.weight(1f).horizontalScroll(h)) {
                    d.months.forEach { pm ->
                        Row(Modifier.height(40.dp).background(if (pm.ym == d.cur) C.selected else Color.Transparent)) {
                            cols.forEach { c ->
                                Box(Modifier.width(c.width.dp).fillMaxHeight().clickable { onCell(pm.ym, c.key) }.padding(end = 8.dp), contentAlignment = Alignment.CenterEnd) {
                                    T(c.text(per(pm)), 14, if (c.bold) 700 else 400, c.color(per(pm)), align = TextAlign.End, lines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** «Как посчитано» для ячейки альбомной таблицы: значение и из чего оно сложилось (числа плана, без новых расчётов). */
@Composable
fun HowCellSheet(engine: Engine, now: Now, ym: YearMonth, key: String, onClose: () -> Unit, showMonth: Boolean = true, onMonth: () -> Unit) {
    val d = remember(engine, now) { PlanData(engine, now) }
    val pm = d.plan.firstOrNull { it.ym == ym }
    val col = (1..5).plus(0).firstNotNullOfOrNull { s -> planCols(d, s).firstOrNull { it.key == key } }
    val pr = per(pm ?: d.plan.first())
    if (pm == null || col == null) { onClose(); return }
    val loans = d.engine.profile.loans
    val rows: List<Pair<String, String>> = when {
        key in LIST_KEYS -> { val fl = d.fixedOf(ym).filter { d.matches(key, it) }
            if (fl.isEmpty()) listOf("Ничего не запланировано" to money(0)) else fl.map { "${it.title} · ${dayMonth(it.date)}" to money(it.amount) } + ("Всего" to money(fl.sumOf { it.amount })) }
        key in setOf("life", "income", "fixed") -> buildList {
            add("Резерв с ${GEN[ym.prev().m - 1]}" to money(pm.reserveStart))
            add("Доходы за ${monthLow(ym)}" to money(pm.income))
            add("Кредиты: платежи по графику" to money(-d.loans(ym)))
            add("Обязательные платежи" to money(-d.bills(ym)))
            add("Покупки: свои плановые траты" to money(-d.purchases(ym)))
            add("Досрочно" to money(-d.prepay(ym)))
            add("Цели: откладываю на накопления" to money(-d.goals(ym)))
            add("Резерв на конец месяца, не трогать" to money(-pm.reserveEnd))
            add("Остаётся на жизнь" to money(d.life(pm)))
        }
        key == "delta" || key == "reserve" -> listOf("Резерв на начало" to money(pm.reserveStart), "За месяц" to money(pm.reserveDelta, true), "Резерв на конец" to money(pm.reserveEnd))
        key == "debt" || key.startsWith("debt:") -> d.debtNames.mapIndexed { i, n -> n to money(d.debt(ym)[i]) } + ("Всего" to money(d.debt(ym).sum()))
        key == "sav" || key.startsWith("sav:") -> d.savings(ym).map { (n, v) -> n to money(v) } + ("Всего" to money(d.savings(ym).values.sum()))
        key == "money" || key == "cap" -> { val (m, debt, cap) = capital(d, pm)
            val sav = d.savings(ym).values.sum(); val lent = d.borrowed(ym)
            listOf("Резерв" to money(pm.reserveEnd), "Накопления" to money(sav)) + (if (lent > 0) listOf("Взято по кредиткам, лежит на счетах" to money(lent)) else emptyList()) +
                listOf("Деньги" to money(m), "Долги" to money(-debt), "Капитал" to money(cap)) }
        else -> { val s = d.incomeSplit(ym); listOf("Зарплата" to money(s[0]), "Аванс" to money(s[1]), "Другое" to money(s[2]), "Всего" to money(s.sum())) }
    }
    Sheet(onClose) {
        Column { H1("Как посчитано"); Sub("${col.title.replace('\n', ' ')} · ${monthLow(ym)} ${ym.y}: ${col.text(pr)}")
            EXPLAIN[key]?.let { Sub(it, size = 12) } }
        Kv(rows, total = true)
        if (showMonth) Row { Btn2("Открыть ${monthLow(ym)} в плане", onClick = onMonth) }
    }
}

private val EXPLAIN = mapOf(
    "loans" to "Платежи по кредитам по графику.",
    "prepay" to "Досрочное погашение кредитов.",
    "purchases" to "Свои запланированные траты и покупки: уходят из денег на жизнь заранее.",
    "bills" to "Обязательные платежи: коммуналка, налоги, удержания.",
    "goals" to "Цели: что откладываю на накопления.",
)
