package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/**
 * Удержания в «Моих данных» (задача №4, макеты 4.17 «Виды удержаний» и 4.18 «Алименты»).
 * Удержание привязано к работе и считается с каждой выплаты от суммы после НДФЛ. Правка действует с даты:
 * прошлые выплаты считаются по прежним условиям.
 */

private fun whDate(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"

internal val WH_KINDS = listOf("alimony", "alimonyAdult", "writ", "union", "loan", "other")

internal fun whTitle(kind: String) = when (kind) {
    "alimony" -> "Алименты на детей"; "alimonyAdult" -> "Алименты совершеннолетним"; "writ" -> "Исполнительный лист"; "union" -> "Профсоюзные взносы"; "loan" -> "Заём работодателю"; else -> "Своё удержание"
}

private fun whHint(kind: String) = when (kind) {
    "alimony" -> "доля дохода или твёрдая сумма · до 70% выплаты"
    "alimonyAdult" -> "супруг, родители, нетрудоспособный ребёнок · до 50%"
    "writ" -> "долги, кредиты, штрафы по решению суда · до 50%"
    "union" -> "обычно 1% от начисленного"
    "loan" -> "возврат работодателю · до 20% за раз"
    else -> "ДМС, пенсионные взносы, питание, абонемент"
}

private fun whIcon(kind: String) = when (kind) { "alimony" -> "kid"; "alimonyAdult" -> "user"; "writ" -> "bank"; "union" -> "user"; "loan" -> "swap"; else -> "heart" }
private fun whColor(kind: String) = when (kind) { "alimony", "alimonyAdult" -> C.amber; "writ" -> C.red; "union" -> C.accent; "loan" -> C.muted; else -> C.violet }

private fun shareText(a: Int, b: Int) = if (a == 0) "закончатся" else "$a/$b · ${(100 * a + b / 2) / b}%"
private fun kidsWord(n: Int) = when (n) { 1 -> "один ребёнок"; 2 -> "двое детей"; 3 -> "трое детей"; else -> "$n ${plural(n, "ребёнок", "ребёнка", "детей")}" }

/** Коротко о размере и сроке: «доля по закону 1/3 · до 14 мая 2029». */
internal fun withholdSummary(w: Withhold, today: Date): String = buildList {
    add(when {
        w.law -> Withholds.lawShare(Withholds.minors(w, today)).let { (a, b) -> if (a == 0) "детей до 18 лет нет" else "доля по закону $a/$b" }
        w.bp > 0 && w.fixed > 0 -> "${fmtBp(w.bp)} и ${fmtExact(w.fixed)} ₽ в месяц"
        w.bp > 0 -> fmtBp(w.bp) + if (w.afterTax) " после НДФЛ" else " от начисленного"
        else -> "${fmtExact(w.fixed)} ₽ в месяц"
    })
    val from = w.from
    val until = w.until
    if (from != null && from > today) add("с ${whDate(from)}")
    if (until != null) add(if (until < today) "закончилось ${whDate(until)}" else "до ${whDate(until)}")
    if (w.self) add("плачу сам, ${w.payDay}-го")
}.joinToString(" · ")

/** Строка удержания работы: значок, название, размер и срок. */
@Composable
private fun WithholdRow(job: Job, w: Withhold, today: Date, showJob: Boolean, divider: Boolean, onClick: () -> Unit) {
    val ended = w.until?.let { it < today } == true
    Li(56, divider = divider, onClick = onClick) {
        Ic(whIcon(w.kind), if (ended) C.faint else whColor(w.kind), 20)
        Column(Modifier.weight(1f)) {
            T(w.name, 15, 600, if (ended) C.muted else C.text, lines = 1)
            Sub(withholdSummary(w, today) + if (showJob) " · ${job.name}" else "")
        }
        Ic("chev", C.faint, 16)
    }
}

/** Блок «Удержания» для экрана «Мои данные»: строки всех работ. */
@Composable
fun WithholdsBlock(p: Profile, today: Date, onOpen: (String, String) -> Unit) {
    val rows = p.jobs.flatMap { j -> j.withholdLines(today).map { j to it } }
    CardBox(gap = 0, padV = 2, padH = 12) {
        if (rows.isEmpty()) Li(52, false) { Sub("Удержаний нет") }
        rows.forEachIndexed { k, (j, w) -> WithholdRow(j, w, today, p.jobs.size > 1, k < rows.lastIndex) { onOpen(j.id, w.key) } }
    }
}

/** Экран 4.17: что уже настроено и какие бывают удержания. */
@Composable
fun WithholdsSheet(model: AppModel, onClose: () -> Unit, onOpen: (String, String) -> Unit, onNew: (String) -> Unit) {
    val p = model.profile
    val today = model.today
    Sheet(onClose) {
        H1("Удержания")
        Sub("что вычитают из зарплаты до того, как деньги придут")
        if (p.jobs.isEmpty()) {
            InfoBox { T("Сначала добавьте работу", 16, 700); Sub("удержания привязаны к работе: у каждой свои выплаты") }
            return@Sheet
        }
        if (p.jobs.all { it.withholds.isEmpty() }) {
            InfoBox { T("Удержаний нет", 16, 700); Sub("добавьте, если в расчётном листке есть такие строки") }
        } else p.jobs.forEach { j ->
            val lines = j.withholdLines(today)
            if (lines.isNotEmpty()) {
                if (p.jobs.size > 1) Lbl(j.name.uppercase())
                CardBox(gap = 0, padV = 2, padH = 12) {
                    lines.forEachIndexed { k, w -> WithholdRow(j, w, today, false, k < lines.lastIndex) { onOpen(j.id, w.key) } }
                }
            }
        }
        Lbl("КАКИЕ БЫВАЮТ")
        CardBox(gap = 0, padV = 2, padH = 12) {
            WH_KINDS.forEachIndexed { k, kind ->
                Li(64, divider = k < WH_KINDS.lastIndex, onClick = { onNew(kind) }) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(whIcon(kind), whColor(kind), 20) }
                    Column(Modifier.weight(1f)) { T(whTitle(kind), 15, 700); Sub(whHint(kind)) }
                    Ic("plus", C.accent, 18, 2.4f)
                }
            }
        }
        InfoBox {
            Sub("Каждое удержание привязано к работе и считается от каждой выплаты после НДФЛ: аванса, зарплаты, отпускных, больничных. " +
                "Пределы по ст. 138 ТК: обычно не больше 20% за раз, по исполнительным документам 50%, по алиментам на несовершеннолетних детей 70%. " +
                "Если требований несколько, первыми удерживаются алименты. Профсоюз считается от начисленного, он и своё удержание по вашему заявлению в предел не входят. " +
                "Если платите сами, выплата не уменьшается, а в плане появляется платёж.", size = 14, color = C.text)
        }
    }
}

// ---------- Форма удержания ----------

private fun defaultName(kind: String) = when (kind) {
    "alimony" -> "Алименты"; "alimonyAdult" -> "Алименты совершеннолетним"; "writ" -> "Исполнительный лист"; "union" -> "Профсоюзные взносы"; "loan" -> "Заём работодателю"; else -> "Удержание"
}

private fun limitText(kind: String, severe: Boolean) = when {
    kind == "alimony" || (kind == "writ" && severe) -> "Предел по ст. 138 ТК: до 70% выплаты после НДФЛ. Удерживается в первую очередь."
    kind == "alimonyAdult" -> "Предел по ст. 138 ТК: до 50% выплаты после НДФЛ. Удерживается в первую очередь."
    kind == "writ" -> "Предел по ст. 138 ТК: до 50% выплаты после НДФЛ."
    kind == "loan" -> "Предел по ст. 138 ТК: до 20% выплаты после НДФЛ за раз."
    kind == "union" -> "Считается от начисленного с выплаты. По вашему заявлению: в предел не входит."
    else -> "Удерживается по вашему заявлению: в предел не входит."
}

private fun defaultBirth(today: Date) = Date(today.y - 5, today.m, minOf(today.d, Date.daysIn(today.y - 5, today.m)))

/** Процент из ввода в базисных пунктах: «25» → 2500, «1,5» → 150; пусто или мусор → null. */
private fun pctBp(s: String): Int? = parseRub(s)?.toInt()

private data class PreviewRow(val label: String, val date: Date, val taken: Kop, val cut: Kop, val recalc: List<RecalcPart> = emptyList())

private fun payWord(ref: String) = when {
    ref.startsWith("advance") -> "С аванса"
    ref.startsWith("vacation") -> "С отпускных"
    ref.startsWith("bonus") -> "С премии"
    ref.startsWith("sick") -> if (ref.endsWith(":sfr")) "С больничного, СФР" else "С больничного"
    else -> "С зарплаты"
}

/**
 * Что удержится в ближайшем месяце с удержаниями при выбранных настройках: считается ядром на копии данных.
 * [key] — строка, которую правят с даты [from]; null — новая строка.
 */
private fun withholdPreview(p: Profile, jobId: String, key: String?, w: Withhold, from: Date, today: Date): Pair<YearMonth, List<PreviewRow>>? {
    val job = p.jobs.firstOrNull { it.id == jobId } ?: return null
    val id = key ?: "preview"
    val changed = if (key == null) job.withholdAdded(w.copy(id = id, from = from), today) else job.withholdChangedFrom(key, from, w, today)
    val e = Engine(p.copy(jobs = p.jobs.map { if (it.id == jobId) changed else it }))
    var ym = from.ym
    for (step in 0 until 4) {
        if (w.self) {
            val flows = e.fixed(ym).filter { it.ref == "wh:$jobId:$id" && it.date >= from }
            if (flows.isNotEmpty()) return ym to flows.groupBy { it.date }.map { (d, fs) -> PreviewRow("Платёж", d, fs.sumOf { it.amount }, 0L) }
            ym = ym.next()
            continue
        }
        val pays = e.jobPayments(changed, ym).sortedBy { it.date }
        val rows = pays.mapNotNull { pay ->
            val line = e.withhold(changed, pay, pays).lines.firstOrNull { it.withhold.key == id }
            if (line == null || (pay.date < from && line.recalc.isEmpty()) || line.taken <= 0) null else PreviewRow(payWord(pay.ref), pay.date, line.taken, line.cut, line.recalc)
        }
        if (rows.isNotEmpty()) return ym to rows
        ym = ym.next()
    }
    return null
}

/** Дети и доля по закону на каждую дату: «Сейчас двое детей: 1/3 · 33%», «С 14 мая 2029: один ребёнок, 1/4 · 25%». */
private fun lawSchedule(kids: List<Child>, from: Date): List<Pair<String, String>> {
    if (kids.isEmpty()) return emptyList()
    val w = Withhold("alimony", "Алименты", children = kids, law = true)
    val out = ArrayList<Pair<String, String>>()
    val now = Withholds.minors(w, from)
    out += "Сейчас ${if (now == 0) "детей до 18 лет нет" else kidsWord(now)}" to shareText(Withholds.lawShare(now).first, Withholds.lawShare(now).second)
    kids.map { it.adultOn }.filter { it > from }.distinct().sorted().forEach { d ->
        val n = Withholds.minors(w, d)
        val (a, b) = Withholds.lawShare(n)
        out += (if (n == 0) "С ${whDate(d)}" else "С ${whDate(d)}: ${kidsWord(n)}") to shareText(a, b)
    }
    return out
}

@Composable
private fun KidEditor(index: Int, c: Child, today: Date, onChange: (Child) -> Unit, onRemove: (() -> Unit)?) {
    var name by remember(index) { mutableStateOf(c.name) }
    var dd by remember(index) { mutableStateOf(c.birth.d.toString()) }
    var mm by remember(index) { mutableStateOf(c.birth.m.toString()) }
    var yy by remember(index) { mutableStateOf(c.birth.y.toString()) }
    fun push() {
        val y = yy.toIntOrNull(); val m = mm.toIntOrNull(); val d = dd.toIntOrNull()
        val birth = if (y != null && m != null && d != null && y in 1950..today.y && m in 1..12 && d in 1..Date.daysIn(y, m)) Date(y, m, d) else c.birth
        onChange(Child(name, birth))
    }
    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextIn(name, { name = it; push() }, "Имя ребёнка")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { TextIn(dd, { dd = it.filter(Char::isDigit).take(2); push() }, "день", number = true) }
            Column(Modifier.weight(1f)) { TextIn(mm, { mm = it.filter(Char::isDigit).take(2); push() }, "месяц", number = true) }
            Column(Modifier.weight(1.3f)) { TextIn(yy, { yy = it.filter(Char::isDigit).take(4); push() }, "год", number = true) }
        }
        Sub("День рождения: день, месяц, год", size = 12)
        if (onRemove != null) T("Убрать ребёнка", 14, color = C.red, modifier = Modifier.clickable(onClick = onRemove).padding(vertical = 4.dp))
    }
}

/**
 * Форма удержания (экран 4.18 для алиментов; для остальных видов те же блоки без детей).
 * [key] — ключ строки для правки или «new:вид» для новой. Правка и новая строка действуют с выбранной даты.
 * [open0] — какой ребёнок раскрыт сразу, [ask0] — сразу спросить «Закончить?» (для снимков).
 */
@Composable
fun WithholdSheet(model: AppModel, jobId: String, key: String, onClose: () -> Unit, open0: Int? = null, ask0: Boolean = false, from0: Date? = null) {
    val p = model.profile
    val today = model.today
    val isNew = key.startsWith("new:")
    var jid by remember { mutableStateOf(p.jobs.firstOrNull { it.id == jobId }?.id ?: p.jobs.firstOrNull()?.id ?: "") }
    val line = if (isNew) null else p.jobs.firstOrNull { it.id == jobId }?.withholdLines(today)?.firstOrNull { it.key == key }
    val kind = line?.kind ?: key.removePrefix("new:")
    val job = p.jobs.firstOrNull { it.id == jid }
    if (job == null || (!isNew && line == null)) {
        Sheet(onClose) { H1("Удержание"); Sub("Эта строка уже убрана или работа закрыта.") }
        return
    }

    val opts = when (kind) {
        "alimony" -> listOf("Доля по закону", "Твёрдая сумма", "Своя доля")
        "union" -> listOf("Процент", "Сумма в месяц")
        else -> listOf("Сумма в месяц", "Процент")
    }
    fun startMode(): Int {
        val w = line ?: return 0
        return when (kind) {
            "alimony" -> if (w.law) 0 else if (w.bp > 0) 2 else 1
            "union" -> if (w.bp > 0 || w.fixed == 0L) 0 else 1
            else -> if (w.bp > 0 && w.fixed == 0L) 1 else 0
        }
    }
    var mode by remember { mutableStateOf(startMode()) }
    var name by remember { mutableStateOf(line?.name ?: defaultName(kind)) }
    var amount by remember { mutableStateOf(line?.fixed?.takeIf { it > 0 }?.let { amountText(it) } ?: "") }
    var pctText by remember { mutableStateOf(line?.bp?.takeIf { it > 0 }?.let { bpText(it) } ?: if (kind == "union") "1" else "") }
    var payee by remember { mutableStateOf(line?.payee ?: "") }
    var severe by remember { mutableStateOf(line?.severe ?: false) }
    val kids = remember { mutableStateListOf<Child>().apply { addAll(line?.children ?: if (kind == "alimony") listOf(Child("Ребёнок", defaultBirth(today))) else emptyList()) } }
    var openKid by remember { mutableStateOf(open0) }
    var from by remember { mutableStateOf(from0 ?: today) }
    var fromOpen by remember { mutableStateOf(false) }
    var hasUntil by remember { mutableStateOf(line?.until?.let { it >= today } == true) }
    var until by remember { mutableStateOf(line?.until?.takeIf { it >= today } ?: today.plusDays(365)) }
    var untilOpen by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(ask0) }
    var self by remember { mutableStateOf(line?.self ?: false) }
    var payDayText by remember { mutableStateOf(line?.payDay?.takeIf { it > 0 }?.toString() ?: "27") }
    var onSfr by remember { mutableStateOf(line?.onSfr ?: false) }

    val sem = opts[mode]
    val byLaw = sem == "Доля по закону"
    val isFixed = sem == "Твёрдая сумма" || sem == "Сумма в месяц"
    val amt = parseRub(amount) ?: 0L
    val bp = pctBp(pctText) ?: 0
    val untilOk = !hasUntil || until >= from
    val canSelf = kind in listOf("alimony", "alimonyAdult", "writ", "loan")
    val canSfr = kind in listOf("alimony", "alimonyAdult", "writ")
    val payDay = payDayText.toIntOrNull()?.takeIf { it in 1..31 }
    val isSelf = canSelf && self
    val valid = (!isSelf || payDay != null) && name.isNotBlank() && (!isFixed || amt > 0) && (isFixed || byLaw || bp in 1..10_000) && (!byLaw || kids.isNotEmpty()) && untilOk
    val candidate = Withhold(
        kind, name.trim().ifEmpty { defaultName(kind) }, bp = if (byLaw || isFixed) 0 else bp, fixed = if (isFixed) amt else 0L, afterTax = kind != "union",
        id = line?.id ?: "", until = if (hasUntil) until else null, payee = if (kind == "alimony" || kind == "alimonyAdult") payee.trim() else "",
        children = if (kind == "alimony") kids.toList() else emptyList(), law = byLaw, severe = kind == "writ" && severe,
        self = isSelf, payDay = if (isSelf) payDay ?: 0 else 0, onSfr = canSfr && !isSelf && onSfr,
    )
    val blocked = !isNew && model.pastWithholdAt(jid, key, from)
    val preview = remember(candidate, from, jid, valid, blocked) { if (valid && !blocked) withholdPreview(p, jid, line?.key, candidate, from, today) else null }

    Sheet(onClose) {
        H1(if (isNew) whTitle(kind) else (line?.name ?: whTitle(kind)))
        Sub(whHint(kind))
        if (isNew && p.jobs.size > 1) Column {
            Lbl("С какой работы"); Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.jobs.take(3).forEach { j -> Chip(j.name, jid == j.id, Modifier.weight(1f), pad = 8) { jid = j.id } }
            }
        }

        if (kind != "alimony" && kind != "union") Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }, defaultName(kind)) }

        if (kind == "alimony") {
            Lbl("ДЕТИ")
            CardBox(gap = 0, padV = 2, padH = 12) {
                kids.forEachIndexed { i, c ->
                    Li(56, divider = true, onClick = { openKid = if (openKid == i) null else i }) {
                        Ic("kid", C.amber, 20)
                        Column(Modifier.weight(1f)) { T(c.name.ifBlank { "Ребёнок" }, 15, 600, lines = 1); Sub("18 лет: ${whDate(c.adultOn)}") }
                        Ic(if (openKid == i) "chevu" else "chevd", C.faint, 16)
                    }
                    if (openKid == i) KidEditor(i, c, today, { kids[i] = it }, if (kids.size > 1) ({ kids.removeAt(i); openKid = null }) else null)
                }
                Li(48, divider = false, onClick = { kids += Child("Ребёнок ${kids.size + 1}", defaultBirth(today)); openKid = kids.lastIndex }) {
                    Ic("plus", C.accent, 18); T("Ещё ребёнок", 15, 600, C.accent)
                }
            }
        }

        Lbl("СКОЛЬКО")
        Seg(opts, mode) { mode = it }
        if (byLaw) {
            Well(gap = 6) {
                Kv(lawSchedule(kids, from))
                Sub("1 ребёнок 1/4, двое 1/3, трое и больше 1/2 от выплаты после НДФЛ (ст. 81 СК). Доля сама меняется, когда ребёнку исполняется 18.", size = 12)
            }
        }
        if (isFixed) {
            AmountInput(amount, { amount = it }, label = "Сколько в месяц", focus = false)
            Sub("Удерживается один раз в месяц, с первой выплаты месяца.", size = 12)
        }
        if (!isFixed && !byLaw) {
            Column { Lbl(if (kind == "alimony") "Какая доля, %" else "Сколько процентов"); Spacer(Modifier.height(6.dp)); TextIn(pctText, { pctText = it }, "например, 25", number = true, suffix = "%") }
            Sub("От выплаты после НДФЛ, с каждой выплаты.", size = 12)
        }
        if (kind == "alimony" || kind == "alimonyAdult") Column { Lbl("Кому платить, имя"); Spacer(Modifier.height(6.dp)); TextIn(payee, { payee = it }, "по желанию") }
        if (kind == "writ") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Вред здоровью, смерть кормильца, ущерб от преступления", 15, 700)
                    Sub("Такие листы идут в первую очередь, предел 70%.", size = 12)
                }
                Toggle(severe) { severe = !severe }
            }
        }
        if (!isSelf) Sub(limitText(kind, kind == "writ" && severe), size = 13)

        if (canSelf) {
            Lbl("КТО УДЕРЖИВАЕТ")
            Seg(listOf("Работодатель", "Плачу сам"), if (self) 1 else 0) { self = it == 1 }
            if (self) {
                Column { Lbl("День платежа в месяце"); Spacer(Modifier.height(6.dp)); TextIn(payDayText, { payDayText = it.filter(Char::isDigit).take(2) }, "27", number = true, suffix = "-го") }
                Sub("Выплата работы не уменьшается. Каждый месяц в плане будет платёж на эту сумму, считается с доходов работы после НДФЛ.", size = 12)
            }
        }
        if (canSfr && !isSelf) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Удерживать и с пособия СФР", 15, 700)
                    Sub("Часть больничного, которую платит фонд. По умолчанию не удерживается.", size = 12)
                }
                Toggle(onSfr) { onSfr = !onSfr }
            }
        }

        DateField(from, today, fromOpen, { fromOpen = !fromOpen }, if (isNew) "Удерживать с даты" else "Изменить с даты", year = true) { from = it; fromOpen = false }
        if (blocked) Note("На эту дату запись уже есть, а прошлое не меняется. Выберите другую дату.")
        else if (from < today) Note("Дата в прошлом: выплаты, которые уже пришли, остаются как были. Недоудержанное придёт отдельной строкой «Перерасчёт» с ближайшей зарплатой, в пределе ст. 138 ТК вместе с остальными удержаниями.", "info")
        else if (!isNew) Sub("Прошлые выплаты останутся как были, новое условие действует с этой даты.", size = 12)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T("До даты", 15, 700)
                Sub(if (kind == "alimony") "Выплаты после неё без удержания. Без даты алименты идут, пока детям нет 18." else "Выплаты после неё без удержания.", size = 12)
            }
            Toggle(hasUntil) { hasUntil = !hasUntil }
        }
        if (hasUntil) DateField(until, today, untilOpen, { untilOpen = !untilOpen }, "Последняя дата удержания", year = true, min = from) { until = it; untilOpen = false }
        if (!untilOk) Note("Дата окончания раньше даты начала.")

        preview?.let { (ym, rows) ->
            Well(gap = 6) {
                T("В ${PREP[ym.m - 1]}", 15, 700)
                Kv(rows.map { "${it.label} ${dayMonth(it.date)}" to money(-it.taken) } + listOf("Всего в ${PREP[ym.m - 1]}" to money(-rows.sumOf { it.taken })), total = true)
                rows.filter { it.recalc.isNotEmpty() }.forEach { r -> Sub("В том числе перерасчёт: ${r.recalc.joinToString(", ") { "за ${monthLow(it.ym)} ${money(it.amount)}" }}.", size = 12) }
                Sub(if (isSelf) "Выплаты работы не меняются, это платёж в плане." else "Удержанное уже вычтено из выплат в плане, отдельной траты нет.", size = 12)
                if (rows.any { it.cut > 0 }) Sub("В какой-то выплате удержано меньше положенного: мешает предел ст. 138 ТК.", size = 12, color = C.amber)
            }
        }

        Spacer(Modifier.weight(1f))
        if (ask) InfoBox {
            T("Закончить «${line?.name ?: ""}»?", 16, 700)
            Sub("Последняя выплата с удержанием: до ${whDate(from.plusDays(-1))}. Прошлые выплаты не меняются.", size = 13)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn2("Да, закончить", red = true, bg = C.raised2) { model.endWithhold(jid, key, from.plusDays(-1)); ask = false; onClose() }
                Btn2("Отмена") { ask = false }
            }
        }
        else {
            Btn(if (isNew) "Добавить удержание" else "Сохранить с этой даты", valid && !blocked) {
                if (isNew) model.addWithhold(jid, candidate.copy(from = from)) else model.changeWithholdFrom(jid, key, from, candidate)
                onClose()
            }
            if (!isNew) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Закончить с этой даты", "x", red = true) { ask = true } }
        }
    }
}

// ---------- Листок выплаты ----------

/** Строки удержаний для таблицы листка: «Алименты −10 353». */
fun withholdRows(res: WithholdResult?): List<Pair<String, String>> =
    res?.lines?.filter { it.taken > 0 }?.flatMap { l ->
        // Доудержание за прошлые месяцы (запись введена задним числом) — отдельной строкой, если предел его не урезал.
        if (l.recalc.isEmpty() || l.cut > 0) listOf(l.withhold.name to money(-l.taken))
        else listOf(l.withhold.name to money(-(l.taken - l.recalcSum))) + l.recalc.map { "Перерасчёт за ${monthLow(it.ym)}, ${l.withhold.name.lowercase()}" to money(-it.amount) }
    } ?: emptyList()

/** Если предел ст. 138 ТК урезал удержания: сколько положено, сколько удержано и в каком порядке. */
@Composable
fun WithholdCutNote(res: WithholdResult?) {
    if (res == null || res.cut <= 0) return
    Note("Удержания урезаны по ст. 138 ТК: предел ${res.limitBp / 100}% от суммы после НДФЛ, это ${money(res.limit)}.")
    Well(gap = 6) {
        Kv(res.lines.filter { it.cut > 0 }.map { "${it.withhold.name}: положено ${money(it.wanted + it.carried + it.recalcSum)}" to "удержано ${money(it.taken)}" })
        res.lines.filter { it.cut > 0 && it.recalc.isNotEmpty() }.forEach { l -> Sub("${l.withhold.name}: в положенное входит перерасчёт ${l.recalc.joinToString(", ") { "за ${monthLow(it.ym)} ${money(it.amount)}" }}.", size = 12) }
        Sub("Порядок по ст. 111 закона 229-ФЗ: сначала алименты и особые листы, потом остальные листы, потом заём. Внутри очереди пропорционально суммам. Не удержанное остаётся долгом и берётся из следующих выплат в пределе.", size = 12)
    }
}
