package com.wolfpaw.consigliere.ui.screens.goals

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * Рефинансирование (3.20): банк предлагает новый кредит, который гасит старый.
 *
 * В чистом срезе рефинансирования пока нет: закрытие кредита датой (`Loan.closedOn`) и перенос
 * платежей в профиле относятся к отдельному срезу. Экран не считает по старым правилам и честно
 * говорит причину, сохраняя поля и подписи формы.
 */
@Composable
fun RefinanceSheet(state: AppState, initial: LoanId? = null, onClose: () -> Unit) {
    val profile = state.profile ?: return
    // Рефинансировать можно действующий кредит: не закрытый и уже открытый.
    val candidates = profile.loans.filter { it.closedOn == null }
    var loanId by remember { mutableStateOf(initial ?: candidates.firstOrNull()?.id) }
    var dateText by remember { mutableStateOf(dateStr(state.asOf)) }
    var rateText by remember { mutableStateOf("") }
    var monthsText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf("") }
    var insuranceText by remember { mutableStateOf("") }
    var monthly by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    ExplainSheet("Рефинансирование", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (candidates.isEmpty()) {
                KitLabel("Действующих кредитов нет: рефинансировать нечего.")
                return@ExplainSheet
            }

            KitTitle("Какой кредит")
            KitChipFlow {
                candidates.take(4).forEach { l ->
                    Chip(l.name, loanId == l.id, "refi-loan-" + l.id.v) {
                        loanId = l.id
                        error = null
                    }
                }
            }

            Field("Дата нового кредита", dateText, "refi-date", "Дата рефинансирования") { dateText = it }
            Field("Ставка, % годовых", rateText, "refi-rate", "Новая ставка") { rateText = it; error = null }
            Field("Срок, месяцев", monthsText, "refi-months", "Срок нового кредита") { monthsText = it; error = null }
            Field("Комиссия, руб", feeText, "refi-fee", "Комиссия банка") { feeText = it; error = null }
            Field("Страховка, руб", insuranceText, "refi-insurance", "Страховка") { insuranceText = it; error = null }
            KitChipFlow {
                Chip("Разово", !monthly, "refi-once") { monthly = false; error = null }
                Chip("Каждый месяц", monthly, "refi-monthly") { monthly = true; error = null }
            }

            error?.let {
                Text(it, Modifier.fillMaxWidth().testTag("refi-error"), color = Kit.Danger, fontSize = KitType.Label.sp)
            }

            KitButton("Сравнить", Modifier.fillMaxWidth().testTag("refi-compare"), secondary = true, fullWidth = true) {
                error = REFINANCE_NOT_IN_SLICE
            }

            KitButton("Принять рефинансирование", Modifier.fillMaxWidth().testTag("refi-accept"), fullWidth = true) {
                error = REFINANCE_NOT_IN_SLICE
            }

            KitLabel(REFINANCE_NOT_IN_SLICE, Modifier.testTag("refi-reason"))
        }
    }
}

/** Честная причина, почему рефинансирование не считается: чистого среза для него ещё нет. */
private const val REFINANCE_NOT_IN_SLICE =
    "Рефинансирование пока не входит в чистый расчёт: сравнение выгоды и перенос платежей " +
        "требуют отдельного среза."

@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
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

private fun dateStr(d: Date): String =
    d.d.toString().padStart(2, '0') + "." + d.m.toString().padStart(2, '0') + "." + d.y
