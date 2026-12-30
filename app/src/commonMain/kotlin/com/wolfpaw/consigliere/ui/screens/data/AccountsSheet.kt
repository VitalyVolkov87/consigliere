package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.AccountMarkColors
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.cashback.cashbackMonth
import com.wolfpaw.consigliere.core.finance.financeUnboundOf
import com.wolfpaw.consigliere.core.fmtMoney
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.AccountChange
import com.wolfpaw.consigliere.core.model.CardChange
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.withAccountChange
import com.wolfpaw.consigliere.core.model.withCardChange
import com.wolfpaw.consigliere.core.model.Cashback
import com.wolfpaw.consigliere.core.model.CashbackCategory
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.core.model.withAccountAndFact
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.deletionProblem
import com.wolfpaw.consigliere.ui.moveFutureBills
import com.wolfpaw.consigliere.ui.billProblem
import com.wolfpaw.consigliere.ui.canPayBills
import com.wolfpaw.consigliere.ui.canMoveFrom
import com.wolfpaw.consigliere.ui.currencyLocked
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.cashback.CASHBACK_DEBT_HINT
import com.wolfpaw.consigliere.ui.cashback.CASHBACK_HINT
import com.wolfpaw.consigliere.ui.cashback.cashbackMonthText
import com.wolfpaw.consigliere.ui.cashback.cashbackSummary
import com.wolfpaw.consigliere.ui.cashback.parseCashbackDay
import com.wolfpaw.consigliere.ui.categories.defaultCategories
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accountKinds
import com.wolfpaw.consigliere.ui.kit.icon
import com.wolfpaw.consigliere.ui.kit.rateText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.title
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.parseBpText
import com.wolfpaw.consigliere.ui.screens.money.bpText
import com.wolfpaw.consigliere.ui.screens.money.CARD_AVAILABLE_LABEL
import com.wolfpaw.consigliere.ui.screens.money.cardLimitLabel
import com.wolfpaw.consigliere.ui.screens.money.parseRubText
import com.wolfpaw.consigliere.ui.screens.money.parseRubSumText
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseDateText

/**
 * Счета и карты (4.19, 4.20, 3.17): список по видам, правка, добавление, удаление.
 *
 * Правило владельца 24.11: вид счёта это одно (наличные, счёт, вклад, дебетовая карта, кредитная карта,
 * кошелёк, брокерский), а накопления отдельная галочка у любого вида. Счёт с галочкой не входит в сумму
 * на жизнь, платить с него нельзя, к нему нельзя привязать кредит, платёж, цель или разовую трату:
 * с него можно только перевести деньги. Поэтому удаление счёта с привязками запрещено и объяснено словами.
 */
@Composable
fun AccountsSheet(
    state: AppState,
    onClose: () -> Unit,
    openId: String? = null,
    /** Открыть только один вид счетов: так карточка «Кредитные карты» ведёт в свой список. */
    onlyKind: Account.Kind? = null,
) {
    // Открытие с выбранного счёта: строка списка и карточка карты ведут в ту же форму.
    var editing by remember { mutableStateOf<String?>(openId) }
    var adding by remember { mutableStateOf(false) }
    val profile = state.profile ?: return
    // Долг карт берётся из того же снимка, что и главный: в профиле лежит число с прошлой сверки.
    val snapshot = state.financeSnapshot
    val sheetModel = remember(snapshot) { snapshot?.let(::accountsSheetModel) }

    if (editing != null || adding) {
        val current = profile.accounts.firstOrNull { it.id.v == editing }
        if (!adding && current == null) {
            androidx.compose.runtime.LaunchedEffect(editing) { if (openId != null) onClose() else editing = null }
            return
        }
        if (openId == null && current?.kind == Account.Kind.CREDIT_CARD) {
            CardSheet(state, current.id.v) { editing = null }
            return
        }
        AccountForm(
            state = state,
            account = current,
            initialKind = onlyKind ?: Account.Kind.ACCOUNT,
            onClose = { if (openId != null) onClose() else { editing = null; adding = false } },
            onDelete = { acc ->
                val problem = profile.deletionProblem(acc)
                if (problem != null) problem else {
                    val result = state.edit { p -> p.copy(accounts = p.accounts.filterNot { it.id == acc.id }) }
                    if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) result.message else {
                        if (openId != null) onClose() else editing = null
                        null
                    }
                }
            },
        )
        return
    }

    if (onlyKind == Account.Kind.CREDIT_CARD) {
        ExplainSheet("Кредитные карты", onClose) {
            val cards = profile.accountsInDisplayOrder().filter { it.kind == onlyKind }
            KitButton("Добавить карту", Modifier.fillMaxWidth().testTag("accounts-add"), fullWidth = true) { adding = true }
            if (cards.isEmpty()) KitLabel("Добавьте карту, чтобы следить за долгом, лимитом и датой платежа.")
            cards.forEach { card ->
                val minimum = snapshot?.cards?.find { it.id == card.id }?.nextMinimum
                val caption = listOf(card.name, card.bank).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                val numbers = sheetModel?.card(card.id)
                val debt = numbers?.let { amountInCurrency(it.debt, card.currency) } ?: "Нет расчёта"
                val available = numbers?.let { amountInCurrency(it.available, card.currency) }
                val due = minimum?.let { (if (it.bank) "По банку " else "По плану ") +
                    rubText(it.left) + " ₽ до " + dateText(it.date) }
                KitCard(Modifier.testTag("credit-card-" + card.id.v), onClick = { editing = card.id.v },
                    talk = listOfNotNull(caption, "Долг " + debt, available?.let { CARD_AVAILABLE_LABEL + " " + it }, due).joinToString(". ")) {
                    KitTitle(caption)
                    KitRow("Долг", value = debt)
                    if (available != null) KitRow(CARD_AVAILABLE_LABEL, value = available)
                    if (due != null) KitLabel(due)
                }
            }
        }
        return
    }
    ExplainSheet(onlyKind?.title ?: "Счета", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            val accounts = profile.accountsInDisplayOrder()
            if (onlyKind == null && accounts.none { it.kind != Account.Kind.CREDIT_CARD }) {
                KitLabel("Добавьте счёт для своих денег. Кредитные карты находятся в отдельном списке.")
            }
            if (onlyKind != null && accounts.none { it.kind == onlyKind }) {
                KitLabel("нет")
            }
            val kinds = if (onlyKind != null) listOf(onlyKind) else accountKinds.filterNot { it == Account.Kind.CREDIT_CARD }
            kinds.forEach { kind ->
                group(kind, accounts.filter { it.kind == kind }, sheetModel) { editing = it }
            }

            KitButton(
                if (onlyKind == null) "Добавить счёт" else "Добавить карту",
                Modifier.fillMaxWidth().testTag("accounts-add"),
                fullWidth = true,
            ) { adding = true }
            if (onlyKind == null) {
                // Сводка «Без счёта» (решение владельца 29.11, `B-115`): что ещё не привязано и что с этим делать.
                val unbound = financeUnboundOf(profile, state.asOf.ym)
                if (!unbound.empty) {
                    KitCard {
                        KitTitle(UNBOUND_TITLE)
                        KitLabel(unboundCountLine(unbound.count), Modifier.testTag("accounts-unbound"))
                        KitLabel(unboundKindsLine(unbound.parts))
                        KitLabel(unboundHint())
                    }
                }
                KitLabel(
                    "Накопления это галочка счёта, а не вид. Счёт с галочкой не входит в сумму на жизнь: " +
                        "платить с него нельзя, можно только перевести деньги на другой счёт.",
                )
            }
        }
    }
}

/** Проверка сумм формы счёта: ноль это сумма, пустое поле значит «нет». */
internal fun accountAmountsProblem(fields: List<String>): String? =
    if (fields.any { it.isNotBlank() && parseRubSumText(it) == null }) "Проверьте суммы в полях счёта" else null

/**
 * Сумма счёта в его валюте: у рублёвого счёта «₽», у счёта в чужой валюте свой знак и копейки.
 * Раньше список счетов писал валютный остаток с рублём: 1 000 $ выглядели как 1 000 ₽ (`B-463`).
 */
internal fun amountInCurrency(minor: Kop, currency: String): String =
    if (Currencies.code(currency) == Currencies.rub.code) rubText(minor) + "\u00A0₽"
    else fmtMoney(minor.v, currency)

internal fun accountBalanceInput(text: String, currency: String): Kop? {
    if (text.isBlank()) return Kop(0)
    val amount = parseRubSumText(text) ?: return null
    if (com.wolfpaw.consigliere.core.minorDigitsOf(currency) != 0) return amount
    if (text.any { it == ',' || it == '.' }) return null
    return Kop(amount.v / 100L)
}

@Composable
private fun ColumnScope.group(
    kind: Account.Kind,
    list: List<Account>,
    model: AccountsSheetModel?,
    open: (String) -> Unit,
) {
    if (list.isEmpty()) return
    KitCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitIconView(kind.icon, Kit.Muted, 16.dp)
            KitTitle(kind.title)
        }
        list.forEach { acc ->
            // Сумма в валюте счёта: у долларового счёта рядом знак доллара, а не рубля.
            // Долг карты на сегодня берётся из снимка: в профиле лежит число с прошлой сверки
            // (`B-475`). У заблокированного снимка долг назван словами, а не старым числом.
            val money = accountRowMoney(acc, model?.card(acc.id))
            // Ставка видна списком: человек ищет, почему по счёту капают проценты (`B-35`).
            val right = if (acc.rateBp.v > 0) money + " · " + bpText(acc.rateBp) + "%" else money
            KitRow(
                accountLabel(acc),
                value = right,
                onClick = { open(acc.id.v) },
            )
        }
    }
}

/**
 * Название счёта в списке. Кэшбэк виден строкой (`B-55`): иначе человек не находит, где он задан.
 * Нулевой процент с повышенными категориями подписан словами, а не нулём процентов.
 */
private fun accountLabel(acc: Account): String {
    val tail = buildList {
        if (acc.savings) add("накопления")
        acc.cashback?.takeIf { it.on }?.let { add("кэшбэк " + if (it.rateBp.v > 0) rateText(it.rateBp) else "по категориям") }
    }
    return if (tail.isEmpty()) acc.name else acc.name + " · " + tail.joinToString(" · ")
}

/**
 * Форма счёта. Вид выбирается из семи, накопления отдельной галочкой. Для кредитной карты спрашиваются
 * долг, лимит и все условия расчёта: льгота, ставка после льготы, минимальный платёж, дни выписки и платежа
 * (требование владельца 22.11). У остальных видов этих полей нет: в модели у них долг, лимит и условия
 * всегда ноль и null.
 */
@Composable
internal fun AccountForm(
    state: AppState,
    account: Account?,
    /** Новый счёт сразу с галочкой «Накопления»: так его заводит лист «Накопления». */
    initialSavings: Boolean = false,
    /** Вид нового счёта: лист «Кредитные карты» заводит сразу карту. */
    initialKind: Account.Kind = Account.Kind.ACCOUNT,
    onClose: () -> Unit,
    onDelete: (Account) -> String?,
) {
    val isNew = account == null
    val profile = state.profile ?: return
    // Числа карты на сегодня берутся из того же снимка, что у листа карты и главного.
    val cardSnapshot = state.financeSnapshot
    val cardModel = remember(cardSnapshot) { cardSnapshot?.let(::accountsSheetModel) }
    val cardNumbers = if (isNew) null else account?.let { cardModel?.card(it.id) }
    val startKind = account?.kind ?: initialKind
    var name by remember { mutableStateOf(account?.name ?: "") }
    var bank by remember { mutableStateOf(account?.bank ?: "") }
    var colorIndex by remember { mutableStateOf(account?.colorIndex ?: 0) }
    var kind by remember { mutableStateOf(startKind) }
    var savings by remember { mutableStateOf(account?.savings ?: initialSavings) }
    var currency by remember { mutableStateOf(account?.currency ?: Currencies.rub.code) }
    var rateInput by remember(currency) { mutableStateOf("") }
    val needsRate = kind != Account.Kind.CREDIT_CARD && !isRouble(currency) &&
        com.wolfpaw.consigliere.core.rateFor(profile.rates, currency, state.asOf).missing
    var reserve by remember { mutableStateOf(account?.reserve?.takeIf { it.v > 0 }?.let { rubText(it) }.orEmpty()) }
    var balance by remember {
        mutableStateOf(account?.let {
            if (com.wolfpaw.consigliere.core.minorDigitsOf(it.currency) == 0) it.balance.v.toString() else rubText(it.balance)
        } ?: "")
    }
    var openedText by remember { mutableStateOf(dateText(account?.openedOn ?: state.asOf)) }
    var savedRate by remember { mutableStateOf(account?.rateBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var debt by remember { mutableStateOf(account?.debt?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var limit by remember { mutableStateOf(account?.limit?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var grace by remember { mutableStateOf(account?.card?.grace?.toString() ?: "0") }
    // Правило льготы выбирается у каждой карты (`B-495`): месяц покупки первый или дата плюс месяцы.
    var graceMode by remember { mutableStateOf(account?.card?.mode ?: GraceMode.MONTHS) }
    var rate by remember { mutableStateOf(account?.card?.rateBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var minPct by remember { mutableStateOf(account?.card?.minPctBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var minFixed by remember { mutableStateOf(account?.card?.minFixed?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var statementDay by remember { mutableStateOf(account?.card?.statementDay?.toString() ?: "1") }
    var minDay by remember { mutableStateOf(account?.card?.minDay?.toString() ?: "25") }
    var cashRate by remember { mutableStateOf(account?.card?.cashRateBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var cashFeePct by remember { mutableStateOf(account?.card?.cashCommissionBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var cashFeeMin by remember {
        mutableStateOf(account?.card?.cashCommissionMin?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "")
    }
    var cashGrace by remember { mutableStateOf(account?.card?.cashGrace ?: false) }
    // Кэшбэк карты: процент, лимит на месяц, день выплаты и повышенные проценты по категориям (`B-55`).
    var cashbackRate by remember { mutableStateOf(account?.cashback?.rateBp?.let { bpText(it) } ?: "0") }
    var cashbackLimit by remember {
        mutableStateOf(account?.cashback?.limit?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "")
    }
    var cashbackDay by remember { mutableStateOf((account?.cashback?.day ?: 10).toString()) }
    var cashbackCatsOpen by remember { mutableStateOf(false) }
    var cashbackCats by remember {
        mutableStateOf<Map<String, String>>(account?.cashback?.categories?.associate { it.categoryId to bpText(it.bp) } ?: emptyMap())
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var moveTo by remember { mutableStateOf<AccountId?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // История параметров с даты (волна 329, `B-581`).
    var histDate by remember { mutableStateOf("") }
    var histRate by remember { mutableStateOf("") }
    var histLimit by remember { mutableStateOf("") }
    var histSavings by remember { mutableStateOf<Boolean?>(null) }
    var histCashback by remember { mutableStateOf("") }
    var histMsg by remember { mutableStateOf<String?>(null) }
    var histOk by remember { mutableStateOf(false) }
    var cardHistDate by remember { mutableStateOf("") }
    var cardHistGrace by remember { mutableStateOf("") }
    var cardHistMode by remember { mutableStateOf<GraceMode?>(null) }
    var cardHistStmt by remember { mutableStateOf("") }
    var cardHistMinDay by remember { mutableStateOf("") }
    var cardHistMinPct by remember { mutableStateOf("") }
    var cardHistMinFixed by remember { mutableStateOf("") }
    var cardHistFeePct by remember { mutableStateOf("") }
    var cardHistFeeMin by remember { mutableStateOf("") }
    var cardHistMsg by remember { mutableStateOf<String?>(null) }
    var cardHistOk by remember { mutableStateOf(false) }

    /** Повышенные проценты из полей формы: ноль и пустое поле значит «базовый процент». */
    fun categoryRates(): List<CashbackCategory> = cashbackCats.mapNotNull { (id, text) ->
        val bp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(text) ?: return@mapNotNull null
        if (bp.v <= 0) null else CashbackCategory(id, bp)
    }

    /** Черновик условий кэшбэка для подписи под полями: считается то, что видно на экране, а не сохранённое. */
    fun draftCashback(): Cashback = Cashback(
        rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashbackRate) ?: Bp(0),
        categories = categoryRates(),
        limit = parseRubSumText(cashbackLimit) ?: Kop(0),
        day = parseCashbackDay(cashbackDay) ?: 10,
    )

    var section by remember { mutableStateOf(if (initialKind == Account.Kind.CREDIT_CARD && isNew) "forecast" else "") }

    fun build(): Account? {
        val title = name.trim()
        if (needsRate && enteredRate(rateInput) == null) {
            section = "account"
            error = "Введите положительный курс " + currency + " в разделе счёта."
            return null
        }
        if (title.isEmpty()) { error = "Введите название счёта"; return null }
        if (accountAmountsProblem(listOf(balance, debt, limit, minFixed, cashFeeMin, cashbackLimit)) != null) {
            error = "Проверьте суммы в полях счёта"
            return null
        }
        if (savedRate.isNotBlank() && (parseBpText(savedRate)?.v ?: -1) < 0) {
            error = "Проверьте ставку на остаток."
            return null
        }
        if (kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD) {
            if ((cashbackCats.values + cashbackRate).any { it.isNotBlank() && parseBpText(it)?.v !in 0..10000 } ||
                (parseRubSumText(cashbackLimit)?.v ?: 0L) < 0L) {
                error = "Кэшбэк должен быть от 0 до 100%, лимит от нуля."
                return null
            }
        }
        if (kind == Account.Kind.CREDIT_CARD) {
            if ((parseBpText(cashFeePct)?.v ?: 0) > 10000 || (parseRubSumText(cashFeeMin)?.v ?: 0L) < 0L ||
                listOf(debt, limit, minFixed).any { '-' in it || '−' in it } ||
                listOf(minPct, rate, cashRate, cashFeePct).any { it.isNotBlank() && (it.contains('-') || parseBpText(it) == null) } ||
                (parseBpText(minPct)?.v ?: 0) > 10000 || minDay.toIntOrNull() !in 1..31 ||
                statementDay.toIntOrNull() !in 1..31 || (grace.isNotBlank() && grace.toIntOrNull() !in 0..120)) {
                error = "Проверьте условия карты. Дни от 1 до 31, минимум от 0 до 100%, суммы без минуса."
                return null
            }
        }
        val protected = if (kind == Account.Kind.CREDIT_CARD || savings || !isRouble(currency) || reserve.isBlank())
            Kop(0) else parseRubSumText(reserve)
        if (protected == null || protected.v < 0L) {
            error = "Укажите неотрицательный остаток для переводов"
            return null
        }
        val bal = accountBalanceInput(balance, currency)
        if (bal == null) {
            error = "Проверьте остаток. Для " + currency + " нужна сумма без дробной части."
            return null
        }
        val opened = parseDateText(openedText)
        if (opened == null) {
            error = "Дата открытия не распознана. Пишите так: 21.11.2026."
            return null
        }
        val d = parseRubSumText(debt) ?: Kop(0)
        val lim = parseRubSumText(limit) ?: Kop(0)
        val credit = kind == Account.Kind.CREDIT_CARD
        if (!credit && d.v > 0) return null
        val base = account?.card
        val terms = if (credit) {
            CardTerms(
                mode = graceMode,
                grace = grace.trim().toIntOrNull()?.coerceIn(0, 120) ?: 0,
                statementDay = (statementDay.trim().toIntOrNull() ?: 1).coerceIn(1, 31),
                minDay = (minDay.trim().toIntOrNull() ?: 25).coerceIn(1, 31),
                rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(rate) ?: Bp(0),
                minPctBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(minPct) ?: Bp(0),
                minFixed = parseRubSumText(minFixed) ?: Kop(0),
                cashRateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashRate) ?: Bp(0),
                cashCommissionBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashFeePct) ?: Bp(0),
                cashCommissionMin = parseRubSumText(cashFeeMin) ?: Kop(0),
                cashGrace = cashGrace,
                // Эта форма не правит строки банка и смены условий, но и терять их нельзя: без строк
                // график карты станет другим, и долг посчитается не так, как в банке.
                linesAt = base?.linesAt,
                lines = base?.lines ?: emptyList(),
                missFine = base?.missFine ?: Kop(0),
                missFineBp = base?.missFineBp ?: Bp(0),
                penaltyBp = base?.penaltyBp ?: Bp(0),
                onMiss = base?.onMiss ?: "all",
                changes = base?.changes ?: emptyList(),
                statements = base?.statements.orEmpty(),
            )
        } else {
            null
        }
        return Account(
            id = account?.id ?: AccountId(com.wolfpaw.consigliere.core.model.NewIds.next("acc")),
            name = title,
            bank = bank.trim(),
            colorIndex = colorIndex,
            kind = kind,
            balance = bal,
            rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(savedRate) ?: Bp(0),
            savings = !credit && savings,
            reserve = protected,
            debt = if (credit) d else Kop(0),
            limit = if (credit) lim else Kop(0),
            card = terms,
            currency = if (credit) Currencies.rub.code else currency,
            openedOn = opened,
            changes = account?.changes.orEmpty(),
            // Кэшбэк только у карт. Пустой объект в профиле не нужен: он занимает место в файле
            // и превращает «кэшбэка нет» в «кэшбэк с нулём процентов».
            cashback = if (kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD) {
                draftCashback().let {
                    if (it.rateBp.v == 0 && it.categories.isEmpty() && it.limit.v == 0L) null else it
                }
            } else {
                null
            },
        )
    }

    ExplainSheet(if (isNew && initialKind == Account.Kind.CREDIT_CARD) "Новая кредитная карта" else if (isNew) "Новый счёт" else "Счёт", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Field("Название", name, "account-name") { name = it }
            val creditCard = kind == Account.Kind.CREDIT_CARD
            fun toggle(key: String) { section = if (section == key) "" else key }
            if (isNew && !creditCard) AccountKindPicker(kind) { kind = it }
            if (creditCard) {
                // Переплата это свои деньги карты: излишек погашения не сгорает и не становится долгом.
                val existing = if (isNew) null else account
                // Долг и доступный лимит приходят из снимка на дату расчёта, а не считаются здесь.
                if (existing != null && cardNumbers != null) {
                    KitLabel(cardLimitLabel(cardNumbers.available, existing.currency))
                }
                Field(if (isNew) "Долг по карте" else "Записанный долг", debt, "account-debt") { debt = it }
                // Поле хранит то, что записано, а карточка и главный показывают долг по плану на сегодня.
                // Когда числа разные, человек видит оба и не думает, что одно из них ошибка (`B-475`).
                if (existing != null && cardNumbers != null) {
                    val plan = cardNumbers.debt
                    if (plan.v != existing.debt.v) {
                        KitLabel(
                            "На сегодня по плану " + rubText(plan) + "\u00A0₽: покупки и платежи уже учтены.",
                            Modifier.testTag("account-debt-plan"),
                        )
                    }
                }
                if (existing != null && cardNumbers == null) {
                    KitLabel(
                        "Расчёт неполный: долг и доступный лимит карты на сегодня не показаны.",
                        Modifier.testTag("account-card-unknown"),
                    )
                    cardSnapshot?.gaps?.forEach { gap ->
                        KitLabel(if (gap.detail.isNotBlank()) gap.detail else gap.code.name)
                    }
                }
                Field("Лимит карты", limit, "account-limit") { limit = it }
            } else {
                if (!savings && isRouble(currency)) {
                    Field("Оставлять при переводах, ₽", reserve, "account-reserve") { reserve = it }
                    KitLabel("Эту сумму приложение не предложит перевести на другие счета.")
                }
                Field("Остаток, " + currency, balance, "account-balance") { balance = it }
                Field("Ставка на остаток, % годовых", savedRate, "account-rate") { savedRate = it }
            }
            if (creditCard) {
                KitRow("Прогноз минимума", value = if ((parseBpText(minPct)?.v ?: 0) == 0 &&
                    (parseRubSumText(minFixed)?.v ?: 0L) == 0L) "Выкл." else "до " + minDay + " числа",
                    expanded = section == "forecast", onClick = { toggle("forecast") })
                if (section == "forecast") {
                    KitLabel("Укажите условия карты один раз. Приложение само рассчитает минимум. Если обе суммы равны нулю, прогноз отключён.")
                    Field("Доля долга, %", minPct, "card-min-pct") { minPct = it }
                    Field("Не меньше, ₽", minFixed, "card-min-fixed") { minFixed = it }
                    Field("День выписки", statementDay, "card-statement-day") { statementDay = it }
                    Field("День платежа", minDay, "card-min-day") { minDay = it }
                    KitLabel("Минимум считаем на дату выписки. Добавляем проценты, начисленные к этой дате, и вычитаем последующие пополнения. Взнос из целей идёт отдельно.")
                }
                KitRow("Льгота и проценты", expanded = section == "grace", onClick = { toggle("grace") })
                if (section == "grace") {
                Field("Ставка после льготы, % годовых", rate, "card-rate") { rate = it }
                Field("Льгота, месяцев", grace, "card-grace") { grace = it }
                KitLabel("Как считается льгота")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KitChip("От даты покупки", graceMode == GraceMode.MONTHS, tag = "card-grace-date") {
                        graceMode = GraceMode.MONTHS
                    }
                    KitChip("Месяц покупки первый", graceMode == GraceMode.MONTH_FIRST, tag = "card-grace-month") {
                        graceMode = GraceMode.MONTH_FIRST
                    }
                }
                KitLabel("25 декабря и льгота 3 месяца это 25 марта от даты покупки или конец февраля с учётом месяца покупки. Минимум учитывается и во время льготы.")
                }
                KitRow("Снятие наличных", expanded = section == "cash", onClick = { toggle("cash") })
                if (section == "cash") {
                Field("Ставка снятия, % годовых", cashRate, "card-cash-rate") { cashRate = it }
                Field("Комиссия снятия, % от суммы", cashFeePct, "card-cash-fee") { cashFeePct = it }
                Field("Комиссия снятия, минимум", cashFeeMin, "card-cash-fee-min") { cashFeeMin = it }
                CheckToggle("Льгота на снятие", cashGrace, "card-cash-grace") { cashGrace = it }
                KitLabel("Комиссия увеличивает долг. Снятые деньги не входят в доход.")
                }
            }
            KitRow("Сведения о счёте", value = kind.title, expanded = section == "account", onClick = { toggle("account") })
            if (section == "account") {
            Field("Банк", bank, "account-bank") { bank = it }
            AccountColorRow(colorIndex) { colorIndex = it }
            if (!creditCard && !isNew && startKind != Account.Kind.CASH) {
                AccountKindPicker(kind) { kind = it }
            }
            if (!creditCard) {
                CheckToggle("Накопления", savings, "account-savings") { savings = it }
                if (savings) KitLabel("С накопительного счёта можно только переводить деньги.")
                if (account != null && profile.currencyLocked(account)) {
                    KitLabel("Валюта счёта · " + currency)
                    KitLabel("Для другой валюты добавьте отдельный счёт. Так сохранятся суммы и история.")
                } else CurrencyPick(currency, startOpen = account?.currency?.let { !isRouble(it) } ?: false, "account-currency") {
                    currency = it
                }
                if (needsRate) {
                    Field("Рублей за 1 " + currency, rateInput, "account-first-rate") { rateInput = it }
                    KitLabel("Курс на " + dateText(state.asOf) + " сохранится вместе со счётом.")
                }
            } else {
                KitLabel("Кредитная карта в рублях")
            }
            Field("Дата открытия", openedText, "account-opened") { openedText = it }
            if (creditCard) {
                Field("Свои деньги сверх долга", balance, "account-balance") { balance = it }
                KitLabel("Обычно 0. Укажите только переплату, без доступного кредитного лимита.")
                Field("Ставка на остаток, % годовых", savedRate, "account-rate") { savedRate = it }
            }
            }
            if (kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD) {
                KitRow("Кэшбэк", expanded = section == "cashback", onClick = { toggle("cashback") })
            }
            if ((creditCard || kind == Account.Kind.DEBIT_CARD) && section == "cashback") {
                val categories = defaultCategories(profile)
                val names = categories.associate { it.id to it.name }
                Field("Кэшбэк, % с покупок", cashbackRate, "cashback-rate") { cashbackRate = it }
                Field("Лимит кэшбэка в месяц", cashbackLimit, "cashback-limit") { cashbackLimit = it }
                Field("День выплаты", cashbackDay, "cashback-day") { cashbackDay = it }
                KitButton(
                    if (cashbackCatsOpen) "Свернуть" else "Категории",
                    Modifier.fillMaxWidth().testTag("cashback-categories"), secondary = true, fullWidth = true,
                ) { cashbackCatsOpen = !cashbackCatsOpen }
                if (cashbackCatsOpen) {
                    KitLabel("Повышенный процент по категории. Пустое поле или ноль значат базовый процент.")
                    categories.forEach { c ->
                        Field(c.name + ", %", cashbackCats[c.id] ?: "", "cashback-cat-" + c.id) { text ->
                            cashbackCats = if (text.isBlank()) cashbackCats - c.id else cashbackCats + (c.id to text)
                        }
                    }
                }
                // Подпись собирается из того, что видно в полях, а не из сохранённого: человек проверяет свои числа.
                KitLabel(cashbackSummary(draftCashback(), names))
                if (!isNew) {
                    val card = account
                    // Итог текущего месяца: сколько уже начислено и когда деньги придут. Экран только печатает
                    // то, что посчитало ядро, и берёт тот же месяц, что виден на «Деньгах».
                    val past = card?.let { cashbackMonth(profile, it.copy(cashback = draftCashback()), state.asOf.ym) }
                    val day = parseCashbackDay(cashbackDay)
                    if (past != null && day != null) KitLabel(cashbackMonthText(past, day))
                }
                KitLabel(CASHBACK_HINT)
                // Правило кредитной карты (`B-108`): при долге кэшбэк его гасит, деньгами не приходит.
                if (kind == Account.Kind.CREDIT_CARD) KitLabel(CASHBACK_DEBT_HINT)
            }

            if (!isNew) KitRow("История условий", expanded = section == "history", onClick = { toggle("history") })
            if (!isNew && section == "history") {
                val current = account!!
                KitCard(Modifier.fillMaxWidth().testTag("account-history")) {
                    KitTitle("История изменений с даты")
                    KitLabel(
                        "Новое значение действует с указанной даты до следующей записи. Пустое поле значит «не менять». " +
                            "Имя, банк и цвет истории не имеют. Прошлые месяцы не пересчитываются.",
                    )
                    current.changes.sortedBy { it.from }.forEach { ch ->
                        val parts = ArrayList<String>()
                        ch.rateBp?.let { parts += "ставка " + com.wolfpaw.consigliere.ui.screens.money.bpText(it) + "%" }
                        ch.limit?.let { parts += "лимит " + rubText(it) + " ₽" }
                        ch.savings?.let { parts += if (it) "накопления" else "обычный счёт" }
                        ch.currency?.let { parts += "валюта " + it }
                        ch.cashback?.let { parts += "кэшбэк " + com.wolfpaw.consigliere.ui.screens.money.bpText(it.rateBp) + "%" }
                        KitLabel(dateText(ch.from) + ": " + parts.joinToString(", "))
                    }
                    Field("С какой даты", histDate, "account-hist-date") { histDate = it }
                    Field("Новая ставка на остаток, %", histRate, "account-hist-rate") { histRate = it }
                    if (kind == Account.Kind.CREDIT_CARD) {
                        Field("Новый лимит карты, ₽", histLimit, "account-hist-limit") { histLimit = it }
                    }
                    if (kind != Account.Kind.CREDIT_CARD) ChoiceChips(
                        options = listOf<Boolean?>(null, true, false),
                        selected = histSavings,
                        label = { when (it) { null -> "Накопления не менять"; true -> "Накопления"; false -> "Обычный счёт" } },
                        tag = { "account-hist-savings-" + (it?.toString() ?: "keep") },
                        onPick = { histSavings = it },
                    )
                    Field("Новый кэшбэк, % годовых", histCashback, "account-hist-cashback") { histCashback = it }
                    histMsg?.let {
                        KitLabel(it, Modifier.fillMaxWidth().testTag("account-hist-msg"), color = if (histOk) Kit.Green else Kit.Warn)
                    }
                    KitButton("Добавить запись", Modifier.fillMaxWidth().testTag("account-hist-save"), secondary = true, fullWidth = true) {
                        val from = parseDateText(histDate)
                        if (from == null) {
                            histOk = false
                            histMsg = "Дата не распознана. Пишите так: 21.11.2026."
                        } else if (histRate.isBlank() && histLimit.isBlank() && histSavings == null &&
                            histCashback.isBlank()
                        ) {
                            histOk = false
                            histMsg = "Заполните хотя бы одно новое значение."
                        } else {
                            var problem: String? = null
                            val rateBp = if (histRate.isBlank()) null else com.wolfpaw.consigliere.ui.screens.money.parseBpText(histRate).also {
                                if (it == null) problem = "Ставка не разобрана: пишите 12,5."
                            }
                            val limitKop = if (histLimit.isBlank()) null else parseRubText(histLimit).also {
                                if (it == null || it.v <= 0L) problem = "Укажите лимит больше нуля."
                            }
                            val cashBp = if (histCashback.isBlank()) null else com.wolfpaw.consigliere.ui.screens.money.parseBpText(histCashback).also {
                                if (it?.v !in 0..10000) problem = "Кэшбэк от 0 до 100%."
                            }
                            if (problem != null) {
                                histOk = false
                                histMsg = problem
                            } else {
                                val change = AccountChange(
                                    from = from,
                                    rateBp = rateBp,
                                    limit = limitKop,
                                    savings = histSavings,
                                    cashback = cashBp?.let { (current.cashback ?: Cashback()).copy(rateBp = it) },
                                )
                                val outcome = state.edit { p ->
                                    p.copy(accounts = p.accounts.map { if (it.id == current.id) it.withAccountChange(change) else it })
                                }
                                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
                                    histOk = false
                                    histMsg = outcome.message
                                } else {
                                    histDate = ""
                                    histRate = ""
                                    histLimit = ""
                                    histSavings = null
                                    histCashback = ""
                                    histOk = true
                                    histMsg = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
                                }
                            }
                        }
                    }
                }
                if (kind == Account.Kind.CREDIT_CARD && current.card != null) {
                    val cardTerms = current.card!!
                    KitCard(Modifier.fillMaxWidth().testTag("card-history")) {
                        KitTitle("История условий карты с даты")
                        KitLabel("Льгота, её правило, дни выписки и платежа, минимальный платёж, комиссия снятия. Пустое поле не меняется.")
                        cardTerms.changes.sortedBy { it.from }.forEach { ch ->
                            val parts = ArrayList<String>()
                            ch.grace?.let { parts += "льгота $it" }
                            ch.mode?.let { parts += it.name.lowercase() }
                            ch.statementDay?.let { parts += "выписка $it" }
                            ch.minDay?.let { parts += "платёж $it" }
                            ch.minPctBp?.let { parts += "минимум " + com.wolfpaw.consigliere.ui.screens.money.bpText(it) + "%" }
                            ch.minFixed?.let { parts += "минимум " + rubText(it) + " ₽" }
                            ch.cashCommissionBp?.let { parts += "снятие " + com.wolfpaw.consigliere.ui.screens.money.bpText(it) + "%" }
                            ch.cashCommissionMin?.let { parts += "снятие от " + rubText(it) + " ₽" }
                            KitLabel(dateText(ch.from) + ": " + parts.joinToString(", "))
                        }
                        Field("С какой даты", cardHistDate, "card-hist-date") { cardHistDate = it }
                        Field("Льгота, месяцев", cardHistGrace, "card-hist-grace") { cardHistGrace = it }
                        ChoiceChips(
                            options = listOf<GraceMode?>(null, GraceMode.MONTHS, GraceMode.MONTH_FIRST),
                            selected = cardHistMode,
                            label = { when (it) { null -> "Правило льготы не менять"; GraceMode.MONTHS -> "От даты покупки"; else -> "Месяц покупки первый" } },
                            tag = { "card-hist-mode-" + (it?.name?.lowercase() ?: "keep") },
                            onPick = { cardHistMode = it },
                        )
                        Field("День выписки", cardHistStmt, "card-hist-statement") { cardHistStmt = it }
                        Field("День минимального платежа", cardHistMinDay, "card-hist-min-day") { cardHistMinDay = it }
                        Field("Минимальный платёж, % долга", cardHistMinPct, "card-hist-min-pct") { cardHistMinPct = it }
                        Field("Минимальный платёж, твёрдая сумма ₽", cardHistMinFixed, "card-hist-min-fixed") { cardHistMinFixed = it }
                        Field("Комиссия снятия, % суммы", cardHistFeePct, "card-hist-fee") { cardHistFeePct = it }
                        Field("Комиссия снятия, не меньше ₽", cardHistFeeMin, "card-hist-fee-min") { cardHistFeeMin = it }
                        cardHistMsg?.let {
                            KitLabel(it, Modifier.fillMaxWidth().testTag("card-hist-msg"), color = if (cardHistOk) Kit.Green else Kit.Warn)
                        }
                        KitButton("Добавить запись", Modifier.fillMaxWidth().testTag("card-hist-save"), secondary = true, fullWidth = true) {
                            val from = parseDateText(cardHistDate)
                            fun intIn(range: IntRange, text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in range }
                            val any = cardHistGrace.isNotBlank() || cardHistMode != null || cardHistStmt.isNotBlank() ||
                                cardHistMinDay.isNotBlank() || cardHistMinPct.isNotBlank() || cardHistMinFixed.isNotBlank() ||
                                cardHistFeePct.isNotBlank() || cardHistFeeMin.isNotBlank()
                            if (from == null) {
                                cardHistOk = false
                                cardHistMsg = "Дата не распознана. Пишите так: 21.11.2026."
                            } else if (!any) {
                                cardHistOk = false
                                cardHistMsg = "Заполните хотя бы одно новое условие."
                            } else {
                                var problem: String? = null
                                val graceV = if (cardHistGrace.isBlank()) null else intIn(0..120, cardHistGrace).also {
                                    if (it == null) problem = "Льгота от 0 до 120 месяцев."
                                }
                                val stmtV = if (cardHistStmt.isBlank()) null else intIn(1..31, cardHistStmt).also {
                                    if (it == null) problem = "День выписки от 1 до 31."
                                }
                                val minDayV = if (cardHistMinDay.isBlank()) null else intIn(1..31, cardHistMinDay).also {
                                    if (it == null) problem = "День платежа от 1 до 31."
                                }
                                val pctV = if (cardHistMinPct.isBlank()) null else com.wolfpaw.consigliere.ui.screens.money.parseBpText(cardHistMinPct).also {
                                    if (it?.v !in 0..10000) problem = "Минимум от 0 до 100%."
                                }
                                val fixedV = if (cardHistMinFixed.isBlank()) null else parseRubSumText(cardHistMinFixed).also {
                                    if (it == null || it.v < 0L) problem = "Твёрдый минимум не разобран."
                                }
                                val feeV = if (cardHistFeePct.isBlank()) null else com.wolfpaw.consigliere.ui.screens.money.parseBpText(cardHistFeePct).also {
                                    if (it?.v !in 0..10000) problem = "Комиссия от 0 до 100%."
                                }
                                val feeMinV = if (cardHistFeeMin.isBlank()) null else parseRubSumText(cardHistFeeMin).also {
                                    if (it == null || it.v < 0L) problem = "Минимум комиссии не разобран."
                                }
                                if (problem != null) {
                                    cardHistOk = false
                                    cardHistMsg = problem
                                } else {
                                    val change = CardChange(
                                        from = from, grace = graceV, mode = cardHistMode,
                                        statementDay = stmtV, minDay = minDayV,
                                        minPctBp = pctV, minFixed = fixedV,
                                        cashCommissionBp = feeV, cashCommissionMin = feeMinV,
                                    )
                                    val outcome = state.edit { p ->
                                        p.copy(accounts = p.accounts.map { a ->
                                            if (a.id == current.id && a.card != null) a.copy(card = a.card!!.withCardChange(change)) else a
                                        })
                                    }
                                    if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
                                        cardHistOk = false
                                        cardHistMsg = outcome.message
                                    } else {
                                        cardHistDate = ""
                                        cardHistGrace = ""
                                        cardHistMode = null
                                        cardHistStmt = ""
                                        cardHistMinDay = ""
                                        cardHistMinPct = ""
                                        cardHistMinFixed = ""
                                        cardHistFeePct = ""
                                        cardHistFeeMin = ""
                                        cardHistOk = true
                                        cardHistMsg = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
                                    }
                                }
                            }
                        }
                    }
                }
            }
            error?.let {
                Text(it, Modifier.fillMaxWidth().testTag("account-error"), color = Kit.Danger, fontSize = KitType.Label.sp, lineHeight = 18.sp)
            }

            if (!isNew && section == "account") {
                // Сверка открывается из карточки этого счёта, а не только с главного.
                KitButton(
                    "Сверить остаток",
                    Modifier.fillMaxWidth().testTag("account-reconcile"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    onClose()
                    // Сверка живёт списком «На счетах» на главном: кнопка ведёт туда, а не в пустоту.
                    state.reconcileOpen = true
                    state.tab = com.wolfpaw.consigliere.ui.Tab.MONEY
                }
            }
            KitButton(if (isNew) "Добавить" else "Сохранить", Modifier.fillMaxWidth().testTag("account-save"), fullWidth = true) {
                val cardKind = kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD
                if (cardKind && parseCashbackDay(cashbackDay) == null) {
                    error = "День выплаты кэшбэка это число от 1 до 31, а не «" + cashbackDay.trim() + "»"
                } else {
                    error = null
                    val acc = build()
                    if (acc == null) {
                        if (error == null) error = "Проверьте сумму долга и вид счёта"
                    } else {
                        // Правка остатка это факт: она становится наблюдением на сегодня, иначе
                        // «Свои деньги» её не увидят (решение владельца 11.12, `B-440`).
                        val outcome = state.edit { p ->
                            val rated = if (!needsRate) p else {
                                val ppm = requireNotNull(enteredRate(rateInput))
                                p.copy(rates = p.rates + com.wolfpaw.consigliere.core.model.Rate(state.asOf, currency, ppm))
                            }
                            rated.withAccountAndFact(acc, state.asOf) { state.newObservationId() }
                        }
                        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else onClose()
                    }
                }
            }
            if (account != null && section == "account") {
                val reason = profile.deletionProblem(account)
                val future = profile.bills.filter { it.canMoveFrom(account.id, state.asOf) }
                val options = profile.accounts.filter { target ->
                    target.id != account.id && target.canPayBills() && future.all { target.billProblem(it, state.asOf) == null }
                }
                if (reason != null) {
                    KitLabel(reason, Modifier.testTag("account-delete-reason"))
                    if (future.isNotEmpty() && options.isNotEmpty()) {
                        KitLabel("Перенести будущие платежи")
                        KitLabel(future.joinToString(", ") { it.name } + ". Действующие расписания и история останутся на этом счёте.")
                        KitChipFlow {
                            options.forEach { target ->
                                KitChip(target.name, moveTo == target.id, tag = "account-move-" + target.id.v) {
                                    moveTo = target.id
                                    error = null
                                }
                            }
                        }
                        val target = options.firstOrNull { it.id == moveTo }
                        if (target != null) KitButton("Перенести платежи", secondary = true, fullWidth = true) {
                            val result = state.edit { it.moveFutureBills(account.id, target.id, state.asOf) }
                            error = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                            if (error == null) {
                                moveTo = null
                                state.showNotice("Будущие платежи перенесены на счёт «" + target.name + "».")
                            }
                        }
                    }
                } else {
                    KitButton("Удалить счёт", Modifier.fillMaxWidth().testTag("account-delete"), danger = true, fullWidth = true) {
                        confirmDelete = true
                    }
                }
            }
        }
    }
    if (confirmDelete && account != null) KitConfirm(
        tag = "account-remove", title = "Удалить счёт?",
        sub = "Счёт «" + account.name + "» исчезнет из профиля.",
        confirmTag = "account-delete-confirm", cancelTag = "account-delete-cancel",
        onCancel = { confirmDelete = false },
        onConfirm = { confirmDelete = false; error = onDelete(account) },
    )
}

/** Отметка с подписью: обычная галочка, а не чип вида. Нажал и видно, что выбрано. */
@Composable
private fun CheckToggle(label: String, checked: Boolean, tag: String, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
            .accessibleClick(
                onClick = { onCheckedChange(!checked) },
                description = if (checked) "$label, отмечено" else "$label, не отмечено",
                role = androidx.compose.ui.semantics.Role.Checkbox,
            )
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .size(22.dp)
                .background(if (checked) Kit.Accent else Kit.Surface, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) KitIconView(KitIcon.CHECK, Kit.Bg, 15.dp, stroke = 2.2f)
        }
        Text(label, color = if (checked) Kit.Text else Kit.Muted, fontSize = KitType.Emphasis.sp)
    }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = label },
        )
    }
}

/**
 * Валюта счёта: строка с выбранным кодом и список справочника по нажатию. Для рубля список свёрнут:
 * это обычный случай, и выбирать в нём нечего. Счёт в чужой валюте открывается с развёрнутым списком,
 * чтобы выбранная валюта была видна сразу.
 */
@Composable
private fun CurrencyPick(current: String, startOpen: Boolean, tag: String, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(startOpen) }
    val shown = Currencies.of(current)
    Text("Валюта счёта", color = Kit.Muted, fontSize = KitType.Label.sp)
    KitRow(
        shown.code + " · " + shown.name + " · " + shown.sign,
        expanded = expanded,
        modifier = Modifier.testTag(tag),
        onClick = { expanded = !expanded },
    )
    if (expanded) {
        Currencies.all.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    KindChip(
                        c.code + " " + c.sign,
                        c.code == Currencies.code(current),
                        tag + "-" + c.code.lowercase(),
                        Modifier.weight(1f),
                    ) {
                        expanded = false
                        onPick(c.code)
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Счёт в рублях: пересчёт не нужен, суммы уже в копейках. */
private fun isRouble(currency: String): Boolean = Currencies.code(currency) == Currencies.rub.code

@Composable
private fun AccountKindPicker(kind: Account.Kind, select: (Account.Kind) -> Unit) {
    KitLabel("Вид счёта")
    accountKinds.filterNot { it == Account.Kind.CREDIT_CARD || it == Account.Kind.CASH }.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            row.forEach { k ->
                KindChip(k.title, kind == k, "account-kind-" + k.name.lowercase(), Modifier.weight(1f)) { select(k) }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun KindChip(
    text: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    KitChip(
        text = text,
        selected = selected,
        modifier = modifier,
        tag = tag,
        talk = "Вид счёта $text",
        onClick = onClick,
    )
}

/**
 * Цвет метки счёта: восемь кружков и «нет» (`B-333`).
 *
 * В профиле хранится номер цвета, а сам цвет берётся из палитры: в тёмной и светлой теме
 * метка остаётся читаемой. Номер 0 значит «метки нет».
 */
@Composable
private fun AccountColorRow(selected: Int, onPick: (Int) -> Unit) {
    Text("Цвет метки", color = Kit.Muted, fontSize = KitType.Label.sp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "нет",
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onPick(0) }
                .background(if (selected == 0) Kit.Selected else Kit.Surface)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("account-color-0")
                .semantics { contentDescription = if (selected == 0) "Без цвета, выбрано" else "Без цвета" },
            color = if (selected == 0) Kit.Accent else Kit.Muted,
            fontSize = KitType.Label.sp,
        )
        AccountMarkColors.forEachIndexed { index, color ->
            val number = index + 1
            // Кружок цвета остаётся 28 dp, область нажатия 48 dp (`B-491`): палец не целится в точку.
            Box(
                Modifier
                    .size(48.dp)
                    .clickable { onPick(number) }
                    .testTag("account-color-" + number)
                    .semantics {
                        contentDescription = "Цвет " + number + if (selected == number) ", выбран" else ""
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(color),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected == number) {
                        Text("✓", color = Kit.OnCobalt, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
