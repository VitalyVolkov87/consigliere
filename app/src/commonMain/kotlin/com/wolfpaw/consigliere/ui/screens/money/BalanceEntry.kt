package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accountMarkColor
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.MonthPart
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.ObservationId
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.reconcile.ReconcileEntry
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.icon
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.fontStepOf

/**
 * Ввод остатков по счетам: общие правила, поля и карточки одного списка «На счетах».
 *
 * Решение владельца 02.12 (`B-254`): вход в ввод остатков один. Лист «Сверить остатки» удалён,
 * блок сумм и строка сверки на главном открывают список счетов, история остатков живёт в нём же.
 *
 * Правила: FIN-RECONCILE, FIN-UNKNOWN-SPEND, FIN-SELF-EXECUTING и docs/input-policy.md.
 * Ввод ничего не требует и ничего не блокирует: пустое поле это «счёт не проверен», объяснять
 * расхождение не нужно, у каждого вопроса уже выбран ответ по умолчанию, кнопка работает всегда.
 *
 * Считает только движок: разницу, поправки по частям и вопросы экран берёт из [AppState.engine],
 * наблюдения пишет через [AppState.applyObservations]. Второго расчёта здесь нет.
 */
// ---------- ввод остатков (2.23) ----------

/** Одна строка ввода: счёт, чем приложение его оценивает и что подставлено в поле. */
internal data class BalanceRow(
    val account: Account,
    /** Оценка приложения: остаток своих денег, а у карты долг. */
    val estimate: Kop,
    /** Что подставлено в поле: последний известный остаток, а если его нет, то оценка. */
    val prefill: Kop,
    /** Остаток своих денег у карты: он живёт рядом с долгом. */
    val ownPrefill: Kop,
    /** «по расчёту 10 000 ₽»: нажатие подставляет число в поле. */
    val estimateText: String,
    /** «сверено 15 ноября» или «не проверен». */
    val checked: String,
    /** Строка под подписью: лимит карты, рублёвый эквивалент счёта в чужой валюте. */
    val extra: String = "",
)

/**
 * Группы ввода по порядку макета: свои деньги, накопления, кредитные карты. Накопления решает галочка
 * счёта, а не вид; у кредитной карты спрашивают долг, поэтому её группа отдельная и главнее галочки.
 */
internal val groupTitles = listOf("СВОИ ДЕНЬГИ", "НАКОПЛЕНИЯ", "КРЕДИТНЫЕ КАРТЫ · ДОЛГ")

internal fun groupOf(acc: Account): String = when {
    acc.kind == Account.Kind.CREDIT_CARD -> "КРЕДИТНЫЕ КАРТЫ · ДОЛГ"
    acc.savings -> "НАКОПЛЕНИЯ"
    else -> "СВОИ ДЕНЬГИ"
}

internal fun balanceRows(
    profile: Profile,
    on: Date,
    estimates: Map<AccountId, com.wolfpaw.consigliere.core.engine.AccountEstimate>,
): List<BalanceRow> = profile.accounts.map { acc ->
    val seen = lastObservation(profile, acc.id, on)
    val card = acc.kind == Account.Kind.CREDIT_CARD
    val est = estimates[acc.id]
    val estimate = est?.let { if (card) it.debt else it.balance }
        ?: if (card) acc.debt else acc.balance
    val prefill = when {
        seen == null -> estimate
        card -> seen.debt
        else -> seen.balance
    }
    val ownEstimate = est?.balance ?: acc.balance
    val limit = est?.limit ?: Kop(0)
    BalanceRow(
        account = acc,
        estimate = estimate,
        prefill = prefill,
        // У карты свои деньги это переплата, а не расчётный остаток: по умолчанию 0.
        ownPrefill = if (card) (seen?.balance ?: Kop(0)) else (seen?.balance ?: ownEstimate),
        estimateText = "по расчёту " + moneyText(estimate.v, acc.currency),
        checked = if (seen == null) "не проверен" else "сверено " + relDay(seen.date, on),
        extra = rowExtra(acc, est, limit),
    )
}

/**
 * Третья строка карточки: у карты лимит, у счёта в чужой валюте рублёвый эквивалент.
 * Рублёвый счёт без лимита лишней строки не получает.
 */
internal fun rowExtra(
    acc: Account,
    est: com.wolfpaw.consigliere.core.engine.AccountEstimate?,
    limit: Kop,
): String {
    val rouble = com.wolfpaw.consigliere.core.Currencies.code(acc.currency) ==
        com.wolfpaw.consigliere.core.Currencies.rub.code
    val limitText = if (acc.kind == Account.Kind.CREDIT_CARD && limit.v > 0L) {
        val free = Kop((limit.v - (est?.debt ?: Kop(0)).v).coerceAtLeast(0L))
        "лимит " + moneyText(limit.v, acc.currency) + " · доступно " + moneyText(free.v, acc.currency)
    } else {
        ""
    }
    // У карты в поле стоит долг, поэтому и эквивалент берётся у долга, а не у своих денег.
    val rub = if (acc.kind == Account.Kind.CREDIT_CARD) est?.rubDebt else est?.rub
    val rateText = if (rouble) "" else when {
        est == null || est.rateMissing || rub == null -> "в валюте без курса"
        else -> "≈ " + rubText(rub) + "\u00A0₽ по курсу"
    }
    return listOf(limitText, rateText).filter { it.isNotBlank() }.joinToString(" · ")
}

/** Последняя сверка счёта не позже дня экрана. */
private fun lastObservation(profile: Profile, id: AccountId, on: Date): Observation? =
    profile.observations
        .filter { it.account == id && it.date <= on }
        .maxWithOrNull(compareBy<Observation> { it.date }.thenBy { it.recordedAt })

internal fun draftOf(rows: List<BalanceRow>): MutableMap<String, String> =
    mutableStateMapOf<String, String>().apply {
        rows.forEach { row ->
            put(amountKey(row.account.id), rubText(row.prefill))
            if (row.account.kind == Account.Kind.CREDIT_CARD) put(ownKey(row.account.id), rubText(row.ownPrefill))
        }
    }

internal fun amountKey(id: AccountId): String = id.v + "/amount"

internal fun ownKey(id: AccountId): String = id.v + "/own"

/**
 * Сумма из поля. Пустое поле это «счёт не проверен», а ноль, введённый руками, подтверждает нулевой
 * остаток (2.24): parseRubText ноль не возвращает, поэтому он разбирается отдельно.
 *
 * Минус впереди означает, что счёт ушёл в минус: такая карта бывает (Банк · карта −70 000 ₽),
 * и без знака разница на карточке выходила вдвое больше, а сохранение записало бы плюс вместо минуса.
 */
internal fun amountOf(text: String): Kop? {
    if (text.isBlank()) return null
    val negative = isNegative(text)
    parseRubText(text)?.let { return if (negative) Kop(-it.v) else it }
    val digits = text.filter { it.isDigit() }
    val zero = if (digits.isNotEmpty() && digits.all { it == '0' }) Kop(0) else null
    return if (negative && zero != null) Kop(-zero.v) else zero
}

/** Знак минуса впереди: подходят оба знака, обычный с клавиатуры и типографский из подсказки. */
internal fun isNegative(text: String): Boolean {
    val s = text.trimStart()
    return s.startsWith("-") || s.startsWith("\u2212")
}

/**
 * Ввод суммы: цифры, пробелы, разделитель копеек и минус только впереди.
 * Запятая и точка остаются как есть: разбор понимает оба вида.
 */
internal fun filterAmount(text: String): String {
    val digits = text.filter { it.isDigit() || it == ' ' || it == ',' || it == '.' }.trimEnd(' ')
    return if (isNegative(text)) "\u2212" + digits else digits
}

/** Что сказать про дату сверки: null значит дату можно записывать. */
internal fun balanceSaveHint(day: Date?, asOf: Date, startDate: Date): String? = when {
    day == null -> "Дата сверки как 21.11.2026"
    day > asOf -> "Дата сверки не позже сегодня"
    day < startDate -> "Дата сверки не раньше точки отсчёта " + dateLabel(startDate)
    else -> null
}

/** Что сказать, когда человек нажал сохранение, не введя ни одного остатка. */
internal const val NOTHING_TO_SAVE: String = "Ни одного остатка не введено: сверять нечего"

/**
 * Остатки, которые человек ввёл: по одному наблюдению на тронутый счёт.
 *
 * Пустое поле значит «счёт не проверен» и наблюдения не даёт, а ноль, введённый руками,
 * подтверждает нулевой остаток. У карты два числа: долг и свои деньги; что не введено,
 * остаётся как в профиле. Считает одна функция на два листа, второго пути записи нет.
 */
internal fun observationsOf(
    rows: List<BalanceRow>,
    touched: Map<String, Boolean>,
    draft: Map<String, String>,
    on: Date,
    newId: () -> ObservationId,
): List<Observation> = rows.mapNotNull { row ->
    if (touched[row.account.id.v] != true) return@mapNotNull null
    val acc = row.account
    val main = amountOf(draft[amountKey(acc.id)].orEmpty())
    val own = amountOf(draft[ownKey(acc.id)].orEmpty())
    if (acc.kind == Account.Kind.CREDIT_CARD) {
        Observation(
            id = newId(),
            account = acc.id,
            date = on,
            balance = own ?: acc.balance,
            debt = main ?: acc.debt,
            recordedAt = on,
        )
    } else {
        val balance = main ?: return@mapNotNull null
        Observation(
            id = newId(),
            account = acc.id,
            date = on,
            balance = balance,
            debt = Kop(0),
            recordedAt = on,
        )
    }
}

@Composable
internal fun BalanceCards(
    rows: List<BalanceRow>,
    draft: Map<String, String>,
    touched: Map<String, Boolean>,
    onEdit: (String, String) -> Unit,
    onTouch: (AccountId) -> Unit,
    /** Сколько уходит со счёта в месяц, если прихода на него нет; null значит приход есть. */
    hintOf: (AccountId) -> Kop? = { null },
    onTransfer: (AccountId) -> Unit = {},
) {
    groupTitles.forEach { title ->
        val group = rows.filter { groupOf(it.account) == title }
        if (group.isNotEmpty()) {
            Text(title, color = Kit.Muted, fontSize = KitType.Caption.sp, fontWeight = FontWeight.Bold)
            group.forEach { row ->
                BalanceCard(
                    row = row,
                    draft = draft,
                    edited = touched[row.account.id.v] == true,
                    onMain = { text ->
                        onEdit(amountKey(row.account.id), text)
                        onTouch(row.account.id)
                    },
                    onOwn = { text ->
                        onEdit(ownKey(row.account.id), text)
                        onTouch(row.account.id)
                    },
                    onMatch = {
                        // «Совпало» это не пустое поле: остаток равен тому, что мы думали, и его надо записать.
                        onEdit(amountKey(row.account.id), rubText(row.prefill))
                        if (row.account.kind == Account.Kind.CREDIT_CARD) {
                            onEdit(ownKey(row.account.id), rubText(row.ownPrefill))
                        }
                        onTouch(row.account.id)
                    },
                    monthlyWithoutIncome = hintOf(row.account.id),
                    onTransfer = { onTransfer(row.account.id) },
                )
            }
        }
    }
}

/** Дата сверки одно поле на два листа: подпись и подсказка те же, что в листе сверки. */
@Composable
internal fun BalanceDateField(value: String, onValueChange: (String) -> Unit) {
    MoneyField(
        value = value,
        onValueChange = onValueChange,
        label = "Дата сверки",
        tag = "reconcile-date",
        hint = "Как 21.11.2026. По умолчанию сегодня",
    )
}

/** «✓ Остатки сверены 15 ноября»: от этой строки видно, что в профиле уже есть факт, а что ещё прогноз. */
@Composable
internal fun LastSeenLine(profile: Profile, on: Date) {
    val last = profile.observations.maxByOrNull { it.date }?.date
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = if (last == null) "Остатки ещё не сверялись" else "Остатки сверены " + relDay(last, on)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KitIconView(if (last == null) KitIcon.INFO else KitIcon.CHECK, if (last == null) Kit.Muted else Kit.Green, 14.dp)
        Text(
            if (last == null) "Остатки ещё не сверялись" else "Остатки сверены " + relDay(last, on),
            // Две строки и многоточие: при 320 dp и шрифте 2,0 строка обрывалась на «Остатки ещё не»
            // без всякого знака (решение 01.12, `B-202`).
            modifier = Modifier.weight(1f),
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Строка счёта: название, оценка с прошлой сверкой, поле суммы и подстановка расчёта. */
@Composable
internal fun BalanceCard(
    row: BalanceRow,
    draft: Map<String, String>,
    edited: Boolean,
    onMain: (String) -> Unit,
    onOwn: (String) -> Unit,
    onMatch: () -> Unit,
    /** Месячные платежи счёта без дохода и переводов: тогда под числом стоит причина и действие. */
    monthlyWithoutIncome: Kop? = null,
    onTransfer: () -> Unit = {},
) {
    val acc = row.account
    val isCard = acc.kind == Account.Kind.CREDIT_CARD
    val stacked = fontStepOf(LocalDensity.current.fontScale).isBig
    val mainTag = "reconcile-amount-" + acc.id.v
    val mainDescription = if (isCard) "Долг по карте " + acc.name else "Фактический остаток счёта " + acc.name
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Bg, RoundedCornerShape(14.dp))
            // Рамка есть всегда (B-33): карточка это один счёт, а не строка таблицы.
            .border(if (edited) 2.dp else 1.dp, if (edited) Kit.Accent else Kit.Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("reconcile-account-" + acc.id.v),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (stacked) {
            NameAndSub(row, edited, onMatch)
            Row(Modifier.fillMaxWidth()) {
                AmountField(
                    value = draft[amountKey(acc.id)].orEmpty(),
                    onValueChange = onMain,
                    description = mainDescription,
                    tag = mainTag,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) { NameAndSub(row, edited, onMatch) }
                AmountField(draft[amountKey(acc.id)].orEmpty(), onMain, mainDescription, mainTag)
            }
        }
        if (isCard) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Свои деньги (переплата)", Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Label.sp)
                AmountField(
                    value = draft[ownKey(acc.id)].orEmpty(),
                    onValueChange = onOwn,
                    description = "Свои деньги на карте, переплата сверх долга " + acc.name,
                    tag = "reconcile-own-" + acc.id.v,
                )
            }
        }
        DiffLine(
            text = draft[amountKey(acc.id)].orEmpty(),
            estimate = row.estimate,
            tag = "reconcile-diff-" + acc.id.v,
        )
        // Слова владельца 05.12 (`B-313`): число остаётся, под ним причина и действие. Счёт с платежами
        // без дохода и без переводов показывает, сколько с него уходит, и предлагает перевод.
        val monthly = monthlyWithoutIncome
        if (monthly != null && monthly.v > 0L) {
            Row(
                Modifier.fillMaxWidth().testTag("reconcile-no-income-" + acc.id.v),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "на счёт не приходит доход или перевод, уходит " + rubText(monthly) + " ₽ в месяц",
                    Modifier.weight(1f),
                    color = Kit.Warn,
                    fontSize = KitType.Small.sp,
                    maxLines = 2,
                )
                KitQuietButton(
                    "Перевод",
                    Modifier.testTag("reconcile-transfer-" + acc.id.v),
                    description = "Настроить перевод на счёт " + acc.name,
                ) { onTransfer() }
            }
        }
    }
}

/**
 * Разница введённого и расчётного видна до сохранения (B-33): человек решает, правда ли его число
 * отличается на эту сумму, а не узнаёт после записи факта. Пустое поле разницы не показывает.
 */
@Composable
private fun DiffLine(text: String, estimate: Kop, tag: String) {
    val diff = balanceDiff(text, estimate) ?: return
    // Ноль не показываем: строка «расхождение 0 ₽» на каждом счёте это шум, а не сообщение.
    if (diff.v == 0L) return
    Row(
        Modifier.fillMaxWidth().testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("расхождение", Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Small.sp)
        Text(signedRub(diff), color = deltaColor(diff), fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
        // Слово рядом с числом объясняет направление: минус значит, что приложение посчитало больше,
        // чем лежит в банке. Без него человек не понимает, в какую сторону расходится (пункт 8).
        Text(
            if (diff.v < 0L) "  посчитано больше" else "  посчитано меньше",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
    }
}

/**
 * Метка счёта в списке (`B-333`): буква банка в кружке цвета, если банк или цвет заданы.
 * Без метки остаётся прежний значок вида: карта, кошелёк, вклад.
 */
@Composable
private fun AccountMark(account: Account) {
    val bank = account.bank.trim()
    val color = accountMarkColor(account.colorIndex)
    if (color == null && bank.isEmpty()) {
        KitIconView(account.kind.icon, Kit.Muted, 18.dp)
        return
    }
    Box(
        Modifier.size(18.dp).clip(CircleShape).background(color ?: Kit.Muted),
        contentAlignment = Alignment.Center,
    ) {
        if (bank.isNotEmpty()) {
            Text(
                bank.take(1).uppercase(),
                color = Kit.OnCobalt,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NameAndSub(row: BalanceRow, edited: Boolean, onFill: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Значок счёта: если задан банк или цвет, буква банка в кружке цвета (`B-333`),
            // иначе прежний значок вида (решение владельца 03.12, `B-285`).
            AccountMark(row.account)
            Text(row.account.name, Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (edited) {
                Text(
                    "новый",
                    color = Kit.Accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Kit.Selected, RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        // Банк второй строкой, только если его нет в названии: «ВТБ · карта» не повторяем (`B-333`).
        if (row.account.bank.isNotBlank() && !row.account.name.contains(row.account.bank, ignoreCase = true)) {
            Text(
                row.account.bank,
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
                maxLines = 1,
                modifier = Modifier.testTag("account-bank-" + row.account.id.v),
            )
        }
        // Нажатие на расчётное число подставляет его в поле: отдельного «Совпало» нет,
        // потому что остаток на счёте почти никогда не равен расчётному (замечание владельца 2.24).
        Text(
            row.estimateText + " · подставить",
            color = Kit.Accent,
            fontSize = KitType.Small.sp,
            maxLines = 2,
            modifier = Modifier
                .accessibleClick(onClick = onFill, description = "Подставить расчётный остаток счёта " + row.account.name),
        )
        Text(row.checked, color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1)
        // Лимит карты и рублёвый эквивалент счёта в чужой валюте жили в листе «На счетах».
        // С его переделкой в карточки ввода (`B-139`) они переехали сюда, чтобы не потерялись.
        if (row.extra.isNotBlank()) {
            Text(row.extra, color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 2)
        }
    }
}

/** Поле суммы. Ввод фильтруется как в остальных полях: цифры, пробелы и запятая с точкой. */
@Composable
private fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    description: String,
    tag: String,
    modifier: Modifier = Modifier.width(
        // Поле растёт вместе с системным шрифтом: при 2,0 в 112 dp сумма не влезает.
        (112f * minOf(1.6f, androidx.compose.ui.platform.LocalDensity.current.fontScale)).dp,
    ),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        KitTextInput(
            value = value,
            onValueChange = { text -> onValueChange(filterAmount(text)) },
            textStyle = TextStyle(
                color = Kit.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
            ),
            numeric = true,
            modifier = modifier
                .testTag(tag)
                .semantics { contentDescription = description },
        )
        Text("₽", color = Kit.Muted, fontSize = KitType.Body.sp)
    }
}

// ---------- результат (2.24, 2.25, 2.27) ----------

/** Что человек сохранил: день и счета, по которым записаны остатки. */
internal data class Reconciled(val date: Date, val accounts: List<AccountId>)

@Composable
internal fun ResultBody(state: AppState, saved: Reconciled, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val result = state.engine?.reconciliation
    val now = state.money()
    val names = profile.accounts.associate { it.id to it.name }
    val entries = result?.entries.orEmpty().filter { it.date == saved.date && it.account in saved.accounts }
    val corrections = result?.correctionByPart.orEmpty()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            namesText(saved.accounts.mapNotNull { names[it] }) + " · " + dateLabel(saved.date),
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
        )
        OkLine("Новые остатки сохранены")
        if (entries.isEmpty()) {
            Text(
                if (result == null || !result.hasObservations) {
                    "Разницу пока посчитать не из чего: сравнивать не с чем. Числа на экране остаются прогнозом."
                } else {
                    "По этим остаткам сверка ничего не нашла: разницы нет или запись ещё не учтена."
                },
                color = Kit.Muted,
                fontSize = KitType.Label.sp,
            )
        } else {
            DeltaWell(entries, names)
        }
        // Недостача становится «Без категории» части: дату и часть показывает движок.
        entries.mapNotNull { e -> corrections[e.partStart]?.let { e.partStart to it } }
            .filter { it.second.v < 0L }
            .distinctBy { it.first }
            .forEach { (start, correction) ->
                UnknownCard(
                    part = partOf(state, start),
                    amount = Kop(-correction.v),
                    date = saved.date,
                )
            }
        result?.questions.orEmpty().filter { it.date == saved.date }.forEach { q -> QuestionCard(q.text, q.suggestedPart) }
        result?.errors.orEmpty().forEach { message -> ErrorLine(message) }
        // Подробности по счетам (2.24): что приложение думало и что в банке.
        entries.forEachIndexed { index, entry -> EntryCard(entry, names[entry.account].orEmpty(), index) }
        UncheckedCard(profile, saved.date)
        TotalCard(now, ownMoneyOf(profile, state.asOf))
        Text(
            "Покупки можно добавить позже. Они уточнят расходы и не будут учтены повторно.",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            // Подпись короткая (`B-85`): заголовок листа «Остатки сверены» говорит, куда ведёт кнопка.
            KitButton("К месяцу", Modifier.testTag("reconcile-done")) { onClose() }
        }
    }
}

@Composable
private fun OkLine(text: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KitIconView(KitIcon.CHECK, Kit.Green, 16.dp)
        Text(text, color = Kit.Green, fontSize = KitType.Label.sp, fontWeight = FontWeight.Medium)
    }
}

/** Разница по каждому счёту и общая разница (2.25). */
@Composable
private fun DeltaWell(entries: List<ReconcileEntry>, names: Map<AccountId, String>) {
    val total = Kop(entries.sumOf { it.delta.v })
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Bg, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("reconcile-deltas"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        entries.forEach { entry ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(names[entry.account].orEmpty(), Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Label.sp, maxLines = 1)
                Text(signedRub(entry.delta), color = deltaColor(entry.delta), fontSize = KitType.Body.sp, fontWeight = FontWeight.Medium)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Общее расхождение", Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
            Text(signedRub(total), color = deltaColor(total), fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Счёт по операциям приложения против банка (2.24). */
@Composable
private fun EntryCard(entry: ReconcileEntry, name: String, index: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("reconcile-entry-$index"),
    ) {
        MoneyRow(
            label = name + " по операциям",
            value = rubText(entry.expected) + "\u00A0₽",
            tag = "reconcile-expected-$index",
        )
        MoneyRow(
            label = "В приложении банка",
            value = rubText(entry.observed) + "\u00A0₽",
            tag = "reconcile-observed-$index",
        )
        MoneyRow(
            label = "Разница",
            value = signedRub(entry.delta),
            tag = "reconcile-delta-$index",
            valueColor = deltaColor(entry.delta),
        )
    }
}

/** «Осталось уточнить»: недостача стала «Без категории» части, ответ по умолчанию уже выбран. */
@Composable
private fun UnknownCard(part: MonthPart?, amount: Kop, date: Date) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("reconcile-unknown"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Осталось уточнить " + rubText(amount) + "\u00A0₽", color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Bold)
        if (part != null) MoneyRow("Часть", partLabel(part), tag = "reconcile-unknown-part")
        Text(
            "По умолчанию: траты на жизнь " + dateLabel(date) + ", на дату новой сверки. Дата оценённая.",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Без категории",
                color = Kit.Accent,
                fontSize = KitType.Label.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(Kit.Selected, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .semantics { contentDescription = "Без категории, ответ по умолчанию" },
            )
            Text("ответ по умолчанию", color = Kit.Muted, fontSize = KitType.Small.sp)
        }
    }
}

/** Подсказка движка: к какой части отнести разницу. Ответ уже выбран, отвечать не нужно. */
@Composable
private fun QuestionCard(text: String, suggestedPart: Date) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitIconView(KitIcon.INFO, Kit.Accent, 16.dp)
            Text(text, Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Label.sp)
        }
        Text(
            "Ответ по умолчанию: часть с " + dateLabel(suggestedPart),
            color = Kit.Accent,
            fontSize = KitType.Small.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ErrorLine(message: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = message },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.WARN, Kit.Warn, 16.dp)
        Text(message, Modifier.weight(1f), color = Kit.Warn, fontSize = KitType.Small.sp)
    }
}

/** Счета, которые ни разу не сверяли (2.24): по ним числа остаются прогнозом. */
@Composable
private fun UncheckedCard(profile: Profile, on: Date) {
    val rest = profile.accounts.filter { lastObservation(profile, it.id, on) == null }
    if (rest.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("reconcile-unchecked"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rest.forEach { acc ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(acc.name, Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Body.sp, maxLines = 1)
                Text("Не проверены", color = Kit.Muted, fontSize = KitType.Label.sp)
            }
        }
    }
}

/** Сколько денег стало и что это значит для суммы на жизнь. */
@Composable
private fun TotalCard(now: com.wolfpaw.consigliere.core.engine.MoneyView?, ownMoney: Kop) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("reconcile-total"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        MoneyRow("Свои деньги", rubText(ownMoney) + "\u00A0₽", tag = "reconcile-own-money")
        if (now != null && now.parts.isNotEmpty()) {
            val part = now.parts[now.partIndex.coerceIn(0, now.parts.lastIndex)]
            MoneyRow(
                label = "Осталось в " + monthIn(now.ym.m),
                value = rubText(now.monthLeft) + "\u00A0₽",
                tag = "reconcile-month-left",
                caption = "можно потратить до " + dateLabel(part.end) + " · выделено " + rubText(now.monthLife) + "\u00A0₽",
            )
        }
        Text(
            "Разница уже в деньгах месяца, поэтому сумма на жизнь пересчитана.",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
    }
}

// ---------- история ввода остатков (B-54) ----------

/** Один ввод остатка: когда, по какому счёту, сколько и можно ли его поправить. */
internal data class BalanceEntry(
    val observation: Observation,
    val accountName: String,
    val currency: String,
    val isCard: Boolean,
    /** Править и удалять можно только последний ввод по счёту: прошлое не пересчитывается. */
    val editable: Boolean,
    /** Главное число: у карты долг, а если долга нет, то переплата. */
    val shown: Kop,
)

internal data class BalanceMonth(val ym: YearMonth, val entries: List<BalanceEntry>)

internal data class BalanceYear(val year: Int, val months: List<BalanceMonth>)

/**
 * История остатков по годам и месяцам, свежие сверху. День записи решает порядок, а внутри одного дня
 * порядок задаёт [Observation.recordedAt]: человек может ввести два остатка одного дня.
 *
 * Функция чистая и живёт без Compose: числа истории проверяются тестом, а не глазами на экране.
 */
internal fun balanceHistory(observations: List<Observation>, accounts: List<Account>): List<BalanceYear> {
    if (observations.isEmpty()) return emptyList()
    val byId = accounts.associateBy { it.id }
    val lastOfAccount = observations.groupBy { it.account }.mapValues { (_, list) ->
        list.maxWith(compareBy<Observation> { it.date }.thenBy { it.recordedAt }).id
    }
    return observations
        .sortedWith(compareByDescending<Observation> { it.date }.thenByDescending { it.recordedAt })
        .groupBy { YearMonth(it.date.y, it.date.m) }
        .entries.sortedByDescending { it.key }
        .map { (ym, list) ->
            BalanceMonth(
                ym = ym,
                entries = list.map { o ->
                    val acc = byId[o.account]
                    BalanceEntry(
                        observation = o,
                        accountName = acc?.name ?: o.account.v,
                        currency = acc?.currency ?: "RUB",
                        isCard = acc?.kind == Account.Kind.CREDIT_CARD,
                        editable = lastOfAccount[o.account] == o.id,
                        shown = if (o.debt.v > 0L) o.debt else o.balance,
                    )
                },
            )
        }
        .groupBy { it.ym.y }
        .entries.sortedByDescending { it.key }
        .map { (year, months) -> BalanceYear(year, months) }
}

/**
 * Что записать в наблюдение, если человек поправил показанное число. У карты главное число это долг,
 * у остальных счетов остаток своих денег. Второе число карты правка не трогает.
 */
internal fun editedObservation(observation: Observation, isCard: Boolean, shown: Kop): Observation =
    if (isCard) observation.copy(debt = shown) else observation.copy(balance = shown)

/** Разница введённого и расчётного: null значит «поле пустое, счёт не проверен». */
internal fun balanceDiff(text: String, estimate: Kop): Kop? {
    val typed = amountOf(text) ?: return null
    return Kop(typed.v - estimate.v)
}

@Composable
internal fun HistoryBody(state: AppState, profile: Profile, onEnter: () -> Unit) {
    val years = remember(profile.observations, profile.accounts) {
        balanceHistory(profile.observations, profile.accounts)
    }
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<Observation?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KitLabel(
            "Каждый ввод это факт: деньги считаются по последнему. Править и удалять можно " +
                "последний ввод по счёту, прошлое не пересчитывается.",
        )
        years.forEach { year ->
            Text(
                year.year.toString() + " год",
                Modifier.fillMaxWidth().testTag("reconcile-history-year-" + year.year),
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.SemiBold,
            )
            year.months.forEach { month ->
                Text(
                    monthTitle(month.ym.m) + " " + month.ym.y,
                    Modifier.fillMaxWidth().testTag("reconcile-history-month-" + month.ym),
                    color = Kit.Muted,
                    fontSize = KitType.Caption.sp,
                    fontWeight = FontWeight.Bold,
                )
                month.entries.forEach { entry ->
                    HistoryRow(
                        entry = entry,
                        editing = editing == entry.observation.id.v,
                        editText = editText,
                        onEditStart = {
                            editing = entry.observation.id.v
                            editText = rubText(entry.shown)
                            hint = null
                        },
                        onEditText = { text -> editText = text },
                        onEditSave = {
                            val fresh = amountOf(editText)
                            if (fresh == null) {
                                hint = "Сумма не разобрана: пишите 12 000 или 12000,50."
                            } else {
                                state.replaceObservation(
                                    editedObservation(entry.observation, entry.isCard, fresh),
                                )
                                editing = null
                            }
                        },
                        onEditCancel = { editing = null },
                        onDelete = { removing = entry.observation },
                    )
                }
            }
        }
        if (hint != null) Text(hint!!, color = Kit.Warn, fontSize = KitType.Label.sp)
        KitButton("Сверить остатки", Modifier.fillMaxWidth().testTag("reconcile-enter"), fullWidth = true) { onEnter() }
    }

    val victim = removing
    if (victim != null) {
        KitConfirm(
            tag = "reconcile-delete-dialog",
            title = "Удалить ввод от " + dateText(victim.date) + "?",
            sub = "Остаток перестанет быть фактом: деньги по этому счёту снова станут расчётом по операциям.",
            confirmTag = "reconcile-delete-confirm",
            cancelTag = "reconcile-delete-cancel",
            onCancel = { removing = null },
            onConfirm = {
                state.removeObservation(victim.id)
                removing = null
            },
        )
    }
}

/** Строка истории: счёт, день, сумма и действия. Действия есть только у последнего ввода по счёту. */
@Composable
private fun HistoryRow(
    entry: BalanceEntry,
    editing: Boolean,
    editText: String,
    onEditStart: () -> Unit,
    onEditText: (String) -> Unit,
    onEditSave: () -> Unit,
    onEditCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val o = entry.observation
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Bg, RoundedCornerShape(12.dp))
            .border(1.dp, Kit.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("reconcile-history-" + o.id.v),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.accountName,
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = KitType.Body.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (!editing) {
                Text(
                    moneyText(entry.shown.v, entry.currency),
                    color = Kit.Text,
                    fontSize = KitType.Body.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Text(
            dateLabel(o.date) + " " + o.date.y + if (entry.isCard) " · долг" else " · остаток",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
        if (editing) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AmountField(
                    value = editText,
                    onValueChange = onEditText,
                    description = "Новая сумма ввода остатка",
                    tag = "reconcile-history-edit-" + o.id.v,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    KitButton("Сохранить", Modifier.testTag("reconcile-history-save-" + o.id.v), fullWidth = true) { onEditSave() }
                }
                Box(Modifier.weight(1f)) {
                    KitButton("Отмена", Modifier.testTag("reconcile-history-cancel-" + o.id.v), fullWidth = true) { onEditCancel() }
                }
            }
        } else if (entry.editable) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Править",
                    Modifier
                        .accessibleClick(onClick = onEditStart, description = "Править остаток " + entry.accountName)
                        .testTag("reconcile-history-edit-button-" + o.id.v),
                    color = Kit.Accent,
                    fontSize = KitType.Label.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Удалить",
                    Modifier
                        .accessibleClick(onClick = onDelete, description = "Удалить остаток " + entry.accountName)
                        .testTag("reconcile-history-delete-button-" + o.id.v),
                    color = Kit.Danger,
                    fontSize = KitType.Label.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("последний ввод", Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Small.sp)
            }
        } else {
            Text("раньше править нельзя", color = Kit.Muted, fontSize = KitType.Small.sp)
        }
    }
}

// ---------- мелочи ----------

/**
 * Свои деньги по последним известным остаткам: наблюдение, а если его нет, то оценка приложения.
 * Свои это счета без галочки накоплений и без кредитной карты: у карты деньги её, а не свободные.
 */
private fun ownMoneyOf(profile: Profile, on: Date): Kop = Kop(
    profile.accounts.filter { it.holdsFreeMoney }.sumOf { acc ->
        // Счёт в чужой валюте входит в рубли только по курсу на дату: суммы разных валют не складываются.
        val own = lastObservation(profile, acc.id, on)?.balance?.v ?: acc.balance.v
        com.wolfpaw.consigliere.core.rateFor(profile.rates, acc.currency, on).rub(own).v
    },
)

/** Часть месяца по её первому дню: в этой части движок держит поправку. */
private fun partOf(state: AppState, start: Date): MonthPart? =
    state.plan.firstNotNullOfOrNull { month -> month.parts.firstOrNull { it.start == start } }

private fun signedRub(k: Kop): String = if (k.v > 0L) "+" + rubText(k) + "\u00A0₽" else rubText(k) + "\u00A0₽"

private fun deltaColor(k: Kop): Color = when {
    k.v < 0L -> Kit.Danger
    k.v > 0L -> Kit.Green
    else -> Kit.Muted
}

/** «Карта и наличные»: перечисление через «и». */
private fun namesText(items: List<String>): String = when (items.size) {
    0 -> ""
    1 -> items.first()
    else -> items.dropLast(1).joinToString(", ") + " и " + items.last()
}
