package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Bill
import com.wolfpaw.consigliere3.core.model.BillId
import com.wolfpaw.consigliere3.core.model.BillTerms
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere3.ui.categories.NO_CATEGORY
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitChip
import com.wolfpaw.consigliere3.ui.kit.KitChipFlow
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.kit.KitConfirm
import com.wolfpaw.consigliere3.ui.screens.money.EditAmountField
import com.wolfpaw.consigliere3.ui.screens.money.EditButton
import com.wolfpaw.consigliere3.ui.screens.money.EditLabel
import com.wolfpaw.consigliere3.ui.screens.money.EditNameField
import com.wolfpaw.consigliere3.ui.screens.money.EditNote
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.dateText
import com.wolfpaw.consigliere3.ui.screens.money.monthName
import com.wolfpaw.consigliere3.ui.screens.money.parseDateText
import com.wolfpaw.consigliere3.ui.screens.money.parseRubText

/**
 * Обязательные платежи (1.19, 4.01): список, форма и история суммы с даты.
 *
 * История суммы и есть главное отличие от прежнего редактора платежа. Платёж помнит не одну сумму,
 * а список пар «с даты» и «сумма» ([BillTerms]): 9 000 до апреля, 10 000 с апреля, 12 000 с июля. Базовая
 * сумма [Bill.amount] действует с начала платежа и до первой записи истории, дальше действует последняя
 * запись, чья дата не позже дня платежа. Поэтому прошлые месяцы не переписываются: сумму прошлого месяца
 * задаёт запись, которая была тогда, а сохраняется всё одним платежом, без деления на копии.
 *
 * Удалить можно любую запись истории, кроме последней действующей: она задаёт сумму сейчас, и без неё
 * платёж молча стал бы дешевле или дороже, чем человек видит.
 *
 * С защищённого счёта платить нельзя, поэтому накопительного счёта нет в списке. Платёж, который уже
 * привязан к накоплениям (например, после смены вида счёта), честно показывает отказ словами и не
 * сохраняется, пока счёт не выбран другой.
 *
 * Лист уже прокручивается сам ([ExplainSheet]), второй verticalScroll здесь не нужен: два прокручиваемых
 * блока внутри одного листа дерутся за жест.
 */
@Composable
fun BillsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    val edited = editing?.let { id -> profile.bills.firstOrNull { it.id.v == id } }

    if (adding || edited != null) {
        BillForm(state = state, bill = if (adding) null else edited, onClose = { adding = false; editing = null })
        return
    }

    val month = state.asOf.ym
    val active = profile.bills.filter { it.active(month) }
    val monthSum = active.sumOf { it.amountOn(month.day(it.day)).v }
    val ordered = profile.bills.sortedWith(compareBy({ it.day }, { it.name }))

    ExplainSheet("Платежи", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.bills.isEmpty()) {
                KitLabel("Платежей нет. Это нормально: без них сумма на жизнь просто больше.")
            } else {
                KitCard {
                    KitRow(
                        "В этом месяце",
                        Modifier.testTag("bills-month-sum"),
                        value = rubText(Kop(monthSum)) + "\u00A0₽",
                    )
                    KitLabel(
                        summaryLine(active.size, Kop(monthSum), active.any { it.every > 1 }),
                        Modifier.testTag("bills-summary"),
                    )
                }
                KitCard {
                    KitTitle("Все платежи")
                    ordered.forEach { bill ->
                        BillLine(profile = profile, bill = bill, month = month, onOpen = { editing = bill.id.v })
                    }
                }
            }
            KitButton("Добавить платёж", Modifier.fillMaxWidth().testTag("bills-add"), fullWidth = true) { adding = true }
            KitLabel("Прошлые месяцы не переписываются. Новую сумму ставьте датой в истории сумм.")
        }
    }
}

/** Строка платежа: название и сумма, под ними день, периодичность, категория и счёт списания. */
@Composable
private fun BillLine(profile: Profile, bill: Bill, month: YearMonth, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .accessibleClick(onClick = onOpen, description = "Платёж " + billTitle(bill) + ": открыть")
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                billTitle(bill),
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                rubText(bill.amountOn(month.day(bill.day))) + "\u00A0₽",
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Text(detailLine(profile, bill), color = Kit.Muted, fontSize = KitType.Small.sp)
    }
}

/** Одна строка истории: дата, сумма и, если запись не последняя, кнопка «Убрать». */
@Composable
private fun TermLine(
    amount: Kop,
    period: String,
    deleteTag: String?,
    deleteText: String?,
    onDelete: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rubText(amount) + "\u00A0₽", color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Medium)
            Text(period, color = Kit.Muted, fontSize = KitType.Small.sp)
        }
        if (onDelete != null && deleteTag != null) {
            Text(
                "Убрать",
                Modifier
                    .accessibleClick(onClick = onDelete, description = deleteText ?: "Убрать запись истории"),
                color = Kit.Accent,
                fontSize = KitType.Label.sp,
            )
        }
    }
}

/**
 * Форма платежа. Сумма в форме это базовая сумма, история сумм лежит отдельным блоком ниже и пишется
 * в [Bill.terms]. Проверки не пробрасывают кривой ввод в модель: сумма и день проверяются до записи,
 * даты истории идут строго по возрастанию и не раньше начала платежа.
 */
@Composable
private fun BillForm(state: AppState, bill: Bill?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val isNew = bill == null
    val today = state.asOf.ym

    var name by remember(bill?.id) { mutableStateOf(bill?.name.orEmpty()) }
    var amount by remember(bill?.id) { mutableStateOf(bill?.amount?.let { rubText(it) }.orEmpty()) }
    var day by remember(bill?.id) { mutableStateOf(bill?.day?.toString() ?: "10") }
    var every by remember(bill?.id) { mutableStateOf(bill?.every ?: 1) }
    var fromText by remember(bill?.id) { mutableStateOf(bill?.from?.let { monthText(it) }.orEmpty()) }
    var untilText by remember(bill?.id) { mutableStateOf(bill?.until?.let { monthText(it) }.orEmpty()) }
    var category by remember(bill?.id) { mutableStateOf(bill?.category.orEmpty()) }
    var accountId by remember(bill?.id) { mutableStateOf(bill?.account?.v) }
    var note by remember(bill?.id) { mutableStateOf(bill?.note.orEmpty()) }
    var terms by remember(bill?.id) { mutableStateOf(bill?.terms.orEmpty().sortedBy { it.from }) }
    var termFrom by remember(bill?.id) { mutableStateOf(dateText(nextMonthStart(today))) }
    var termAmount by remember(bill?.id) { mutableStateOf("") }
    var termError by remember(bill?.id) { mutableStateOf<String?>(null) }
    var error by remember(bill?.id) { mutableStateOf<String?>(null) }
    var askDelete by remember(bill?.id) { mutableStateOf(false) }

    val parsedDay = day.trim().toIntOrNull()
    val from = parseMonthText(fromText)
    val until = parseMonthText(untilText)
    val payFrom = profile.accounts.filter { !it.savings }
    val picked = profile.accounts.firstOrNull { it.id.v == accountId }
    val savingsPicked = picked != null && picked.savings
    val base = parseRubText(amount) ?: bill?.amount ?: Kop(0)

    /** Новая запись истории: дата, сумма и две проверки, которые нельзя отложить до сохранения. */
    fun addTerm() {
        val start = parseDateText(termFrom)
        if (start == null) {
            termError = "Дата записи не распознана: пишите 01.04.2027."
            return
        }
        val sum = parseRubText(termAmount)
        if (sum == null) {
            termError = "Сумма записи должна быть больше нуля."
            return
        }
        if (terms.any { it.from == start }) {
            termError = "Такая дата в истории уже есть."
            return
        }
        if (from != null && start < from.first) {
            termError = "Дата записи раньше начала платежа."
            return
        }
        terms = (terms + BillTerms(start, sum)).sortedBy { it.from }
        termAmount = ""
        termError = null
        termFrom = dateText(nextMonthStart(start.ym))
    }

    /** Сохранение: базовая сумма остаётся в [Bill.amount], история пишется в [Bill.terms]. */
    fun save() {
        // Счёт обязателен (решение владельца 30.11, `B-156`): старая запись просит счёт при первой правке.
        accountMissing(hasAccounts = payFrom.isNotEmpty(), picked = accountId != null)?.let {
            error = it
            return
        }
        val sum = parseRubText(amount)
        if (sum == null) {
            error = "Сумма платежа должна быть больше нуля."
            return
        }
        if (parsedDay == null || parsedDay !in 1..31) {
            error = "День месяца от 1 до 31."
            return
        }
        if (fromText.isNotBlank() && from == null) {
            error = "Месяц начала не распознан: пишите 04.2027."
            return
        }
        if (untilText.isNotBlank() && until == null) {
            error = "Месяц окончания не распознан: пишите 04.2027."
            return
        }
        if (from != null && until != null && until < from) {
            error = "Платёж не может кончиться раньше, чем начаться."
            return
        }
        if (savingsPicked) {
            error = "Счёт отмечен как накопления: с него нельзя платить"
            return
        }
        val ordered = terms.sortedBy { it.from }
        if (from != null && ordered.firstOrNull()?.let { it.from < from.first } == true) {
            error = "Запись истории раньше начала платежа."
            return
        }
        val built = Bill(
            id = bill?.id ?: nextBillId(profile.bills),
            name = name.trim().ifBlank { "Платёж" },
            amount = sum,
            day = parsedDay,
            category = category,
            from = from,
            until = until,
            every = every,
            account = accountId?.let { AccountId(it) },
            terms = ordered,
            note = note.trim(),
        )
        state.edit { p ->
            if (isNew) p.copy(bills = p.bills + built)
            else p.copy(bills = p.bills.map { if (it.id == built.id) built else it })
        }
        onClose()
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(if (isNew) "Новый платёж" else "Платёж", onClose) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                EditLabel("Название")
                EditNameField(name, { text -> name = text }, "Название платежа", "bills-name")

                EditAmountField(
                    value = amount,
                    onValueChange = { text ->
                        amount = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }
                        error = null
                    },
                    onClear = { amount = "" },
                    tag = "bills-amount",
                )

                BillField("День месяца", day, "bills-day") { text ->
                    day = text.filter { ch -> ch.isDigit() }.take(2)
                    error = null
                }
                if (parsedDay == null || parsedDay !in 1..31) {
                    EditNote("День месяца от 1 до 31. В коротком месяце платёж встанет на последний день.")
                } else {
                    EditNote("В коротком месяце платёж встанет на последний день.")
                }

                EditLabel("Периодичность")
                KitChipFlow {
                    BillChip("каждый месяц", every == 1, "bills-every-1", "Периодичность каждый месяц") { every = 1 }
                    BillChip("раз в квартал", every == 3, "bills-every-3", "Периодичность раз в квартал") { every = 3 }
                    BillChip("раз в год", every == 12, "bills-every-12", "Периодичность раз в год") { every = 12 }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillField("Месяц начала", fromText, "bills-from", Modifier.weight(1f)) { text ->
                        fromText = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' || ch == ' ' }
                        error = null
                    }
                    BillField("Месяц окончания", untilText, "bills-until", Modifier.weight(1f)) { text ->
                        untilText = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' || ch == ' ' }
                        error = null
                    }
                }
                EditNote("Оба месяца можно оставить пустыми: платёж пойдёт без конца. Месяц пишется как 04.2027.")

                EditLabel("Категория")
                CategoryChips(category) { pickedName -> category = pickedName }

                EditLabel("Счёт списания")
                if (payFrom.isEmpty()) EditNote(ACCOUNT_FIRST)
                KitChipFlow {
                    payFrom.forEach { acc ->
                        BillChip(acc.name, accountId == acc.id.v, "bills-account-" + acc.id.v, "Счёт " + acc.name) {
                            accountId = acc.id.v
                            error = null
                        }
                    }
                }
                if (profile.accounts.any { it.savings }) {
                    EditNote("Накопительный счёт в списке не появится: с него нельзя платить, только переводить деньги.")
                }
                if (savingsPicked) {
                    FormError("Счёт отмечен как накопления: с него нельзя платить", "bills-account-savings")
                }

                EditLabel("Заметка")
                BillField("Заметка", note, "bills-note") { text -> note = text }

                Text("История суммы", color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.SemiBold)
                EditNote("Базовая сумма работает до первой записи. Запись действует со своей даты.")
                TermLine(
                    amount = base,
                    period = basePeriod(terms),
                    deleteTag = null,
                    deleteText = null,
                    onDelete = null,
                )
                terms.forEachIndexed { index, term ->
                    val next = terms.getOrNull(index + 1)
                    val period = if (next == null) {
                        "с " + startLabel(term.from)
                    } else {
                        "с " + startLabel(term.from) + " по " + monthYearLabel(next.from.plusDays(-1).ym)
                    }
                    val deletable = index < terms.lastIndex
                    TermLine(
                        amount = term.amount,
                        period = period,
                        deleteTag = if (deletable) "bills-terms-del-$index" else null,
                        deleteText = if (deletable) "Убрать запись с " + startLabel(term.from) else null,
                        onDelete = if (deletable) {
                            {
                                terms = terms.filterNot { it.from == term.from }
                                termError = null
                            }
                        } else {
                            null
                        },
                    )
                }
                if (terms.isNotEmpty()) {
                    EditNote("Последнюю запись убрать нельзя: она задаёт сумму сейчас.")
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillField("С даты", termFrom, "bills-terms-from", Modifier.weight(1f)) { text ->
                        termFrom = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' || ch == ' ' }
                        termError = null
                    }
                    BillField("Сумма", termAmount, "bills-terms-amount", Modifier.weight(1f)) { text ->
                        termAmount = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }
                        termError = null
                    }
                }
                // Подпись короткая (`B-85`): полное действие живёт в подписи для озвучивания.
                EditButton(
                    "В историю",
                    "bills-terms-add",
                    Modifier.fillMaxWidth(),
                    talk = "Добавить запись истории",
                ) { addTerm() }
                termError?.let { FormError(it, "bills-terms-error") }

                error?.let { FormError(it, "bills-error") }

                EditButton(
                    if (isNew) "Добавить" else "Сохранить",
                    "bills-save",
                    Modifier.fillMaxWidth(),
                ) { save() }
                if (!isNew) {
                    EditButton("Удалить платёж", "bills-delete", Modifier.fillMaxWidth(), danger = true) {
                        askDelete = true
                    }
                }
            }
        }

        if (askDelete && bill != null) {
            KitConfirm(
                tag = "bills-delete-dialog",
                title = "Удалить «" + billTitle(bill) + "»?",
                sub = "Прошлые месяцы уже посчитаны по этому платежу. Из плана он уйдёт целиком, и те месяцы пересчитаются.",
                confirmTag = "bills-delete-confirm",
                cancelTag = "bills-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    state.edit { p -> p.copy(bills = p.bills.filterNot { it.id == bill.id }) }
                    askDelete = false
                    onClose()
                },
            )
        }
    }
}

/** Категория из общего набора: чипы переносятся строками, пустая значит «Без категории». */
@Composable
private fun CategoryChips(selected: String, onPick: (String) -> Unit) {
    KitChipFlow {
        ALL_CATEGORIES.forEachIndexed { index, name ->
            val on = if (name == NO_CATEGORY) selected.isBlank() else selected == name
            BillChip(name, on, "bills-cat-$index", "Категория $name") {
                onPick(if (name == NO_CATEGORY) "" else name)
            }
        }
    }
}

/** Чип выбора: общий кит-чип, как в остальных разделах «Данных» (`B-19`). */
@Composable
private fun BillChip(text: String, selected: Boolean, tag: String, description: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, talk = description, onClick = onClick)
}

/** Поле ввода с подписью: день, месяц, дата истории, заметка. */
@Composable
private fun BillField(
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Kit.Text, fontSize = 16.sp),
            cursorBrush = SolidColor(Kit.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag(tag)
                .semantics { contentDescription = label },
        )
    }
}

/** Отказ словами: текст, а не значок, и всегда под тем полем, к которому относится. */
@Composable
private fun FormError(text: String, tag: String) {
    Text(
        text,
        Modifier.fillMaxWidth().testTag(tag),
        color = Kit.Danger,
        fontSize = KitType.Label.sp,
        lineHeight = 18.sp,
    )
}

/** Свободный идентификатор платежа: не повторяет уже занятые. */
private fun nextBillId(bills: List<Bill>): BillId {
    val used = bills.map { it.id.v }.toSet()
    var n = bills.size + 1
    while (used.contains("bill-$n")) n++
    return BillId("bill-$n")
}

/** Название платежа для подписи: пустое поле не оставляет строку без подписи. */
private fun billTitle(bill: Bill): String = bill.name.ifBlank { "Платёж" }

/** «3 платежа · 7 800 в месяц»: подпись блока по 4.01. */
private fun summaryLine(count: Int, sum: Kop, mixed: Boolean): String {
    val tail = if (mixed) "в этом месяце" else "в месяц"
    return billCount(count) + " · " + rubText(sum) + " " + tail
}

/** Число платежей в нужной форме: «1 платёж», «2 платежа», «5 платежей». */
private fun billCount(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) {
        "платежей"
    } else {
        when (n % 10) {
            1 -> "платёж"
            2, 3, 4 -> "платежа"
            else -> "платежей"
        }
    }
    return "$n $word"
}

/** Периодичность словами: «каждый месяц», «раз в квартал», «раз в год». */
private fun everyText(every: Int): String = when (every) {
    1 -> "каждый месяц"
    3 -> "раз в квартал"
    12 -> "раз в год"
    else -> "раз в $every " + monthWord(every)
}

/** Слово «месяц» в нужной форме после числа. */
private fun monthWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "месяц"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "месяца"
    else -> "месяцев"
}

/** Подпись под названием: день, периодичность, категория, счёт и признак истории сумм. */
private fun detailLine(profile: Profile, bill: Bill): String {
    val parts = buildList {
        add(bill.day.toString() + " числа")
        add(everyText(bill.every))
        add(bill.category.ifBlank { NO_CATEGORY })
        add(accountLabel(profile, bill.account))
        if (bill.terms.isNotEmpty()) add("сумма по истории")
    }
    return parts.joinToString(" · ")
}

/** Счёт списания словами: без счёта деньги уходят из общей суммы. */
private fun accountLabel(profile: Profile, id: AccountId?): String {
    if (id == null) return "из общей суммы"
    return profile.accounts.firstOrNull { it.id == id }?.name ?: "счёт не найден"
}

/** Период базовой суммы: она работает до первой записи истории. */
private fun basePeriod(terms: List<BillTerms>): String =
    if (terms.isEmpty()) "одна сумма, действует всё время"
    else "до " + monthYearLabel(terms.first().from.plusDays(-1).ym)

/** Дата начала записи истории: «апреля 2027» для первого числа месяца, иначе «15 апреля 2027». */
private fun startLabel(d: Date): String =
    if (d.d == 1) monthYearLabel(d.ym) else d.d.toString() + " " + monthYearLabel(d.ym)

/** Месяц словами с годом: «апреля 2027», чтобы подпись читалась как «с апреля 2027». */
private fun monthYearLabel(ym: YearMonth): String = monthName(ym.m) + " " + ym.y

/** Месяц для поля ввода: «04.2027». */
private fun monthText(ym: YearMonth): String = ym.m.toString().padStart(2, '0') + "." + ym.y

/**
 * «04.2027» или «4 2027» в месяц. Кривой ввод не превращается в случайный месяц: месяц только 1..12,
 * год только правдоподобный.
 */
private fun parseMonthText(text: String): YearMonth? {
    if (text.isBlank()) return null
    val parts = text.split('.', ',', '/', '-', ' ', '\u202F', '\u00A0').filter { it.isNotBlank() }
    if (parts.size != 2) return null
    val month = parts[0].trim().toIntOrNull() ?: return null
    val year = parts[1].trim().toIntOrNull() ?: return null
    if (month !in 1..12 || year !in 1900..2200) return null
    return YearMonth(year, month)
}

/** Первое число следующего месяца: с него удобнее всего начинать новую запись истории. */
private fun nextMonthStart(ym: YearMonth): Date = ym.next().first
