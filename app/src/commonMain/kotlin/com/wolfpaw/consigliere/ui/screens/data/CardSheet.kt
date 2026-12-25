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
    "Долг не уменьшается: минимальный платёж пуст. Укажите процент от долга или сумму в условиях карты."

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
            onClose = { paying = false },
        )
        return
    }
    ExplainSheet(card.name, onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle(card.name)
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
                    val next = model.nextPayment
                    KitRow(
                        "Ближайший платёж",
                        Modifier.testTag("card-next-payment"),
                        value = when {
                            next != null -> dateText(next.date) + " · " +
                                (if (next.full) "весь долг" else rubText(next.amount) + "\u00A0₽")
                            model.minimumUnknown != null -> financeCreditUnknownText(model.minimumUnknown)
                            else -> "нет"
                        },
                    )
                    // Срок льготы по покупкам: платёж к сроку в обязательства месяца не входит,
                    // потому что трата была в день покупки, и без этой строки его нигде не видно (`B-535`).
                    model.graceDeadline?.let { due ->
                        KitRow(
                            "Погасить к сроку льготы",
                            Modifier.testTag("card-grace-deadline"),
                            value = graceDeadlineLine(listOf(due)),
                        )
                    }
                    KitLabel("Лимит карты " + rubText(model.limit) + "\u00A0₽. " + CARD_AVAILABLE_LABEL + " это лимит минус долг.")
                    KitLabel("Свои деньги это переплата сверх долга. Она не уменьшает долг и не входит в лимит.")
                }
            }
            if (model?.minimumMissing == true) {
                KitCard(Modifier.testTag("card-no-minimum")) {
                    KitLabel(CARD_NO_MINIMUM_NOTE, color = Kit.Warn)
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
            KitButton("Погасить", Modifier.fillMaxWidth().testTag("card-pay"), fullWidth = true) { paying = true }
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
                "Настроить",
                Modifier.fillMaxWidth().testTag("card-setup"),
                secondary = true,
                fullWidth = true,
            ) { configuring = true }
        }
    }
}
