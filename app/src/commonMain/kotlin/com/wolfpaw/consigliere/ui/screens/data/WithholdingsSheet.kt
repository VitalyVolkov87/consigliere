package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.WithholdId
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.Withholding
import com.wolfpaw.consigliere.core.model.withholdingsInDisplayOrder
import com.wolfpaw.consigliere.core.rub
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.parseDateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Удержания из выплат (4.17, 4.18): алименты, исполнительные листы, профсоюз, заём, добровольные.
 *
 * Считаются от суммы, которая уже пришла человеку, то есть после НДФЛ. Доля и твёрдая сумма могут
 * сочетаться. Предел по закону: на детей до 70 процентов выплаты, на остальное до половины (ст. 138 ТК).
 * Прошлые месяцы не пересчитываются: удержание действует с даты.
 */
@Composable
fun WithholdingsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    if (editing != null || adding) {
        val current = profile.withholdings.firstOrNull { it.id.v == editing }
        WithholdingForm(state, current, onClose = { editing = null; adding = false }) { wh ->
            val outcome = state.edit { p -> p.copy(withholdings = p.withholdings.filterNot { it.id == wh.id }) }
            if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) outcome.message else {
                editing = null
                adding = false
                message = "Удержание удалено: в следующих месяцах его не будет"
                null
            }
        }
        return
    }

    ExplainSheet("Удержания", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.withholdings.isEmpty()) {
                KitLabel("Удержаний нет. Это нормально: тогда зарплата приходит целиком.")
            } else {
                KitCard {
                    KitTitle("Из заработка и пенсии")
                    // База удержания определена владельцем 14.12 (`B-538`): заработок и пенсия.
                    KitLabel("Считается с аванса, зарплаты, премий, больничных, отпускных и пенсии. Аренда, кэшбэк и проценты по вкладу в базу не входят.")
                    profile.withholdingsInDisplayOrder().forEach { w ->
                        val how = when {
                            w.shareBp.v > 0 && w.amount.v > 0 -> com.wolfpaw.consigliere.ui.screens.money.bpText(w.shareBp) + " % и " + rubText(w.amount) + "\u00A0₽"
                            w.shareBp.v > 0 -> com.wolfpaw.consigliere.ui.screens.money.bpText(w.shareBp) + " %"
                            else -> "${rubText(w.amount)}\u00A0₽"
                        }
                        KitRow(
                            w.name.ifBlank { "Удержание" },
                            value = how + " · " + kindTitle(w.kind),
                            onClick = { editing = w.id.v },
                        )
                    }
                }
            }
            message?.let {
                Text(it, Modifier.fillMaxWidth().testTag("withhold-message"), color = Kit.Muted, fontSize = KitType.Label.sp)
            }
            KitButton("Добавить удержание", Modifier.fillMaxWidth().testTag("withhold-add"), fullWidth = true) { adding = true }
            KitLabel("Считается от суммы после налога. На детей удерживают до 70 процентов, на остальное до половины.")
        }
    }
}

@Composable
private fun WithholdingForm(
    state: AppState,
    wh: Withholding?,
    onClose: () -> Unit,
    onDelete: (Withholding) -> String?,
) {
    var name by remember { mutableStateOf(wh?.name.orEmpty()) }
    var kind by remember { mutableStateOf(wh?.kind ?: WithholdKind.ALIMONY) }
    var share by remember { mutableStateOf(wh?.shareBp?.takeIf { it.v > 0 }?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "") }
    var amount by remember { mutableStateOf(wh?.amount?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    // Новая удержание начинается с сегодняшнего дня: подставлять пустое поле и требовать ввода незачем.
    var from by remember { mutableStateOf(wh?.from?.let { dateText(it) } ?: dateText(state.asOf)) }
    var until by remember { mutableStateOf(wh?.until?.let { dateText(it) } ?: "") }
    var payee by remember { mutableStateOf(wh?.payee.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    ExplainSheet(if (wh == null) "Новое удержание" else "Удержание", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Field("Название", name, "withhold-name", "Название удержания") { name = it }

            Text("Вид", color = Kit.Muted, fontSize = KitType.Label.sp)
            KitChipFlow {
                WithholdKind.entries.forEach { k ->
                    Chip(kindTitle(k), kind == k, "withhold-kind-" + k.name.lowercase()) { kind = k }
                }
            }

            Field("Доля от выплаты, %", share, "withhold-share", "Доля в процентах") { share = it }
            Field("Или твёрдая сумма, ₽", amount, "withhold-amount", "Твёрдая сумма") { amount = it }
            Field("С даты", from, "withhold-from", "Дата начала") { from = it }
            Field("По дату, можно пусто", until, "withhold-until", "Дата окончания") { until = it }
            Field("Получатель, необязательно", payee, "withhold-payee", "Получатель") { payee = it }

            error?.let {
                Text(it, Modifier.fillMaxWidth().testTag("withhold-error"), color = Kit.Danger, fontSize = KitType.Label.sp)
            }

            KitButton(if (wh == null) "Добавить" else "Сохранить", Modifier.fillMaxWidth().testTag("withhold-save"), fullWidth = true) {
                val built = buildWithholding(
                    id = wh?.id, name = name, kind = kind, share = share, amount = amount,
                    from = from, until = until, payee = payee,
                )
                if (built == null) {
                    error = "Проверьте название и даты. Укажите долю до 100% или положительную сумму."
                } else {
                    val outcome = state.edit { p ->
                        if (wh == null) p.copy(withholdings = p.withholdings + built)
                        else p.copy(withholdings = p.withholdings.map { if (it.id == built.id) built else it })
                    }
                    if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else onClose()
                }
            }
            if (wh != null) {
                KitButton("Удалить", Modifier.fillMaxWidth().testTag("withhold-delete"), danger = true, fullWidth = true) { error = onDelete(wh) }
            }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    tag: String,
    description: String,
    onChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, onClick = onClick)
}

/** Собирает удержание из полей формы. null - есть ошибка, её покажет экран. */
internal fun buildWithholding(
    id: WithholdId?,
    name: String,
    kind: WithholdKind,
    share: String,
    amount: String,
    from: String,
    until: String,
    payee: String,
): Withholding? {
    val title = name.trim()
    if (title.isEmpty()) return null
    val shareBp = if (share.isBlank()) com.wolfpaw.consigliere.core.model.Bp(0)
        else com.wolfpaw.consigliere.ui.screens.money.parseBpText(share) ?: return null
    val sum = if (amount.isBlank()) Kop(0) else parseRubText(amount) ?: return null
    if (shareBp.v !in 0..10000 || sum.v < 0L || '-' in amount || '−' in amount) return null
    if (shareBp.v == 0 && sum.v == 0L) return null
    val start = parseDateText(from) ?: return null
    val end = if (until.isBlank()) null else (parseDateText(until) ?: return null)
    if (end != null && end < start) return null
    return Withholding(
        id = id ?: WithholdId(com.wolfpaw.consigliere.core.model.NewIds.next("wh")),
        name = title,
        kind = kind,
        from = start,
        until = end,
        shareBp = shareBp,
        amount = sum,
        payee = payee.trim(),
    )
}

private fun kindTitle(k: WithholdKind): String = when (k) {
    WithholdKind.ALIMONY -> "Алименты"
    WithholdKind.WRIT -> "Исполнительный лист"
    WithholdKind.UNION -> "Профсоюз"
    WithholdKind.LOAN -> "Заём"
    WithholdKind.VOLUNTARY -> "Добровольное"
}

