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
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.fmtMinor
import com.wolfpaw.consigliere.core.fmtPpm
import com.wolfpaw.consigliere.core.minorDigitsOf
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.ObservationId
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.Rate
import com.wolfpaw.consigliere.core.parsePpm
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.signOf
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.icon
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.signedMoneyTyping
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
 * Считает только движок: разницу, поправки по частям и вопросы экран берёт из один снимок FinanceSnapshot,
 * наблюдения пишет через [AppState.applyObservations]. Второго расчёта здесь нет.
 */
// ---------- ввод остатков (2.23) ----------

/** Одна строка ввода: счёт, чем приложение его оценивает и что подставлено в поле. */
internal data class BalanceRow(
    val account: Account,
    /** Оценка приложения: остаток своих денег, а у карты доступный остаток (лимит минус долг). */
    val estimate: Kop,
    /** Что подставлено в поле: последний известный остаток, а если его нет, то оценка. */
    val prefill: Kop,
    /** Лимит карты; у остальных счетов ноль. Доступный остаток считается от него. */
    val limit: Kop,
    /** «по расчёту 10 000 ₽»: нажатие подставляет число в поле. */
    val estimateText: String,
    /** «сверено 15 ноября» или «не проверен». */
    val checked: String,
    /** Строка под подписью: лимит карты, рублёвый эквивалент счёта в чужой валюте. */
    val extra: String = "",
    /**
     * Курс счёта в чужой валюте на дату сверки: «92,5431». Пусто у рублёвого счёта и у счёта без курса.
     * Это подстановка в поле «Курс»; решение владельца 12.12 (`B-463`): курс спрашивается прямо в строке.
     */
    val ratePrefill: String = "",
) {
    /** Счёт в чужой валюте: только у такого есть поле курса. */
    val foreign: Boolean get() = Currencies.code(account.currency) != Currencies.rub.code
}

/**
 * Группы ввода по порядку макета: свои деньги, накопления, кредитные карты. Накопления решает галочка
 * счёта, а не вид; у кредитной карты спрашивают доступный остаток, поэтому её группа отдельная
 * и главнее галочки (слова владельца 10.12).
 */
internal val groupTitles = listOf("СВОИ ДЕНЬГИ", "НАКОПЛЕНИЯ", "КРЕДИТНЫЕ КАРТЫ · ДОСТУПНО")

internal fun groupOf(acc: Account): String = when {
    acc.kind == Account.Kind.CREDIT_CARD -> "КРЕДИТНЫЕ КАРТЫ · ДОСТУПНО"
    acc.savings -> "НАКОПЛЕНИЯ"
    else -> "СВОИ ДЕНЬГИ"
}

internal fun balanceRows(
    profile: Profile,
    on: Date,
    estimates: Map<AccountId, AccountEstimate>,
): List<BalanceRow> = profile.accountsInDisplayOrder().map { acc ->
    val seen = lastObservation(profile, acc.id, on)
    val card = acc.kind == Account.Kind.CREDIT_CARD
    val est = estimates[acc.id]
    val limit = est?.limit ?: acc.limit
    // У карты спрашивают не долг, а доступный остаток: лимит минус долг (слова владельца 10.12).
    // Переплата сверх лимита входит в доступный остаток и даёт значение больше лимита.
    val estimate = if (card) {
        Kop(limit.v - (est?.debt ?: acc.debt).v + (est?.balance ?: acc.balance).v)
    } else {
        est?.balance ?: acc.balance
    }
    val prefill = when {
        est != null || seen == null -> estimate
        card -> Kop(seen.balance.v + limit.v - seen.debt.v)
        else -> seen.balance
    }
    BalanceRow(
        account = acc,
        estimate = estimate,
        prefill = prefill,
        limit = limit,
        estimateText = "по расчёту " + moneyText(estimate.v, acc.currency),
        checked = if (seen == null) "не проверен" else "сверено " + relDay(seen.date, on),
        extra = rowExtra(acc, est, limit),
        // Курс без истории не подставляется: один к одному это не курс, а выдуманное число (`FIN-RATE`).
        ratePrefill = rateFor(profile.rates, acc.currency, on)
            .let { fx -> if (fx.isRub || fx.missing) "" else fmtPpm(fx.ppm) },
    )
}

/**
 * Третья строка карточки: у карты лимит, у счёта в чужой валюте рублёвый эквивалент.
 * Рублёвый счёт без лимита лишней строки не получает.
 */
internal fun rowExtra(
    acc: Account,
    est: AccountEstimate?,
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
            put(amountKey(row.account.id), fmtMinor(row.prefill.v, row.account.currency))
            if (row.foreign) put(rateKey(row.account.id), row.ratePrefill)
        }
    }

internal fun amountKey(id: AccountId): String = id.v + "/amount"

/** Поле курса строки счёта: только у счёта в чужой валюте (решение владельца 12.12, `B-463`). */
internal fun rateKey(id: AccountId): String = id.v + "/rate"

/**
 * Сумма из поля. Пустое поле это «счёт не проверен», а ноль, введённый руками, подтверждает нулевой
 * остаток (2.24): parseRubText ноль не возвращает, поэтому он разбирается отдельно.
 *
 * Минус впереди означает, что счёт ушёл в минус: такая карта бывает (Банк · карта −70 000 ₽),
 * и без знака разница на карточке выходила вдвое больше, а сохранение записало бы плюс вместо минуса.
 */
internal fun amountOf(text: String, currency: String = Currencies.rub.code): Kop? {
    if (text.isBlank()) return null
    if (minorDigitsOf(currency) != 0) return parseRubSumText(text)
    val raw = text.trim()
    val negative = isNegative(raw)
    val body = if (negative) raw.drop(1) else raw
    val digits = body.filterNot { it.isWhitespace() }
    if (digits.any { !it.isDigit() }) return null
    val value = digits.toLongOrNull() ?: return null
    return Kop(if (negative) -value else value)
}

internal fun balanceInput(text: String): String =
    if (parseRubSumText(text) == null) text else filterAmount(text)

internal fun balanceInputProblem(rows: List<BalanceRow>, draft: Map<String, String>): String? {
    for (row in rows) {
        val account = row.account
        val text = draft[amountKey(account.id)].orEmpty()
        if (text.isNotBlank() && amountOf(text, account.currency) == null) {
            val example = if (minorDigitsOf(account.currency) == 0) "1 200" else "1 200,50"
            return "Проверьте остаток на счёте «" + account.name + "». Пример суммы " + example + "."
        }
    }
    return rateProblem(rows, draft)
}

/** Знак минуса впереди: подходят оба знака, обычный с клавиатуры и типографский из подсказки. */
internal fun isNegative(text: String): Boolean {
    val s = text.trimStart()
    return s.startsWith("-") || s.startsWith("\u2212")
}

/**
 * Ввод суммы: цифры, разряды узким пробелом, разделитель копеек и минус только впереди.
 * Разряды пересобираются на каждом вводе, чтобы пробел не пропадал при правке середины числа.
 */
internal fun filterAmount(text: String): String = signedMoneyTyping(text)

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
 * Остатки на дату по всем счетам: одна сверка это один набор, а не строка на счёт.
 *
 * Слова владельца 12.12: на странице сверки видны все счета сразу, и нажатие «Сохранить»
 * подтверждает значения всех счетов, даже если человек поменял только одно. Поэтому наблюдение
 * пишется по каждому счёту: введённое число, а если поле не трогали, то показанное в нём.
 * Ноль, введённый руками, подтверждает нулевой остаток. У карты вводят доступный остаток,
 * и из него собираются долг (лимит минус доступное) и переплата (доступное минус лимит).
 */
internal fun observationsForAll(
    rows: List<BalanceRow>,
    draft: Map<String, String>,
    on: Date,
    newId: () -> ObservationId,
): List<Observation> = rows.map { row ->
    val acc = row.account
    val main = amountOf(draft[amountKey(acc.id)].orEmpty(), acc.currency)
    if (acc.kind == Account.Kind.CREDIT_CARD) {
        val available = main ?: row.prefill
        val debt = Kop((row.limit.v - available.v).coerceAtLeast(0L))
        val own = Kop((available.v - row.limit.v).coerceAtLeast(0L))
        Observation(
            id = newId(),
            account = acc.id,
            date = on,
            balance = own,
            debt = debt,
            recordedAt = on,
            afterPayments = true,
        )
    } else {
        Observation(
            id = newId(),
            account = acc.id,
            date = on,
            balance = main ?: row.prefill,
            debt = Kop(0),
            recordedAt = on,
            afterPayments = true,
        )
    }
}

/**
 * Курсы, которые надо записать в историю вместе с остатками (слова владельца 12.12, `B-463`).
 *
 * Строка валютного счёта спрашивает курс, и нажатие «Сохранить остатки» кладёт его в историю на дату сверки:
 * одна запись на валюту и день, повторная затирает прежнюю. Пишется только то, что человек поменял:
 * подставленный курс без правки историю не трогает, иначе каждая сверка плодила бы записи.
 * Пустое поле курса значит «курса нет»: счёт остаётся в валюте, в деньги не входит (`FIN-RATE`).
 */
internal fun rateChanges(rows: List<BalanceRow>, draft: Map<String, String>, on: Date): List<Rate> = rows
    .filter { it.foreign }
    .mapNotNull { row ->
        val typed = draft[rateKey(row.account.id)].orEmpty().trim()
        if (typed.isEmpty()) return@mapNotNull null
        val ppm = balanceRate(typed) ?: return@mapNotNull null
        // Подставленный курс без правки это не новая запись: ничего не пишем и историю не трогаем.
        if (ppm == parsePpm(row.ratePrefill)) return@mapNotNull null
        Rate(on, Currencies.code(row.account.currency), ppm)
    }.distinctBy { it.currency }

/**
 * Счета этой сверки, у которых нет курса на её дату: их остаток сохранён, но деньгами не стал (`FIN-RATE`).
 * Нужны для честной строки в итоге сверки: человек сохранил число и вправе знать, что оно не в деньгах.
 */
internal fun noRateSaved(profile: Profile, accounts: List<AccountId>, on: Date): List<String> = profile.accounts
    .filter { it.id in accounts && rateFor(profile.rates, it.currency, on).missing }
    .map { it.name }

private fun balanceRate(text: String): Long? {
    val raw = text.trim().removeSuffix("₽").trim()
    if (raw.any { !it.isDigit() && !it.isWhitespace() && it !in ",." }) return null
    return parsePpm(raw)
}

internal fun rateProblem(rows: List<BalanceRow>, draft: Map<String, String>): String? {
    val rates = mutableMapOf<String, Long>()
    for (row in rows) {
        if (!row.foreign) continue
        val typed = draft[rateKey(row.account.id)].orEmpty()
        if (typed.isBlank()) continue
        val ppm = balanceRate(typed)
            ?: return "Курс счёта «" + row.account.name + "» не распознан: нужны рубли за единицу, например 92,5431"
        val code = Currencies.code(row.account.currency)
        val previous = rates.put(code, ppm)
        if (previous != null && previous != ppm) return "Укажите один курс " + code + " для всех счетов на эту дату."
    }
    return null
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
    /** Правка курса валютного счёта: пишется в историю вместе с остатками. */
    onRate: (AccountId, String) -> Unit = { _, _ -> },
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
                    onMatch = {
                        // «Совпало» это не пустое поле: остаток равен тому, что мы думали, и его надо записать.
                        onEdit(amountKey(row.account.id), fmtMinor(row.prefill.v, row.account.currency))
                        onTouch(row.account.id)
                    },
                    monthlyWithoutIncome = hintOf(row.account.id),
                    onTransfer = { onTransfer(row.account.id) },
                    onRate = { text ->
                        onEdit(rateKey(row.account.id), text)
                        onTouch(row.account.id)
                    },
                )
            }
        }
    }
}

/** Дата сверки одно поле на два листа: подпись и подсказка те же, что в листе сверки. */
@Composable
internal fun BalanceDateField(
    value: String,
    onValueChange: (String) -> Unit,
    onCalendar: () -> Unit,
) {
    MoneyField(
        value = value,
        onValueChange = onValueChange,
        label = "Дата сверки",
        tag = "reconcile-date",
        hint = "Как 21.11.2026. По умолчанию сегодня",
        // Календарь живёт внутри поля, как значок в строке даты записи: отдельной кнопки рядом
        // нет (слова владельца 12.12, `B-517`). Поле остаётся текстовым: дату можно набрать.
        trailing = {
            Box(
                Modifier
                    .size(Kit.Touch)
                    .testTag("reconcile-calendar")
                    .accessibleClick(onCalendar, "Открыть календарь"),
                contentAlignment = Alignment.Center,
            ) { KitIconView(KitIcon.CAL, Kit.Accent, 20.dp) }
        },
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

/** Строка счёта: название, оценка с прошлой сверкой, поле суммы, курс и подстановка расчёта. */
@Composable
internal fun BalanceCard(
    row: BalanceRow,
    draft: Map<String, String>,
    edited: Boolean,
    onMain: (String) -> Unit,
    onMatch: () -> Unit,
    /** Месячные платежи счёта без дохода и переводов: тогда под числом стоит причина и действие. */
    monthlyWithoutIncome: Kop? = null,
    onTransfer: () -> Unit = {},
    /** Правка курса валютного счёта: курс уходит в историю вместе с остатками. */
    onRate: (String) -> Unit = {},
) {
    val acc = row.account
    val isCard = acc.kind == Account.Kind.CREDIT_CARD
    val stacked = fontStepOf(LocalDensity.current.fontScale).isBig
    val mainTag = "reconcile-amount-" + acc.id.v
    val mainDescription = if (isCard) "Доступный остаток карты " + acc.name else "Фактический остаток счёта " + acc.name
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
                    currency = acc.currency,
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
                AmountField(
                    draft[amountKey(acc.id)].orEmpty(),
                    onMain,
                    mainDescription,
                    mainTag,
                    acc.currency,
                )
            }
        }
        // Счёт в чужой валюте спрашивает курс прямо в строке (решение владельца 12.12, `B-463`):
        // без курса остаток остаётся в валюте и в деньги не входит, а сверка не выдумывает его.
        if (row.foreign) {
            RateField(
                value = draft[rateKey(acc.id)].orEmpty(),
                onValueChange = onRate,
                currency = acc.currency,
                tag = "reconcile-rate-" + acc.id.v,
                account = acc.name,
            )
        }
        DiffLine(
            text = draft[amountKey(acc.id)].orEmpty(),
            estimate = row.estimate,
            tag = "reconcile-diff-" + acc.id.v,
            currency = acc.currency,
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
private fun DiffLine(text: String, estimate: Kop, tag: String, currency: String = Currencies.rub.code) {
    val diff = balanceDiff(text, estimate, currency) ?: return
    // Ноль не показываем: строка «расхождение 0 ₽» на каждом счёте это шум, а не сообщение.
    if (diff.v == 0L) return
    Row(
        Modifier.fillMaxWidth().testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("расхождение", Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Small.sp)
        Text(
            signedAmount(diff, currency),
            color = deltaColor(diff),
            fontSize = KitType.Body.sp,
            fontWeight = FontWeight.SemiBold,
        )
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
                // Цвет буквы по яркости метки: на светлом фоне белая не читалась (`B-491`).
                color = com.wolfpaw.consigliere.ui.kit.accountMarkTextColor(color ?: Kit.Muted),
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
    /** Валюта счёта: у счёта в чужой валюте рядом стоит его знак, а не рубль. */
    currency: String = Currencies.rub.code,
    modifier: Modifier = Modifier.width(
        // Поле растёт вместе с системным шрифтом: при 2,0 в 112 dp сумма не влезает.
        (112f * minOf(1.6f, androidx.compose.ui.platform.LocalDensity.current.fontScale)).dp,
    ),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        KitTextInput(
            value = value,
            onValueChange = { text -> onValueChange(balanceInput(text)) },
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
        Text(signOf(currency), color = Kit.Muted, fontSize = KitType.Body.sp)
        Box(
            Modifier
                .size(Kit.Touch)
                .accessibleClick({ onValueChange("") }, "Очистить сумму")
                .testTag(tag + "-clear"),
            contentAlignment = Alignment.Center,
        ) {
            Text("×", color = Kit.Muted, fontSize = KitType.Big.sp)
        }
    }
}

/**
 * Поле курса валютного счёта: «Курс, ₽ за 1 $» и число. Пустое поле значит «курса нет».
 * Курс не обязателен: без него остаток остаётся в валюте, а счёт не входит в деньги (`FIN-RATE`).
 */
@Composable
private fun RateField(
    value: String,
    onValueChange: (String) -> Unit,
    currency: String,
    tag: String,
    account: String,
) {
    Column(Modifier.fillMaxWidth().testTag(tag + "/box")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Курс, ₽ за 1 " + signOf(currency),
                Modifier.weight(1f),
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
            )
            KitTextInput(
                value = value,
                onValueChange = { text -> onValueChange(if (balanceRate(text) == null) text else filterRate(text)) },
                textStyle = TextStyle(
                    color = Kit.Text,
                    fontSize = KitType.Body.sp,
                    textAlign = TextAlign.End,
                ),
                numeric = true,
                modifier = Modifier
                    .width(96.dp)
                    .testTag(tag)
                    .semantics { contentDescription = "Курс счёта " + account + ": рублей за одну единицу валюты" },
            )
        }
        if (value.isBlank()) {
            Text(
                "Курса нет: остаток сохранится в валюте и в деньги не войдёт.",
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
            )
        }
    }
}

/** Ввод курса: цифры, пробелы и разделитель. Разбирает курс `parsePpm`, а не экран. */
internal fun filterRate(text: String): String =
    text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }.trim()

// ---------- результат (2.24, 2.25, 2.27) ----------

/** Что человек сохранил: день и счета, по которым записаны остатки. */
internal data class Reconciled(val date: Date, val accounts: List<AccountId>)

@Composable
internal fun ResultBody(state: AppState, saved: Reconciled, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val snapshot = state.financeSnapshot
    val result = reconcileViewOf(snapshot, profile, saved.date, saved.accounts)
    val now = moneyViewOf(snapshot, profile, state.asOf)
    // То же число, что на главном: при текущем месяце итог сверки берёт Spendable, а не лимит по плану.
    fun spendableOn(day: Date): Spendable? =
        com.wolfpaw.consigliere.ui.screens.money.spendableOn(snapshot, profile, day)
    val spendable = remember(snapshot, profile, state.asOf, now?.ym) {
        if (now != null && now.ym == state.asOf.ym) spendableOn(state.asOf) else null
    }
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
                    part = snapshotPartOf(snapshot, start),
                    amount = Kop(-correction.v),
                    date = saved.date,
                )
            }
        result?.questions.orEmpty().filter { it.date == saved.date }.forEach { q -> QuestionCard(q.text, q.suggestedPart) }
        result?.errors.orEmpty().forEach { message -> ErrorLine(message) }
        // Счёт в чужой валюте без курса: остаток записан, но деньгами не стал (`FIN-RATE`, `B-463`).
        // Молчать нельзя: человек сохранил число и ждёт, что оно войдёт в «Свои деньги».
        val noRate = noRateSaved(profile, saved.accounts, saved.date)
        if (noRate.isNotEmpty()) {
            Text(
                "Без курса: " + namesText(noRate) + ". Остаток сохранён в валюте и в деньги не вошёл: " +
                    "курс задаётся в строке счёта или в «Данных».",
                color = Kit.Warn,
                fontSize = KitType.Label.sp,
            )
        }
        // Подробности по счетам (2.24): что приложение думало и что в банке.
        entries.forEachIndexed { index, entry -> EntryCard(entry, names[entry.account].orEmpty(), index) }
        UncheckedCard(profile, saved.date)
        // Одно число на один вопрос: окно сверки показывает то же «Свои деньги», что и главный экран.
        TotalCard(now, now?.ownMoney ?: Kop(0), spendable)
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
        if (part != null) MoneyRow("Период", partLabel(part), tag = "reconcile-unknown-part")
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
            "Ответ по умолчанию: период с " + dateLabel(suggestedPart),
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
    val rest = profile.accountsInDisplayOrder().filter { lastObservation(profile, it.id, on) == null }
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

/** Сколько денег стало и что это значит для суммы на жизнь: те же числа, что на главном. */
@Composable
private fun TotalCard(now: MoneyView?, ownMoney: Kop, spendable: Spendable?) {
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
            val index = now.partIndex.coerceIn(0, now.parts.lastIndex)
            val part = now.parts[index]
            // Месяц ограничен деньгами до конца месяца, период - деньгами до ближайшего прихода.
            val monthLeft = spendable?.monthSafe ?: now.monthLeft
            val canSpend = spendable?.amount ?: now.left(index)
            val until = spendable?.until ?: part.end
            MoneyRow(
                label = "Осталось в " + monthIn(now.ym.m),
                value = rubText(monthLeft) + "\u00A0₽",
                tag = "reconcile-month-left",
                caption = "можно потратить до " + dateLabel(until) + " " + rubText(canSpend) +
                    "\u00A0₽ · выделено " + rubText(now.monthLife) + "\u00A0₽",
            )
        }
        Text(
            "Разница уже в деньгах месяца. Сумма на жизнь остаётся прежней: сверка меняет остаток, а не норму.",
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
    /** Главное число сверки: у карты доступный остаток, у остальных остаток своих денег. */
    val shown: Kop,
    /** Лимит карты: без него не пересчитать доступный остаток при правке. */
    val limit: Kop = Kop(0),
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
                        shown = if (acc?.kind == Account.Kind.CREDIT_CARD) {
                            Kop((acc.limit.v - o.debt.v + o.balance.v))
                        } else {
                            o.balance
                        },
                        limit = acc?.limit ?: Kop(0),
                    )
                },
            )
        }
        .groupBy { it.ym.y }
        .entries.sortedByDescending { it.key }
        .map { (year, months) -> BalanceYear(year, months) }
}

/**
 * Что записать в наблюдение, если человек поправил показанное число.
 *
 * У карты главное число это доступный остаток: из него собираются долг (лимит минус доступное)
 * и переплата (доступное минус лимит). У остальных счетов это остаток своих денег.
 */
internal fun editedObservation(observation: Observation, isCard: Boolean, shown: Kop, limit: Kop = Kop(0)): Observation =
    if (isCard) {
        observation.copy(
            debt = Kop((limit.v - shown.v).coerceAtLeast(0L)),
            balance = Kop((shown.v - limit.v).coerceAtLeast(0L)),
        )
    } else {
        observation.copy(balance = shown)
    }

/** Разница введённого и расчётного: null значит «поле пустое, счёт не проверен». */
internal fun balanceDiff(text: String, estimate: Kop, currency: String = Currencies.rub.code): Kop? {
    val typed = amountOf(text, currency) ?: return null
    return Kop(typed.v - estimate.v)
}

@Composable
internal fun HistoryBody(
    state: AppState,
    profile: Profile,
    onOpenDate: (Date) -> Unit,
    onEnter: () -> Unit,
) {
    val years = remember(profile.observations, profile.accounts) {
        balanceHistory(profile.observations, profile.accounts)
    }
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<Observation?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KitLabel(
            "Каждый ввод это факт. Нажмите на дату, чтобы открыть остатки этого дня и поправить любой счёт.",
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
                            editText = fmtMinor(entry.shown.v, entry.currency)
                            hint = null
                        },
                        onEditText = { text -> editText = text },
                        onEditSave = {
                            val fresh = amountOf(editText, entry.currency)
                            if (fresh == null) {
                                hint = "Сумма не разобрана: пишите 12 000 или 12000,50."
                            } else {
                                val outcome = state.replaceObservation(
                                    editedObservation(entry.observation, entry.isCard, fresh, entry.limit),
                                )
                                if (outcome is SaveOutcome.Failed) {
                                    hint = outcome.message
                                } else {
                                    hint = null
                                    editing = null
                                }
                            }
                        },
                        onEditCancel = { editing = null },
                        onDelete = { removing = entry.observation },
                        onOpen = { onOpenDate(entry.observation.date) },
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
                val outcome = state.removeObservation(victim.id)
                if (outcome is SaveOutcome.Failed) hint = outcome.message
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
    onOpen: () -> Unit,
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
            dateLabel(o.date) + " " + o.date.y + if (entry.isCard) " · доступно" else " · остаток",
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
                    currency = entry.currency,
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
                Text(
                    "Открыть дату",
                    Modifier
                        .accessibleClick(onClick = onOpen, description = "Открыть остатки на " + dateLabel(o.date))
                        .testTag("reconcile-history-open-" + o.id.v),
                    color = Kit.Accent,
                    fontSize = KitType.Label.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Text(
                "Открыть дату",
                Modifier
                    .accessibleClick(onClick = onOpen, description = "Открыть остатки на " + dateLabel(o.date))
                    .testTag("reconcile-history-open-" + o.id.v),
                color = Kit.Accent,
                fontSize = KitType.Label.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// ---------- мелочи ----------

/** Часть месяца по её первому дню: в этой части движок держит поправку. */
private fun snapshotPartOf(snapshot: FinanceSnapshot?, start: Date): MonthPart? {
    if (snapshot == null || snapshot.blocked) return null
    for (month in snapshot.months) {
        for (part in month.parts) {
            if (part.start == start) {
                return MonthPart(
                    start = part.start,
                    end = part.end,
                    allotted = part.allotted,
                    openedBy = when (part.opener) {
                        com.wolfpaw.consigliere.core.finance.FinancePartOpener.SALARY -> PartOpener.SALARY
                        com.wolfpaw.consigliere.core.finance.FinancePartOpener.ADVANCE -> PartOpener.ADVANCE
                        null -> null
                    },
                )
            }
        }
    }
    return null
}

private fun signedRub(k: Kop): String = if (k.v > 0L) "+" + rubText(k) + "\u00A0₽" else rubText(k) + "\u00A0₽"

/** Разница в валюте счёта: у рубля прежний вид, у йены и воны без копеек и со своим знаком. */
private fun signedAmount(k: Kop, currency: String): String {
    if (Currencies.code(currency) == Currencies.rub.code) return signedRub(k)
    val body = fmtMinor(k.v, currency) + "\u00A0" + com.wolfpaw.consigliere.core.signOf(currency)
    return if (k.v > 0L) "+" + body else body
}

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
