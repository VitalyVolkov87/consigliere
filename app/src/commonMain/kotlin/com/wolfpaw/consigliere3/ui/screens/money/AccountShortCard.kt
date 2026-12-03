package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere3.core.engine.AccountShort
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitTitle

/**
 * «Нехватка на счёте» на «Деньгах» (`B-52`).
 *
 * Владелец видел в старой программе строку «На «карта» не хватит N ₽ к пятому числу», раскрытые
 * шаги расчёта и кнопку перевода с другого счёта. Здесь та же мысль в двух уровнях: строка внутри
 * блока предупреждений называет счёт и сумму (с волны 80 блок один на все предупреждения месяца,
 * `B-197`), лист показывает, из чего сумма вышла, и ведёт в тот же лист перевода, где человек
 * записывает любой перевод. Второго способа записать перевод нет.
 *
 * Вид задаёт только кит: своих кеглей, цветов и радиусов у экрана нет.
 */

/**
 * Лист «Нехватка на счёте»: по карточке на каждый счёт, которому не хватает денег.
 *
 * Счетов бывает несколько (у каждого свой день платежа), поэтому карточки идут подряд:
 * человек читает их как список дел, а не как одно число.
 */
@Composable
internal fun AccountShortSheet(
    shorts: List<AccountShort>,
    onTransfer: (AccountShort) -> Unit,
    onClose: () -> Unit,
) {
    ExplainSheet("Нехватка на счёте", onClose = onClose) {
        // Общее правило проверки и общая сноска стоят один раз: три карточки подряд не повторяют
        // один и тот же текст трижды.
        KitLabel(ACCOUNT_SHORT_WHY)
        shorts.forEach { short -> AccountShortCardView(short, onTransfer) }
        KitLabel(ACCOUNT_SHORT_NOTE)
    }
}

/** Карточка одного счёта: сумма с днём, шаги расчёта и откуда взять деньги. */
@Composable
internal fun AccountShortCardView(short: AccountShort, onTransfer: (AccountShort) -> Unit) {
    KitCard(Modifier.testTag("account-short-card")) {
        KitTitle(accountShortTitle(short))
        KitRow("На счёте сейчас", value = rubAmount(short.start), valueColor = startColor(short))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            short.steps.forEach { step -> KitLabel(accountShortStep(step)) }
        }
        KitRow("К " + shortDay(short.date), value = accountShortResult(short), valueColor = Kit.Danger)
        KitLabel(accountShortSource(short))
        // Кнопка есть только тогда, когда есть откуда перевести: иначе строка выше говорит почему.
        if (short.from != null) {
            KitButton("Перевести", Modifier.testTag("account-short-transfer"), secondary = true, small = true) {
                onTransfer(short)
            }
        }
    }
}

/** Минус на счёте уже сейчас: сумма в минусе красная, как и нехватка. */
private fun startColor(short: AccountShort) = if (short.start.v < 0L) Kit.Danger else Kit.Text
