package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** Куда ведут строки «Моих данных». */
interface DataActions {
    fun back()
    /** Шаг мастера в режиме правки: доходы, работа, подработка, платежи, кредиты. */
    fun editStep(step: Int)
    fun sheet(req: SheetReq)
    fun setupAgain()
}

/** Номер шага мастера в режиме правки (порядок шагов — как в [Onboarding]). */
private fun jobStep(j: Int) = 1 + 5 * j
private fun sideStep(p: Profile, s: Int) = 1 + 5 * p.jobs.size + s
private fun loansStep(p: Profile) = 1 + 5 * p.jobs.size + p.side.size + 1

/**
 * «Мои данные» (экран 4.01): всё, из чего строится расчёт, на одной странице. Каждая строка открывает свою настройку.
 * Ничего не удаляется насовсем: работа, платёж или счёт закрываются и уходят в архив, история остаётся.
 */
@Composable
fun DataScreen(model: AppModel, now: Now, act: DataActions) {
    val p = model.profile
    val today = model.today
    Column(Modifier.fillMaxSize()) {
        Hdr("Мои данные", back = act::back)
        Body(gap = 8) {
            if (p.demo) {
                InfoBox {
                    T("Сейчас открыт учебный пример", 15, 700)
                    Sub("Все данные выдуманные. Свой план настраивается за несколько минут, каждый шаг сохраняется сразу.")
                }
                Btn("Настроить мой план") { act.setupAgain() }
            }

            Section("ДОХОДЫ", "Добавить доход") { act.editStep(0) }
            CardBox(gap = 0, padV = 2, padH = 12) {
                if (p.jobs.isEmpty() && p.side.isEmpty()) Li(52, false) { Sub("Доходов пока нет") }
                p.jobs.forEachIndexed { j, job ->
                    val t = job.termsAt(today)
                    Li(56, divider = j < p.jobs.lastIndex || p.side.isNotEmpty(), onClick = { act.editStep(jobStep(j)) }) {
                        Ic("bag", C.green, 20)
                        Column(Modifier.weight(1f)) {
                            T(job.name, 15, 600, lines = 1)
                            Sub("оклад ${money(t.salary)} · аванс ${t.advanceDay}-го · зарплата ${t.salaryDay}-го")
                        }
                        Ic("chev", C.faint, 16)
                    }
                }
                p.side.forEachIndexed { s, x ->
                    val ended = x.until?.let { it < today.ym } == true
                    Li(56, divider = s < p.side.lastIndex, onClick = { act.editStep(sideStep(p, s)) }) {
                        Ic("coin", if (ended) C.faint else C.green, 20)
                        Column(Modifier.weight(1f)) {
                            T(x.name, 15, 600, if (ended) C.muted else C.text, lines = 1)
                            Sub("${money(x.amount)} ₽ · ${x.day}-го" + (if (x.rateBp > 0) " · налог ${x.rateBp / 100}%" else "") + (x.until?.let { " · до ${monthShort(it)}" } ?: ""))
                        }
                        Ic("chev", C.faint, 16)
                    }
                }
            }

            val active = p.bills.filter { b -> b.until?.let { it >= today.ym } ?: true }
            val ended = p.bills.filter { b -> b.until?.let { it < today.ym } == true }
            Section("ОБЯЗАТЕЛЬНЫЕ ПЛАТЕЖИ · ${money(active.filter { it.active(today.ym) }.sumOf { it.amount })} в месяц", "Платёж") { act.sheet(SheetReq("bill")) }
            CardBox(gap = 0, padV = 2, padH = 12) {
                if (active.isEmpty()) Li(52, false) { Sub("Платежей пока нет") }
                active.sortedBy { it.day }.forEachIndexed { k, b ->
                    val cat = catOf(b.category)
                    Li(52, divider = k < active.lastIndex, onClick = { act.sheet(SheetReq("bill", id = b.id)) }) {
                        Ic(cat.icon, cat.color, 20)
                        Column(Modifier.weight(1f)) {
                            T(b.name, 15, 600, lines = 1)
                            Sub((if (b.every > 1) everyText(b.every).lowercase() + ", " else "") + "${b.day}-го · ${b.category}" + (b.account?.let { " · $it" } ?: "") + (b.from?.takeIf { it > today.ym }?.let { " · с ${monthShort(it)}" } ?: "") + (b.until?.let { " · последний ${monthShort(it)}" } ?: ""))
                        }
                        T(money(b.amount), 15, 700)
                    }
                }
            }
            if (ended.isNotEmpty()) Archive("Закончились: ${ended.size}") {
                ended.forEach { b -> ArchiveRow(b.name, "последний платёж ${monthShort(b.until!!)}") { act.sheet(SheetReq("bill", id = b.id)) } }
            }

            Section("КРЕДИТЫ И КАРТЫ", "Кредит") { act.editStep(loansStep(p)) }
            CardBox(gap = 0, padV = 2, padH = 12) {
                if (p.loans.isEmpty()) Li(52, false) { Sub("Кредитов нет") }
                p.loans.forEachIndexed { i, l ->
                    Li(56, divider = i < p.loans.lastIndex, onClick = { act.sheet(SheetReq("loan", id = "$i")) }) {
                        Ic(if (p.accounts.any { it.name == l.name && it.kind == Account.Kind.CARD }) "card" else "bank", C.red, 20)
                        Column(Modifier.weight(1f)) {
                            T(l.name, 15, 600, lines = 1)
                            Sub("${l.rateBp / 100},${(l.rateBp % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" }}% · платёж ${money(l.payment)} ${l.day}-го")
                        }
                        T(money(l.balance), 15, 700)
                    }
                }
            }

            Section("СЧЕТА", "Счёт") { act.sheet(SheetReq("account")) }
            CardBox(gap = 0, padV = 2, padH = 12) {
                if (now.accounts.isEmpty()) Li(52, false) { Sub("Счетов пока нет") }
                now.accounts.forEachIndexed { i, a ->
                    val (ic, c) = accIcon(a)
                    Li(52, divider = i < now.accounts.lastIndex, onClick = { act.sheet(SheetReq("account", account = a.name)) }) {
                        Ic(ic, c, 20)
                        Column(Modifier.weight(1f)) {
                            T(a.name, 15, 600, lines = 1)
                            Sub(kindTitle(a) + if (a.kind == Account.Kind.CARD) " · лимит ${money(a.limit)}" else "")
                        }
                        T(money(if (a.kind == Account.Kind.CARD) -a.balance else a.balance), 15, 700, if (a.kind == Account.Kind.CARD && a.balance < 0) C.red else C.text)
                    }
                }
            }
            if (p.closedAccounts.isNotEmpty()) Archive("Закрытые счета: ${p.closedAccounts.size}") {
                p.closedAccounts.forEach { a -> ArchiveRow(a.name, kindTitle(a)) { act.sheet(SheetReq("account", account = a.name)) } }
            }

            Lbl("НАСТРОЙКИ", Modifier.padding(top = 8.dp))
            CardBox(gap = 10) {
                T("Небольшой перерасход", 15, 700)
                Sub("Если перерасход не больше этой доли следующей части того же месяца, он вычитается из неё. Больше — делится по дням до узкого месяца.")
                val opts = listOf(1000, 2500, 5000)
                Seg(opts.map { "до ${it / 100}%" }, opts.indexOf(p.overspendThresholdBp).coerceAtLeast(0)) { model.setThreshold(opts[it]) }
            }

            CardBox(gap = 10) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        T("Скрывать суммы при открытии", 15, 700)
                        Sub("Вместо сумм точки, пока не нажмёте на глаз в заголовке «Сейчас».")
                    }
                    Toggle(p.hideSums) { model.setHideSums(!p.hideSums); Privacy.hidden = !p.hideSums }
                }
            }

            CardBox(gap = 10) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        T("Напоминать о сверке", 15, 700)
                        Sub("В последний день каждой части месяца, в 20:00.")
                    }
                    Toggle(p.remindReconcile) { model.setRemind(!p.remindReconcile) }
                }
            }

            Lbl("ОПЕРАЦИИ · ${p.ops.size}", Modifier.padding(top = 8.dp))
            CardBox(gap = 0, padV = 2, padH = 12) {
                Li(52, onClick = { act.sheet(SheetReq("search")) }) {
                    Ic("search", C.accent, 20); Column(Modifier.weight(1f)) { T("Найти операцию", 15, 600); Sub("по названию, категории, счёту или сумме") }; Ic("chev", C.faint, 16)
                }
                var csv by remember { mutableStateOf<String?>(null) }
                Li(52, divider = false, onClick = { model.exportCsv { ok -> csv = if (ok) "Таблица сохранена" else null } }) {
                    Ic("table", C.accent, 20)
                    Column(Modifier.weight(1f)) { T("Выгрузить в таблицу", 15, 600); Sub(csv ?: "все записи одним файлом CSV, открывается в Excel") }
                }
            }

            BackupBlock(model)

            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                HatIcon(C.green, 20); Spacer(Modifier.width(8.dp))
                T("Омерта. Приложение не передаёт данные с телефона", 13, 600, C.green)
            }
            if (!p.demo) {
                var again by remember { mutableStateOf(false) }
                T(if (again) "Записанные траты удалятся. Нажмите ещё раз" else "Настроить заново с сегодняшнего дня", 14,
                    color = if (again) C.red else C.muted, modifier = Modifier.clickable { if (again) act.setupAgain() else again = true }.padding(vertical = 6.dp))
                var sure by remember { mutableStateOf(false) }
                T(if (sure) "Точно? Ваши данные заменятся примером. Сначала сохраните копию. Нажмите ещё раз" else "Открыть учебный пример вместо своих данных", 14,
                    color = if (sure) C.red else C.amber, modifier = Modifier.clickable { if (sure) { model.resetToDemo(); act.back() } else sure = true }.padding(vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, add: String, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Lbl(title, Modifier.weight(1f))
        Row(Modifier.clickable(onClick = onAdd).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Ic("plus", C.accent, 14, 2.4f); T(add, 13, 600, C.accent)
        }
    }
}

@Composable
private fun Archive(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Ic(if (open) "chevu" else "chevd", C.muted, 14); T(title, 13, color = C.muted)
        }
        if (open) CardBox(gap = 0, padV = 2, padH = 12, content = content)
    }
}

@Composable
private fun ArchiveRow(title: String, sub: String, onClick: () -> Unit) {
    Li(48, divider = false, onClick = onClick) {
        Ic("history", C.faint, 18)
        Column(Modifier.weight(1f)) { T(title, 14, color = C.muted, lines = 1); Sub(sub, size = 12) }
    }
}

fun kindTitle(a: Account): String = when (a.kind) {
    Account.Kind.OWN -> if (a.name.contains("Налич", true)) "наличные" else "свои деньги"
    Account.Kind.SAVINGS -> "накопления"
    Account.Kind.CARD -> "кредитная карта"
}

/**
 * Обязательный платёж (новый или существующий). Изменение суммы или дня действует с этого месяца: прошлые месяцы
 * остаются как были. «Больше не платить» ставит последний месяц и переносит платёж в архив.
 */
@Composable
fun BillSheet(model: AppModel, bill: Bill?, onClose: () -> Unit) {
    val today = model.today
    var name by remember { mutableStateOf(bill?.name ?: "") }
    var amount by remember { mutableStateOf(bill?.let { amountText(it.amount) } ?: "") }
    var day by remember { mutableStateOf(bill?.day?.toString() ?: "") }
    var cat by remember { mutableStateOf(bill?.category ?: "Коммуналка") }
    var every by remember { mutableStateOf(bill?.every ?: 1) }
    var account by remember { mutableStateOf(bill?.account) }
    var all by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    val ended = bill?.until?.let { it < today.ym } == true
    Sheet(onClose) {
        if (all) { CatPicker(cat, { cat = it; all = false }) { all = false }; return@Sheet }
        H1(if (bill == null) "Новый платёж" else bill.name)
        Sub(if (bill == null) "Регулярный платёж. Банк списывает его сам, подтверждать не нужно." else if (ended) "Закончился: последний платёж ${monthShort(bill.until!!)}" else everyText(bill.every) + " ${bill.day}-го")
        Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(name, { name = it }, "например, Коммуналка") }
        AmountInput(amount, { amount = it }, focus = false)
        Column { Lbl("День месяца"); Spacer(Modifier.height(6.dp)); TextIn(day, { day = it.filter(Char::isDigit).take(2) }, "1–31", number = true) }
        Column { Lbl("Как часто"); Spacer(Modifier.height(6.dp)); Seg(listOf("Каждый месяц", "Раз в квартал", "Раз в год"), listOf(1, 3, 12).indexOf(every).coerceAtLeast(0)) { every = listOf(1, 3, 12)[it] } }
        val payFrom = model.now().accounts.filter { it.kind != Account.Kind.SAVINGS }
        if (payFrom.size > 1) AccChips("С какого счёта", payFrom, account ?: payFrom.first().name) { account = it }
        CatGrid(cat, { cat = it.ifEmpty { "Прочее" } }) { all = true }
        val amt = parseRub(amount.replace(" ", "")) ?: 0L
        val d = day.toIntOrNull()?.takeIf { it in 1..31 }
        val ok = name.isNotBlank() && amt > 0 && d != null
        if (bill != null && (amt != bill.amount || d != bill.day || every != bill.every) && ok)
            Note("Новая сумма и день будут с ${monthLow(today.ym)}${if (bill.from?.let { it >= today.ym } == true) "" else ", прошлые месяцы не изменятся"}.", "info")
        Btn(if (bill == null) "Добавить" else "Сохранить", ok) {
            val main = model.profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
            model.saveBill(bill, name.trim(), amt, d!!, cat, every, account?.takeIf { it != main })
            onClose()
        }
        if (bill != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ended) Btn2("Вернуть платёж", "history") { model.restoreBill(bill); onClose() }
            else Btn2("Больше не платить", "x", red = true) { ask = true }
        }
    }
    if (ask && bill != null) Dialog({ ask = false }) {
        val last = model.lastBillMonth(bill)
        T("Больше не платить «${bill.name}»?", 18, 700)
        Sub("Последний платёж: ${monthLow(last)}. Прошлые платежи останутся в истории, будущие уберутся из плана.", size = 14)
        Row { Btn2("Да, последний в ${PREP[last.m - 1]}", red = true, bg = C.raised2) { model.endBill(bill, last); ask = false; onClose() } }
        Row(Modifier.fillMaxWidth().height(44.dp).clickable { ask = false }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Отмена", 15, 600) }
    }
}

/** Параметры льготы для кредитки. */
@Composable
private fun CardTermsFields(
    grace: String, onGrace: (String) -> Unit,
    statement: String, onStatement: (String) -> Unit,
    minimum: String, onMinimum: (String) -> Unit,
    rate: String, onRate: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column { Lbl("Льготный период, дней"); Spacer(Modifier.height(6.dp)); TextIn(grace, onGrace, "0", number = true) }
        Column { Lbl("День выписки"); Spacer(Modifier.height(6.dp)); TextIn(statement, onStatement, "1", number = true) }
        Column { Lbl("Минимальный платёж, %"); Spacer(Modifier.height(6.dp)); TextIn(minimum, onMinimum, "0", number = true, suffix = "%") }
        Column { Lbl("Ставка после льготы, % годовых"); Spacer(Modifier.height(6.dp)); TextIn(rate, onRate, "0", number = true, suffix = "%") }
    }
}

private val KINDS = listOf("Карта", "Наличные", "Вклад", "Накопительный", "Кредитка")
private fun kindOf(i: Int) = when (i) { 0, 1 -> Account.Kind.OWN; 2, 3 -> Account.Kind.SAVINGS; else -> Account.Kind.CARD }

/**
 * Счёт (экраны 4.19, 4.20): новый — вид, название и сколько на нём сейчас; существующий — переименовать,
 * поменять лимит кредитки, закрыть. Остаток меняется сверкой, а не здесь: так у каждого изменения есть дата.
 */
@Composable
fun AccountSheet(model: AppModel, now: Now, name: String?, onClose: () -> Unit, onReconcile: () -> Unit) {
    val p = model.profile
    val acc = now.accounts.firstOrNull { it.name == name }
    val closed = p.closedAccounts.firstOrNull { it.name == name }
    var title by remember { mutableStateOf(name ?: "") }
    var kind by remember { mutableStateOf(0) }
    var amount by remember { mutableStateOf("") }
    var limit by remember { mutableStateOf((acc ?: closed)?.takeIf { it.kind == Account.Kind.CARD }?.let { amountText(it.limit) } ?: "") }
    var graceDays by remember { mutableStateOf((acc ?: closed)?.graceDays?.toString() ?: "0") }
    var statementDay by remember { mutableStateOf((acc ?: closed)?.statementDay?.toString() ?: "1") }
    var minimum by remember { mutableStateOf(amountText(((acc ?: closed)?.minPaymentBp ?: 0).toLong())) }
    var rate by remember { mutableStateOf(amountText(((acc ?: closed)?.postGraceRateBp ?: 0).toLong())) }
    var err by remember { mutableStateOf<String?>(null) }
    fun cardTerms(): List<Int>? {
        val g = graceDays.toIntOrNull()
        val d = statementDay.toIntOrNull()
        val m = parseRub(minimum.replace(" ", ""))?.toInt()
        val r = parseRub(rate.replace(" ", ""))?.toInt()
        if (g == null || g < 0 || d == null || d !in 1..31 || m == null || m !in 0..10_000 || r == null || r < 0) {
            err = "Проверьте дни и проценты"
            return null
        }
        return listOf(g, d, m, r)
    }
    Sheet(onClose) {
        when {
            closed != null -> {
                H1(closed.name); Sub("Счёт закрыт. Записи по нему остаются в истории.")
                Btn("Вернуть счёт") { model.reopenAccount(closed.name); onClose() }
            }
            acc == null -> {
                H1("Новый счёт")
                // Вид счёта: два ряда, чтобы названия помещались целиком.
                listOf(listOf(0, 1, 4), listOf(2, 3)).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { k -> Chip(KINDS[k], kind == k, Modifier.weight(1f), pad = 8) { kind = k; if (title.isBlank() && k == 1) title = "Наличные" } }
                        if (row.size == 2) Spacer(Modifier.weight(1f))
                    }
                }
                Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(title, { title = it; err = null }, listOf("например, Зарплатная", "Наличные", "например, Вклад 14%", "например, Копилка", "например, Кредитка банка")[kind]) }
                val card = kindOf(kind) == Account.Kind.CARD
                AmountInput(amount, { amount = it }, label = if (card) "Долг сейчас" else "Сейчас на счёте", focus = false)
                if (card) {
                    Column { Lbl("Кредитный лимит"); Spacer(Modifier.height(6.dp)); TextIn(limit, { limit = it }, "0", number = true, suffix = "₽") }
                    CardTermsFields(graceDays, { graceDays = it }, statementDay, { statementDay = it },
                        minimum, { minimum = it }, rate, { rate = it })
                }
                Sub(when (kindOf(kind)) {
                    Account.Kind.OWN -> "Свои деньги для жизни: с них платите и на них приходит зарплата."
                    Account.Kind.SAVINGS -> "Накопления: на жизнь не идут, входят в капитал. На счёт можно положить цель или подушку."
                    Account.Kind.CARD -> "Кредитная карта: свободный лимит виден отдельно от своих денег. Чтобы считать проценты и платежи, добавьте её и в кредиты."
                }, size = 13)
                err?.let { Sub(it, color = C.red) }
                val amt = parseRub(amount.replace(" ", "")) ?: 0L
                Btn("Добавить", title.isNotBlank()) {
                    if (!AccountEdits.nameFree(p, title)) { err = "Счёт с таким названием уже есть"; return@Btn }
                    val lim = parseRub(limit.replace(" ", "")) ?: 0L
                    val terms = if (card) cardTerms() ?: return@Btn else listOf(0, 1, 0, 0)
                    model.addAccount(Account(title.trim(), kindOf(kind), if (card) -amt else amt, if (card) lim else 0L,
                        terms[0], terms[1], terms[2], terms[3]))
                    onClose()
                }
            }
            else -> {
                val (ic, c) = accIcon(acc)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ic(ic, c, 22)
                    Column(Modifier.weight(1f)) {
                        T(acc.name, 18, 700)
                        Sub(kindTitle(acc) + " · " + if (acc.kind == Account.Kind.CARD) "долг ${money(-acc.balance)}, свободно ${money(acc.freeCredit)}" else "сейчас ${money(acc.balance)} ₽")
                    }
                }
                Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(title, { title = it; err = null }) }
                if (acc.kind == Account.Kind.CARD) {
                    Column { Lbl("Кредитный лимит"); Spacer(Modifier.height(6.dp)); TextIn(limit, { limit = it }, "0", number = true, suffix = "₽") }
                    CardTermsFields(graceDays, { graceDays = it }, statementDay, { statementDay = it },
                        minimum, { minimum = it }, rate, { rate = it })
                    if (acc.graceDays > 0) Sub("Льгота: ${acc.graceDays} дн. · долг ${money(-acc.balance)}")
                    else Sub("Без льготного периода")
                }
                err?.let { Sub(it, color = C.red) }
                Btn("Сохранить", title.isNotBlank()) {
                    if (title.trim() != acc.name && !AccountEdits.nameFree(p, title, acc.name)) { err = "Счёт с таким названием уже есть"; return@Btn }
                    val terms = if (acc.kind == Account.Kind.CARD) cardTerms() ?: return@Btn else emptyList()
                    val lim = if (acc.kind == Account.Kind.CARD) parseRub(limit.replace(" ", "")) ?: run {
                        err = "Проверьте лимит"; return@Btn
                    } else 0L
                    model.renameAccount(acc.name, title.trim())
                    if (acc.kind == Account.Kind.CARD) model.setCardTerms(title.trim(), lim, terms[0], terms[1], terms[2], terms[3])
                    onClose()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn2("Сверить остаток", "check") { onReconcile() }
                    if (acc.balance == 0L) Btn2("Закрыть счёт", "x", red = true) { model.closeAccount(acc.name); onClose() }
                }
                if (acc.balance != 0L) Sub("Закрыть можно счёт с нулевым остатком. Сначала переведите деньги или погасите долг, затем сверьте остаток.", size = 12)
                T("Остаток меняется сверкой: так у каждого изменения есть дата.", 12, color = C.faint, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

fun everyText(n: Int) = when (n) { 1 -> "Каждый месяц"; 3 -> "Раз в квартал"; 12 -> "Раз в год"; else -> "Раз в $n мес." }

/** Поиск по записанным операциям: название, категория, счёт или сумма. Итог по найденному считается сразу. */
@Composable
fun SearchSheet(model: AppModel, onClose: () -> Unit, onOp: (String) -> Unit) {
    val p = model.profile
    var q by remember { mutableStateOf("") }
    Sheet(onClose, height = 760) {
        H1("Найти операцию")
        TextIn(q, { q = it }, "например, кафе, 860 или Наличные")
        val s = q.trim().lowercase()
        val digits = s.filter { it.isDigit() }
        val found = p.ops.filter { o ->
            s.isEmpty() || o.note.lowercase().contains(s) || o.category.lowercase().contains(s) || o.account.lowercase().contains(s) ||
                (digits.isNotEmpty() && digits.length == s.replace(" ", "").length && (kotlin.math.abs(o.amount) / 100).toString().contains(digits))
        }.sortedByDescending { it.date }
        val spent = found.filter { it.amount < 0 && it.category != "Перевод" }.sumOf { -it.amount }
        val got = found.filter { it.amount > 0 && it.category != "Перевод" }.sumOf { it.amount }
        Sub("Найдено: ${found.size}" + (if (spent > 0) " · потрачено ${money(spent)} ₽" else "") + (if (got > 0) " · пришло ${money(got)} ₽" else ""))
        Column {
            var day: Date? = null
            found.take(300).forEach { o ->
                if (o.date != day) { day = o.date; DayHeader(dayHeader(o.date), plus = false) }
                OpLine(o, p) { onOp(o.id) }
            }
            if (found.size > 300) Sub("Показаны последние 300. Уточните поиск.")
        }
    }
}
