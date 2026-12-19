package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.engine.Flow
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.engine.FlowKind
import com.wolfpaw.consigliere.core.engine.MoneyView
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Fact
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.countWord

/**
 * Лента подтверждений: сегодняшние плановые строки без факта (решение владельца 10.12, `B-434`).
 *
 * Пока строка здесь, она не входит в «Свои деньги»: зарплата ещё не пришла, платёж ещё не прошёл.
 * «Подтвердить» пишет факт с плановой суммой и сегодняшним днём. «Изменить» открывает тот же лист,
 * что и лента месяца: там сумма и день факта. Завтра неподтверждённая строка посчитается по плану сама.
 */
@Composable
internal fun PendingCard(
    now: MoneyView,
    accounts: List<Account>,
    onConfirm: (Flow) -> Unit,
    onEdit: (Flow) -> Unit,
    onConfirmAll: (List<Flow>) -> Unit = {},
) {
    val rows = now.pending
    if (rows.isEmpty()) return
    KitCard(Modifier.testTag("pending-card")) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Заголовок уступает ширину счётчику: на 320 dp счётчик ломался на «1 строк» и «а» (`B-521`).
            KitTitle("Ждут подтверждения", Modifier.weight(1f))
            KitText(
                pendingCountLabel(rows.size),
                color = Kit.Muted,
                size = KitType.Label,
                maxLines = 1,
                softWrap = false,
            )
        }
        KitLabel(
            "Сегодняшние доходы и платежи. Пока не подтверждены, в «Своих деньгах» их нет. " +
                "Завтра посчитаются по плану сами.",
        )
        // Решение владельца 17.12 (B-611): одной кнопкой подтвердить весь день как план,
        // остальные строки по-прежнему меняются по одной.
        KitButton(
            "Всё прошло",
            Modifier.fillMaxWidth().testTag("pending-confirm-all"),
            description = "Всё прошло как план: подтвердить все строки дня",
            secondary = true,
            fullWidth = true,
        ) { onConfirmAll(rows) }
        rows.forEach { flow ->
            PendingRow(flow, accounts, onConfirm, onEdit)
        }
    }
}

/**
 * Счётчик строк одной строкой: число и слово разделены неразрывным пробелом (`B-521`).
 *
 * На 320 dp обычный пробел позволял разорвать «1 строка» на «1 строк» и «а» под ним.
 */
internal fun pendingCountLabel(n: Int): String =
    n.toString() + " " + countWord(n, "строка", "строки", "строк")

@Composable
private fun PendingRow(
    flow: Flow,
    accounts: List<Account>,
    onConfirm: (Flow) -> Unit,
    onEdit: (Flow) -> Unit,
) {
    val income = flow.kind == FlowKind.INCOME
    Column(Modifier.fillMaxWidth().testTag("pending-" + flow.ref + "-" + flow.date)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(32.dp).background(
                    if (income) Kit.Green.copy(alpha = 0.14f) else Kit.SurfaceHigh,
                    RoundedCornerShape(Kit.Radius),
                ),
                contentAlignment = Alignment.Center,
            ) {
                KitIconView(
                    if (income) KitIcon.PLUS else KitIcon.DOT,
                    if (income) Kit.Green else Kit.Muted,
                    16.dp,
                )
            }
            Column(Modifier.weight(1f)) {
                KitText(
                    flow.title,
                    color = Kit.Text,
                    size = KitType.Emphasis,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                KitText(
                    pendingSub(flow, accounts),
                    color = Kit.Muted,
                    size = KitType.Small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            KitText(
                factText(flow.kind, flow.amount),
                color = if (income) Kit.Green else Kit.Danger,
                size = KitType.Emphasis,
                weight = FontWeight.SemiBold,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                KitButton(
                    "Подтвердить",
                    small = true,
                    fullWidth = true,
                    description = "Подтвердить: " + flow.title + ", " + factText(flow.kind, flow.amount),
                ) { onConfirm(flow) }
            }
            Box(Modifier.weight(1f)) {
                KitButton(
                    "Изменить",
                    small = true,
                    secondary = true,
                    fullWidth = true,
                    description = "Изменить сумму или дату: " + flow.title,
                ) { onEdit(flow) }
            }
        }
    }
}

/** Факты для всех строк дня сразу: суммы плановые, знак как у строки (B-611). */
internal fun pendingAllFacts(rows: List<Flow>, today: Date): List<Fact> =
    rows.map { f ->
        Fact(
            ref = f.ref,
            date = f.date,
            amount = factAmount(f.kind, f.amount),
            recordedAt = today,
        )
    }

/** Подпись строки: откуда придут деньги или по какому графику уйдёт платёж. */
internal fun pendingSub(flow: Flow, accounts: List<Account>): String = when (flow.kind) {
    FlowKind.INCOME -> incomeAccountLine(accounts, flow.account)
    FlowKind.PREPAY -> "по плану"
    FlowKind.PAYMENT -> if (flow.ref.startsWith("loan:")) "платёж по графику" else "каждый месяц"
    FlowKind.GOAL -> "перевод в цель"
    FlowKind.SPEND -> if (flow.ref.startsWith("series:")) "по серии" else "разово"
}
