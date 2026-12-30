package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.IncomeChange
import com.wolfpaw.consigliere.core.model.IncomeId
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.incomesInDisplayOrder
import com.wolfpaw.consigliere.core.model.NewIds
import com.wolfpaw.consigliere.core.model.withIncomeChange
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditHint
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyField
import com.wolfpaw.consigliere.ui.screens.money.bpText
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseBpText
import com.wolfpaw.consigliere.ui.screens.money.parseDateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Доход не по окладу (4.15, 4.16): фриланс и сдельная, аренда, пособие, самозанятость, договор ГПХ.
 *
 * Сумма одна: её задаёт человек, а не диапазон «от и до» (решение владельца 12.12, `B-483`, `B-512`).
 *
 * Аренда здесь готовым видом, а не «другим»: у неё своя подпись в модели ([IncomeKind.RENT]), свой день
 * и своя ставка налога. Налог не прячется внутри дохода: приход и налог это две строки плана,
 * приход 5-го числа и налог 28-го следующего месяца (FIN-RENT).
 *
 * Пенсия сюда не заводится: у неё отдельный блок «Пенсия», потому что НДФЛ с неё не удерживается,
 * а повышения задаются своей датой.
 */
@Composable
fun IncomesSheet(state: AppState, onClose: () -> Unit, openId: String? = null) {
    val profile = state.profile ?: return
    var editing by remember { mutableStateOf<String?>(openId) }
    var adding by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        val existing = editing?.let { id -> profile.incomes.firstOrNull { it.id.v == id } }
        IncomeForm(state, existing, onClose = { editing = null; adding = false })
        return
    }

    ExplainSheet("Доход не по окладу", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.incomes.isEmpty()) {
                KitLabel("Доходов нет. Это нормально: тогда считаются только работа и пенсия.")
            } else {
                KitCard {
                    KitTitle("Приходит каждый месяц")
                    profile.incomesInDisplayOrder().forEach { s ->
                        KitRow(
                            s.name.ifBlank { s.kind.label },
                            value = incomeRowText(s, state.asOf.ym),
                            onClick = { editing = s.id.v },
                            wide = true,
                        )
                    }
                }
            }
            KitButton("Добавить доход", Modifier.fillMaxWidth().testTag("income-add"), fullWidth = true) { adding = true }
            KitLabel(INCOME_CAPTION)
        }
    }
}

@Composable
private fun IncomeForm(state: AppState, existing: IncomeSource?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var kind by remember { mutableStateOf(existing?.kind ?: IncomeKind.RENT) }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    // Одна сумма: у старого дохода с диапазоном в поле стоит та, что уже идёт в план.
    var amount by remember { mutableStateOf(existing?.let { incomeAmountText(it) }.orEmpty()) }
    var day by remember { mutableStateOf((existing?.day ?: 5).toString()) }
    var tax by remember { mutableStateOf(bpText(existing?.taxBp ?: Bp(1_300))) }
    var from by remember { mutableStateOf(dateText(existing?.from ?: state.asOf)) }
    var until by remember { mutableStateOf(existing?.until?.let { dateText(it) }.orEmpty()) }
    var account by remember { mutableStateOf(existing?.account) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var histDate by remember { mutableStateOf("") }
    var histAmount by remember { mutableStateOf("") }
    var histDay by remember { mutableStateOf("") }
    var histTax by remember { mutableStateOf("") }
    var histAccount by remember { mutableStateOf<AccountId?>(null) }
    var histMsg by remember { mutableStateOf<String?>(null) }
    var histOk by remember { mutableStateOf(false) }

    ExplainSheet(if (existing == null) "Новый доход" else "Доход", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Text("Вид", color = Kit.Muted, fontSize = KitType.Label.sp)
            ChoiceChips(
                options = IncomeKind.entries,
                selected = kind,
                label = { it.label },
                tag = { "income-kind-" + it.name.lowercase() },
                onPick = { kind = it },
            )

            MoneyField(
                value = name,
                onValueChange = { name = it },
                label = "Название, можно пусто",
                tag = "income-name",
                hint = "Пусто значит вид словами: аренда так и показывается как «Аренда».",
            )
            MoneyField(
                value = amount,
                onValueChange = { amount = it },
                label = "Примерная сумма в месяц, до налога",
                tag = "income-amount",
                hint = "Одна сумма: фриланс и сдельная считаются по той, что человек назвал.",
            )
            // Старый доход с диапазоном 8 000 - 15 000 не пересчитывается: в поле стоит сумма плана,
            // и сохранение оставит её одной суммой. Прошлое меняется только по решению владельца.
            if (existing?.amountTo != null) {
                EditNote(
                    "Прежний диапазон: от " + rubText(existing.amount) + " до " +
                        rubText(existing.amountTo!!) + "\u00A0₽. В плане стоит " +
                        rubText(existing.planned()) + "\u00A0₽, её и оставим.",
                )
            }
            parseRubText(amount)?.let { planned ->
                KitLabel("Для плана: " + rubText(planned) + "\u00A0₽ в месяц.", color = Kit.Text)
            }
            MoneyField(
                value = day,
                onValueChange = { day = it },
                label = "Какого числа приходит",
                tag = "income-day",
                hint = "В коротком месяце доход приходит последним днём.",
            )
            MoneyField(
                value = tax,
                onValueChange = { tax = it },
                label = "Ставка налога, %",
                tag = "income-tax",
                hint = "13 процентов это НДФЛ с аренды, 4 процента это НПД у самозанятого. " +
                    "Ноль значит, что налог удержал плательщик.",
            )
            Text("Счёт", color = Kit.Muted, fontSize = KitType.Label.sp)
            if (profile.accounts.isEmpty()) {
                EditNote(noAccountsHint())
            } else {
                // Счёт у дохода обязателен (решение владельца 29.11, `B-136`): пустого варианта нет.
                val accountChoices: List<AccountId?> = accountIdsOf(profile.accountsInDisplayOrder())
                ChoiceChips(
                    options = accountChoices,
                    selected = account,
                    label = { id -> id?.let { accountName(profile.accounts, it) }.orEmpty() },
                    tag = { id -> "income-account-" + (id?.v ?: "none") },
                    onPick = { account = it },
                )
                val chosen = account
                if (chosen != null && chosen in accountChoices) {
                    EditNote("Доход придёт на счёт «" + accountName(profile.accounts, chosen) + "».")
                } else {
                    EditNote(if (accountChoices.isEmpty()) "Добавьте обычный рублёвый счёт в разделе «Счета»." else incomeAccountHint())
                }
            }
            MoneyField(
                value = from,
                onValueChange = { from = it },
                label = "С какой даты",
                tag = "income-from",
            )
            MoneyField(
                value = until,
                onValueChange = { until = it },
                label = "По какую дату, можно пусто",
                tag = "income-until",
                hint = "Пусто значит бессрочно. Месяц этой даты ещё считается.",
            )

            if (existing != null) {
                KitCard(Modifier.fillMaxWidth().testTag("income-history")) {
                    KitTitle("История дохода с даты")
                    KitLabel(
                        "Изменения действуют с начала указанного месяца. Пустое поле сохраняет последнее значение. " +
                            "Прошлые месяцы не пересчитываются.",
                    )
                    existing.changes.sortedBy { it.from }.forEach { ch ->
                        val parts = ArrayList<String>()
                        ch.amount?.let { parts += "сумма " + rubText(it) + " ₽" }
                        ch.taxBp?.let { parts += "налог " + bpText(it) + "%" }
                        ch.day?.let { parts += "день " + it }
                        ch.account?.let { parts += "счёт " + accountName(profile.accounts, it) }
                        KitLabel(dateText(ch.from) + ": " + parts.joinToString(", "))
                    }
                    MoneyField(
                        value = histDate,
                        onValueChange = { histDate = it },
                        label = "С какой даты",
                        tag = "income-hist-date",
                    )
                    MoneyField(
                        value = histAmount,
                        onValueChange = { histAmount = it },
                        label = "Новая сумма в месяц, можно пусто",
                        tag = "income-hist-amount",
                    )
                    MoneyField(
                        value = histDay,
                        onValueChange = { histDay = it },
                        label = "Новый день прихода, можно пусто",
                        tag = "income-hist-day",
                    )
                    MoneyField(
                        value = histTax,
                        onValueChange = { histTax = it },
                        label = "Новая ставка налога, %, можно пусто",
                        tag = "income-hist-tax",
                    )
                    if (profile.accounts.isNotEmpty()) {
                        Text("Новый счёт, можно не менять", color = Kit.Muted, fontSize = KitType.Label.sp)
                        val choices: List<AccountId?> = ArrayList<AccountId?>().apply { add(null); addAll(accountIdsOf(profile.accountsInDisplayOrder())) }
                        ChoiceChips(
                            options = choices,
                            selected = histAccount,
                            label = { id -> id?.let { accountName(profile.accounts, it) } ?: "Не менять" },
                            tag = { id -> "income-hist-account-" + (id?.v ?: "keep") },
                            onPick = { histAccount = it },
                        )
                    }
                    histMsg?.let { EditNote(it) }
                    EditButton("Добавить запись", "income-hist-save", Modifier.fillMaxWidth(), plain = true) {
                        val from = parseDateText(histDate)
                        val last = existing.changes.maxOfOrNull { it.from } ?: existing.from
                        val any = histAmount.isNotBlank() || histDay.isNotBlank() || histTax.isNotBlank() || histAccount != null
                        when {
                            from == null -> {
                                histOk = false
                                histMsg = "Дата не распознана: нужно 01.03.2027."
                            }
                            from <= last -> {
                                histOk = false
                                histMsg = "История только дописывается: дата должна быть позже " + dateText(last) + "."
                            }
                            !existing.active(from.ym) -> {
                                histOk = false
                                histMsg = "Дата изменения выходит за срок дохода. Сначала продлите его."
                            }
                            !any -> {
                                histOk = false
                                histMsg = "Заполните хотя бы одно новое значение."
                            }
                            else -> {
                                var problem = histAccount?.let { incomeAccountProblem(profile, "доход", it) }
                                val sum = if (histAmount.isBlank()) null else parseRubText(histAmount).also {
                                    if (it == null || it.v <= 0L) problem = "Укажите доход больше нуля."
                                }
                                val dayV = if (histDay.isBlank()) null else histDay.trim().toIntOrNull()?.takeIf { it in 1..31 }.also {
                                    if (it == null) problem = "День прихода от 1 до 31."
                                }
                                val taxV = if (histTax.isBlank()) null else parseBpText(histTax).also {
                                    if (it == null) problem = "Ставка налога не распознана."
                                }
                                if (taxV != null && taxV.v > 10_000) problem = "Ставка налога больше 100 процентов."
                                if (problem != null) {
                                    histOk = false
                                    histMsg = problem
                                } else {
                                    val change = IncomeChange(
                                        from = from, amount = sum, day = dayV, taxBp = taxV,
                                        account = histAccount,
                                    )
                                    val outcome = state.edit { p ->
                                        p.copy(incomes = p.incomes.map { if (it.id == existing.id) it.withIncomeChange(change) else it })
                                    }
                                    if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
                                        histOk = false
                                        histMsg = outcome.message
                                    } else {
                                        histDate = ""
                                        histAmount = ""
                                        histDay = ""
                                        histTax = ""
                                        histAccount = null
                                        histOk = true
                                        histMsg = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
                                    }
                                }
                            }
                        }
                    }
                }
            }

            error?.let { EditHint(it) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton(if (existing == null) "Добавить" else "Сохранить", "income-save", Modifier.weight(1f)) {
                    error = saveIncome(
                        state = state,
                        existing = existing,
                        kind = kind,
                        name = name,
                        amount = amount,
                        day = day,
                        tax = tax,
                        from = from,
                        until = until,
                        account = account,
                    )
                    if (error == null) onClose()
                }
                EditButton("Отмена", "income-cancel", Modifier.weight(1f), plain = true) { onClose() }
            }
            if (existing != null) {
                EditButton("Удалить доход", "income-delete", Modifier.fillMaxWidth(), danger = true) { askDelete = true }
            }
            KitLabel(INCOME_CAPTION)
        }
    }

    if (askDelete && existing != null) {
        KitConfirm(
            tag = "income-delete-dialog",
            title = "Удалить доход?",
            sub = "Доход исчезнет из плана начиная со следующего месяца. Записанные дни остаются.",
            confirmTag = "income-delete-confirm",
            cancelTag = "income-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                val outcome = state.edit { p -> p.copy(incomes = p.incomes.filterNot { it.id == existing.id }) }
                askDelete = false
                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else {
                    onClose()
                }
            },
        )
    }
}

/**
 * Проверка формы и запись дохода. Возвращает причину отказа или null после сохранения.
 * Ставка налога допускается только от нуля до ста процентов: больше ста процентов налога не бывает.
 */
private fun saveIncome(
    state: AppState,
    existing: IncomeSource?,
    kind: IncomeKind,
    name: String,
    amount: String,
    day: String,
    tax: String,
    from: String,
    until: String,
    account: AccountId?,
): String? {
    val profile = state.profile ?: return "Профиль не открыт."
    val sum = parseRubText(amount)?.takeIf { it.v > 0L } ?: return "Введите сумму дохода: без неё доход нулевой."
    val dayValue = day.trim().toIntOrNull()?.takeIf { it in 1..31 }
        ?: return "День дохода: число от 1 до 31."
    val bp = if (tax.isBlank()) Bp(0) else parseBpText(tax) ?: return "Ставка налога не распознана: нужно число процентов."
    if (bp.v > 10_000) return "Ставка налога больше 100 процентов: проверьте число."
    val start = parseDateText(from) ?: return "Дата начала не распознана: нужно 01.03.2027."
    val end = if (until.isBlank()) {
        null
    } else {
        parseDateText(until) ?: return "Дата окончания не распознана: нужно 31.12.2030."
    }
    if (end != null && end < start) return "Доход не может кончиться раньше, чем начаться."
    incomeAccountProblem(profile, "доход", account)?.let { return it }

    val source = IncomeSource(
        id = existing?.id ?: IncomeId(NewIds.next("income")),
        kind = kind,
        name = name.trim(),
        from = start,
        until = end,
        amount = sum,
        day = dayValue,
        taxBp = bp,
        account = account,
        changes = existing?.changes.orEmpty(),
    )
    val outcome = state.edit { p ->
        p.copy(
            incomes = if (existing == null) p.incomes + source
            else p.incomes.map { if (it.id == source.id) source else it },
        )
    }
    return (outcome as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
}
