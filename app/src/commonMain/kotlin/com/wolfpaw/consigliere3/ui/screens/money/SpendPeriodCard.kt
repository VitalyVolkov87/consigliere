package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.MoneyView
import com.wolfpaw.consigliere3.core.report.PeriodSpend
import com.wolfpaw.consigliere3.core.report.SpendCategoryRow
import com.wolfpaw.consigliere3.core.report.limitPermille
import com.wolfpaw.consigliere3.ui.categories.limitRestText
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitBar
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Что карточка показывает сразу: дорогие категории и свёрнутый остаток.
 * [shown] это первые строки отчёта, [rest] сумма остальных: вместе они дают целое карточки.
 */
internal data class SpendCardPart(val shown: List<SpendCategoryRow>, val rest: Kop, val more: Int)

/**
 * Делит строки отчёта на видимые и свёрнутые. Складывать обратно не нужно: [rest] это сумма тех же
 * строк, поэтому части всегда дают итог отчёта (так же, как части месяца дают уровень).
 */
internal fun spendCardPart(report: PeriodSpend, limit: Int = 3): SpendCardPart {
    val rows = report.rows
    if (rows.size <= limit) return SpendCardPart(rows, Kop(0), 0)
    val shown = rows.take(limit)
    val rest = rows.drop(limit)
    return SpendCardPart(shown, Kop(rest.sumOf { it.amount.v }), rest.size)
}

/** «Ещё 2 категории» с правильным числом слова: 1 категория, 2 категории, 5 категорий. */
internal fun spendCardMoreText(more: Int): String =
    "Ещё $more " + com.wolfpaw.consigliere3.ui.kit.countWord(more, "категория", "категории", "категорий")

/**
 * «Куда ушёл период»: крупные категории трат прямо на «Деньгах» (решение владельца 28.11, B-06).
 *
 * Числа даёт тот же отчёт, что лист «Данные → Записано расходов»: второго расчёта нет. Поэтому карточка
 * и лист не могут разойтись. Показываются только записанные траты периода, без условий и будущих дат.
 * Карточки нет, если записей о тратах за период нет: пустая карточка на главном это шум.
 */
/**
 * Что нужно карточке: отчёт уже посчитан вызывающим.
 *
 * Отчёт считается один раз до списка блоков: он же решает, стоять ли карточке в списке
 * (решение владельца 02.12, пункт 2). Второго расчёта на ту же карточку нет.
 */
internal data class SpendCardData(val from: Date, val to: Date, val report: PeriodSpend)

@Composable
internal fun SpendPeriodCard(data: SpendCardData, now: MoneyView) {
    val from = data.from
    val to = data.to
    val report = data.report
    if (report.rows.isEmpty()) return
    // Лимит это сумма на календарный месяц, поэтому полоса лимита показывается только там, где
    // виден весь месяц: в части месяца она сравнивала бы половину трат с целым лимитом.
    val wholeMonth = from == now.ym.first && to == now.ym.last
    var open by remember(from, to) { mutableStateOf(false) }
    val cut = if (open) SpendCardPart(report.rows, Kop(0), 0) else spendCardPart(report)

    KitCard(Modifier.testTag("money-spend-card")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            KitTitle("Куда ушёл период")
            Text(dayRange(from, to), color = Kit.Muted, fontSize = KitType.Label.sp, maxLines = 1)
        }
        KitRowText("Всего трат", rubText(report.total) + "\u00A0₽")
        cut.shown.forEach { row ->
            SpendBar(
                row,
                report.total,
                withLimit = wholeMonth,
                tag = "money-spend-" + (row.categoryId.ifBlank { "none" }),
            )
        }
        if (cut.more > 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Kit.Touch)
                    .accessibleClick(
                        onClick = { open = true },
                        description = spendCardMoreText(cut.more) + ": " + rubText(cut.rest) + "\u00A0₽",
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(spendCardMoreText(cut.more), color = Kit.Soft, fontSize = KitType.Body.sp, modifier = Modifier.weight(1f))
                Text(rubText(cut.rest) + "\u00A0₽", color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (open && report.rows.size > 3) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Kit.Touch)
                    .accessibleClick(onClick = { open = false }, description = "Свернуть категории"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Свернуть", color = Kit.Muted, fontSize = KitType.Label.sp)
            }
        }
        if (report.refunded.v > 0L) {
            KitLabel("Возвраты уже вычтены: " + rubText(report.refunded) + "\u00A0₽.")
        }
    }
}

/**
 * Строка категории: имя, сумма и полоса. С лимитом полоса показывает, сколько из лимита выбрано,
 * а без лимита - долю категории во всём периоде. Доля это показ, в расчёт она не входит.
 */
@Composable
private fun SpendBar(row: SpendCategoryRow, total: Kop, withLimit: Boolean, tag: String) {
    val limited = withLimit && row.limit.v > 0L
    val over = limited && row.limitOver.v > 0L
    Column(Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name,
                color = Kit.Text,
                fontSize = KitType.Body.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(rubText(row.amount) + "\u00A0₽", color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
        }
        val spoken = row.name + ": " +
            if (limited) limitRestText(row.amount, row.limit) else shareText(row.amount, total)
        KitBar(
            permille = if (limited) limitPermille(row) else sharePermille(row.amount, total),
            color = if (over) Kit.Danger else Kit.Accent,
            description = spoken,
        )
        if (limited) {
            KitLabel(
                limitRestText(row.amount, row.limit),
                color = if (over) Kit.Danger else Kit.Muted,
            )
        }
    }
}

/** Доля строки в промилле: полоса показывает часть, а не деньги. */
internal fun sharePermille(part: Kop, whole: Kop): Int {
    if (whole.v <= 0L) return 0
    return ((part.v.coerceIn(0L, whole.v) * 1000L) / whole.v).toInt()
}

/** «53%» без дробей: 53,3% это 53, а 3,9% это 4. */
internal fun shareText(part: Kop, whole: Kop): String = ((sharePermille(part, whole) + 5) / 10).toString() + "%"

/** Подпись с суммой справа: то же, что KitRow, но сумма берётся уже готовым текстом. */
@Composable
private fun KitRowText(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Kit.Muted, fontSize = KitType.Body.sp)
        Text(value, color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
    }
}
