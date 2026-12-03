package com.wolfpaw.consigliere3.ui.screens.goals

import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.debt.RefiCompare
import com.wolfpaw.consigliere3.core.debt.RefiOffer
import com.wolfpaw.consigliere3.core.debt.acceptRefinance
import com.wolfpaw.consigliere3.core.debt.canRefinance
import com.wolfpaw.consigliere3.core.debt.compareRefinance
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.LoanId
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitChip
import com.wolfpaw.consigliere3.ui.kit.KitChipFlow
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle
import com.wolfpaw.consigliere3.ui.screens.money.parseDateText
import com.wolfpaw.consigliere3.ui.screens.money.parseRubText

/**
 * Рефинансирование (3.20): банк предлагает новый кредит, который гасит старый.
 *
 * Сравнение считает ядро: проценты старого после даты минус проценты нового, минус комиссия и страховка.
 * «Принять» закрывает старый кредит датой и открывает новый с тем же днём платежа. Прошлое не переписывается:
 * до даты платили по старому.
 */
@Composable
fun RefinanceSheet(state: AppState, initial: LoanId? = null, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val candidates = profile.loans.filter { canRefinance(it) }
    var loanId by remember { mutableStateOf(initial ?: candidates.firstOrNull()?.id) }
    var dateText by remember { mutableStateOf(dateStr(state.asOf)) }
    var rateText by remember { mutableStateOf("") }
    var monthsText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf("") }
    var insuranceText by remember { mutableStateOf("") }
    var monthly by remember { mutableStateOf(false) }
    var compare by remember { mutableStateOf<RefiCompare?>(null) }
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
                        compare = null
                    }
                }
            }

            Field("Дата нового кредита", dateText, "refi-date", "Дата рефинансирования") { dateText = it }
            Field("Ставка, % годовых", rateText, "refi-rate", "Новая ставка") { rateText = it; compare = null }
            Field("Срок, месяцев", monthsText, "refi-months", "Срок нового кредита") { monthsText = it; compare = null }
            Field("Комиссия, руб", feeText, "refi-fee", "Комиссия банка") { feeText = it; compare = null }
            Field("Страховка, руб", insuranceText, "refi-insurance", "Страховка") { insuranceText = it; compare = null }
            KitChipFlow {
                Chip("Разово", !monthly, "refi-once") { monthly = false; compare = null }
                Chip("Каждый месяц", monthly, "refi-monthly") { monthly = true; compare = null }
            }

            error?.let {
                Text(it, Modifier.fillMaxWidth().testTag("refi-error"), color = Kit.Danger, fontSize = KitType.Label.sp)
            }

            KitButton("Сравнить", Modifier.fillMaxWidth().testTag("refi-compare"), fullWidth = true) {
                val built = buildOffer(dateText, rateText, monthsText, feeText, insuranceText, monthly)
                if (loanId == null || built == null) {
                    error = "Проверьте дату, ставку, срок и суммы"
                } else {
                    error = null
                    val id = loanId!!
                    compare = try {
                        compareRefinance(profile.loans, profile.startMonth, id, built)
                    } catch (e: Exception) {
                        error = "Не удалось сравнить: кредит на эту дату не действует"
                        null
                    }
                }
            }

            compare?.let { c ->
                KitCard {
                    KitTitle("Что получится")
                    Line("Долг на дату", money(c.debt.principal), "refi-debt")
                    Line("Платёж сейчас", money(c.old.payment), "refi-old-pay")
                    Line("Платёж после", money(c.new.payment), "refi-new-pay")
                    Line("Закроется сейчас", endText(c.old.end), "refi-old-end")
                    Line("Закроется после", endText(c.new.end), "refi-new-end")
                    Line("Проценты сейчас", money(c.oldInterest), "refi-old-interest")
                    Line("Проценты после", money(c.new.interest), "refi-new-interest")
                    Line("Комиссия и страховка", money(c.cost), "refi-cost")
                    val benefit = c.benefit
                    Line(
                        "Выгода",
                        if (benefit == null) "сравнить нельзя" else (if (benefit.v >= 0) "+" else "") + money(benefit),
                        "refi-benefit",
                    )
                }
            }

            KitButton("Принять рефинансирование", Modifier.fillMaxWidth().testTag("refi-accept"), fullWidth = true) {
                val c = compare
                val built = buildOffer(dateText, rateText, monthsText, feeText, insuranceText, monthly)
                if (c == null || built == null || loanId == null) {
                    error = "Сначала сравните: без расчёта принимать нечего"
                } else {
                    val oldId = loanId!!
                    val newId = LoanId("refi-" + oldId.v + "-" + built.date.y + "-" + built.date.m)
                    state.edit { p ->
                        val accepted = acceptRefinance(p.loans, p.startMonth, oldId, built, newId)
                        p.copy(loans = accepted.loans)
                    }
                    onClose()
                }
            }

            KitLabel(
                "Новый кредит закрывает старый датой. До неё платежи идут по старым условиям, " +
                    "поэтому прошлые месяцы не меняются.",
            )
        }
    }
}

/** Собирает предложение банка из полей. null - какое-то поле не читается. */
private fun buildOffer(
    dateText: String,
    rateText: String,
    monthsText: String,
    feeText: String,
    insuranceText: String,
    monthly: Boolean,
): RefiOffer? {
    val date = parseDateText(dateText) ?: return null
    val rateBp = com.wolfpaw.consigliere3.ui.screens.money.parseBpText(rateText) ?: return null
    val months = monthsText.trim().toIntOrNull() ?: return null
    if (months < 1 || months > 600) return null
    return RefiOffer(
        date = date,
        rateBp = rateBp,
        months = months,
        fee = parseRubText(feeText) ?: Kop(0),
        insurance = parseRubText(insuranceText) ?: Kop(0),
        insuranceMonthly = monthly,
    )
}

@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                .semantics { contentDescription = description },
        )
    }
}

@Composable
private fun Line(label: String, value: String, tag: String) {
    Row(Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        Text(value, color = Kit.Text, fontSize = KitType.Body.sp)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, onClick = onClick)
}

private fun money(k: Kop): String = rubText(k) + " руб"

private fun endText(d: com.wolfpaw.consigliere3.core.YearMonth?): String =
    if (d == null) "не закрывается" else monthTitle(d.m) + " " + d.y

private fun dateStr(d: Date): String =
    d.d.toString().padStart(2, '0') + "." + d.m.toString().padStart(2, '0') + "." + d.y
