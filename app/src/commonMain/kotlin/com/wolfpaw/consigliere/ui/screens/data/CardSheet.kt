package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.cardOwnSuspects
import com.wolfpaw.consigliere.core.model.withCardOwnZero
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.CARD_AVAILABLE_LABEL
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.OpSheet
import com.wolfpaw.consigliere.ui.screens.money.OpType
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.financeCreditUnknownText

/**
 * Минимальный платёж не задан: на дату нет ни процента, ни суммы, а долг больше нуля.
 * Решение владельца 14.12 (`B-539`, вариант В): ноль остаётся, но карточка предупреждает.
 */
internal fun cardMinimumMissing(terms: CardTerms?, debt: Kop, at: Date): Boolean =
    terms != null && debt.v > 0L && terms.minPctOn(at).v == 0 && terms.minFixedOn(at).v == 0L

/** Слова предупреждения: почему долг стоит и куда идти за правкой. */
internal const val CARD_NO_MINIMUM_NOTE =
    "Минимум неизвестен. Перенесите сумму и дату из банка, чтобы учесть платёж в бюджете."

/**
 * Карточка кредитки по одному номеру счёта: из «Долгов» и из «Счетов» человек попадает
 * в одну и ту же запись, а не в список обычных кредитов.
 *
 * Числа берутся из единственного снимка AppState через [cardSheetModel]: долг, доступный лимит,
 * свои деньги, ближайший платёж календаря и срок льготы. Старого движка и второго расчёта здесь
 * нет. Минимум по выписке чистый Finance пока не знает (нет долга выписки), поэтому вместо нуля
 * лист называет причину словами. Заблокированный снимок показывает причину без чисел.
 */
@Composable
fun CardSheet(state: AppState, id: String, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val card = profile.accounts.firstOrNull { it.id.v == id }
    if (card == null) {
        onClose()
        return
    }
    val snapshot = state.financeSnapshot
    val model = remember(snapshot) { snapshot?.let { cardSheetModel(it, profile, card.id) } }
    var paying by remember { mutableStateOf(false) }
    var configuring by remember { mutableStateOf(false) }
    var entering by remember { mutableStateOf(false) }
    if (entering) {
        val edit = remember { StatementEditor(state.asOf, card, snapshot) }
        if (edit.calendar) {
            StatementCalendar(edit)
            return
        }
        ExplainSheet("Платёж по выписке", { entering = false }) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                KitTitle(card.name)
                StatementFields(edit)
                KitButton("Сохранить", Modifier.fillMaxWidth().testTag("statement-save"), fullWidth = true) {
                    if (edit.error == null && (edit.amount.isNotBlank() || edit.current != null)) {
                        val terms = (card.card ?: CardTerms()).copy(statements = edit.entries(card))
                        state.edit { p -> edit.update(p, card.copy(card = terms)) }
                        entering = false
                    } else edit.submitted = true
                }
            }
        }
        return
    }
    if (configuring) {
        AccountsSheet(state, onClose = { configuring = false }, openId = card.id.v)
        return
    }
    if (paying) {
        OpSheet(
            state = state,
            asOf = state.asOf,
            startType = OpType.CARD_PAY,
            startCard = card.id,
            startAmount = model?.minimumPlan?.left?.takeIf { it.v > 0L },
            onClose = { paying = false },
        )
        return
    }
    ExplainSheet(card.name, onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                val bill = model?.minimumPlan
                KitTitle(when {
                    bill == null -> "Обязательный платёж"
                    bill.bank -> "По данным банка"
                    bill.basis == null -> "По правке в плане"
                    else -> "Прогноз минимума"
                })
                if (bill != null) {
                    KitRow("До " + dateText(bill.date), value = if (bill.left.v == 0L) "Покрыто" else rubText(bill.left) + " ₽",
                        valueColor = if (bill.left.v == 0L) Kit.Green else Kit.Text)
                    if (bill.basis != null) {
                        val terms = card.card ?: CardTerms()
                        KitLabel("На " + dateText(bill.since) + " долг без процентов " + rubText(requireNotNull(bill.basis)) +
                            " ₽. Берём " + com.wolfpaw.consigliere.ui.screens.money.bpText(terms.minPctOn(bill.date)) +
                            "%, минимум " + rubText(terms.minFixedOn(bill.date)) + " ₽ в пределах долга. Проценты " +
                            rubText(bill.interest) + " ₽. Проверьте сумму в банке.")
                    }
                    if (bill.credited.v + bill.planned.v > 0) {
                        KitRow("Было к оплате", value = rubText(bill.requested) + " ₽")
                        KitRow("Учтено по сегодня", value = rubText(bill.credited) + " ₽")
                        if (bill.planned.v > 0) KitRow("Будут пополнения", value = rubText(bill.planned) + " ₽")
                    }
                } else if (model?.minimumMissing == true) {
                    KitLabel(CARD_NO_MINIMUM_NOTE, Modifier.testTag("card-no-minimum"), color = Kit.Warn)
                } else KitLabel("В плане нет ближайшего минимума.")
                KitButton(if (bill?.bank == true) "Обновить выписку" else "Указать минимум",
                    Modifier.fillMaxWidth().testTag("card-statement"), fullWidth = true) { entering = true }
            }
            KitCard {
                if (model == null) {
                    KitLabel(
                        "Расчёт неполный: числа карты не показаны, пока причина не устранена.",
                        Modifier.testTag("card-blocked"),
                    )
                    snapshot?.gaps?.forEach { gap ->
                        KitLabel(if (gap.detail.isNotBlank()) gap.detail else gap.code.name)
                    }
                } else {
                    KitRow(
                        "Долг на " + dateText(model.asOf),
                        Modifier.testTag("card-debt"),
                        value = rubText(model.debt) + "\u00A0₽",
                    )
                    KitRow(
                        CARD_AVAILABLE_LABEL,
                        Modifier.testTag("card-free-limit"),
                        value = rubText(model.available) + "\u00A0₽",
                    )
                    KitRow(
                        "Свои деньги (переплата)",
                        Modifier.testTag("card-own"),
                        value = rubText(model.own) + "\u00A0₽",
                    )
                    model.budget?.let { b ->
                    KitRow("На покупки до " + dateText(b.through), value = rubText(b.availableToday) + " ₽", valueColor = Kit.Green)
                }
                val next = model.nextPayment
                if (next != null && next.date != model.minimumPlan?.date) {
                    KitRow("Пополнение в плане", Modifier.testTag("card-next-payment"),
                        value = dateText(next.date) + " · " + rubText(next.amount) + " ₽", wide = true)
                }
                model.graceDeadline?.let { due ->
                        KitRow(
                            "Погасить к сроку льготы",
                            Modifier.testTag("card-grace-deadline"),
                            value = graceDeadlineLine(listOf(due)),
                        )
                    }
                    KitLabel("Лимит " + rubText(model.limit) + " ₽. Доступный кредит не входит в бюджет покупок.")
                }
            }
            if (card.id in profile.cardOwnSuspects()) {
                KitCard(Modifier.testTag("card-own-suspect")) {
                    KitLabel(
                        "Свои деньги больше лимита или совпали с числом «" + CARD_AVAILABLE_LABEL + "». " +
                            "Возможно, здесь записан доступный остаток, а не переплата. Решает человек: " +
                            "если переплата настоящая, ничего не меняйте.",
                        color = Kit.Warn,
                    )
                    KitButton(
                        "Свои деньги 0",
                        Modifier.fillMaxWidth().testTag("card-own-fix"),
                        secondary = true,
                        fullWidth = true,
                    ) {
                        state.edit { p ->
                            p.withCardOwnZero(card.id, state.asOf, state.newObservationId())
                        }
                    }
                }
            }
            KitButton("Пополнить", Modifier.fillMaxWidth().testTag("card-pay"), secondary = true, fullWidth = true) { paying = true }
            KitButton(
                "Сверить",
                Modifier.fillMaxWidth().testTag("card-reconcile"),
                secondary = true,
                fullWidth = true,
            ) {
                // Сверка живёт списком «На счетах» на главном: кнопка ведёт туда, а не в пустоту.
                state.reconcileOpen = true
                state.tab = com.wolfpaw.consigliere.ui.Tab.MONEY
                onClose()
            }
            KitButton(
                "Условия карты",
                Modifier.fillMaxWidth().testTag("card-setup"),
                secondary = true,
                fullWidth = true,
            ) { configuring = true }
        }
    }
}
