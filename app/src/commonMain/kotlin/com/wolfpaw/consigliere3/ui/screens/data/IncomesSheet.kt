package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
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
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.IncomeId
import com.wolfpaw.consigliere3.core.model.IncomeEstimate
import com.wolfpaw.consigliere3.core.model.IncomeKind
import com.wolfpaw.consigliere3.core.model.IncomeSource
import com.wolfpaw.consigliere3.core.model.NewIds
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.kit.KitConfirm
import com.wolfpaw.consigliere3.ui.screens.money.EditButton
import com.wolfpaw.consigliere3.ui.screens.money.EditHint
import com.wolfpaw.consigliere3.ui.screens.money.EditNote
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.MoneyField
import com.wolfpaw.consigliere3.ui.screens.money.bpText
import com.wolfpaw.consigliere3.ui.screens.money.dateText
import com.wolfpaw.consigliere3.ui.screens.money.parseBpText
import com.wolfpaw.consigliere3.ui.screens.money.parseDateText
import com.wolfpaw.consigliere3.ui.screens.money.parseRubText

/**
 * Доходы сверх работы (4.15, 4.16): подработка, аренда, пособие, самозанятость, договор ГПХ.
 *
 * Аренда здесь готовым видом, а не «другим»: у неё своя подпись в модели ([IncomeKind.RENT]), свой день
 * и своя ставка налога. Налог не прячется внутри дохода: приход и налог это две строки плана,
 * приход 5-го числа и налог 28-го следующего месяца (FIN-RENT).
 *
 * Пенсия сюда не заводится: у неё отдельный блок «Пенсия», потому что НДФЛ с неё не удерживается,
 * а повышения задаются своей датой.
 */
@Composable
fun IncomesSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        val existing = editing?.let { id -> profile.incomes.firstOrNull { it.id.v == id } }
        IncomeForm(state, existing, onClose = { editing = null; adding = false })
        return
    }

    ExplainSheet("Доходы сверх работы", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.incomes.isEmpty()) {
                KitLabel("Доходов нет. Это нормально: тогда считаются только работа и пенсия.")
            } else {
                KitCard {
                    KitTitle("Приходит каждый месяц")
                    profile.incomes.forEach { s ->
                        KitRow(
                            s.name.ifBlank { s.kind.label },
                            value = incomeRowText(s),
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
    var amount by remember { mutableStateOf(existing?.let { rubText(it.amount) }.orEmpty()) }
    var range by remember { mutableStateOf(existing?.amountTo != null) }
    var amountTo by remember { mutableStateOf(existing?.amountTo?.let { rubText(it) }.orEmpty()) }
    var estimate by remember { mutableStateOf(existing?.estimate ?: IncomeEstimate.MIN) }
    var own by remember { mutableStateOf(existing?.ownAmount?.let { rubText(it) }.orEmpty()) }
    var day by remember { mutableStateOf((existing?.day ?: 5).toString()) }
    var tax by remember { mutableStateOf(bpText(existing?.taxBp ?: Bp(1_300))) }
    var from by remember { mutableStateOf(dateText(existing?.from ?: state.asOf)) }
    var until by remember { mutableStateOf(existing?.until?.let { dateText(it) }.orEmpty()) }
    var account by remember { mutableStateOf(existing?.account) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }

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
            Text("Сумма", color = Kit.Muted, fontSize = KitType.Label.sp)
            ChoiceChips(
                options = listOf(false, true),
                selected = range,
                label = { if (it) "От и до" else "Одна сумма" },
                tag = { if (it) "income-range-on" else "income-range-off" },
                onPick = { range = it },
            )
            if (range) {
                Text("Сумма до налога", color = Kit.Muted, fontSize = KitType.Label.sp)
                MoneyField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = "От",
                    tag = "income-amount-from",
                )
                MoneyField(
                    value = amountTo,
                    onValueChange = { amountTo = it },
                    label = "До",
                    tag = "income-amount-to",
                    hint = "Диапазон хранится отдельно: в план идёт выбранная оценка.",
                )
                Text("Что брать в расчёт", color = Kit.Muted, fontSize = KitType.Label.sp)
                ChoiceChips(
                    options = IncomeEstimate.entries,
                    selected = estimate,
                    label = { it.label },
                    tag = { "income-estimate-" + it.name.lowercase() },
                    onPick = { estimate = it },
                )
                if (estimate == IncomeEstimate.OWN) {
                    MoneyField(
                        value = own,
                        onValueChange = { own = it },
                        label = "Своя сумма до налога",
                        tag = "income-own",
                        hint = "Сколько ждёте в этом месяце. Попадать в границы не обязана.",
                    )
                }
            } else {
                MoneyField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = "Сколько приходит до налога",
                    tag = "income-amount",
                )
            }
            incomePlanAmount(amount, if (range) amountTo else "", estimate, if (range) own else "")?.let { planned ->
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
                val accountChoices: List<AccountId?> = accountIdsOf(profile.accounts)
                ChoiceChips(
                    options = accountChoices,
                    selected = account,
                    label = { id -> id?.let { accountName(profile.accounts, it) }.orEmpty() },
                    tag = { id -> "income-account-" + (id?.v ?: "none") },
                    onPick = { account = it },
                )
                val chosen = account
                if (chosen != null) {
                    EditNote("Доход придёт на счёт «" + accountName(profile.accounts, chosen) + "».")
                } else {
                    EditNote(incomeAccountHint())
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

            error?.let { EditHint(it) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton(if (existing == null) "Добавить" else "Сохранить", "income-save", Modifier.weight(1f)) {
                    error = saveIncome(
                        state = state,
                        existing = existing,
                        kind = kind,
                        name = name,
                        amount = amount,
                        range = range,
                        amountTo = amountTo,
                        estimate = estimate,
                        own = own,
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
                state.edit { p -> p.copy(incomes = p.incomes.filterNot { it.id == existing.id }) }
                askDelete = false
                onClose()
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
    range: Boolean,
    amountTo: String,
    estimate: IncomeEstimate,
    own: String,
    day: String,
    tax: String,
    from: String,
    until: String,
    account: AccountId?,
): String? {
    val profile = state.profile ?: return "Профиль не открыт."
    val sum = parseRubText(amount) ?: return "Введите сумму дохода: без неё доход нулевой."
    if (range && amountTo.isBlank()) return "Сумма бывает разной: нужны оба числа, от и до."
    val upper = if (!range) {
        null
    } else {
        parseRubText(amountTo) ?: return "Верхняя граница не распознана: нужно 15 000."
    }
    if (upper != null && upper < sum) return "Сумма от больше суммы до: поменяйте числа местами."
    // Своя сумма хранится отдельно от оценки, как и диапазон: переключение оценки туда-обратно
    // не теряет введённое число. Сумма не сравнивается с границами: ждать можно и больше максимума.
    val ownSum = if (range && own.isNotBlank()) {
        parseRubText(own) ?: return "Своя сумма не распознана: нужно 12 000."
    } else {
        null
    }
    if (range && estimate == IncomeEstimate.OWN && ownSum == null) {
        return "Своя оценка: введите сумму, которая придёт в этом месяце."
    }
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
        amountTo = upper,
        estimate = estimate,
        ownAmount = ownSum,
        day = dayValue,
        taxBp = bp,
        account = account,
    )
    state.edit { p ->
        p.copy(
            incomes = if (existing == null) p.incomes + source
            else p.incomes.map { if (it.id == source.id) source else it },
        )
    }
    return null
}
