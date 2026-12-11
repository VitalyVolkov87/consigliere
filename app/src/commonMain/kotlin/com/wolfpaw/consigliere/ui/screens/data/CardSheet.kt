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
import com.wolfpaw.consigliere.core.debt.CardMoney
import com.wolfpaw.consigliere.core.model.OneOffKind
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
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.OpSheet
import com.wolfpaw.consigliere.ui.screens.money.OpType
import com.wolfpaw.consigliere.ui.screens.money.dateText

/**
 * Карточка кредитки по одному номеру счёта: из «Долгов» и из «Счетов» человек попадает
 * в одну и ту же запись, а не в список обычных кредитов.
 *
 * Числа берутся у движка на одну дату: долг, свободный лимит и свои деньги считает один расчёт
 * ([com.wolfpaw.consigliere.core.engine.Engine.cardMoneyOn]). Ближайший обязательный платёж это
 * строка обязательств месяца, то есть тот же платёж, что видит план.
 */
@Composable
fun CardSheet(state: AppState, id: String, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val card = profile.accounts.firstOrNull { it.id.v == id }
    if (card == null) {
        onClose()
        return
    }
    val money = state.engine?.cardMoneyOn(card, state.asOf)
        ?: CardMoney(debt = card.debt, own = card.balance, limit = card.limit)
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
    // Ближайший платёж: первая карточная строка обязательств не раньше сегодняшнего дня.
    val payment = state.engine?.months.orEmpty()
        .asSequence()
        .filter { it >= state.asOf.ym }
        .mapNotNull { ym -> state.engine?.obligations(ym)?.firstOrNull { it.ref == "card:" + card.id.v } }
        .firstOrNull()
    // Ближайшее разовое погашение карты: у книги владельца карта закрывается им, а не минимумом.
    val payoff = profile.oneOffs
        .filter { it.kind == OneOffKind.CARD_PAY && it.card == card.id && it.date >= state.asOf }
        .minByOrNull { it.date }

    ExplainSheet(card.name, onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle(card.name)
                KitRow(
                    "Долг на " + dateText(state.asOf),
                    Modifier.testTag("card-debt"),
                    value = rubText(money.debt) + "\u00A0₽",
                )
                KitRow(
                    "Свободный лимит",
                    Modifier.testTag("card-free-limit"),
                    value = rubText(money.freeLimit) + "\u00A0₽",
                )
                KitRow(
                    "Свои деньги (переплата)",
                    Modifier.testTag("card-own"),
                    value = rubText(money.own) + "\u00A0₽",
                )
                KitRow(
                    "Ближайший платёж",
                    Modifier.testTag("card-next-payment"),
                    value = when {
                        payoff != null -> dateText(payoff.date) + " · " +
                            (if (payoff.full) "весь долг" else rubText(payoff.amount) + "\u00A0₽")
                        payment != null -> dateText(payment.date) + " · " + rubText(payment.amount) + "\u00A0₽"
                        else -> "нет"
                    },
                )
                KitLabel("Лимит карты " + rubText(card.limit) + "\u00A0₽. Свободный лимит это лимит минус долг.")
                KitLabel("Свои деньги это переплата сверх долга. Она не уменьшает долг и не входит в лимит.")
            }
            if (card.id in profile.cardOwnSuspects()) {
                KitCard(Modifier.testTag("card-own-suspect")) {
                    KitLabel(
                        "Свои деньги больше лимита или совпали со свободным лимитом. Возможно, здесь записан " +
                            "доступный остаток, а не переплата. Решает человек: если переплата настоящая, " +
                            "ничего не меняйте.",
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
                state.reconcileOpen = true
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
