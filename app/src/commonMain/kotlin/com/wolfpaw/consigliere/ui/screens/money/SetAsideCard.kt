package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle

/**
 * «Доход, нужно, отложено» на «Деньгах» (`B-51`).
 *
 * Владелец видел в старой программе таблицу «мес, доход, нужно, резерв ±, в резерве» и карточку
 * «Почему в этом месяце откладываем N»; здесь то же самое, но числа берутся из плана движка, а не
 * считаются на экране. Строка входа открывает лист: карточка месяца отвечает на вопрос «почему»,
 * таблица показывает ритм года.
 *
 * Вид задаёт только кит: строки это `KitRow`, подписи это `KitLabel`, своих чисел размера и цвета
 * у экрана нет. При крупном шрифте кит сам ставит число под подписью.
 */

/** Цвет отложенного: минус красный, плюс зелёный, как колонка «Отложено ±» таблицы плана. */
internal fun setAsideColor(k: Kop) = if (k.v < 0L) Kit.Danger else Kit.Green

/**
 * Цвет строки месяца: тонкий месяц говорит спокойно.
 *
 * Красное в этой строке было бы тем же предупреждением, которое владелец просил убрать
 * (`B-527`): число взятое из запаса само по себе не беда, пока запаса хватает.
 */
internal fun setAsideLineColor(m: SetAsideMonth) =
    if (m.setAside.v < 0L) Kit.Text else setAsideColor(m.setAside)

/**
 * Строка-вход: «Доход, нужно, отложено» и число месяца, которое человек видит на экране.
 * Нажатие открывает лист с причиной и таблицей по месяцам.
 */
@Composable
internal fun SetAsideLine(plan: List<MonthBudget>, ym: YearMonth, onOpen: () -> Unit) {
    val row = plan.firstOrNull { it.ym == ym }?.row
    if (row != null) {
        KitRow("На конец месяца", Modifier.testTag("money-set-aside"), value = rubAmount(row.closing), onClick = onOpen)
        return
    }
    val view = remember(plan, ym) { setAsideView(plan, ym) } ?: return
    KitRow(
        setAsideRowLabel(view.month),
        Modifier.testTag("money-set-aside"),
        value = setAsideRowValue(view.month),
        valueColor = setAsideLineColor(view.month),
        onClick = onOpen,
    )
}

/**
 * Лист «Доход, нужно, отложено»: карточка месяца с причиной и таблица ближайших месяцев.
 *
 * Карточка отвечает на вопрос «почему в этом месяце откладываем N» числами до копейки: доход,
 * нужда, отложенное, и отдельной строкой то, что пришло или ушло помимо них. Таблица показывает
 * ритм: в какие месяцы откладываем, в какие берём из запаса.
 */
@Composable
internal fun SetAsideSheet(plan: List<MonthBudget>, ym: YearMonth, onClose: () -> Unit) {
    val rows = plan.filter { it.ym >= ym }.mapNotNull { it.row }.take(12)
    if (rows.firstOrNull()?.ym == ym) {
        ExplainSheet("Остатки по месяцам", onClose = onClose) {
            for (r in rows) {
                KitTitle(setAsideMonthName(r.ym))
                KitCard {
                    KitRow("В начале", value = rubAmount(r.opening))
                    KitRow("Поступления", value = rubAmount(r.income))
                    KitRow("Платежи", value = rubAmount(-r.payments))
                    KitRow("Траты со своих счетов", value = rubAmount(-r.cashForLife))
                    if (r.savingsTransfer.v != 0L) KitRow("Движение накоплений", value = rubAmount(r.savingsTransfer))
                    if (r.borrowed.v != 0L) KitRow("Заёмные деньги", value = rubAmount(r.borrowed))
                    if (r.correction.v != 0L) KitRow("Поправка по сверке", value = rubAmount(r.correction))
                    KitRow("В конце", value = rubAmount(r.closing))
                    if (r.delta.v < 0L) KitLabel("За месяц станет меньше на " + rubAmount(-r.delta))
                    if (r.delta.v > 0L) KitLabel("За месяц станет больше на " + rubAmount(r.delta))
                }
            }
        }
        return
    }
    val view = remember(plan, ym) { setAsideView(plan, ym) } ?: return
    ExplainSheet("Отложено и почему", onClose = onClose) {
        MonthSetAsideCard(view)
        KitTitle("По месяцам")
        KitLabel("Ближайшие двенадцать месяцев плана. Плюс откладываем, минус берём из запаса.")
        view.rows.forEach { month -> SetAsideMonthRow(month) }
        setAsideExtraNote(view.rows)?.let { note -> KitLabel(note) }
    }
}

/** Карточка месяца: три числа таблицы, четвёртое слагаемое, когда оно есть, и причина словами. */
@Composable
internal fun MonthSetAsideCard(view: SetAsideView) {
    val m = view.month
    // Слова владельца 09.12 (`B-400`): у плашки, которая объясняет, почему в этом месяце
    // откладываем, свой цвет справки, а не общая карточка.
    KitCard(Modifier.testTag("set-aside-card"), tint = Kit.Accent.copy(alpha = 0.10f)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            KitTitle(setAsideTitle(m))
            KitRow("Доход", value = rubAmount(m.income))
            KitRow("Нужно", value = rubAmount(m.need))
            KitRow("Отложено", value = setAsideSigned(m.setAside), valueColor = setAsideColor(m.setAside))
            if (m.extra.v != 0L) {
                KitRow("Помимо дохода и нужды", value = setAsideSigned(m.extra))
                KitLabel(
                    "Переводы между своими счетами, платёж по карте больше долга, досрочка из остатка.",
                )
                // Причина говорит о другом: без отступа она читается как продолжение этого пояснения.
                Spacer(Modifier.height(6.dp))
            }
            KitLabel(setAsideReason(m, view.nextThin))
        }
    }
}

/** Строка таблицы: месяц с отложенным и под ним два числа, из которых это отложенное вышло. */
@Composable
private fun SetAsideMonthRow(row: SetAsideMonth) {
    KitRow(
        setAsideMonthName(row.ym),
        Modifier.testTag("set-aside-" + row.ym),
        value = setAsideSigned(row.setAside),
        valueColor = setAsideColor(row.setAside),
    )
    KitLabel(setAsidePartsLine(row))
}
