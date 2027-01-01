package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.moneyTyping
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.kitInputBox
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.signOf
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere.ui.categories.categoryColor
import com.wolfpaw.consigliere.ui.categories.categoryGlyph
import com.wolfpaw.consigliere.ui.kit.CategoryIcon
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitActionPair
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.rubText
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
    // Куда приходит перевод: правится вместе с остальными полями записи (`B-762`).
    var transferTo by remember(op.id) { mutableStateOf(op.to) }
    var cashTo by remember(op.id) { mutableStateOf(op.to ?: profile.accounts.firstOrNull { it.kind == Account.Kind.CASH }?.id) }
    var dateInput by remember(op.id) { mutableStateOf(dateText(op.date)) }
    var hint by remember(op.id) { mutableStateOf<String?>(null) }
    var askDelete by remember(op.id) { mutableStateOf(false) }
    var calendarOpen by remember(op.id) { mutableStateOf(false) }

    val accounts = editSourceAccounts(profile, op).let { list ->
        // Снятие бывает только с карты: чужой счёт в списке сломал бы вид записи (B-673).
        if (op.kind == OpKind.CARD_CASH) list.filter { it.kind == Account.Kind.CREDIT_CARD } else list
    }
    val parsedDate = parseDateText(dateInput)
    val shownName = noteText.trim().ifBlank { category.ifBlank { "Запись" } }
    // Сумма записи живёт в валюте её счёта: у долларового счёта это доллары, а не копейки.
    val currency = profile.accounts.firstOrNull { it.id == account }?.currency
        ?: com.wolfpaw.consigliere.core.Currencies.rub.code
    val parsedAmount = operationAmount(amountText, currency)
    // Валюта и сумма перевода живут в выбранных полях, а не в старой записи: подсказки меняются вместе с ними.
    val transferFrom = if (op.kind == OpKind.TRANSFER) profile.accounts.firstOrNull { it.id == account } else null
    val transferToAccount = if (op.kind == OpKind.TRANSFER) profile.accounts.firstOrNull { it.id == transferTo } else null
    val breakdown = if (transferFrom != null && transferToAccount != null &&
        transferToAccount.id != transferFrom.id && parsedAmount != null
    ) {
        com.wolfpaw.consigliere.core.transferBreakdown(
            transferFrom,
            transferToAccount,
            Kop(parsedAmount),
            profile.rates,
            parsedDate ?: op.date,
        )
    } else {
        null
    }

    /** Черновик правки: меняется одна запись по идентификатору, остальные не трогаются. */
    fun draft(p: Profile, sum: Kop, day: Date): Profile = p.copy(
        ops = p.ops.map { current ->
            if (current.id != op.id) {
                current
            } else {
                current.copy(
                    date = day,
                    amount = Kop(if (negative) -sum.v else sum.v),
                    account = account,
                    // Получатель: у снятия наличные, у перевода второй счёт записи.
                    to = when (op.kind) {
                        OpKind.CARD_CASH -> cashTo
                        OpKind.TRANSFER -> transferTo
                        else -> current.to
                    },
                    category = category,
                    categoryId = com.wolfpaw.consigliere.core.model.categoryIdFor(p, category),
                    note = noteText.trim(),
                    // Комиссия есть только у снятия и перевода с карты: у траты или дохода
                    // правка не должна рисовать чужую комиссию снятия (B-673).
                    fee = feeAfterEdit(op.kind, p.accounts.firstOrNull { it.id == account }, sum, day),
                    // Правка это новое решение человека: снимок курса берётся по новому счёту и дате.
                    ratePpm = com.wolfpaw.consigliere.core.rateSnapshot(p.rates, currency, day),
                )
            }
        },
    )

    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    fun submit(next: Profile) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                val outcome = state.editPrepared(profile, next)
                if (outcome is SaveOutcome.Failed) hint = outcome.message else onClose()
            } finally {
                saving = false
            }
        }
    }
    if (saving) {
        ExplainSheet("Сохранение", onClose) {
            EditNote("Проверяем план. Если закрыть форму до окончания расчёта, правка будет отменена.")
        }
        return
    }

    fun save() {
        val sum = operationAmount(amountText, currency)?.let { Kop(it) }
        if (sum == null) {
            hint = "Введите сумму: без неё сохранять нечего"
            return
        }
        val day = parsedDate ?: op.date
        if (op.kind == OpKind.TRANSFER) {
            val problem = transferEditProblem(profile, account, transferTo, sum, day)
            if (problem != null) {
                hint = problem
                return
            }
        }
        submit(draft(profile, sum, day))
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(title = opEditTitle(op.kind), onClose = onClose) {
            EditAmountField(
                value = amountText,
                onValueChange = { text ->
                    amountText = if (operationAmount(text, currency) != null) moneyTyping(text) else text
                    hint = null
                },
                onClear = { amountText = "" },
                tag = "op-edit-amount",
                currency = currency,
            )

            EditLabel("С какого счёта")
            if (accounts.isEmpty()) {
                EditNote("Запись останется в общей сумме: счёт можно не выбирать")
            } else {
                EditAccountChips(accounts, account, "op-edit-account") { picked ->
                    // Цифры не переносятся на счёт в другой валюте молча: поле очищается и человек
                    // вводит сумму заново уже в валюте нового счёта.
                    val nextCurrency = profile.accounts.firstOrNull { it.id == picked }?.currency
                        ?: Currencies.rub.code
                    if (amountNeedsReentry(currency, nextCurrency)) {
                        amountText = ""
                        hint = currencyChangeHint(nextCurrency)
                    }
                    account = picked
                    // Получатель не может стать источником: старый выбор снимается, человек укажет новый.
                    if (op.kind == OpKind.TRANSFER && transferTo == picked) transferTo = null
                }
            }

            // Перевод: на какой счёт приходят деньги. Получатель обязателен и выбирается из всех, кроме источника.
            if (op.kind == OpKind.TRANSFER) {
                EditLabel("На какой счёт")
                val targets = editTransferTargets(profile, account)
                if (targets.isEmpty()) {
                    EditNote("Заведите второй счёт: переводу нужен получатель")
                } else {
                    EditAccountChips(targets, transferTo, "op-edit-transfer-to") { picked ->
                        transferTo = picked
                        hint = null
                    }
                }
            }

            // Снятие: куда пришли наличные. «Без счёта» больше нет, по умолчанию «Наличные».
            if (op.kind == OpKind.CARD_CASH) {
                EditLabel(CASH_RECEIVER_HINT)
                val receivers = profile.accountsInDisplayOrder().filter { it.kind != Account.Kind.CREDIT_CARD }
                if (receivers.isEmpty()) {
                    EditNote("Заведите счёт, куда зачислять наличные")
                } else {
                    EditAccountChips(receivers, cashTo ?: receivers.first().id, "op-edit-cash-to") { picked -> cashTo = picked }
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
                        com.wolfpaw.consigliere.core.fmtPpm(breakdown.ppm) + "\u00A0₽ за единицу.",
                )
                EditNote("Разница курса: " + com.wolfpaw.consigliere.core.fmtMoney(breakdown.difference.v, "RUB") + ".")
            }

            // Перевод между валютами без курса: сохранить нельзя, человек видит, где ввести курс.
            if (op.kind == OpKind.TRANSFER && transferFrom != null && transferToAccount != null &&
                transferToAccount.id != transferFrom.id && parsedAmount != null && breakdown == null
            ) {
                EditNote(TRANSFER_RATE_NOTE)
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
                futureHint = if (op.kind == OpKind.SPEND) futureSpendNotice() else null,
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
                    askDelete = false
                    submit(profile.copy(ops = profile.ops.filterNot { it.id == op.id }))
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
        ?: com.wolfpaw.consigliere.core.Currencies.rub.code
    return com.wolfpaw.consigliere.core.fmtMinor(abs(op.amount.v), currency)
}

/** Счёт сменился на счёт в другой валюте: те же цифры значили бы другую сумму. */
internal fun amountNeedsReentry(fromCurrency: String, toCurrency: String): Boolean =
    Currencies.code(fromCurrency) != Currencies.code(toCurrency)

/** Что сказать, когда счёт сменился на счёт в другой валюте: поле суммы очищено. */
internal fun currencyChangeHint(newCurrency: String): String =
    "Счёт в другой валюте. Введите сумму заново, теперь в " + signOf(newCurrency) + "."

/**
 * Комиссия перевода после правки: у карты-источника комиссия снятия по её условиям,
 * у обычного счёта комиссии нет. Ноль вместо старой комиссии, чтобы правка суммы её не сохраняла.
 */
private fun transferFee(source: Account?, sum: Kop, on: Date): Kop {
    val terms = source?.takeIf { it.kind == Account.Kind.CREDIT_CARD }?.card ?: return Kop(0)
    // Условия комиссии на день записи: смена тарифа позже прошлое не переписывает (B-673).
    return com.wolfpaw.consigliere.core.model.cashWithdrawal(terms, sum, on).fee
}

/** Комиссия после правки: она есть только у снятия и перевода с карты, у остальных видов ноль. */
internal fun feeAfterEdit(kind: OpKind, source: Account?, sum: Kop, on: Date): Kop =
    when (kind) {
        OpKind.CARD_CASH, OpKind.TRANSFER -> transferFee(source, sum, on)
        else -> Kop(0)
    }

/**
 * Счета «С какого счёта» при правке: те же, что при записи. У траты и дохода накопления не
 * предлагаются (жизнь их не трогает), у перевода видны все счета: переводить на копилку и
 * с копилки можно. Счёт самой записи остаётся в списке, чтобы запись не переехала молча.
 */
internal fun editSourceAccounts(profile: Profile, op: Op): List<Account> {
    val ordered = profile.accountsInDisplayOrder()
    val base = if (op.kind == OpKind.TRANSFER) ordered else ordered.filter { !it.savings }
    return (base + ordered.filter { it.id == op.account }).distinctBy { it.id }
}

/**
 * Счета «На какой счёт» при правке перевода: все счета в порядке отображения, кроме выбранного
 * источника. Копилка здесь есть: перевод на неё это обычный перевод.
 */
internal fun editTransferTargets(profile: Profile, source: AccountId): List<Account> =
    profile.accountsInDisplayOrder().filter { it.id != source }

/**
 * Почему перевод после правки нельзя сохранить. null значит можно.
 * Отказы те же, что при записи: получатель обязателен, не совпадает с источником и имеет курс,
 * если валюты счетов разные.
 */
internal fun transferEditProblem(
    profile: Profile,
    source: AccountId,
    target: AccountId?,
    sum: Kop,
    day: Date,
): String? {
    if (target == null) return TRANSFER_TARGET_HINT
    if (target == source) return TRANSFER_SELF_HINT
    val from = profile.accounts.firstOrNull { it.id == source } ?: return null
    val to = profile.accounts.firstOrNull { it.id == target } ?: return TRANSFER_TARGET_HINT
    if (com.wolfpaw.consigliere.core.transferBreakdown(from, to, sum, profile.rates, day) == null) {
        return TRANSFER_NO_RATE_HINT
    }
    return null
}

/**
 * Набор плиток для правки: категория не из набора встаёт первой, иначе она потерялась бы при сохранении.
 * Порядок и вид плиток общие с листом записи.
 */
internal fun categoriesFor(current: String): List<String> =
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
internal fun EditAccountChips(
    accounts: List<Account>,
    selected: AccountId?,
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

/** Один чип выбора счёта: касание 48 dp, вид таблетки. Тот же вид используют листы «Данных». */
@Composable
internal fun EditChip(text: String, on: Boolean, tag: String, description: String = text, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = Kit.Touch)
            .background(if (on) Kit.Cobalt else Kit.Surface, RoundedCornerShape(24.dp))
            .accessibleClick(onClick = onClick, description = description, role = Role.RadioButton, selected = on)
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

/** Сумма крупным полем (макет 2.19): подпись, кегль 34, знак валюты счёта и кнопка «Очистить». */
@Composable
internal fun EditAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    tag: String,
    currency: String = Currencies.rub.code,
) {
    Column(Modifier.fillMaxWidth()) {
        EditLabel("Сумма")
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text("0", color = Kit.Faint, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
                KitTextInput(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(color = Kit.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    numeric = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(tag)
                        .semantics { contentDescription = "Сумма, " + signOf(currency) },
                )
            }
            Text(signOf(currency), color = Kit.Muted, fontSize = 26.sp, modifier = Modifier.padding(start = 8.dp))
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
    KitTextInput(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch).kitInputBox()
            .testTag(tag)
            .semantics { contentDescription = description },
    )
}

/** Кнопка листа правки: основная кобальтовая, вторичная серая, красная для удаления и тихая для отказа. */
@Composable
internal fun EditButton(
    text: String,
    tag: String,
    modifier: Modifier,
    danger: Boolean = false,
    plain: Boolean = false,
    /** Вторая и следующие кнопки листа: серая, чтобы не спорить с главной (`B-405`). */
    secondary: Boolean = false,
    /** Подпись для озвучивания, если на кнопке теперь коротко, а смысл длиннее (`B-85`). */
    talk: String = text,
    onClick: () -> Unit,
) {
    Box(modifier) {
        if (plain) {
            KitQuietButton(text, Modifier.fillMaxWidth().testTag(tag), color = Kit.Text, description = talk, onClick = onClick)
        } else {
            KitButton(
                text,
                Modifier.fillMaxWidth().testTag(tag),
                secondary = secondary,
                danger = danger,
                fullWidth = true,
                description = talk,
                onClick = onClick,
            )
        }
    }
}
