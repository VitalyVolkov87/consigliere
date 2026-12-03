package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.CASH_RECEIVER_HINT
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere3.ui.categories.categoryColor
import com.wolfpaw.consigliere3.ui.categories.categoryGlyph
import com.wolfpaw.consigliere3.ui.kit.CategoryIcon
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitActionPair
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import com.wolfpaw.consigliere3.ui.kit.KitIcon
import com.wolfpaw.consigliere3.ui.kit.KitIconView
import com.wolfpaw.consigliere3.ui.kit.KitConfirm
import com.wolfpaw.consigliere3.ui.kit.rubText
import kotlin.math.abs

/**
 * Правка уже записанной траты по макету 2.19 и подтверждение удаления по макету 2.20.
 *
 * Поля те же, что при записи: сумма, название, категория, счёт и дата. Обязательна только сумма,
 * копейки необязательны, остальное подставлено из записи и меняется по желанию. Блокирующих
 * диалогов нет, спрашиваем только про удаление: без этого вопроса запись пропадала бы молча.
 *
 * Запись человека это дневник, а не деньги (FIN-SELF-EXECUTING): правка меняет состав части
 * и «Без категории», но не сумму на жизнь (FIN-UNKNOWN-SPEND). Удаление поэтому не оставляет следа
 * в деньгах: запись уходит из ленты, расход части остаётся прежним.
 *
 * Знак суммы сохраняется как в записи: трата остаётся тратой, возврат остаётся возвратом.
 * Лист ничего не выводит на экран сам, его открывает экран «Деньги» по нажатию на запись.
 */
@Composable
fun OpEditSheet(state: AppState, op: Op, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val negative = op.amount.v < 0L
    var amountText by remember(op.id) { mutableStateOf(initialAmountText(profile, op)) }
    var noteText by remember(op.id) { mutableStateOf(op.note) }
    var category by remember(op.id) { mutableStateOf(op.category) }
    var account by remember(op.id) { mutableStateOf(op.account) }
    var cashTo by remember(op.id) { mutableStateOf(op.to) }
    var dateInput by remember(op.id) { mutableStateOf(dateText(op.date)) }
    var hint by remember(op.id) { mutableStateOf<String?>(null) }
    var askDelete by remember(op.id) { mutableStateOf(false) }
    var calendarOpen by remember(op.id) { mutableStateOf(false) }

    val accounts = accountsFor(profile, op.account)
    val parsedDate = parseDateText(dateInput)
    val shownName = noteText.trim().ifBlank { category.ifBlank { "Запись" } }
    // Сумма записи живёт в валюте её счёта: у долларового счёта это доллары, а не копейки.
    val currency = profile.accounts.firstOrNull { it.id == account }?.currency
        ?: com.wolfpaw.consigliere3.core.Currencies.rub.code
    val transferFrom = if (op.kind == OpKind.TRANSFER) profile.accounts.firstOrNull { it.id == op.account } else null
    val transferTo = if (op.kind == OpKind.TRANSFER) profile.accounts.firstOrNull { it.id == op.to } else null
    val breakdown = if (transferFrom != null && transferTo != null) {
        com.wolfpaw.consigliere3.core.transferBreakdown(
            transferFrom,
            transferTo,
            Kop(kotlin.math.abs(op.amount.v)),
            profile.rates,
            op.date,
        )
    } else {
        null
    }

    /** Сохранение меняет одну запись по идентификатору: остальные не трогаются. */
    fun save() {
        val sum = parseMoneyText(amountText, currency)?.let { Kop(it) }
        if (sum == null) {
            hint = "Введите сумму: без неё сохранять нечего"
            return
        }
        val day = parsedDate ?: op.date
        val amount = Kop(if (negative) -sum.v else sum.v)
        state.edit { p ->
            p.copy(
                ops = p.ops.map { current ->
                    if (current.id == op.id) {
                        current.copy(
                            date = day,
                            amount = amount,
                            account = account,
                            // Куда пришли наличные: правится вместе с остальными полями записи.
                            to = if (op.kind == OpKind.CARD_CASH) cashTo else current.to,
                            category = category,
                            categoryId = com.wolfpaw.consigliere3.core.model.categoryIdFor(p, category),
                            note = noteText.trim(),
                            // Перевод с карты это снятие: комиссия считается заново по новой сумме и дате.
                            fee = transferFee(p.accounts.firstOrNull { it.id == account }, sum),
                            // Правка это новое решение человека: снимок курса берётся по новому счёту и дате.
                            ratePpm = com.wolfpaw.consigliere3.core.rateSnapshot(p.rates, currency, day),
                        )
                    } else {
                        current
                    }
                },
            )
        }
        onClose()
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(title = opEditTitle(op.kind), onClose = onClose) {
            EditAmountField(
                value = amountText,
                onValueChange = { text ->
                    amountText = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }
                    hint = null
                },
                onClear = { amountText = "" },
                tag = "op-edit-amount",
            )

            EditLabel("С какого счёта")
            if (accounts.isEmpty()) {
                EditNote("Запись останется в общей сумме: счёт можно не выбирать")
            } else {
                EditAccountChips(accounts, account, "op-edit-account") { picked -> account = picked }
            }

            // Снятие: куда пришли наличные. Счёт можно не указывать, тогда деньги не зачисляются.
            if (op.kind == OpKind.CARD_CASH) {
                EditLabel(CASH_RECEIVER_HINT)
                val receivers = profile.accounts.filter { it.kind != Account.Kind.CREDIT_CARD }
                if (receivers.isEmpty()) {
                    EditNote("Заведите счёт, куда зачислять наличные")
                } else {
                    EditOptionalAccountChips(receivers, cashTo, "op-edit-cash-to") { picked -> cashTo = picked }
                }
            }

            EditLabel("Название · необязательно")
            EditNameField(noteText, { text -> noteText = text }, "Название покупки", "op-edit-name")

            EditLabel("Дата")
            // Дата правится тем же календарём, что и при записи: одно поле не должно вести себя по-разному.
            EditDateRow(parsedDate ?: op.date) { calendarOpen = true }

            EditLabel("Категория · можно не выбирать")
            // Полное имя выбранного видно уже при открытии: правка начинается с того, что человек выбрал.
            OpSelectedCategory(category, "op-edit-category-selected")
            CategoryTiles(categoriesFor(op.category), category, "op-edit-category") { picked ->
                category = picked
            }

            // Перевод с карты это снятие: комиссия и проценты по ставке снятия (решение 25.11).
            if (op.kind == OpKind.TRANSFER && transferFrom?.kind == Account.Kind.CREDIT_CARD) {
                EditNote("Перевод с кредитной карты это снятие: комиссия и проценты")
            }

            // Перевод между счетами разных валют: списание, зачисление и разница округления курса.
            if (breakdown != null && breakdown.cross) {
                EditNote(
                    "Списано " + moneyText(breakdown.debited.v, breakdown.fromCurrency) + ", зачислено " +
                        moneyText(breakdown.credited.v, breakdown.toCurrency) + " по курсу " +
                        com.wolfpaw.consigliere3.core.fmtPpm(breakdown.ppm) + "\u00A0₽ за единицу.",
                )
                EditNote("Разница курса: " + com.wolfpaw.consigliere3.core.fmtMoney(breakdown.difference.v, "RUB") + ".")
            }

            EditNote(opEditNote(op.kind))
            hint?.let { message -> EditHint(message) }

            KitActionPair(
                modifier = Modifier.padding(top = Kit.Space4),
                first = { button ->
                    KitButton("Удалить", button.testTag("op-edit-delete"), danger = true, fullWidth = true) {
                        askDelete = true
                    }
                },
                second = { button ->
                    KitButton("Сохранить", button.testTag("op-edit-save"), fullWidth = true) { save() }
                },
            )
        }

        if (calendarOpen) {
            OpCalendar(
                asOf = state.asOf,
                selected = parsedDate ?: op.date,
                ops = profile.ops,
                onPick = { picked ->
                    dateInput = dateText(picked)
                    calendarOpen = false
                },
                onClose = { calendarOpen = false },
            )
        }

        if (askDelete) {
            KitConfirm(
                tag = "op-edit-delete-dialog",
                title = "Удалить «" + shownName + "»?",
                sub = "Запись от " + dateLabel(parsedDate ?: op.date) + ". " + opDeleteNote(op.kind),
                confirmTag = "op-edit-delete-confirm",
                cancelTag = "op-edit-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    state.edit { p -> p.copy(ops = p.ops.filterNot { it.id == op.id }) }
                    askDelete = false
                    onClose()
                },
            )
        }
    }
}

/**
 * Сумма записи для поля правки в валюте её счёта: «1 000,50» у рубля, «10,80» у долларового счёта,
 * «1 000» у йены. Копейки в чужой валюте не срезаются: правка начинается с той же суммы.
 */
private fun initialAmountText(profile: Profile, op: Op): String {
    val currency = profile.accounts.firstOrNull { it.id == op.account }?.currency
        ?: com.wolfpaw.consigliere3.core.Currencies.rub.code
    return com.wolfpaw.consigliere3.core.fmtMinor(abs(op.amount.v), currency)
}

/**
 * Комиссия перевода после правки: у карты-источника комиссия снятия по её условиям,
 * у обычного счёта комиссии нет. Ноль вместо старой комиссии, чтобы правка суммы её не сохраняла.
 */
private fun transferFee(source: Account?, sum: Kop): Kop {
    val terms = source?.takeIf { it.kind == Account.Kind.CREDIT_CARD }?.card ?: return Kop(0)
    return com.wolfpaw.consigliere3.core.model.cashWithdrawal(terms, sum).fee
}

/**
 * Счета для правки: те же, что при записи (накопления жизнь не трогает), плюс счёт самой записи.
 * Так запись со счёта, которого нет в списке, не переедет на другой счёт молча.
 */
private fun accountsFor(profile: Profile, current: AccountId): List<Account> =
    (profile.accounts.filter { !it.savings } + profile.accounts.filter { it.id == current })
        .distinctBy { it.id }

/**
 * Набор плиток для правки: категория не из набора встаёт первой, иначе она потерялась бы при сохранении.
 * Порядок и вид плиток общие с листом записи.
 */
private fun categoriesFor(current: String): List<String> =
    if (current.isBlank() || ALL_CATEGORIES.any { it == current }) ALL_CATEGORIES
    else listOf(current) + ALL_CATEGORIES

/**
 * Дата правки: та же строка, что при записи, и тот же календарь. Раньше здесь было текстовое поле,
 * и дату приходилось набирать вручную, хотя в записи рядом есть календарь.
 */
@Composable
private fun EditDateRow(day: Date, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, "Дата: " + dateLabel(day) + ". Открыть календарь")
            .padding(horizontal = 12.dp)
            .testTag("op-edit-date"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.CAL, Kit.Accent, 18.dp)
        Text(dateLabel(day), color = Kit.Text, fontSize = KitType.Emphasis.sp, modifier = Modifier.weight(1f))
        KitIconView(KitIcon.DOWN, Kit.Muted, 16.dp)
    }
}

/** Счета записи: чипы, как при записи. Выбранный залит кобальтом. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EditAccountChips(
    accounts: List<Account>,
    selected: AccountId,
    tagPrefix: String,
    onPick: (AccountId) -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        accounts.forEach { acc ->
            EditChip(acc.name, acc.id == selected, tagPrefix + "-" + acc.id.v, "Счёт " + acc.name) { onPick(acc.id) }
        }
    }
}

/**
 * Счета получателя наличных: выбор можно не делать, и первый чип возвращает запись в это состояние.
 * Правка старой записи без счёта поэтому ничего не теряет: «Без счёта» остаётся доступным ответом.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EditOptionalAccountChips(
    accounts: List<Account>,
    selected: AccountId?,
    tagPrefix: String,
    onPick: (AccountId?) -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EditChip("Без счёта", selected == null, tagPrefix + "-none") { onPick(null) }
        accounts.forEach { acc ->
            EditChip(acc.name, acc.id == selected, tagPrefix + "-" + acc.id.v, "Счёт " + acc.name) { onPick(acc.id) }
        }
    }
}

/** Один чип выбора счёта: касание 48 dp, вид таблетки. Тот же вид используют листы «Данных». */
@Composable
internal fun EditChip(text: String, on: Boolean, tag: String, description: String = text, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = Kit.Touch)
            .background(if (on) Kit.Cobalt else Kit.Surface, RoundedCornerShape(24.dp))
            .accessibleClick(onClick, description)
            .padding(horizontal = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KitIconView(KitIcon.CARD, if (on) Kit.OnCobalt else Kit.Muted, 14.dp)
        Text(
            text,
            color = if (on) Kit.OnCobalt else Kit.Soft,
            fontSize = KitType.Body.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

// ---------- общие части двух листов правки ----------

/** Подпись поля в листе правки: 13, серый, как в макетах. */
@Composable
internal fun EditLabel(text: String) {
    Text(text, color = Kit.Muted, fontSize = KitType.Label.sp, modifier = Modifier.padding(top = 4.dp))
}

/** Тихая подсказка под полем: не вопрос и не запрет, просто объяснение. */
@Composable
internal fun EditNote(text: String) {
    Text(text, color = Kit.Muted, fontSize = KitType.Small.sp)
}

/** Отказ словами вместо диалога: сумма не введена. */
@Composable
internal fun EditHint(text: String) {
    Text(text, color = Kit.Warn, fontSize = KitType.Label.sp)
}

/** Сумма крупным полем (макет 2.19): подпись, кегль 34, знак ₽ и кнопка «Очистить». */
@Composable
internal fun EditAmountField(value: String, onValueChange: (String) -> Unit, onClear: () -> Unit, tag: String) {
    Column(Modifier.fillMaxWidth()) {
        EditLabel("Сумма")
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text("0", color = Kit.Faint, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Kit.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    cursorBrush = SolidColor(Kit.Accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(tag)
                        .semantics { contentDescription = "Сумма" },
                )
            }
            Text("₽", color = Kit.Muted, fontSize = 26.sp, modifier = Modifier.padding(start = 8.dp))
            Box(
                Modifier
                    .size(Kit.Touch)
                    .accessibleClick(onClear, "Очистить сумму")
                    .testTag(tag + "-clear"),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = Kit.Muted, fontSize = KitType.Big.sp)
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Kit.Accent, RoundedCornerShape(1.dp)))
    }
}

/** Название записи (макет 2.10): одно поле, можно оставить пустым. */
@Composable
internal fun EditNameField(value: String, onValueChange: (String) -> Unit, description: String, tag: String) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = Kit.Text, fontSize = 16.sp),
        cursorBrush = SolidColor(Kit.Accent),
        modifier = Modifier
            .fillMaxWidth()
            .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
            .border(1.dp, Kit.Line, RoundedCornerShape(Kit.RadiusSmall))
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag)
            .semantics { contentDescription = description },
    )
}

/** Кнопка листа правки: основная кобальтовая, красная для удаления и прозрачная для отказа. */
@Composable
internal fun EditButton(
    text: String,
    tag: String,
    modifier: Modifier,
    danger: Boolean = false,
    plain: Boolean = false,
    /** Подпись для озвучивания, если на кнопке теперь коротко, а смысл длиннее (`B-85`). */
    talk: String = text,
    onClick: () -> Unit,
) {
    val background = when {
        danger -> Kit.ErrorBg
        plain -> Color.Transparent
        else -> Kit.Cobalt
    }
    Box(
        modifier
            .heightIn(min = Kit.Touch)
            .background(background, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, talk)
            .padding(horizontal = Kit.Space8, vertical = Kit.Space8)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = when {
                danger -> Kit.Danger
                plain -> Kit.Text
                else -> Kit.OnCobalt
            },
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

