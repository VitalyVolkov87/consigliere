package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** «A − B = C» крупно (класс well). */
@Composable
private fun Equation(a: Kop, b: Kop, c: Kop) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.bg).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        T(money(a), 22, 800, C.green); T("−", 22, 800, C.muted); T(money(b), 22, 800, C.spent); T("=", 22, 800, C.muted); T(money(c), 22, 800, if (c < 0) C.red else C.text)
    }
}

/** «Как посчитано» для месяца (макет HowCalc). */
@Composable
fun HowCalcMonth(engine: Engine, now: Now, onClose: () -> Unit, onPlan: () -> Unit) {
    val pm = now.month; val ym = pm.ym
    val flows = engine.fixed(ym); val inc = engine.incomes(ym)
    Sheet(onClose) {
        Column { H1("Как посчитано"); Sub("${money(now.monthLeft)} ₽ осталось в ${PREP[ym.m - 1]}") }
        Equation(now.monthLife, now.spentMonth, now.monthLeft)
        Well(gap = 0) {
            now.parts.forEachIndexed { i, p ->
                val cur = i == now.partIndex && !now.isFuture && !now.isPast
                Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Dot(if (now.closed(i)) C.faint else if (cur) C.accent else C.green)
                    T("${partShort(p)} · ${days(p.days)}", 15, if (cur) 700 else 400, modifier = Modifier.weight(1f), lines = 1)
                    T("${money(p.allotted)} − ${money(now.spent[i])}", 13, color = C.muted)
                    T(money(if (now.closed(i)) 0 else now.partLeft(i)), 15, 700, modifier = Modifier.widthIn(min = 64.dp), align = TextAlign.End)
                }
            }
        }
        val perDay = if (pm.life > 0) divRound(pm.life, ym.days.toLong()) else 0
        Sub("${money(pm.life)} делятся по дням: ${money(perDay)} ₽ в день. Сэкономленное в периоде перейдёт в следующий, перерасход вычтется из него." +
            if (now.incoming != 0L) " Из прошлых месяцев: ${money(now.incoming, true)}." else "")
        Lbl("ОТКУДА ${money(pm.life)} В ${PREP[ym.m - 1].uppercase()}")
        val loans = flows.filter { it.kind == Flow.Kind.LOAN }.sumOf { it.amount }
        val bills = flows.filter { it.kind == Flow.Kind.PAYMENT }.sumOf { it.amount }
        val narrow = narrowMonth(engine.plan, ym)
        val reserveFor = if (narrow != null && narrow > ym.next()) "${monthLow(ym.next())} – ${monthLow(narrow)}" else monthLow(ym.next())
        val rows = buildList {
            add(Triple("Резерв с ${GEN[ym.prev().m - 1]}", money(pm.reserveStart), C.violet))
            add(Triple("Доходы за ${monthLow(ym)}", money(pm.income), C.green))
            if (loans > 0) add(Triple("Кредиты: платежи по графику", money(-loans), C.text))
            if (bills > 0) add(Triple("Обязательные платежи" + if (flows.any { it.ref.startsWith("npd:") }) " и налог НПД" else "", money(-bills), C.text))
            // Досрочки нет по правилу месяца (задача №32): говорим об этом, чтобы не искать пропавшую строку.
            val p = engine.profile
            if (p.prepay > 0 && p.noPrepayIn(ym)) {
                add(Triple(if (ym in p.prepaySkip) "Досрочки нет: месяц исключён" else "Досрочка с ${p.prepayFrom?.let { f -> "${GEN[f.m - 1]} ${f.y}" }}", money(0), C.muted))
            }
            flows.filter { it.kind == Flow.Kind.PREPAY }.forEach { add(Triple("Досрочно: ${it.title.substringAfter(": ")}", money(-it.amount), C.text)) }
            flows.filter { it.kind == Flow.Kind.GOAL }.forEach { add(Triple(if (it.ref.startsWith(Recurring.REF)) "Перевод на накопления «${it.title}»" else "Цель «${it.title}»", money(-it.amount), C.text)) }
            engine.allocOf(ym)?.let { a ->
                if (a.shortage > 0) add(Triple("Целям 0: до ${money(engine.profile.lifeTarget)} на жизнь не хватает ${money(a.shortage)}", money(0), C.red))
                else add(Triple("Деньги на цели ${if (engine.profile.allocMode == AllocMode.LIFE) "(всё сверх жизни)" else "в месяц"}", money(a.budget), C.violet))
                if (a.freed > 0) add(Triple("Платежи закрытых кредитов в досрочку", money(a.freed), C.violet))
                if (a.left > 0) add(Triple("Целям не нужно, вернётся на жизнь", money(a.left), C.green))
            }
            add(Triple("Резерв на $reserveFor, не трогать", money(-pm.reserveEnd), C.violet))
            add(Triple("Остаётся на жизнь", money(pm.life), C.text))
        }
        Kv(rows.map { it.first to it.second }, total = true, colors = rows.mapIndexed { i, r -> i to r.third }.toMap())
        Row { Btn2("Открыть ${monthLow(ym)} в плане", onClick = onPlan) }
    }
}

/** «Как посчитано» для части месяца (макет HowCalcPeriod). */
@Composable
fun HowCalcPart(engine: Engine, now: Now, i: Int, onClose: () -> Unit, onMonth: () -> Unit) {
    val p = now.parts[i]; val ym = now.month.ym
    var open by remember { mutableStateOf(0) }
    Sheet(onClose) {
        Column { H1("Как посчитано"); Sub("${money(now.partLeft(i))} ₽ на ${partLong(p)}") }
        Equation(p.allotted, now.spent[i], now.partLeft(i))
        Column {
            Expand("Выделено на период", money(p.allotted), C.green, open == 0) { open = if (open == 0) -1 else 0 }
            if (open == 0) Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val base = splitMonth(ym, engine.paydays(ym), now.monthLife, now.parts.first().start)
                val totalDays = now.parts.sumOf { it.days }
                SubRow("На жизнь в ${PREP[ym.m - 1]}", money(now.monthLife))
                SubRow("Этот период: ${p.days} из $totalDays дней", money(base.getOrNull(i)?.allotted ?: p.allotted))
                val moved = p.allotted - (base.getOrNull(i)?.allotted ?: p.allotted)
                if (i > 0) SubRow("Перенос из ${partLong(now.parts[i - 1])}", money(moved, true))
            }
            Divider()
            Expand("Потрачено с ${dayMonth(p.start)}", money(now.spent[i]), C.spent, open == 1) { open = if (open == 1) -1 else 1 }
            if (open == 1) Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                now.ops.filter { p.contains(it.date) && (it.amount < 0 || it.category == OpCat.NONE) && it.category != "Перевод" && it.category != "Сверка" }.forEach { SubRow("${it.date.d} · ${it.note.ifBlank { it.category }}", money(-it.amount)) }
            }
            Divider()
            val planned = now.ops.filter { p.contains(it.date) && it.date > now.today && it.amount < 0 }.sumOf { -it.amount }
            Expand("Запланировано трат до ${p.end.d}-го", money(planned), C.faint, false) {}
        }
        val fixed = now.flows.filter { it.kind != Flow.Kind.INCOME && it.kind != Flow.Kind.TRANSFER && p.contains(it.date) }
        if (fixed.isNotEmpty()) {
            Lbl("УЖЕ ВЫЧТЕНО ИЗ ДЕНЕГ ПЕРИОДА, НЕ ТРОГАТЬ")
            Kv(fixed.map { "${it.title}, ${dayMonth(it.date)}" to money(it.amount) })
        }
        Row { Btn2("Весь ${monthLow(ym)}", onClick = onMonth) }
    }
}

@Composable
private fun Expand(title: String, value: String, dot: Color, open: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Dot(dot); T(title, 15, modifier = Modifier.weight(1f)); T(value, 15, 700); Ic(if (open) "chevu" else "chevd", C.muted, 16)
    }
}

/** К чему относится строка перерасчёта: «за октябрь» (зарплата) или «отпускных за ноябрь». */
fun recalcFor(r: PayRecalc): String = if (r.vacation != null) "отпускных за ${monthLow(r.ym)}" else "за ${monthLow(r.ym)}"

/** Строки перерасчёта за прошлые месяцы для таблицы листка: «Перерасчёт за октябрь 4 080» и НДФЛ с него. */
private fun recalcRows(rc: List<PayRecalc>): List<Pair<String, String>> {
    if (rc.isEmpty()) return emptyList()
    val ndfl = rc.sumOf { it.ndfl }
    return rc.map { "Перерасчёт ${recalcFor(it)}" to money(it.gross) } + (if (ndfl > 0) listOf("НДФЛ с перерасчёта" to money(-ndfl)) else emptyList())
}

/** Строки последней выплаты при окончании работы (задача №16): компенсация отпуска, выходное пособие и НДФЛ с них. */
private fun extraRows(ex: List<PayExtra>): List<Pair<String, String>> {
    if (ex.isEmpty()) return emptyList()
    val ndfl = ex.sumOf { it.ndfl }
    return ex.map { it.title to money(it.gross) } + (if (ndfl > 0) listOf("НДФЛ с выплат при окончании работы" to money(-ndfl)) else emptyList())
}

/** Зарплата за месяц отпуска меньше обычной: когда придёт, сколько будет и сколько было бы без отпуска (макет 4.13). */
private data class LessSalary(val date: Date, val was: Kop, val normal: Kop, val workdays: Int, val month: Int, val paid: Date)

/** «23–29 ноября» в одном месяце, «28 октября – 3 ноября» в двух. */
private fun vacRange(v: Vacation): String =
    if (v.start.ym == v.end.ym) "${v.start.d}–${v.end.d} ${GEN[v.start.m - 1]}" else "${dayMonth(v.start)} – ${dayMonth(v.end)}"

/** Почему в выплате есть перерасчёт. */
@Composable
private fun RecalcNote(rc: List<PayRecalc>) {
    if (rc.isEmpty()) return
    val what = when {
        rc.all { it.vacation != null } -> "отпускные уже пришли"
        rc.any { it.vacation != null } -> "выплаты за эти месяцы и отпускные уже пришли"
        else -> "выплаты за ${if (rc.size > 1) "эти месяцы" else "этот месяц"} уже пришли"
    }
    Sub("Перерасчёт ${rc.joinToString(", ") { recalcFor(it) }}: условия изменены задним числом, а $what по прежним. Разница вошла в базу НДФЛ в день этой выплаты.", size = 12)
}

/** Строка про накопленную базу и ставку: «Основная база с начала года: было …, стало …. Ставка 13%.» */
private fun baseLine(name: String, from: Kop, to: Kop, scale: List<Pair<Kop, Int>>): String {
    val rates = Ndfl.rates(from, to, scale)
    val passed = Ndfl.crossed(from, to, scale)
    return "$name с начала года: было ${money(from)}, стало ${money(to)}. " +
        if (passed.isEmpty()) "Ставка ${fmtBp(rates.first())}." else "Порог ${money(passed.first())} пройден: ставки ${rates.joinToString(" и ") { fmtBp(it) }}."
}

@Composable
private fun SubRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth()) { T(k, 14, modifier = Modifier.weight(1f)); T(v, 14, 700) }
}

/** Выплата по работе (макет OpSalary): сумма, дата, расчётный листок. */
@Composable
fun SalarySheet(model: AppModel, f: Flow, onClose: () -> Unit, onSick: (Job, SickLeave) -> Unit = { _, _ -> }, moveTo0: Date? = null, onWork: () -> Unit) {
    val engine = model.engine
    val parts = f.ref.split(':')
    val job = model.profile.jobs.firstOrNull { it.id == parts.getOrNull(1) } ?: model.profile.jobs.firstOrNull()
    val main = model.profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: "Карту"
    Sheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(tint(C.green)), contentAlignment = Alignment.Center) { Ic(if (f.ref.startsWith("vacation")) "sun" else "bag", C.green, 22) }
            Column { T(f.title, 18, 700); Sub("${job?.name ?: "Работа"} · рассчитана · на «$main»") }
        }
        T("${money(f.amount)} ₽", 40, 800, C.green)
        SalaryDate(model, f, onClose, moveTo0)
        if (job == null) { Btn("Закрыть", onClick = onClose); return@Sheet }
        val t = job.termsAt(f.date)
        // Перерасчёт за прошлые месяцы (условия изменены задним числом, задача №28): он уже входит в сумму выплаты.
        val jobPay = engine.jobPayments(job, f.date.ym).firstOrNull { it.ref == f.ref && it.date == f.date }
        val rc = jobPay?.recalc ?: emptyList()
        val rcRows = recalcRows(rc)
        // Компенсация отпуска и выходное пособие входят в последнюю зарплату (задача №16).
        val extras = jobPay?.extras ?: emptyList()
        // Макет 4.13: отпуск уменьшает зарплату за его месяц, она придёт позже отпускных.
        val vacPay = if (f.ref.startsWith("vacation")) engine.vacationPays(job).firstOrNull { it.date == f.date } else null
        val lessSalary = vacPay?.let { v ->
            remember(job, v.vacation, model.profile) {
                val jobWithout = job.copy(vacations = job.vacations.filter { it.start != v.vacation.start })
                val without = Engine(model.profile.copy(jobs = model.profile.jobs.map { j -> if (j.id == job.id) jobWithout else j }))
                val ym = v.vacation.start.ym
                val a = engine.slip(job, ym); val b = without.slip(jobWithout, ym)
                val n = v.vacation.start.let { st -> (0 until v.days).count { i -> val d = st.plusDays(i.toLong()); d.ym == st.ym && job.schedule.scheduled(engine.cal, d) } }
                if (a.salaryDate > v.date && b.salaryNet > a.salaryNet) LessSalary(a.salaryDate, a.salaryNet, b.salaryNet, n, v.vacation.start.m, v.date) else null
            }
        }
        if (f.ref.startsWith("bonus")) Sub("Разовая премия приходит в дату, которую вы выбрали, отдельно от зарплаты.")
        else if (!f.ref.startsWith("vacation")) Sub("Правило: ${if (f.ref.startsWith("advance")) t.advanceDay else t.salaryDay}-го; если выходной или праздник, в рабочий день до него.")
        Well(gap = 6) {
            when {
                f.ref.startsWith("salary") -> {
                    val ym = parts.getOrNull(2)?.split('-')?.let { YearMonth(it[0].toInt(), it[1].toInt()) } ?: f.date.ym.prev()
                    val s = engine.slip(job, ym)
                    val ta = engine.paidTermsAt(job, ym, ym.last)   // ставки месяца начисления, а не дня выплаты; после записи задним числом прежние
                    Row { T("Расчётный листок", 15, 700, modifier = Modifier.weight(1f)); Sub("${monthLow(ym)}, ${s.workedDays} из ${s.normDays} дней") }
                    val pct = { a: Kop, b: Kop -> if (b > 0) "${(a * 100 + b / 2) / b}%" else "" }
                    Kv(buildList {
                        add("Оклад за ${s.workedDays} рабочих ${plural(s.workedDays, "день", "дня", "дней")}" to money(s.base))
                        if (s.overtime > 0) add("Сверхурочные ${hoursText(s.overtimeMinutes)} ч" to money(s.overtime))
                        addAll(bonusRows(s))
                        if (s.district > 0) add("Районный коэффициент ${1 + ta.districtBp / 10000},${(ta.districtBp % 10000 / 100).toString().trimEnd('0').ifEmpty { "0" }}" to money(s.district))
                        if (s.north > 0) add("Северная надбавка ${ta.northBp / 100}%" to money(s.north))
                    })
                    // Формула каждой премии и подсказка про негарантированные: они в план не входят, пока не придут.
                    s.bonusLines.filter { it.amount > 0 }.forEach { Sub("«${it.bonus.name}»: ${bonusFormula(it.bonus, bonusBaseOf(it, s), ta.districtBp > 0 || ta.northBp > 0)}", size = 12) }
                    ta.bonuses.filter { !it.guaranteed && it.due(ym) }.forEach { Sub("Премия «${it.name}» не гарантирована: в план не входит, пока не придёт.", size = 12) }
                    if (s.sickDays > 0) Sub("Больничный: ${s.sickDays} ${plural(s.sickDays, "рабочий день", "рабочих дня", "рабочих дней")} окладом не оплачиваются.", size = 12)
                    if (s.unpaidDays > 0) Sub("Без сохранения: ${s.unpaidDays} ${plural(s.unpaidDays, "рабочий день", "рабочих дня", "рабочих дней")} не оплачиваются.", size = 12)
                    Divider()
                    Kv(listOf("Начислено" to money(s.gross)), total = false)
                    val held = engine.withholdOf(job, f.ref, f.date)
                    // Из аванса удержание уже взято при его выплате: в плане аванс приходит меньше, чем «на руки» в этой таблице.
                    val heldAdv = engine.withholdOf(job, "advance:${job.id}:$ym", s.advanceDate)
                    val advHeld = heldAdv?.total ?: 0L
                    val yr = engine.ndflYear(job, ym)
                    val mainRates = Ndfl.rates(yr.mainFrom, yr.mainTo, Ndfl.MAIN)
                    val districtRates = Ndfl.rates(yr.districtFrom, yr.districtTo, Ndfl.DISTRICT)
                    Kv(buildList {
                        // Если месяц прошёл порог, ставка не одна: проценты в названии не пишем, они в строке ниже.
                        add((if (mainRates.size > 1) "НДФЛ" else "НДФЛ ${pct(s.ndflMain, s.base + s.bonus + s.overtime)}") to money(-s.ndflMain))
                        if (s.ndflDistrict > 0) add((if (districtRates.size > 1) "НДФЛ, районная база" else "НДФЛ ${pct(s.ndflDistrict, s.district + s.north)}, районная база") to money(-s.ndflDistrict))
                        add((if (advHeld > 0) "Аванс ${dayMonth(s.advanceDate)} до удержаний" else "Аванс ${dayMonth(s.advanceDate)} на руки") to money(-s.advanceNet))
                        addAll(rcRows)
                        addAll(extraRows(extras))
                        addAll(withholdRows(held))
                        add("К выплате" to money(held?.left ?: (s.salaryNet + extras.sumOf { it.net })))
                    }, total = true)
                    Sub("С аванса ${money(s.advanceGross)} НДФЛ ${money(s.advanceNdfl)} уже удержан при выплате, он входит в ${money(s.ndfl)} за месяц и второй раз не вычитается.", size = 12)
                    Sub(baseLine("Основная база", yr.mainFrom, yr.mainTo, Ndfl.MAIN), size = 12)
                    if (s.ndflDistrict > 0) Sub(baseLine("Районная база", yr.districtFrom, yr.districtTo, Ndfl.DISTRICT), size = 12)
                    if (advHeld > 0) Sub("Из аванса уже удержано ${money(advHeld)} (${heldAdv?.lines?.filter { it.taken > 0 }?.joinToString { it.withhold.name }}), здесь это второй раз не вычитается.", size = 12)
                    RecalcNote(rc)
                    if (extras.isNotEmpty()) engine.settlement(job)?.let { st ->
                        if (st.compensation > 0) Sub("Компенсация отпуска: не использовано ${daysH(st.unusedHundredths)}, средний заработок ${money(st.avgDaily)} в день.", size = 12)
                        if (st.severance > 0) Sub("Выходное пособие без НДФЛ в пределах ${freeMonthsText(st.freeMonths)}, ${money(st.severanceLimit)}; сверх этого налог удержан.", size = 12)
                    }
                    WithholdCutNote(held)
                    // Пособие по больничному приходит отдельными выплатами: здесь только ссылка на расчёт.
                    job.sick.filter { it.start.ym <= ym && it.end.ym >= ym }.forEach { l ->
                        val sp = engine.sickPay(job, l)
                        Divider()
                        Row(Modifier.fillMaxWidth().clickable { onSick(job, l) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                T("Больничный, пособие", 15, 700)
                                Sub("${days(l.days)} · отдельно: ${dayMonth(minOf(sp.employerDate, sp.sfrDate.takeIf { sp.sfrDays > 0 } ?: sp.employerDate))}" + if (sp.sfrDays > 0) " и ${dayMonth(maxOf(sp.employerDate, sp.sfrDate))}" else "")
                            }
                            T(money(sp.net), 15, 700); Ic("chev", C.faint, 16)
                        }
                    }
                }
                f.ref.startsWith("bonus") -> {
                    val once = engine.onceBonuses(job).firstOrNull { engine.onceRef(job, it) == f.ref }
                    if (once == null) Sub("Премия больше не входит в условия работы.")
                    else {
                        val b = once.bonus
                        val tx = engine.onceTax(job, once)
                        val held = engine.withholdOf(job, f.ref, f.date)
                        Row { T("Премия «${b.name}»", 15, 700, modifier = Modifier.weight(1f)); Sub("разовая, ${dayMonth(f.date)} ${f.date.y}") }
                        Kv(buildList {
                            add("Премия, сумма" to money(once.main))
                            if (once.district > 0) add("Районный и северная" to money(once.district))
                        })
                        Divider()
                        Kv(buildList {
                            add("Начислено" to money(once.gross))
                            add((if (Ndfl.rates(tx.year.mainFrom, tx.year.mainTo, Ndfl.MAIN).size > 1) "НДФЛ" else "НДФЛ ${fmtBp(Ndfl.rates(tx.year.mainFrom, tx.year.mainTo, Ndfl.MAIN).first())}") to money(-tx.main))
                            if (once.district > 0) add("НДФЛ, районная база" to money(-tx.district))
                            addAll(withholdRows(held))
                            add("К выплате" to money(held?.left ?: (once.gross - tx.main - tx.district)))
                        }, total = true)
                        Sub(baseLine("Основная база", tx.year.mainFrom, tx.year.mainTo, Ndfl.MAIN), size = 12)
                        if (once.district > 0) Sub(baseLine("Районная база", tx.year.districtFrom, tx.year.districtTo, Ndfl.DISTRICT), size = 12)
                        Sub("Налог считается по накопленной с 1 января базе на день выплаты. ${if (b.withCoefficients) "Районный коэффициент и северная надбавка начислены на премию." else "Районный и северная на премию не начисляются."}", size = 12)
                        WithholdCutNote(held)
                    }
                }
                f.ref.startsWith("advance") -> {
                    val ym = parts.getOrNull(2)?.split('-')?.let { YearMonth(it[0].toInt(), it[1].toInt()) } ?: f.date.ym
                    val s = engine.slip(job, ym)
                    Row { T("Аванс", 15, 700, modifier = Modifier.weight(1f)); Sub("${monthLow(ym)}, дни 1–15") }
                    val held = engine.withholdOf(job, f.ref, f.date)
                    Kv(listOf("Оклад и надбавки за 1–15 число" to money(s.advanceGross), "НДФЛ при выплате" to money(-s.advanceNdfl)) + rcRows + withholdRows(held) +
                        listOf("К выплате" to money(held?.left ?: s.advanceNet)), total = true)
                    Sub("Премия начисляется в зарплату за месяц, в аванс не входит.", size = 12)
                    RecalcNote(rc)
                    WithholdCutNote(held)
                }
                else -> {
                    val v = vacPay
                    if (v != null) {
                        val basis = engine.avgBasis(job, v.vacation)
                        val workdays = (0 until v.days).count { job.schedule.scheduled(engine.cal, v.vacation.start.plusDays(it.toLong())) }
                        Row { T("Отпуск ${vacRange(v.vacation)}", 15, 700, modifier = Modifier.weight(1f)); Sub("${v.days} ${plural(v.days, "календарный день", "календарных дня", "календарных дней")}, рабочих $workdays") }
                        val held = engine.withholdOf(job, f.ref, f.date)
                        val earned12 = engine.earnings12(job, v.vacation)
                        Kv(listOfNotNull(if (earned12 > 0 && (basis == Engine.AvgBasis.MANUAL || basis == Engine.AvgBasis.PERIOD)) "Начислено за расчётный период" to money(earned12) else null) +
                            listOf("Средний дневной заработок" to money(v.avgDaily), "× ${days(v.days)} отпуска" to money(v.gross), "НДФЛ" to money(-v.ndfl)) + rcRows + withholdRows(held) +
                            listOf("К выплате" to money(held?.left ?: v.net)), total = true)
                        val entered = engine.earningsBeforeIn(job, v.vacation)
                        if (entered > 0) Sub(if (entered == earned12) "Всё это вы ввели за месяцы до начала учёта." else "В том числе ${money(entered)} вы ввели за месяцы до начала учёта.", size = 12)
                        RecalcNote(rc)
                        WithholdCutNote(held)
                        Sub(when (basis) {
                            Engine.AvgBasis.MANUAL -> "Средний дневной = начислено за 12 месяцев до отпуска / 12 / 29,3 (введено вручную)"
                            Engine.AvgBasis.PERIOD -> "Средний дневной = начислено за 12 месяцев до отпуска / 12 / 29,3 (по расчётам приложения; месяцы с другим отпуском и до начала работы считаются по отработанным дням; повышение для всех увеличивает прежние месяцы)"
                            Engine.AvgBasis.MONTH -> "Заработка за 12 месяцев нет: средний дневной считается по дням, отработанным в месяце отпуска до его начала"
                            Engine.AvgBasis.SALARY -> "Заработка за 12 месяцев и до отпуска нет: средний дневной = оклад с районным и северными / 29,3"
                        } + ". Приходят за 3 дня до начала отпуска.", size = 12)
                    }
                }
            }
        }
        lessSalary?.let { l ->
            Note("Зарплата ${dayMonth(l.date)} будет меньше обычного: ${money(l.was)} вместо ${money(l.normal)}. ${l.workdays} ${plural(l.workdays, "рабочий день", "рабочих дня", "рабочих дней")} ${GEN[l.month - 1]} оплачены отпускными ${dayMonth(l.paid)}. План уже это учёл.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Данные о работе", onClick = onWork); Btn2("Закрыть", onClick = onClose) }
    }
}
