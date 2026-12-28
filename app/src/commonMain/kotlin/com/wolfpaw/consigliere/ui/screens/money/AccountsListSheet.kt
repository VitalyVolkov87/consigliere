package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Лист «На счетах» (2.06), который открывают три суммы главного.
 *
 * Решение владельца 29.11 (`B-139`): здесь все счета карточками, у каждой карточки сумма, дата сверки
 * и поле остатка, а остатки по всем счетам пишутся одним нажатием «Сохранить остатки».
 *
 * Второго расчёта нет: главные суммы и строки счетов берутся из движка. Ввод остатков,
 * проверка даты и запись наблюдений это общие функции `balanceRows`, `observationsOf` и
 * `balanceSaveHint` из `BalanceEntry.kt`. Вход один (решение владельца 02.12, `B-254`): история
 * остатков открывается отсюда же. Экран ничего не требует: пустое поле значит «счёт не проверен»,
 * кнопка сохранения работает всегда.
 */
/** Подпись сводки сверки: одна на экран и на озвучивание. */
internal const val RECONCILE_SUMMARY_TITLE: String = "Свои деньги"

/** Строка раскрытой сводки: подпись, сумма и метка для проверки. */
internal data class ReconcileSummaryLine(val label: String, val value: Kop, val tag: String)

/**
 * Подробности сводки A (решение владельца 03.12, `B-285`): свои деньги, доступно по картам, итог.
 *
 * Сложение здесь не живёт: [total] приходит из движка (`MoneyView.canPayNow`), а строки только
 * называют готовые числа. Поэтому сводка не может разойтись с тремя суммами главного экрана.
 */
internal fun reconcileSummaryLines(own: Kop, credit: Kop, total: Kop): List<ReconcileSummaryLine> = listOf(
    ReconcileSummaryLine("Свои деньги", own, "accounts-own"),
    ReconcileSummaryLine(CARD_AVAILABLE_LABEL, credit, "accounts-limit"),
    ReconcileSummaryLine("Всего", total, "accounts-total"),
)

@Composable
fun AccountsListSheet(
    state: AppState,
    now: MoneyView,
    onClose: () -> Unit,
    /** Перевод на счёт из подсказки: тот же лист записи, что у кнопки «Операция». */
    onTransferTo: (com.wolfpaw.consigliere.core.model.AccountId) -> Unit = {},
) {
    val profile = state.profile ?: return
    // Дата сверки теперь управляет всем листом: оценкой, строками и записью. Слова владельца 12.12:
    // на любую дату видно либо введённые остатки, либо прошлую сверку плюс движения плана и записей.
    var on by remember { mutableStateOf(state.asOf) }
    var dateValue by remember { mutableStateOf(dateText(on)) }
    var calendarOpen by remember { mutableStateOf(false) }
    // «По расчёту» это число снимка на дату сверки, а не остаток из профиля: иначе человек
    // подставляет начальную сумму и получает расхождение на всю норму месяца.
    val snapshot = state.financeSnapshot
    val estimates = remember(snapshot, profile, on) {
        accountEstimatesOn(snapshot, profile, on).associateBy { it.account }
    }
    val checks = remember(profile, snapshot, on) { checksOnDay(snapshot, profile, on) }
    val choices = remember(profile, on, checks) { mutableStateMapOf<String, Boolean>() }
    val left = uncheckedCount(checks, choices)
    val rows = remember(profile.accounts, profile.observations, on, estimates, choices.toMap()) {
        balanceRows(profile, on, estimates).map { if (on == state.asOf) it.atBank(checks, choices) else it }
    }
    // Счёт с платежами без дохода и переводов: под оценкой стоит причина и кнопка перевода
    // (ответ владельца 05.12, пункт 5Б). Обеспеченность берётся из снимка.
    val months = remember(snapshot, profile) { monthBudgetsOf(snapshot, profile) }
    val monthlyWithoutIncome = remember(months, snapshot, profile, now.ym, state.asOf) {
        val funded = fundedAccountsOf(snapshot, profile, state.asOf)
        months.firstOrNull { it.ym == now.ym }?.obligations.orEmpty()
            .filter { it.account != null && it.account !in funded }
            .groupBy { it.account!! }
            .mapValues { (_, objs) -> Kop(objs.sumOf { it.amount.v }) }
    }
    // Черновик живёт в листе: правки не попадают в профиль, пока человек не нажал «Сохранить остатки».
    val edits = remember(profile.accounts, on) { mutableStateMapOf<String, String>() }
    val draft = remember(rows, edits.toMap()) { draftOf(rows).apply { putAll(edits) } }
    val touched = remember(profile.accounts, on) { mutableStateMapOf<String, Boolean>() }
    var hint by remember { mutableStateOf<String?>(null) }
    val unconfirmed = snapshot?.priorEstimate ?: Kop(0)
    var confirmEstimate by remember(profile, on, draft.toMap(), choices.toMap()) { mutableStateOf(false) }
    var saved by remember { mutableStateOf<Reconciled?>(null) }
    // История остатков это тот же вход, а не второй экран с главного (`B-254`).
    var historyOpen by remember { mutableStateOf(false) }

    val save: () -> Unit = {
        val day = parseDateText(dateValue)
        hint = balanceSaveHint(day, state.asOf, profile.startDate)
        if (hint == null && day != null && day != on) {
            on = day
            hint = "Дата изменилась. Проверьте остатки на выбранный день и сохраните ещё раз."
        } else if (hint == null && left > 0) {
            hint = "Проверьте все операции за выбранный день."
        } else if (hint == null && day != null && unconfirmed.v > 0L && !confirmEstimate) {
            // До первой полной сверки сумма расходов известна только в целом.
            // Нельзя распределять её по счетам наугад и считать автоподстановку фактом.
            confirmEstimate = true
        } else if (hint == null && day != null) {
            // Слова владельца 12.12: сохранение подтверждает значения всех счетов на странице,
            // даже если человек поменял только одно поле. На дату остаётся один набор.
            val fresh = observationsForAll(rows, draft, day) { state.newObservationId() }.map { item ->
                item.copy(pendingMoves = waitingOn(checks, choices, item.account))
            }
            // Курс, введённый в строке валютного счёта, ложится в историю на дату сверки тем же
            // сохранением (решение владельца 12.12, `B-463`).
            val changed = rateChanges(rows, draft, day)
            if (fresh.isEmpty()) {
                hint = NOTHING_TO_SAVE
            } else {
                // Отказ записи не объявляется сверкой: лист остаётся на вводе, причина видна
                // в строке, введённые остатки не теряются (`B-637`).
                val outcome = state.replaceObservations(day, fresh, changed)
                if (outcome is SaveOutcome.Failed) {
                    hint = outcome.message
                } else {
                    saved = Reconciled(day, fresh.map { it.account })
                }
            }
        }
    }

    if (calendarOpen) {
        OpCalendar(
            asOf = state.asOf,
            selected = on,
            ops = emptyList(),
            marks = profile.observations.mapTo(HashSet()) { it.date },
            title = "Дата сверки",
            futureHint = "Дата сверки не позже сегодня: остатки на будущее не вводятся.",
            onPick = { picked ->
                on = picked
                dateValue = dateText(picked)
                calendarOpen = false
            },
            onClose = { calendarOpen = false },
        )
        return
    }

    if (historyOpen) {
        ExplainSheet(title = "История остатков", onClose = { historyOpen = false }) {
            HistoryBody(
                state,
                profile,
                onOpenDate = { date ->
                    on = date
                    dateValue = dateText(date)
                    historyOpen = false
                },
            ) { historyOpen = false }
        }
        return
    }

    val done = saved
    if (done != null) {
        ExplainSheet(title = "Остатки сверены", onClose = onClose) {
            ResultBody(state, done, onClose)
        }
        return
    }

    ExplainSheet("На счетах", onClose) {
        // Сводка A (решение владельца 03.12, `B-285`): одна строка с итогом, подробности по нажатию.
        // Пока подробности закрыты, первым числом стоит то, чем можно расплатиться сегодня.
        // Три суммы видны сразу: свои деньги, доступно по картам и накопления это разные величины,
        // и человек не должен угадывать, что они спрятаны за строкой итога.
        var summaryOpen by remember { mutableStateOf(false) }
        KitCard {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Kit.Touch)
                    .accessibleClick(
                        { summaryOpen = !summaryOpen },
                        "Свои к концу дня" + " " + rubText(now.ownMoney) + "\u00A0₽. " +
                            if (summaryOpen) "Свернуть подробности" else "Показать подробности",
                    )
                    .testTag("accounts-summary"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Свои к концу дня",
                    Modifier.weight(1f),
                    color = Kit.Muted,
                    fontSize = KitType.Emphasis.sp,
                )
                Text(
                    rubText(now.ownMoney) + "\u00A0₽",
                    color = Kit.Text,
                    fontSize = KitType.Emphasis.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                KitIconView(if (summaryOpen) KitIcon.UP else KitIcon.DOWN, Kit.Muted, 18.dp)
            }
            if (summaryOpen) {
                MoneyRow("На счетах и наличными", rubText(now.ownMoney) + " ₽", tag = "accounts-own")
                if (now.financeCreditCards.isNotEmpty()) {
                    MoneyRow(CARD_AVAILABLE_LABEL, rubText(now.freeCredit) + " ₽", tag = "accounts-credit")
                    KitLabel("Доступные заёмные средства не увеличивают бюджет.")
                }
            }
        }
        if (profile.accounts.any { it.savings }) KitCard {
            KitTitle("Накопления")
            MoneyRow("Всего накоплений", rubText(now.savings) + "\u00A0₽", tag = "accounts-savings")
            KitLabel("Сумма по счетам с галочкой «Накопления». Жизнь их не трогает, снять можно только переводом.")
        }

        if (rows.isEmpty()) {
            KitCard { KitLabel("Ни одного счёта: деньги считаются общей суммой. Счёт заводится в «Данных».") }
        } else {
            BalanceDateField(
                dateValue,
                onValueChange = { text ->
                    dateValue = text
                    parseDateText(text)?.let { if (it <= state.asOf) on = it }
                    hint = null
                },
                onCalendar = { calendarOpen = true },
            )
            DayChecklist(profile, on, checks, choices) { id, posted ->
                choices[id] = posted
                hint = null
            }
            if (unconfirmed.v > 0L) {
                KitLabel("За прошлые месяцы в плане учтено " + rubAmount(unconfirmed) +
                    " расходов без сверки. Они не распределены по счетам. Введите фактические остатки из банка.",
                    color = Kit.Warn)
            } else {
                KitLabel("Укажите остатки на момент сверки. Введённые суммы сохранятся при смене статуса.")
            }
            LastSeenLine(profile, on)
            if (profile.observations.isNotEmpty()) {
                KitRow(
                    "История остатков",
                    Modifier.testTag("accounts-history"),
                    value = profile.observations.size.toString(),
                    onClick = { historyOpen = true },
                )
            }
            BalanceCards(
                rows, draft, touched,
                onEdit = { key, value -> edits[key] = value },
                onTouch = { id -> touched[id.v] = true },
                hintOf = { id -> monthlyWithoutIncome[id] },
                onTransfer = onTransferTo,
                onRate = { id, text ->
                    edits[rateKey(id)] = text
                    touched[id.v] = true
                    hint = null
                },
            )
            // Одна строка вместо двух абзацев (решение владельца 02.12, пункт 8): порядок тот же,
            // объяснение короткое, счета и поля стоят выше.
            Text(
                "Сохранение подтверждает остатки по всем счетам страницы. Пустое поле подтверждает показанное число.",
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
            )
            // Курс не блокирует сохранение: остаток пишется всё равно, а счёт без курса остаётся в валюте.
            rateProblem(rows, draft)?.let { Text(it, color = Kit.Warn, fontSize = KitType.Label.sp) }
            hint?.let { Text(it, color = Kit.Warn, fontSize = KitType.Label.sp) }
            if (left > 0) KitLabel("Чтобы сохранить, отметьте оставшиеся операции вверху (" + left + ").", color = Kit.Warn)
            // Одна основная кнопка на всю ширину: ширину задаёт только fullWidth, модификатор
            // с fillMaxWidth кит намеренно не слушает.
            if (confirmEstimate) KitLabel(
                "Проверьте все суммы. Если подтвердить их как фактические, они заменят оценку расходов за прошлые месяцы " +
                    rubAmount(unconfirmed) + ". Это изменит доступный бюджет.",
                color = Kit.Warn, modifier = Modifier.testTag("accounts-review-estimate"))
            KitButton(
                if (confirmEstimate) "Подтвердить суммы" else "Сохранить остатки",
                Modifier.testTag("accounts-save"),
                enabled = left == 0,
                fullWidth = true,
                onClick = save,
            )
            KitLabel("Суммы на счетах это последние введённые остатки и записи. Сверка уточняет, что лежит в банке.")
        }
    }
}

/** Строка «подпись - сумма» в стиле листов: без второго расчёта, только переданные числа. */
@Composable
private fun MoneyRow(title: String, value: String, tag: String) {
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = Kit.Muted, fontSize = KitType.Label.sp)
        Text(value, color = Kit.Text, fontSize = 16.sp)
    }
}
