package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import com.wolfpaw.consigliere.ui.screens.money.shortDateText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.wolfpaw.consigliere.core.finance.FinanceSpendCategoryRow
import com.wolfpaw.consigliere.core.finance.FinanceSpendDiff
import com.wolfpaw.consigliere.core.finance.financeLimitPermille
import com.wolfpaw.consigliere.core.finance.financeSpendCompare
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.categories.limitRestText
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitBar
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * «Записано расходов» за месяц: только записи дневника, сгруппированные по категории.
 *
 * В отчёт не входят ни даты в будущем, ни повторяющиеся условия без записанной траты: он говорит о том,
 * что уже записано, а не о том, что предполагается. Возврат с явной связью уменьшает свою категорию
 * на свою дату. Суммы и итог идут с копейками, как в остальном приложении.
 *
 * Под итогом стоит сравнение с прошлым месяцем или с тем же месяцем год назад (`B-57`, решение
 * владельца 28.11): разница по итогу с процентом и разница по категориям. Считает то же место в ядре,
 * что и отчёт (`FinanceSpendCompare`), лист только печатает.
 */
@Composable
fun SpendReportSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile
    if (profile == null) {
        ExplainSheet("Записано расходов", onClose) { KitLabel("Профиль ещё не создан.") }
        return
    }
    var ym by remember { mutableStateOf(state.asOf.ym) }
    var openRow by remember { mutableStateOf<FinanceSpendCategoryRow?>(null) }
    var mode by remember { mutableStateOf(SpendCompareMode.PREV) }
    // Сравнение считает отчётный месяц, прошлый и тот же год назад одним вызовом. Отчёт это его же
    // `now`: второго прохода по записям нет. Помнится до смены месяца, поэтому чип «Год назад»
    // не пересчитывает записи заново, а на десяти тысячах записей это заметно.
    val compare = remember(profile, ym, state.asOf) { financeSpendCompare(profile, ym, state.asOf) }
    val report = compare.now
    // Что стоит против отчётного месяца: прошлый месяц или тот же год назад (решение владельца
    // 28.11, `B-57`). Выбор переключается чипом и в профиль не пишется.
    val byPrev = mode == SpendCompareMode.PREV
    val before = if (byPrev) compare.prev else compare.year
    val beforeStart = if (byPrev) compare.prevBeforeStart else compare.yearBeforeStart
    val change = if (byPrev) compare.prevTotal else compare.yearTotal
    val changes = if (byPrev) compare.prevRows else compare.yearRows

    ExplainSheet("Записано расходов", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Стрелки месяца по киту: 48 dp касания и значок, а не знак «‹» кеглем 20 sp,
                // который давал около 10 на 25 точек и читался как точка (волна 5, пункт 2).
                KitIconButton(KitIcon.LEFT, "Прошлый месяц", Modifier.testTag("spend-report-prev")) {
                    ym = ym.prev()
                    openRow = null
                }
                KitText(
                    monthTitle(ym.m) + " " + ym.y,
                    size = KitType.Title,
                    weight = FontWeight.SemiBold,
                )
                KitIconButton(KitIcon.RIGHT, "Следующий месяц", Modifier.testTag("spend-report-next")) {
                    ym = ym.next()
                    openRow = null
                }
            }

            val row = openRow
            if (row == null) {
                val current = state.financeSnapshot?.months?.firstOrNull { it.ym == ym }
                if (current != null && ym == state.asOf.ym) KitCard(tint = Kit.PeriodBg) {
                    KitText("Учтено в журнале", color = Kit.PeriodMuted, weight = FontWeight.SemiBold)
                    KitText(rubText(current.row.used) + " ₽", color = Kit.PeriodText,
                        size = KitType.Title, weight = FontWeight.Bold)
                    val byChecks = com.wolfpaw.consigliere.core.finance.FinanceLedger.spentByChecks(
                        state.financeSnapshot?.checks.orEmpty().filter { it.date.ym == ym })
                    if (byChecks.v != 0L) KitText("Из них по сверкам " + rubText(byChecks) + " ₽", color = Kit.PeriodText)
                    KitText("Включает покупки по плану и расходы без отдельных записей.",
                        color = Kit.PeriodMuted, size = KitType.Label)
                }
                KitCard {
                    KitTitle("Покупки за " + monthTitle(ym.m))
                    KitRow("Записано расходов", value = rubText(report.total) + " ₽", valueColor = Kit.Text)
                    if (report.spent.v == 0L && report.refunded.v == 0L) {
                        KitLabel("Добавьте расход с категорией, чтобы увидеть его в разбивке.")
                    } else {
                        KitLabel("Траты " + rubText(report.spent) + " ₽, возвраты " + rubText(report.refunded) + " ₽.")
                    }
                }

                // Сравнение лежит сразу под итогом: сначала «сколько в этом месяце»,
                // потом «а сколько было» (решение владельца 28.11).
                if (!compare.nowInFuture) {
                    KitCard(Modifier.testTag("spend-compare-card")) {
                        KitTitle("Сравнение")
                        ChoiceChips(
                            options = SpendCompareMode.values().toList(),
                            selected = mode,
                            label = { spendCompareModeLabel(it) },
                            tag = { if (it == SpendCompareMode.PREV) "spend-compare-prev" else "spend-compare-year" },
                            onPick = { mode = it },
                        )
                        KitLabel(compareBeforeText(before, beforeStart))
                        if (!beforeStart) {
                            KitRow("Разница", value = compareDiffText(change), valueColor = changeColor(change))
                            comparePercentText(change)?.let { KitLabel("Это " + it + ".") }
                            if (changes.isEmpty()) KitLabel("По категориям изменений нет.")
                        }
                    }
                    if (!beforeStart && changes.isNotEmpty()) {
                        KitCard(Modifier.testTag("spend-compare-rows")) {
                            KitTitle("Изменения по категориям")
                            KitLabel(compareMonthTitle(before.ym) + ": было и стало.")
                            changes.forEach { line ->
                                KitRow(
                                    line.name,
                                    value = compareDiffText(line.change),
                                    valueColor = changeColor(line.change),
                                )
                                KitLabel(compareWasNowText(line.change))
                            }
                        }
                    }
                }

                KitCard {
                    KitTitle("По категориям")
                    if (report.rows.isEmpty()) {
                        KitLabel("За этот месяц записей о тратах нет.")
                    } else {
                        report.rows.forEach { category ->
                            KitRow(
                                category.name,
                                value = rubText(category.amount) + "\u00A0₽",
                                onClick = { openRow = category },
                            )
                            // Лимит это сумма на месяц, и отчёт тоже месячный: здесь полоса всегда
                            // сравнивается с месячным лимитом, а не с долей периода.
                            if (category.limit.v > 0L) {
                                KitBar(
                                    permille = financeLimitPermille(category),
                                    color = if (category.limitOver.v > 0L) Kit.Danger else Kit.Accent,
                                    description = category.name + ": " + limitRestText(category.amount, category.limit),
                                )
                                KitLabel(
                                    limitRestText(category.amount, category.limit),
                                    color = if (category.limitOver.v > 0L) Kit.Danger else Kit.Muted,
                                )
                            }
                            KitLabel(spendCountText(category.count))
                        }
                    }
                }

                KitLabel(
                    "В отчёт входят только записи этого месяца. Даты в будущем и повторы без записанной " +
                        "траты не входят.",
                )
            } else {
                KitCard {
                    KitTitle(row.name)
                    KitRow("Сумма", value = rubText(row.amount) + "\u00A0₽", valueColor = Kit.Text)
                    if (row.limit.v > 0L) {
                        KitRow("Лимит", value = rubText(row.limit) + "\u00A0₽", valueColor = Kit.Text)
                        KitBar(
                            permille = financeLimitPermille(row),
                            color = if (row.limitOver.v > 0L) Kit.Danger else Kit.Accent,
                            description = row.name + ": " + limitRestText(row.amount, row.limit),
                        )
                        KitRow(
                            if (row.limitOver.v > 0L) "Перерасход" else "Осталось",
                            value = rubText(if (row.limitOver.v > 0L) row.limitOver else row.limitLeft) + "\u00A0₽",
                            valueColor = if (row.limitOver.v > 0L) Kit.Danger else Kit.Text,
                        )
                    }
                    KitRow("Записей", value = spendCountText(row.count))
                    val byId = profile.ops.associateBy { it.id }
                    row.ops.mapNotNull { byId[it] }.forEach { op ->
                        KitRow(
                            shortDateText(op.date) + " · " + op.note.ifBlank { "Трата" },
                            value = rubText(com.wolfpaw.consigliere.core.Kop(-op.rubEquivalent(profile.accounts).v)) + "\u00A0₽",
                        )
                    }
                    row.refunds.mapNotNull { byId[it] }.forEach { op ->
                        KitRow(
                            shortDateText(op.date) + " · Возврат",
                            value = "−" + rubText(op.rubEquivalent(profile.accounts)) + "\u00A0₽",
                        )
                    }
                }
                KitButton("К категориям", Modifier.testTag("spend-report-back")) { openRow = null }
            }
        }
    }
}

/** Рост трат вредный и красный, снижение зелёное, без изменений обычный цвет. */
private fun changeColor(change: FinanceSpendDiff) = when {
    change.diff.v > 0L -> Kit.Danger
    change.diff.v < 0L -> Kit.Green
    else -> Kit.Text
}

/** Число записей словами: «1 запись», «2 записи», «5 записей». */
fun spendCountText(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) {
        "записей"
    } else {
        when (n % 10) {
            1 -> "запись"
            2, 3, 4 -> "записи"
            else -> "записей"
        }
    }
    return "$n $word"
}
