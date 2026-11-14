package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/**
 * Работа в «Моих данных» (задача №2, макеты WorkPay и WorkHistory): текущие условия, «Работаю с»,
 * изменение условий с даты, индексация и история. Прошлые записи не меняются: любая правка добавляет запись с даты.
 */

private fun dateFull(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"
private fun dateShort(d: Date) = "${d.d} ${SHORT[d.m - 1]} ${d.y}"
private fun ruble(k: Kop) = if (Privacy.hidden) "•••" else fmtExact(k)
private fun records(n: Int) = "$n ${plural(n, "запись", "записи", "записей")}"

/** Процент из ввода в базисных пунктах: «5» → 500, «5,5» → 550; пусто → 0; мусор → null. */
private fun bpOf(s: String): Int? = if (s.isBlank()) 0 else parseRub(s)?.toInt()
/** Районный коэффициент из ввода: «1,2» → 2000, «1,15» → 1500, «1» или пусто → 0; меньше 1 → null. */
private fun coefOf(s: String): Int? = if (s.isBlank()) 0 else parseRub(s)?.let { (it - 100) * 100 }?.toInt()?.takeIf { it >= 0 }
private fun bpField(bp: Int) = if (bp > 0) fmtBp(bp).removeSuffix("%") else ""

/** Лист работы: текущие условия, «Работаю с», кнопки изменения и ссылка на историю. */
@Composable
fun WorkSheet(model: AppModel, job: Job, onClose: () -> Unit, onHistory: () -> Unit, onChange: () -> Unit, onIndex: () -> Unit, onAll: () -> Unit, onCal: () -> Unit = {}) {
    val today = model.today
    val t = job.termsAt(today)
    var editStart by remember { mutableStateOf(false) }
    var calOpen by remember { mutableStateOf(false) }
    Sheet(onClose) {
        H1(job.name)
        Sub("Условия действуют с даты. Прошлые месяцы не меняются.")
        Well(gap = 6) {
            Kv(buildList {
                add("Оклад · с ${dateFull(t.from)}" to ruble(t.salary))
                add("Районный коэффициент" to fmtCoef(t.districtBp))
                add("Северная надбавка" to (if (t.northBp > 0) fmtBp(t.northBp) else "нет"))
                t.bonuses.forEach { add("Премия «${it.name}»" to ((if (it.fixed > 0) ruble(it.fixed) else fmtBp(it.bp)) + if (it.guaranteed) "" else " · без гарантии")) }
                add("Аванс" to "${t.advanceDay}-го")
                add("Зарплата" to "${t.salaryDay}-го")
            })
            // Срок и база каждой премии: в таблице только размер.
            t.bonuses.forEach { Sub("«${it.name}»: ${bonusWhen(it).replaceFirstChar { c -> c.lowercase() }}" + (if (it.fixed > 0) "" else ", ${bonusBase(it)}"), size = 12) }
        }

        val start = job.startedAt
        if (start == null && !editStart) {
            Well(gap = 6) {
                T("Работаю с", 15, 700)
                Sub("Не указано. Отпускные возьмут все 12 месяцев перед отпуском.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Указать дату", "cal", onClick = { editStart = true; calOpen = true }) }
            }
        } else {
            DateField(start ?: today, today, calOpen, { calOpen = !calOpen }, "Работаю с", year = true) { model.setWorkStart(job.id, it); calOpen = false }
            Sub(if (start != null) "${dateFull(start)}. Отпускные и средний заработок не берут месяцы до этой даты." else "Выберите день, с которого вы работаете.")
            if (start != null) T("Убрать дату", 14, color = C.muted, modifier = Modifier.clickable { model.setWorkStart(job.id, null); editStart = false; calOpen = false }.padding(vertical = 6.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Изменить с даты", "plus", onClick = onChange)
            Btn2("Индексация", "up", onClick = onIndex)
        }

        // Страховой стаж для больничного: от него зависит процент пособия.
        var sYears by remember(job.id) { mutableStateOf(job.seniorityMonths?.let { (it / 12).toString() } ?: "") }
        var sMonths by remember(job.id) { mutableStateOf(job.seniorityMonths?.let { (it % 12).toString() } ?: "") }
        fun commitSeniority() = model.setSeniority(job.id, if (sYears.isBlank() && sMonths.isBlank()) null else (sYears.toIntOrNull() ?: 0) * 12 + (sMonths.toIntOrNull() ?: 0))
        Well(gap = 6) {
            T("Страховой стаж", 15, 700)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { TextIn(sYears, { s -> sYears = s.filter(Char::isDigit).take(2); commitSeniority() }, "0", number = true, suffix = "лет") }
                Column(Modifier.weight(1f)) { TextIn(sMonths, { s -> sMonths = s.filter(Char::isDigit).take(2); commitSeniority() }, "0", number = true, suffix = "мес.") }
            }
            val m = job.seniorityMonths
            Sub(when {
                m == null -> "Не указан: больничный считается как 60%. Укажите стаж, пособие может быть больше."
                m < SickRules.SHORT_SENIORITY_MONTHS -> "Стаж меньше 6 месяцев: пособие не больше МРОТ за месяц, ${fmtBp(SickRules.pctBp(m))} среднего заработка."
                else -> "Пособие по больничному ${fmtBp(SickRules.pctBp(m))} среднего заработка."
            })
            Sub("До 5 лет 60%, 5–8 лет 80%, от 8 лет 100%.", size = 12)
        }

        // Доход с 1 января до начала учёта: от него зависит ставка НДФЛ (накопленная база, задача №27).
        var yMain by remember(job.id) { mutableStateOf(if (job.yearBaseMain > 0) amountText(job.yearBaseMain) else "") }
        var yDistrict by remember(job.id) { mutableStateOf(if (job.yearBaseDistrict > 0) amountText(job.yearBaseDistrict) else "") }
        fun commitYearBase() = model.setYearBase(job.id, parseRub(yMain) ?: 0, parseRub(yDistrict) ?: 0)
        val tracking = model.profile.startMonth.first
        Well(gap = 6) {
            T("Доход с 1 января до начала учёта", 15, 700)
            if (model.profile.startMonth.m == 1) Sub("Учёт идёт с 1 января: до него в этом году дохода нет, вводить нечего.")
            else {
                Sub("Всё, что выплачено с 1 января до ${dayMonth(tracking)}: зарплата, отпускные, пособия. От этой суммы зависит ставка НДФЛ.")
                AmountInput(yMain, { yMain = it; commitYearBase() }, label = "Основная база: оклад, премии, отпускные, пособия", focus = false)
                AmountInput(yDistrict, { yDistrict = it; commitYearBase() }, label = "Районная база: районный коэффициент и северная надбавка", focus = false)
                job.beforeAt?.takeIf { it != model.profile.startMonth }?.let { Sub("Введено на ${monthLow(it)} ${it.y}: на точку отсчёта база пересчитана по выплатам между ними.", size = 12) }
                if (start != null && start >= tracking) Sub("Вы работаете с ${dateFull(start)}, это не раньше начала учёта: эти суммы не берутся.", size = 12)
            }
        }

        // Заработок за месяцы до начала учёта: нужен среднему заработку отпусков, пока приложение не накопило свои расчёты (задача №16).
        val prior = remember(job.startedAt, tracking) { model.engine.priorMonths(job.copy(earningsBefore = 1)) }
        if (prior.isNotEmpty()) {
            var before by remember(job.id) { mutableStateOf(if (job.earningsBefore > 0) amountText(job.earningsBefore) else "") }
            Well(gap = 6) {
                T("Заработок до начала учёта", 15, 700)
                Sub("Месяцы с ${monthLow(prior.first())} ${prior.first().y} по ${monthLow(prior.last())} ${prior.last().y} (${prior.size}) приложение не считало. Введите, сколько вы получили за них без отпускных и больничных: сумма войдёт в средний заработок для отпускных.")
                AmountInput(before, { before = it; model.setEarningsBefore(job.id, parseRub(it) ?: 0) }, label = "Заработок за эти месяцы", focus = false)
                Sub(if (job.earningsBefore > 0) "Считаем по введённой сумме." else "Не введено: приложение считает эти месяцы по окладу.", size = 12)
            }
        }

        CardBox(gap = 0, padV = 2, padH = 12) {
            Li(56, divider = false, onClick = onCal) {
                Ic("cal", C.accent, 20)
                Column(Modifier.weight(1f)) {
                    T("Мой календарь", 15, 600)
                    Sub("больничный, без сохранения, сверхурочные")
                }
                Ic("chev", C.faint, 16)
            }
        }

        val next = job.terms.filter { it.from > today }.minByOrNull { it.from }
        CardBox(gap = 0, padV = 2, padH = 12) {
            Li(56, divider = false, onClick = onHistory) {
                Ic("history", C.accent, 20)
                Column(Modifier.weight(1f)) {
                    T("История условий", 15, 600)
                    Sub(records(job.terms.size) + (next?.let { " · с ${dateShort(it.from)} будет изменение" } ?: ""))
                }
                Ic("chev", C.faint, 16)
            }
        }
        JobEndBlock(model, job, onClose)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Все настройки работы", "gear", onClick = onAll) }
        Sub("Режим, дни выплат, удержания, отпуск.")
    }
}

/** История условий: записи от новой к старой, у каждой что изменилось. Будущие помечены «будет». */
@Composable
fun WorkHistorySheet(model: AppModel, job: Job, onClose: () -> Unit, onChange: () -> Unit, onIndex: () -> Unit) {
    val today = model.today
    val list = job.terms.sortedBy { it.from }
    Sheet(onClose) {
        H1("История условий")
        Sub("${job.name} · каждое изменение действует с даты")
        CardBox(gap = 0, padV = 0, padH = 14) {
            list.indices.reversed().forEach { i ->
                val r = list[i]
                val prev = list.getOrNull(i - 1)
                val future = r.from > today
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    T(dateShort(r.from), 12, 700, C.soft, Modifier.width(76.dp).padding(top = 2.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (prev == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(if (job.startedAt == r.from) "Приём на работу" else "Первые условия", 15, modifier = Modifier.weight(1f))
                                if (future) Tag("будет", C.accent, C.selected)
                            }
                            T(termsSummary(r), 14, 700)
                        } else {
                            val changes = termsDiff(prev, r)
                            if (changes.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                                Sub("Без изменений", Modifier.weight(1f))
                                if (future) Tag("будет", C.accent, C.selected)
                            }
                            changes.forEachIndexed { k, c ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        T(c.title, 15, modifier = Modifier.weight(1f))
                                        if (future && k == 0) Tag("будет", C.accent, C.selected)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (c.old != null) Sub("${c.old} →")
                                        T(c.new, 15, 700)
                                    }
                                }
                            }
                        }
                        if (prev != null && r.raiseForAll && r.salary > prev.salary) Sub("Повышение для всех сотрудников", size = 12)
                    }
                }
                if (i > 0) Divider()
            }
        }
        Lbl("ЧТО ДОБАВИТЬ")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Изменить с даты", "plus", onClick = onChange)
            Btn2("Индексация", "up", onClick = onIndex)
        }
        Sub("Прошлые записи не меняются: новая запись начинается с выбранной даты.")
    }
}

/**
 * Прошлая дата: что придёт строкой «Перерасчёт» и когда (задача №28). Считает ядро на копии данных: новое сравнивается с тем,
 * что к выплате уже стояло, поэтому показывается только разница от этой правки.
 */
@Composable
private fun RecalcEffect(model: AppModel, job: Job, changed: Job) {
    val after = Engine(model.profile.copy(jobs = model.profile.jobs.map { if (it.id == job.id) changed else it }))
    val before = model.engine.recalcPayments(job).flatMap { p -> p.recalc.map { (p.ref to it.key) to it.gross } }.toMap()
    val rows = after.recalcPayments(changed).flatMap { p -> p.recalc.map { r -> Triple(p, r, r.gross - (before[p.ref to r.key] ?: 0L)) } }.filter { it.third > 0 }
    InfoBox {
        if (rows.isEmpty()) {
            T("Перерасчёта нет", 14, 700)
            Sub("Выплаты, которые уже пришли, остаются как были. По этой правке ничего не добавится.", size = 12)
        } else {
            rows.groupBy { it.first.ref }.values.forEach { g ->
                val pay = g.first().first
                T("Перерасчёт ${g.joinToString(", ") { recalcFor(it.second) }}", 14, 700)
                Kv(g.map { "Доплата ${recalcFor(it.second)} до НДФЛ" to ruble(it.third) } + listOf("НДФЛ с доплаты" to ruble(-g.sumOf { it.second.ndfl }), "На руки" to ruble(g.sumOf { it.second.net })), total = true)
                Sub("Придёт ${dateFull(pay.date)} вместе с выплатой «${pay.title.lowercase()}». Выплаты за прошлые месяцы остаются как были.", size = 12)
            }
        }
    }
}

/** Было и станет начислено за месяц даты изменения; если дата внутри месяца, месяц делится по дням. */
@Composable
private fun MonthEffect(model: AppModel, job: Job, changed: Job, date: Date) {
    if (date < model.today) { RecalcEffect(model, job, changed); return }
    val ym = date.ym
    val was = model.engine.slip(job, ym).gross
    val now = Engine(model.profile.copy(jobs = model.profile.jobs.map { if (it.id == job.id) changed else it })).slip(changed, ym).gross
    InfoBox {
        T("Начислено за ${monthLow(ym)}", 14, 700)
        Kv(listOf("Было" to ruble(was), "Станет" to ruble(now)))
        Sub(if (date.d > 1) "Месяц делится по дням: до ${date.d - 1}-го по прежним условиям, с ${date.d}-го по новым." else "Весь месяц по новым условиям.", size = 12)
    }
}

/** Общие подсказки к дате: прошлое, запись на эту дату, записи после неё. */
@Composable
private fun DateNotes(model: AppModel, job: Job, date: Date) {
    if (model.pastRecordAt(job.id, date)) Note("На эту дату запись уже есть, а прошлое не меняется. Выберите другую дату.")
    else if (date < model.today) Note("Дата в прошлом: выплаты, которые уже пришли, остаются как были. Разница придёт отдельной строкой «Перерасчёт» с ближайшей зарплатой.", "info")
    else if (job.terms.any { it.from == date }) Note("На эту дату запись уже есть, она заменится.", "info")
    job.laterThan(date).minByOrNull { it.from }?.let { Note("Дальше уже есть запись с ${dateFull(it.from)}. Она останется со своими значениями.", "info") }
}

/**
 * «Изменить с даты» (макет WorkPay, кнопка «Изменится с даты»): оклад, районный, северная, премии.
 * Новая запись берёт условия, действовавшие на выбранную дату, и меняет только то, что вы изменили.
 */
@Composable
fun WorkChangeSheet(model: AppModel, job: Job, onClose: () -> Unit, date0: Date? = null, salary0: String? = null) {
    val today = model.today
    var date by remember { mutableStateOf(date0 ?: today) }
    var calOpen by remember { mutableStateOf(false) }
    // Основа формы — условия на выбранную дату; при смене даты поля заполняются заново.
    val base = job.termsAt(date)
    val preset = salary0 != null && date == date0
    var salary by remember(date) { mutableStateOf(if (preset) salary0.orEmpty() else amountText(base.salary)) }
    var coef by remember(date) { mutableStateOf(if (base.districtBp > 0) fmtCoef(base.districtBp) else "") }
    var north by remember(date) { mutableStateOf(bpField(base.northBp)) }
    val bonus = remember(date) { mutableStateListOf<String>().apply { base.bonuses.forEach { add(if (it.fixed > 0) amountText(it.fixed) else bpField(it.bp)) } } }
    var forAll by remember { mutableStateOf(false) }

    val newSalary = parseRub(salary) ?: 0L
    val coefBp = coefOf(coef)
    val northBp = bpOf(north)
    // Новое значение каждой премии: для суммы копейки, для процента базисные пункты; null — не разобрано.
    val bonusNew = bonus.mapIndexed { i, txt -> if (base.bonuses.getOrNull(i)?.fixed.let { it != null && it > 0 }) parseRub(txt.replace(" ", "")) else bpOf(txt)?.toLong() }
    val bonusOld = base.bonuses.map { if (it.fixed > 0) it.fixed else it.bp.toLong() }
    val valid = newSalary > 0 && coefBp != null && northBp != null && bonusNew.all { it != null }
    val raise = newSalary > base.salary
    val changed = valid && !model.pastRecordAt(job.id, date) && (newSalary != base.salary || coefBp != base.districtBp || northBp != base.northBp ||
        bonusNew.indices.any { bonusNew[it] != bonusOld[it] })
    val edit: (JobTerms) -> JobTerms = { t ->
        t.copy(
            salary = if (newSalary != base.salary) newSalary else t.salary,
            districtBp = if (coefBp != null && coefBp != base.districtBp) coefBp else t.districtBp,
            northBp = if (northBp != null && northBp != base.northBp) northBp else t.northBp,
            bonuses = t.bonuses.map { b ->
                val k = base.bonuses.indexOfFirst { it.name == b.name }
                val nb = bonusNew.getOrNull(k)
                if (k < 0 || nb == null || nb == bonusOld[k]) b else if (b.fixed > 0) b.copy(fixed = nb) else b.copy(bp = nb.toInt())
            },
            raiseForAll = if (raise) forAll else t.raiseForAll,
        )
    }

    Sheet(onClose) {
        H1("Изменить с даты")
        Sub("${job.name}. Новая запись действует с выбранного дня. Выплаты, которые уже пришли, не меняются.")
        DateField(date, today, calOpen, { calOpen = !calOpen }, "С какой даты", year = true) { date = it; calOpen = false }
        AmountInput(salary, { salary = it }, label = "Оклад в месяц", focus = false)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Lbl("Районный коэффициент"); Spacer(Modifier.height(6.dp)); TextIn(coef, { coef = it }, "1,2", number = true) }
            Column(Modifier.weight(1f)) { Lbl("Северная надбавка"); Spacer(Modifier.height(6.dp)); TextIn(north, { north = it }, "0", number = true, suffix = "%") }
        }
        base.bonuses.forEachIndexed { i, b ->
            Column {
                Lbl(if (b.fixed > 0) "Премия «${b.name}», сумма до налога" else "Премия «${b.name}», % ${bonusBase(b)}"); Spacer(Modifier.height(6.dp))
                if (b.fixed > 0) TextIn(bonus[i], { bonus[i] = it }, "0", number = true, suffix = "₽") else TextIn(bonus[i], { bonus[i] = it }, "0", number = true, suffix = "%")
            }
        }
        if (raise) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Повышение для всех сотрудников", 15, 700)
                    Sub("Если повысили оклад всей организации или подразделению, средний заработок для отпускных вырастет на коэффициент. Личное повышение не отмечайте.", size = 12)
                }
                Toggle(forAll) { forAll = !forAll }
            }
        }
        DateNotes(model, job, date)
        if (changed) MonthEffect(model, job, job.changedFrom(date, today, edit), date)
        Spacer(Modifier.weight(1f))
        Btn("Сохранить", changed) { model.changeJobFrom(job.id, date, edit); onClose() }
    }
}

/** «Индексация»: процент и дата, новая запись с окладом × (1 + процент). */
@Composable
fun WorkIndexSheet(model: AppModel, job: Job, onClose: () -> Unit, pct0: String = "", date0: Date? = null) {
    val today = model.today
    var pctText by remember { mutableStateOf(pct0) }
    var date by remember { mutableStateOf(date0 ?: today.ym.next().first) }
    var calOpen by remember { mutableStateOf(false) }
    val bp = bpOf(pctText)?.takeIf { it in 1..10_000 }
    Sheet(onClose) {
        H1("Индексация")
        Sub("${job.name}. Оклад умножится на (1 + процент). Это новая запись с даты, прошлое не меняется.")
        Sub("Индексация считается повышением для всех сотрудников: средний заработок для отпускных вырастет на коэффициент.", size = 12)
        Column { Lbl("На сколько процентов"); Spacer(Modifier.height(6.dp)); TextIn(pctText, { pctText = it }, "например, 5", number = true, suffix = "%", active = true) }
        DateField(date, today, calOpen, { calOpen = !calOpen }, "С какой даты", year = true) { date = it; calOpen = false }
        DateNotes(model, job, date)
        if (bp != null) {
            val indexed = job.indexedFrom(date, bp, today)
            InfoBox {
                T("Оклад с ${dateFull(date)}", 14, 700)
                Kv(listOf("Сейчас" to ruble(job.termsAt(date).salary), "Станет, +${fmtBp(bp)}" to ruble(indexed.termsAt(date).salary)))
            }
            MonthEffect(model, job, indexed, date)
        }
        Spacer(Modifier.weight(1f))
        Btn("Проиндексировать", bp != null && !model.pastRecordAt(job.id, date)) { bp?.let { model.indexJob(job.id, date, it); onClose() } }
    }
}
