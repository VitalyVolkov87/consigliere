package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.model.InvestmentKind
import com.wolfpaw.consigliere.core.model.InvestmentTool
import com.wolfpaw.consigliere.core.model.NewIds
import com.wolfpaw.consigliere.core.model.ToolId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.YieldBp
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditHint
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Лист инструмента (макет 3.25): что это, какая доходность и какой риск.
 *
 * Числа доходности вводит человек: приложение не подставляет типичные значения и не считает их обещанием.
 * Базовую доходность можно оставить пустой, и тогда базовый исход портфеля не считается: выдумывать
 * её нельзя, а ноль это тоже доходность, только другая.
 *
 * [id] null значит новый инструмент.
 */
@Composable
fun ToolSheet(state: AppState, id: String?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val existing = id?.let { toolId -> profile.tools.firstOrNull { it.id.v == toolId } }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var kind by remember { mutableStateOf(existing?.kind ?: InvestmentKind.BANK) }
    var currency by remember { mutableStateOf(existing?.currency ?: "RUB") }
    var normal by remember { mutableStateOf(existing?.normalBp?.let { yieldText(it) }.orEmpty()) }
    var worst by remember { mutableStateOf(yieldText(existing?.worstBp ?: YieldBp(0))) }
    var best by remember { mutableStateOf(yieldText(existing?.bestBp ?: YieldBp(0))) }
    var loss by remember { mutableStateOf(percentText(existing?.lossChanceBp?.v ?: 0)) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    // Своя сумма и счёт: вложение это часть денег счёта (решение владельца 09.12, `B-406`).
    var amountText by remember {
        mutableStateOf(existing?.amount?.takeIf { it.v > 0L }?.let { rubText(it) }.orEmpty())
    }
    var account by remember { mutableStateOf(existing?.account) }
    // Позиция: количество, цена покупки и текущая цена с датой (решение владельца 09.12, `B-417`).
    var quantityText by remember {
        mutableStateOf(existing?.quantityMilli?.takeIf { it > 0L }?.let { unitsText(it) }.orEmpty())
    }
    var buyPriceText by remember { mutableStateOf(existing?.buyPrice?.let { rubText(it) }.orEmpty()) }
    var priceText by remember { mutableStateOf(existing?.price?.let { rubText(it) }.orEmpty()) }
    var priceOn by remember { mutableStateOf(existing?.priceOn ?: state.asOf) }
    var priceCalendar by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Что получается прямо в форме, до сохранения: стоимость, вложенное и прибыль.
    val quantity = parseUnits(quantityText)
    val typedPrice = if (priceText.isBlank()) null else parseRubText(priceText)
    val typedBuy = if (buyPriceText.isBlank()) null else parseRubText(buyPriceText)
    val liveValue = if (quantity != null && quantity > 0L && typedPrice != null) {
        com.wolfpaw.consigliere.core.Kop(
            com.wolfpaw.consigliere.core.divRound(quantity * typedPrice.v, 1000),
        )
    } else {
        null
    }
    val liveCost = if (quantity != null && quantity > 0L && typedBuy != null) {
        com.wolfpaw.consigliere.core.Kop(
            com.wolfpaw.consigliere.core.divRound(quantity * typedBuy.v, 1000),
        )
    } else {
        liveValue
    }
    val liveProfit = if (liveValue != null && liveCost != null) {
        com.wolfpaw.consigliere.core.Kop(liveValue.v - liveCost.v)
    } else {
        null
    }
    var askDelete by remember { mutableStateOf(false) }
    // Портфели, в которых инструмент уже стоит: удалять из-под них нельзя, состав станет неполным.
    val usedBy = profile.portfolios.filter { pf -> existing != null && pf.shares.any { it.tool == existing.id } }

    ExplainSheet(if (existing == null) "Новое вложение" else existing.name, onClose) {
        KitLabel(
            "Доходность это ваша оценка, а не обещание приложения. Базовую можно не задавать: " +
                "тогда базовый год портфеля не считается.",
        )

        KitCard {
            KitTitle("Что это")
            Field("Название", name, "tool-name", "Название вложения") { name = it }
            KitLabel("Вид")
            KindChips(kind) { picked -> kind = picked; error = null }
            Field("Валюта", currency, "tool-currency", "Валюта инструмента, три буквы") {
                currency = it.filter { ch -> ch.isLetter() }.uppercase().take(3)
            }
            if (kind.canLoseAll) {
                EditNote("Этот вид может потерять всё: такие деньги не подушка и не резерв.")
            }
        }

        KitCard {
            KitTitle("Позиция")
            Field("Количество", quantityText, "tool-quantity", "Количество единиц") { text ->
                quantityText = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }
            }
            Field("Цена покупки, за единицу", buyPriceText, "tool-buy", "Цена покупки за единицу") { text ->
                buyPriceText = text.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' }
            }
            Field("Текущая цена, за единицу", priceText, "tool-price", "Текущая цена за единицу") { text ->
                priceText = text.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' }
            }
            Text(
                "Цена на " + com.wolfpaw.consigliere.ui.screens.money.dateText(priceOn),
                Modifier
                    .fillMaxWidth()
                    .clickable { priceCalendar = true }
                    .heightIn(min = Kit.Touch)
                    .testTag("tool-price-date"),
                color = Kit.Accent,
                fontSize = KitType.Emphasis.sp,
            )
            if (liveValue != null) {
                KitRow("Стоимость", value = rubText(liveValue) + "\u00A0₽", valueColor = Kit.Text)
                liveCost?.let { KitRow("Вложено при покупке", value = rubText(it) + "\u00A0₽") }
                liveProfit?.let {
                    KitRow(
                        if (it.v >= 0L) "Прибыль" else "Убыток",
                        value = rubText(com.wolfpaw.consigliere.core.Kop(kotlin.math.abs(it.v))) + "\u00A0₽",
                        valueColor = if (it.v >= 0L) Kit.Green else Kit.Danger,
                    )
                }
            }
            EditNote(
                "Сети нет: цену вводите вы, и у неё есть дата. Стоимость считается из количества и цены; " +
                    "прибыль это факт сделки, в деньги и капитал она не входит.",
            )
        }

        KitCard {
            KitTitle("Сумма и счёт")
            if (liveValue == null) {
                Field(
                    "Сумма, в валюте счёта",
                    amountText,
                    "tool-amount",
                    "Сумма вложения в валюте счёта",
                ) { text ->
                    amountText = text.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' }
                }
            } else {
                KitLabel(
                    "Сумма не вводится: её даёт количество и текущая цена, " +
                        rubText(liveValue) + "\u00A0₽.",
                )
            }
            KitLabel(
                "Вложение это часть денег счёта: деньги считаются один раз, капитал от него не меняется. " +
                    "На одном счёте может лежать несколько вложений.",
            )
            KitLabel("Счёт, где лежат деньги")
            KitChipFlow(Modifier.testTag("tool-account")) {
                KitChip("Без счёта", account == null, tag = "tool-account-none") { account = null; error = null }
                profile.accountsInDisplayOrder()
                    .filter { it.kind != com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD }
                    .forEach { a ->
                        KitChip(a.name, account == a.id, tag = "tool-account-" + a.id.v) {
                            account = a.id
                            error = null
                        }
                    }
            }
            if (profile.accounts.none { it.kind != com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD }) {
                EditNote("Счетов пока нет: заведите счёт в «Данных», иначе сумма не к чему привязать.")
            }
        }

        KitCard {
            KitTitle("Доходность за год")
            Field("Базовая доходность, %", normal, "tool-normal", "Базовая доходность за год в процентах, можно пусто") {
                normal = percentInputText(it, minus = false)
            }
            Field("Пессимистичный год, %", worst, "tool-worst", "Пессимистичный год в процентах, можно с минусом") {
                worst = percentInputText(it, minus = true)
            }
            Field("Оптимистичный год, %", best, "tool-best", "Оптимистичный год в процентах") {
                best = percentInputText(it, minus = false)
            }
            EditNote("Пессимистичный и оптимистичный это границы: в плохой год все вложения падают сразу.")
        }

        KitCard {
            KitTitle("Риск")
            Field("Шанс почти полной потери, %", loss, "tool-loss", "Оценка шанса почти полной потери") {
                loss = percentInputText(it, minus = false)
            }
            EditNote("Это ваша оценка, а не гарантия. Ноль значит, что потерять всё вы не допускаете.")
        }

        KitCard {
            KitTitle("Заметка")
            Field("Для себя", note, "tool-note", "Заметка о вложении") { note = it }
            EditNote("Например: снять по сроку, сделка на три месяца.")
        }

        error?.let { EditHint(it) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditButton(if (existing == null) "Добавить" else "Сохранить", "tool-save", Modifier.weight(1f)) {
                val problem = saveTool(
                    state, existing, name, kind, currency, normal, worst, best, loss, note,
                    amountText, account, quantityText, buyPriceText, priceText, priceOn, onClose,
                )
                error = problem
            }
            EditButton("Отмена", "tool-cancel", Modifier.weight(1f), plain = true) { onClose() }
        }

        if (existing != null) {
            if (usedBy.isEmpty()) {
                EditButton("Удалить инструмент", "tool-delete", Modifier.fillMaxWidth(), danger = true) { askDelete = true }
            } else {
                EditHint("Инструмент входит в портфель «" + usedBy.first().name + "»: сначала уберите его из состава.")
            }
        }
    }

    if (priceCalendar) {
        com.wolfpaw.consigliere.ui.screens.money.OpCalendar(
            asOf = state.asOf,
            selected = priceOn,
            ops = emptyList(),
            onPick = { picked -> priceOn = picked; priceCalendar = false },
            onClose = { priceCalendar = false },
        )
    }

    if (askDelete && existing != null) {
        KitConfirm(
            tag = "tool-delete-dialog",
            title = "Удалить «" + existing.name + "»?",
            sub = "Инструмент исчезнет из каталога. В портфелях его нет, поэтому числа там не изменятся.",
            confirmTag = "tool-delete-confirm",
            cancelTag = "tool-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                val outcome = state.edit { p -> p.copy(tools = p.tools.filterNot { it.id == existing.id }) }
                askDelete = false
                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else onClose()
            },
        )
    }
}

/**
 * Что не так с позицией; null значит можно. Правила без экрана, чтобы их держал тест.
 *
 * Количество без текущей цены не даёт стоимости, а цена без количества не описывает ничего:
 * обе ошибки называют, что дописать, а не молчат.
 */
internal fun positionProblem(quantity: Long, price: com.wolfpaw.consigliere.core.Kop?): String? = when {
    quantity > 0L && price == null -> "Укажите текущую цену: без неё стоимость не посчитать."
    quantity == 0L && price != null -> "Укажите количество: цена без количества ни о чём не говорит."
    else -> null
}

/**
 * Проверка формы и запись инструмента. Возвращает причину отказа или null после сохранения.
 *
 * Проверки повторяют правила модели, но говорят словами: модель бросила бы исключение, а человеку нужен
 * ответ в листе. Сохранение идёт через [AppState.edit], то есть тем же путём, что и остальные данные.
 */
private fun saveTool(
    state: AppState,
    existing: InvestmentTool?,
    name: String,
    kind: InvestmentKind,
    currency: String,
    normal: String,
    worst: String,
    best: String,
    loss: String,
    note: String,
    amountText: String,
    account: com.wolfpaw.consigliere.core.model.AccountId?,
    quantityText: String,
    buyPriceText: String,
    priceText: String,
    priceOn: com.wolfpaw.consigliere.core.Date,
    onClose: () -> Unit,
): String? {
    if (name.isBlank()) return "Введите название: без него инструмент не найти в списке."
    if (currency.isBlank()) return "Введите валюту: RUB, USD, EUR."
    val normalBp = if (normal.isBlank()) null else parseYieldBp(normal)
    val worstBp = parseYieldBp(worst)
    val bestBp = parseYieldBp(best)
    val lossBp = parseShareBp(loss)
    if (normal.isNotBlank() && normalBp == null) return "Базовая доходность не распознана: нужно число процентов."
    if (worstBp == null) return "Пессимистичный год не распознан: число процентов, можно с минусом."
    if (bestBp == null) return "Оптимистичный год не распознан: число процентов."
    if (lossBp == null) return "Шанс потери не распознан: от 0 до 100 процентов."
    if (worstBp.v > bestBp.v) return "Пессимистичный год не может быть лучше оптимистичного."
    val quantity = parseUnits(quantityText) ?: return "Количество не разобрано: пишите 10 или 0,015."
    val price = if (priceText.isBlank()) null else parseRubText(priceText)
    if (priceText.isNotBlank() && price == null) return "Текущая цена не разобрана: пишите 3 100 или 3100,50."
    val buyPrice = if (buyPriceText.isBlank()) null else parseRubText(buyPriceText)
    if (buyPriceText.isNotBlank() && buyPrice == null) return "Цена покупки не разобрана: пишите 2 500 или 2500,50."
    positionProblem(quantity, price)?.let { return it }
    val manual = if (quantity > 0L || amountText.isBlank()) {
        com.wolfpaw.consigliere.core.Kop(0)
    } else {
        parseRubText(amountText)
    }
    if (manual == null) return "Сумма не разобрана: пишите 50 000 или 50000,50."
    // Вложенное на счёте это стоимость: без счёта ей не к чему привязываться.
    // Формула одна на модель и лист (`B-485`): второй расчёт не заводится.
    val value = if (quantity > 0L && price != null) {
        InvestmentTool.positionValue(quantity, price)
    } else {
        manual
    }
    if (value.v > 0L && account == null) return "Выберите счёт: без счёта стоимость не к чему привязана."

    val tool = InvestmentTool(
        id = existing?.id ?: ToolId(NewIds.next("tool")),
        name = name.trim(),
        kind = kind,
        currency = currency.uppercase(),
        normalBp = normalBp,
        worstBp = worstBp,
        bestBp = bestBp,
        lossChanceBp = lossBp,
        note = note.trim(),
        account = account,
        amount = manual ?: com.wolfpaw.consigliere.core.Kop(0),
        quantityMilli = quantity,
        buyPrice = buyPrice,
        price = price,
        priceOn = if (price != null) priceOn else null,
    )
    val outcome = state.edit { p ->
        p.copy(tools = if (existing == null) p.tools + tool else p.tools.map { if (it.id == tool.id) tool else it })
    }
    if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) return outcome.message
    onClose()
    return null
}

/** Поле ввода с подписью. Суммы и проценты проверяются при сохранении, а не на каждой букве. */
@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}

/** Вид инструмента чипами: переносятся строками, поэтому крупный шрифт не режет подписи. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindChips(selected: InvestmentKind, onPick: (InvestmentKind) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InvestmentKind.values().forEach { kind ->
            val on = kind == selected
            Box(
                Modifier
                    .heightIn(min = 38.dp)
                    .background(if (on) Kit.Cobalt else Kit.SurfaceHigh, RoundedCornerShape(19.dp))
                    .accessibleClick({ onPick(kind) }, "Вид " + kind.label),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    kind.label,
                    color = if (on) Kit.OnCobalt else Kit.Text,
                    fontSize = KitType.Body.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** В поле процента остаются цифры, минус и разделитель дробной части: остальное человек не набирал. */
private fun percentInputText(text: String, minus: Boolean): String =
    text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || (minus && (ch == '-' || ch == '−')) }.take(9)
