package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.ui.kit.KitConfirm
import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Bill
import com.wolfpaw.consigliere3.core.model.BillId
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Правка обязательного платежа по макету 2.19 и подтверждение удаления по макету 2.20.
 *
 * Меняются три вещи: название, сумма и день месяца. Периодичность, начало и конец платежа остаются
 * как были: это расписание, а не сумма, и трогать его в правке суммы незачем.
 *
 * Правка действует с текущего месяца и дальше, прошлое не переписывается. Модель хранит у платежа
 * только «с этого месяца по этот месяц», истории сумм в ней нет, поэтому платёж делится надвое:
 * прежняя запись закрывается прошлым месяцем, новые числа начинаются с первого месяца, когда платёж
 * и так случается по прежнему расписанию. Деньги прошлых месяцев и уровень жизни от правки не меняются.
 *
 * Обязательных полей нет, кроме суммы: пустое название и неверный день не блокируют сохранение,
 * а тихо остаются прежними (FIN-INPUT). Диалог один, про удаление.
 */
@Composable
fun BillEditSheet(state: AppState, bill: Bill, onClose: () -> Unit) {
    var nameText by remember(bill.id) { mutableStateOf(bill.name) }
    var amountText by remember(bill.id) { mutableStateOf(rubText(bill.amount)) }
    var dayText by remember(bill.id) { mutableStateOf(bill.day.toString()) }
    var hint by remember(bill.id) { mutableStateOf<String?>(null) }
    var askDelete by remember(bill.id) { mutableStateOf(false) }
    val current = state.asOf.ym
    val parsedDay = parseDayText(dayText)
    val shownName = nameText.trim().ifBlank { "Платёж" }

    /** Сохранение: одна запись платежа правится или делится на прошлое и будущее. */
    fun save() {
        val sum = parseRubText(amountText)
        if (sum == null) {
            hint = "Введите сумму: без неё сохранять нечего"
            return
        }
        val day = parsedDay ?: bill.day
        val name = nameText.trim()
        state.edit { p ->
            val original = p.bills.firstOrNull { it.id == bill.id }
            if (original == null || original.name == name && original.amount == sum && original.day == day) {
                p
            } else {
                val edited = original.copy(name = name, amount = sum, day = day)
                p.copy(bills = rebasedBills(p.bills, original, edited, current))
            }
        }
        onClose()
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(title = "Правка платежа", onClose = onClose) {
            Text(periodLine(bill), color = Kit.Muted, fontSize = KitType.Label.sp)

            EditLabel("Название")
            EditNameField(nameText, { text -> nameText = text }, "Название платежа", "bill-edit-name")

            EditAmountField(
                value = amountText,
                onValueChange = { text ->
                    amountText = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }
                    hint = null
                },
                onClear = { amountText = "" },
                tag = "bill-edit-amount",
            )

            EditLabel("День месяца")
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .width(84.dp)
                        .heightIn(min = 46.dp)
                        .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicTextField(
                        value = dayText,
                        onValueChange = { text ->
                            dayText = text.filter { ch -> ch.isDigit() }.take(2)
                            hint = null
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Kit.Text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        cursorBrush = SolidColor(Kit.Accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bill-edit-day")
                            .semantics { contentDescription = "День месяца" },
                    )
                }
                EditNote("От 1 до 31")
            }
            if (parsedDay == null) {
                EditNote("День не распознан, в платеже останется " + bill.day + "-го")
            } else {
                EditNote("В коротком месяце платёж встанет на последний день.")
            }

            EditNote(
                "Изменение действует с 1 " + monthName(current.m) +
                    ": прошлые месяцы остаются как были.",
            )
            hint?.let { message -> EditHint(message) }

            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EditButton("Удалить", "bill-edit-delete", Modifier.weight(1f), danger = true) { askDelete = true }
                EditButton("Сохранить", "bill-edit-save", Modifier.weight(1f)) { save() }
            }
        }

        if (askDelete) {
            KitConfirm(
                tag = "bill-edit-delete-dialog",
                title = "Удалить «" + shownName + "»?",
                sub = "Это повторяющийся платёж, " + cadence(bill) + ". Из плана он уйдёт целиком.",
                confirmTag = "bill-edit-delete-confirm",
                cancelTag = "bill-edit-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    state.edit { p -> p.copy(bills = p.bills.filterNot { it.id == bill.id }) }
                    askDelete = false
                    onClose()
                },
            )
        }
    }
}

/**
 * Платежи после правки. Если платёж уже случался в прошлых месяцах, он делится надвое:
 * прежняя запись кончается прошлым месяцем, новые числа начинаются с первого месяца по прежнему
 * расписанию. Так прошлое не переписывается, а будущее считается по новым числам.
 *
 * Если платежа впереди уже нет, он целиком в прошлом: правим на месте, это исправление истории.
 * Если он ещё не начинался, прошлого у него тоже нет, и делить нечего.
 */
private fun rebasedBills(all: List<Bill>, original: Bill, edited: Bill, current: YearMonth): List<Bill> {
    val from = original.from
    val until = original.until
    val startedBefore = from == null || from < current
    val alive = until == null || until >= current
    val start = firstActiveFrom(original, current)
    return if (startedBefore && alive && start != null) {
        val oldPart = original.copy(until = start.prev())
        val newPart = edited.copy(id = nextBillId(all), from = start, until = until)
        all.flatMap { if (it.id == original.id) listOf(oldPart, newPart) else listOf(it) }
    } else {
        all.map { if (it.id == original.id) edited else it }
    }
}

/**
 * Первый месяц от текущего, когда платёж случается по прежнему расписанию: с него и действуют
 * новые числа. Номер месяца важен: у платежа раз в квартал он один и тот же, а не «через три месяца
 * от сегодня». null: по прежнему расписанию платежа больше не будет.
 */
private fun firstActiveFrom(bill: Bill, current: YearMonth): YearMonth? {
    var month = current
    repeat(bill.every.coerceIn(1, 24)) {
        if (bill.active(month)) return month
        month = month.next()
    }
    return null
}

/** Свободный идентификатор платежа: не повторяет уже занятые. */
private fun nextBillId(bills: List<Bill>): BillId {
    val used = bills.map { it.id.v }.toSet()
    var n = bills.size + 1
    while (used.contains("bill-$n")) n++
    return BillId("bill-$n")
}

/** День месяца из поля: «24». Вне 1..31 это опечатка, и тогда день остаётся прежним. */
private fun parseDayText(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..31 }

/** «каждый месяц 24-го · Дом»: как платёж звучит в ленте и в подтверждении удаления. */
private fun periodLine(bill: Bill): String {
    val tail = if (bill.category.isBlank()) "" else " · " + bill.category
    return cadence(bill) + tail
}

/** Периодичность словами: «каждый месяц 24-го», «раз в 3 месяца 24-го». */
private fun cadence(bill: Bill): String =
    (if (bill.every == 1) "каждый месяц" else "раз в " + bill.every + " " + monthWord(bill.every)) +
        " " + bill.day + "-го"

/** Слово «месяц» в нужной форме после числа. */
private fun monthWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "месяц"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "месяца"
    else -> "месяцев"
}

