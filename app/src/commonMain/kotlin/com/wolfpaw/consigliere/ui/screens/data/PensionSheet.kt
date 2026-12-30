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
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.NewIds
import com.wolfpaw.consigliere.core.model.Pension
import com.wolfpaw.consigliere.core.model.pensionsInDisplayOrder
import com.wolfpaw.consigliere.core.model.PensionId
import com.wolfpaw.consigliere.core.model.PensionIndexation
import com.wolfpaw.consigliere.core.model.PensionKind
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
 * Пенсия (макет 4.16): список пенсий и лист одной пенсии.
 *
 * В листе: вид, сумма из выписки, день доставки, дата начала и окончания, счёт и список индексаций
 * со своими датами и процентами. Индексация не привязана к 1 января (замечание 4.16): повышение с 15-го
 * значит, что 15-го и позже приходит новая сумма, а до 15-го действует прежняя.
 *
 * Всё считается в ядре: лист только собирает числа в [Pension] и сохраняет профиль через [AppState.edit].
 */
@Composable
fun PensionsSheet(state: AppState, onClose: () -> Unit, openId: String? = null) {
    val profile = state.profile ?: return
    var editing by remember { mutableStateOf<String?>(openId) }
    var adding by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        val existing = editing?.let { id -> profile.pensions.firstOrNull { it.id.v == id } }
        PensionForm(state, existing, onClose = { editing = null; adding = false })
        return
    }

    ExplainSheet("Пенсия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.pensions.isEmpty()) {
                KitLabel("Пенсии нет. Это нормально: тогда доходы идут только с работы и подработки.")
            } else {
                KitCard {
                    KitTitle("Из выписки СФР")
                    profile.pensionsInDisplayOrder().forEach { p ->
                        KitRow(pensionTitle(p), value = pensionRowText(p, state.asOf), onClick = { editing = p.id.v })
                        if (p.indexations.isNotEmpty()) {
                            KitLabel(indexationsText(p.indexations))
                        }
                    }
                }
            }
            KitButton("Добавить пенсию", Modifier.fillMaxWidth().testTag("pension-add"), fullWidth = true) { adding = true }
            KitLabel(PENSION_CAPTION)
        }
    }
}

/** Черновик индексации: две строки ввода, пока человек их не сохранил. */
private data class IndexDraft(val from: String = "", val percent: String = "")

@Composable
private fun PensionForm(state: AppState, existing: Pension?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var kind by remember { mutableStateOf(existing?.kind ?: PensionKind.OLD_AGE) }
    var amount by remember { mutableStateOf(existing?.let { rubText(it.amount) }.orEmpty()) }
    var day by remember { mutableStateOf((existing?.day ?: 10).toString()) }
    var from by remember { mutableStateOf(dateText(existing?.from ?: state.asOf)) }
    var until by remember { mutableStateOf(existing?.until?.let { dateText(it) }.orEmpty()) }
    var account by remember { mutableStateOf(existing?.account) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var indexations by remember {
        mutableStateOf(existing?.indexHistory?.map { IndexDraft(dateText(it.from), bpText(it.bp)) }.orEmpty())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }

    ExplainSheet(if (existing == null) "Новая пенсия" else "Пенсия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Text("Вид", color = Kit.Muted, fontSize = KitType.Label.sp)
            ChoiceChips(
                options = PensionKind.entries,
                selected = kind,
                label = { it.label },
                tag = { "pension-kind-" + it.name.lowercase() },
                onPick = { kind = it },
            )

            MoneyField(
                value = amount,
                onValueChange = { amount = it },
                label = "В месяц сейчас, как в выписке",
                tag = "pension-amount",
                hint = "Это факт из выписки СФР. Повышения задаются ниже, каждое своей датой.",
            )
            MoneyField(
                value = day,
                onValueChange = { day = it },
                label = "Приходит какого числа",
                tag = "pension-day",
                hint = "В коротком месяце пенсия приходит последним днём.",
            )
            MoneyField(
                value = from,
                onValueChange = { from = it },
                label = "С какой даты",
                tag = "pension-from",
            )
            MoneyField(
                value = until,
                onValueChange = { until = it },
                label = "По какое число, можно пусто",
                tag = "pension-until",
                hint = "Пусто значит бессрочно. Последний день включён.",
            )

            Text("Счёт", color = Kit.Muted, fontSize = KitType.Label.sp)
            if (profile.accounts.isEmpty()) {
                EditNote(noAccountsHint())
            } else {
                // Счёт у пенсии обязателен (решение владельца 29.11, `B-136`): пустого варианта нет.
                val accountChoices: List<AccountId?> = accountIdsOf(profile.accountsInDisplayOrder())
                ChoiceChips(
                    options = accountChoices,
                    selected = account,
                    label = { id -> id?.let { accountName(profile.accounts, it) }.orEmpty() },
                    tag = { id -> "pension-account-" + (id?.v ?: "none") },
                    onPick = { account = it },
                )
                val chosen = account
                if (chosen != null && chosen in accountChoices) {
                    EditNote("Пенсия придёт на счёт «" + accountName(profile.accounts, chosen) + "».")
                } else {
                    EditNote(if (accountChoices.isEmpty()) "Добавьте обычный рублёвый счёт в разделе «Счета»." else incomeAccountHint())
                }
            }

            Text("Индексации", color = Kit.Muted, fontSize = KitType.Label.sp)
            EditNote("Каждая индексация со своей датой: с этого дня приходит новая сумма, до него прежняя.")
            indexations.forEachIndexed { i, draft ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MoneyField(
                        value = draft.from,
                        onValueChange = { v ->
                            indexations = indexations.mapIndexed { j, d -> if (j == i) d.copy(from = v) else d }
                        },
                        label = "Индексация ${i + 1}: с даты",
                        tag = "pension-index-date-$i",
                    )
                    MoneyField(
                        value = draft.percent,
                        onValueChange = { v ->
                            indexations = indexations.mapIndexed { j, d -> if (j == i) d.copy(percent = v) else d }
                        },
                        label = "Процент",
                        tag = "pension-index-percent-$i",
                    )
                    // Над кнопкой поля называют индексацию: «Убрать» относится к ним, а `talk` говорит номер (`B-85`).
                    EditButton(
                        "Убрать",
                        "pension-index-remove-$i",
                        Modifier.fillMaxWidth(),
                        plain = true,
                        talk = "Убрать индексацию ${i + 1}",
                    ) { indexations = indexations.filterIndexed { j, _ -> j != i } }
                }
            }
            EditButton("Добавить индексацию", "pension-index-add", Modifier.fillMaxWidth(), plain = true) {
                indexations = indexations + IndexDraft()
            }

            MoneyField(
                value = note,
                onValueChange = { note = it },
                label = "Заметка, необязательно",
                tag = "pension-note",
            )

            error?.let { EditHint(it) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton(if (existing == null) "Добавить" else "Сохранить", "pension-save", Modifier.weight(1f)) {
                    error = savePension(
                        state = state,
                        existing = existing,
                        kind = kind,
                        amount = amount,
                        day = day,
                        from = from,
                        until = until,
                        account = account,
                        note = note,
                        drafts = indexations,
                    )
                    if (error == null) onClose()
                }
                EditButton("Отмена", "pension-cancel", Modifier.weight(1f), plain = true) { onClose() }
            }
            if (existing != null) {
                EditButton("Удалить пенсию", "pension-delete", Modifier.fillMaxWidth(), danger = true) {
                    askDelete = true
                }
            }
            KitLabel(PENSION_CAPTION)
        }
    }

    if (askDelete && existing != null) {
        KitConfirm(
            tag = "pension-delete-dialog",
            title = "Удалить пенсию?",
            sub = "Пенсия исчезнет из доходов месяцев начиная с «" + dateWords(existing.from) +
                "». Прошлые записи человека это не меняет.",
            confirmTag = "pension-delete-confirm",
            cancelTag = "pension-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                val outcome = state.edit { p -> p.copy(pensions = p.pensions.filterNot { it.id == existing.id }) }
                askDelete = false
                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else {
                    onClose()
                }
            },
        )
    }
}

/**
 * Проверка формы и запись пенсии. Возвращает причину отказа или null после сохранения.
 *
 * Проверки говорят словами то, что модель проверила бы исключением: человеку нужен ответ в листе,
 * а не падение экрана. Сохранение идёт одним [AppState.edit], то есть тем же путём, что и остальные данные.
 */
private fun savePension(
    state: AppState,
    existing: Pension?,
    kind: PensionKind,
    amount: String,
    day: String,
    from: String,
    until: String,
    account: AccountId?,
    note: String,
    drafts: List<IndexDraft>,
): String? {
    val profile = state.profile ?: return "Профиль не открыт."
    val sum = parseRubText(amount)?.takeIf { it.v > 0L } ?: return "Введите сумму из выписки СФР: без суммы пенсии нет."
    val dayValue = day.trim().toIntOrNull()?.takeIf { it in 1..31 }
        ?: return "День доставки: число от 1 до 31."
    val start = parseDateText(from) ?: return "Дата начала не распознана: нужно 01.03.2027."
    val end = if (until.isBlank()) {
        null
    } else {
        parseDateText(until) ?: return "Дата окончания не распознана: нужно 31.12.2030."
    }
    if (end != null && end < start) return "Пенсия не может кончиться раньше, чем начаться."
    incomeAccountProblem(profile, "пенсия", account)?.let { return it }

    val indexations = ArrayList<PensionIndexation>(drafts.size)
    drafts.forEachIndexed { i, draft ->
        val date: Date = parseDateText(draft.from) ?: return "Индексация ${i + 1}: нужна дата, например 01.04.2027."
        val bp: Bp = parseBpText(draft.percent) ?: return "Индексация ${i + 1}: нужен процент, например 8."
        if (bp.v > 10_000) return "Индексация ${i + 1}: больше 100 процентов не бывает."
        indexations += PensionIndexation(date, bp)
    }

    val pension = Pension(
        id = existing?.id ?: PensionId(NewIds.next("pension")),
        kind = kind,
        amount = sum,
        day = dayValue,
        from = start,
        until = end,
        indexations = indexations,
        account = account,
        note = note.trim(),
    )
    val outcome = state.edit { p ->
        p.copy(
            pensions = if (existing == null) p.pensions + pension
            else p.pensions.map { if (it.id == pension.id) pension else it },
        )
    }
    return (outcome as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
}
