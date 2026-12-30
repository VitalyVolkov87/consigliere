package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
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
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.RemainderPolicy
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * «Остаток месяца» (FIN-REMAINDER, решение владельца 25.11): что делать с деньгами, которые остались
 * после обязательств и заданной суммы на жизнь.
 *
 * Ничего, в досрочку или в накопления. Политика не работает без заданной суммы на жизнь: тогда
 * держать ровным нечего, и остатка тоже нет. Причина показывается здесь же, а не угадывается человеком.
 */
@Composable
fun RemainderSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var choice by remember { mutableStateOf(profile.remainderPolicy) }
    var target by remember { mutableStateOf(profile.savingsAccount) }
    var problem by remember { mutableStateOf<String?>(null) }
    val draft = profile.copy(remainderPolicy = choice, savingsAccount = target)
    val reason = if (target == profile.savingsAccount) remainderSheetReason(profile, choice) else remainderSheetReason(draft, choice)

    ExplainSheet("Остаток месяца", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Свободные деньги месяца после обязательств и суммы на жизнь.")
            ChoiceChips(
                options = RemainderPolicy.values().toList(),
                selected = choice,
                label = { remainderChoiceLabel(it) },
                tag = { "remainder-" + it.name.lowercase() },
                onPick = { choice = it },
            )
            // Что держится ровным, решается в карточке «Деньги месяца» (`B-416`): второе место
            // того же выбора здесь только путало. Здесь остаётся то, что относится к остатку.
            // Куда копить (решение владельца 01.12, `B-211`): по умолчанию зарплатная карта, человек может выбрать другой счёт.
            if (choice == RemainderPolicy.SAVINGS) {
                KitCard {
                    KitTitle("Куда копить")
                    val open = profile.accountsInDisplayOrder().filter {
                        it.kind != com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD && it.currency == "RUB"
                    }
                    if (open.isEmpty()) {
                        KitLabel("Счетов в рублях нет: накоплениям некуда идти.")
                    } else {
                        KitLabel(savingsTargetHint(draft))
                        // Выбранным считается только явный выбор: «по умолчанию» это не выбор человека,
                        // и подсвечивать счёт за него нельзя.
                        com.wolfpaw.consigliere.ui.kit.KitChipFlow {
                            open.forEach { acc ->
                                com.wolfpaw.consigliere.ui.kit.KitChip(
                                    text = acc.name,
                                    selected = target == acc.id,
                                    tag = "remainder-target-" + acc.id.v,
                                ) { target = acc.id; problem = null }
                            }
                        }
                        KitLabel("После закрытия всех долгов сюда же можно пускать платежи и досрочку: выберите «В накопления» выше.")
                    }
                }
            }
            KitCard {
                KitTitle("Что произойдёт")
                KitLabel(remainderOutcomeHint(choice, profile.fixedSideNow, profile.prepayDay))
            }
            reason?.let {
                KitText(
                    remainderReasonText(it),
                    Modifier.fillMaxWidth().testTag("remainder-reason"),
                    color = Kit.Warn,
                    size = KitType.Label,
                )
            }
            problem?.let { KitLabel(it, color = Kit.Danger) }
            KitButton("Сохранить", Modifier.fillMaxWidth().testTag("remainder-save"), fullWidth = true) {
                val result = state.edit { p ->
                    p.copy(remainderPolicy = choice, savingsAccount = if (choice == RemainderPolicy.SAVINGS) target else p.savingsAccount)
                }
                if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else onClose()
            }
            KitLabel("Правило работает только при заданной сумме на жизнь: без неё на жизнь идёт всё, что остаётся.")
        }
    }
}
