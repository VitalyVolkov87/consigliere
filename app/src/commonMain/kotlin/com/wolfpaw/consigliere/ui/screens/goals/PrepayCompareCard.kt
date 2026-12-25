package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinancePrepayCompare
import com.wolfpaw.consigliere.core.finance.FinancePrepayOrder
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubRoundValue
import com.wolfpaw.consigliere.ui.kit.rublesText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.rubAmountRound
import kotlin.math.abs

/**
 * Сравнение досрочки (B-50): сколько процентов она экономит и что было бы без неё.
 *
 * Числа даёт чистый FinanceEngine тем же графиком, что строит дорогу и историю платежей: сравнение
 * приходит в [com.wolfpaw.consigliere.ui.AppState.prepayCompare] готовым, экран их только печатает.
 * Переплата печатается целыми рублями, как все крупные суммы на «Целях»: копейки остаются в расчёте
 * и в истории платежей.
 */
@Composable
internal fun PrepayCompareCard(compare: FinancePrepayCompare, monthly: Kop) {
    KitCard(Modifier.testTag("goals-prepay-compare")) {
        KitTitle("С досрочкой и без")
        KitLabel(compareCaption(monthly))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(LabelWeight))
            Text(
                "с досрочкой",
                Modifier.weight(ValueWeight),
                color = Kit.Muted,
                fontSize = KitType.Caption.sp,
            )
            Text("без", Modifier.weight(ValueWeight), color = Kit.Muted, fontSize = KitType.Caption.sp)
        }
        CompareLine(
            label = "Переплата процентами",
            with = rubAmountRound(compare.now.interest),
            without = rubAmountRound(compare.without.interest),
            tag = "goals-compare-interest",
        )
        CompareLine(
            label = "Закрытие кредитов",
            with = closeText(compare.now.closeAt),
            without = closeText(compare.without.closeAt),
            tag = "goals-compare-close",
        )
        Text(
            compareSavingText(compare),
            Modifier.fillMaxWidth().testTag("goals-compare-saving"),
            color = Kit.Accent,
            fontSize = KitType.Label.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Строка таблицы: подпись и два числа, с досрочкой и без. */
@Composable
private fun CompareLine(label: String, with: String, without: String, tag: String) {
    val talk = label + ": с досрочкой " + with + ", без " + without
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = talk },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(LabelWeight).testTag(tag),
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
            lineHeight = 16.sp,
        )
        Text(with, Modifier.weight(ValueWeight), color = Kit.Text, fontSize = KitType.Emphasis.sp)
        Text(without, Modifier.weight(ValueWeight), color = Kit.Soft, fontSize = KitType.Emphasis.sp)
    }
}

/** Подпись карточки: на какой сумме считается сравнение. */
internal fun compareCaption(prepay: Kop): String = if (prepay.v > 0L) {
    "при досрочке " + rubAmountRound(prepay) + " в месяц; разовые погашения учтены в обоих случаях"
} else {
    "при досрочке из остатка месяца; разовые погашения учтены в обоих случаях"
}

/** Итог сравнения одной строкой: экономия и на сколько раньше закроются кредиты. */
internal fun compareSavingText(compare: FinancePrepayCompare): String {
    val saving = compare.saving.v
    if (saving <= 0L) return "досрочка переплату не уменьшает"
    val earlier = compare.monthsEarlier
    val tail = if (earlier != null && earlier > 0) ", на " + earlier + " " + monthWord(earlier) + " раньше" else ""
    return "Экономия " + rubAmountRound(Kop(saving)) + tail
}

/**
 * Строка порядка в списке стратегий: переплата, месяц закрытия и разница с выбранным порядком.
 * Разница печатается только когда она видна в рублях: сорок копеек это не повод для «дешевле на 0 ₽».
 */
internal fun compareCaseText(
    compare: FinancePrepayCompare,
    strategy: FinancePrepayOrder,
    chosen: FinancePrepayOrder,
): String {
    val line = compare.caseOf(strategy) ?: return ""
    val base = "переплата " + rubAmountRound(line.outcome.interest) +
        " · закрытие " + closeText(line.outcome.closeAt)
    val current = compare.caseOf(chosen)
    if (current == null || strategy == chosen) return base
    val diff = line.outcome.interest.v - current.outcome.interest.v
    if (rubRoundValue(Kop(abs(diff))) == 0L) return base
    val word = if (diff < 0L) " дешевле на " else " дороже на "
    return base + " ·" + word + rublesText(rubRoundValue(Kop(abs(diff)))) + "\u00A0₽"
}

/** Месяц закрытия словами: «июнь 2027». Прочерк значит «в горизонте расчёта не закрывается». */
internal fun closeText(ym: YearMonth?): String = if (ym == null) NO_DATE else monthTitle(ym.m) + " " + ym.y

/** Слово «месяц» в нужной форме после числа. */
private fun monthWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "месяц"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "месяца"
    else -> "месяцев"
}

/** Доли строки таблицы: подпись шире числа, иначе «Переплата процентами» ломается на три строки. */
private const val LabelWeight = 1.4f
private const val ValueWeight = 1f

/** Прочерк на месте даты: тире в интерфейсе не используется. */
private const val NO_DATE = "-"
