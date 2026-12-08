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
import com.wolfpaw.consigliere.core.engine.unboundOf
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.Cashback
import com.wolfpaw.consigliere.core.model.CashbackCategory
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.ui.AppState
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
import com.wolfpaw.consigliere.ui.screens.money.bpText
import com.wolfpaw.consigliere.ui.screens.money.cardAvailableLabel
import com.wolfpaw.consigliere.ui.screens.money.cardOwnLabel
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Счета и карты (4.19, 4.20, 3.17): список по видам, правка, добавление, удаление.
 *
 * Правило владельца 24.11: вид счёта это одно (наличные, счёт, вклад, дебетовая карта, кредитная карта,
 * кошелёк, брокерский), а накопления отдельная галочка у любого вида. Счёт с галочкой не входит в сумму
 * на жизнь, платить с него нельзя, к нему нельзя привязать кредит, платёж, цель или разовую трату:
 * с него можно только перевести деньги. Поэтому удаление счёта с привязками запрещено и объяснено словами.
 */
@Composable
fun AccountsSheet(state: AppState, onClose: () -> Unit, openId: String? = null) {
    // Открытие с выбранного счёта: строка списка и карточка карты ведут в ту же форму.
    var editing by remember { mutableStateOf<String?>(openId) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Отказ удаления показывается прямо в форме: список в этот момент закрыт.
    var reuseProblem by remember { mutableStateOf<String?>(null) }
    val profile = state.profile ?: return

    if (editing != null || adding) {
        val current = profile.accounts.firstOrNull { it.id.v == editing }
        AccountForm(
            state = state,
            account = current,
            initialError = if (adding) reuseProblem else null,
            onClose = { editing = null; adding = false; reuseProblem = null },
            onDelete = { acc ->
                val problem = usageOf(profile, acc.id)
                if (problem != null) {
                    message = problem
                    editing = null
                    adding = true
                    reuseProblem = problem
                } else {
                    state.edit { p -> p.copy(accounts = p.accounts.filterNot { it.id == acc.id }) }
                    editing = null
                }
            },
        )
        return
    }

    ExplainSheet("Счета", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.accounts.isEmpty()) {
                KitLabel("Ни одного счёта: деньги считаются общей суммой, заводить счёт необязательно.")
            }
            accountKinds.forEach { kind ->
                group(kind, profile.accounts.filter { it.kind == kind }) { editing = it }
            }

            message?.let {
                Text(it, Modifier.fillMaxWidth().testTag("accounts-message"), color = Kit.Danger, fontSize = KitType.Label.sp, lineHeight = 18.sp)
            }
            KitButton("Добавить счёт", Modifier.fillMaxWidth().testTag("accounts-add"), fullWidth = true) { adding = true }
            // Сводка «Без счёта» (решение владельца 29.11, `B-115`): что ещё не привязано и что с этим делать.
            val unbound = unboundOf(profile)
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

@Composable
private fun ColumnScope.group(kind: Account.Kind, list: List<Account>, open: (String) -> Unit) {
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
            val money = if (acc.kind == Account.Kind.CREDIT_CARD) {
                "${rubText(acc.balance)}\u00A0₽ · долг ${rubText(acc.debt)}\u00A0₽"
            } else {
                "${rubText(acc.balance)}\u00A0₽"
            }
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
 * Чем счёт занят: привязки, которые нельзя терять при удалении. */private fun usageOf(profile: com.wolfpaw.consigliere.core.model.Profile, id: AccountId): String? {
    val jobs = profile.jobs.count { it.account == id }
    val incomes = profile.incomes.count { it.account == id }
    val pensions = profile.pensions.count { it.account == id }
    val loans = profile.loans.count { it.account == id }
    val bills = profile.bills.count { it.account == id }
    val goals = profile.goals.count { it.account == id }
    val ops = profile.ops.count { it.account == id }
    val oneOffs = profile.oneOffs.count { it.account == id || it.card == id || it.to == id }
    val obs = profile.observations.count { it.account == id }
    val deduction = if (profile.deduction.account == id) 1 else 0
    val parts = buildList {
        if (jobs > 0) add("работ: $jobs")
        if (incomes > 0) add("доходов: $incomes")
        if (pensions > 0) add("пенсий: $pensions")
        if (loans > 0) add("кредитов: $loans")
        if (bills > 0) add("платежей: $bills")
        if (goals > 0) add("целей: $goals")
        if (ops > 0) add("записей: $ops")
        if (oneOffs > 0) add("разовых операций: $oneOffs")
        if (deduction > 0) add("возврата вычета: $deduction")
        if (obs > 0) add("сверок: $obs")
    }
    if (parts.isEmpty()) return null
    return "Счёт нельзя удалить: к нему привязано " + parts.joinToString(", ") + ". Сначала переназначьте их."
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
    initialError: String? = null,
    /** Новый счёт сразу с галочкой «Накопления»: так его заводит лист «Накопления». */
    initialSavings: Boolean = false,
    onClose: () -> Unit,
    onDelete: (Account) -> Unit,
) {
    val isNew = account == null
    val profile = state.profile ?: return
    val startKind = account?.kind ?: Account.Kind.ACCOUNT
    var name by remember { mutableStateOf(account?.name ?: "") }
    var bank by remember { mutableStateOf(account?.bank ?: "") }
    var colorIndex by remember { mutableStateOf(account?.colorIndex ?: 0) }
    var kind by remember { mutableStateOf(startKind) }
    var savings by remember { mutableStateOf(account?.savings ?: initialSavings) }
    var currency by remember { mutableStateOf(account?.currency ?: Currencies.rub.code) }
    var balance by remember { mutableStateOf(account?.balance?.let { rubText(it) } ?: "") }
    var savedRate by remember { mutableStateOf(account?.rateBp?.let { com.wolfpaw.consigliere.ui.screens.money.bpText(it) } ?: "0") }
    var debt by remember { mutableStateOf(account?.debt?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var limit by remember { mutableStateOf(account?.limit?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var grace by remember { mutableStateOf(account?.card?.grace?.toString() ?: "0") }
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
    var error by remember { mutableStateOf(initialError) }

    /** Повышенные проценты из полей формы: ноль и пустое поле значит «базовый процент». */
    fun categoryRates(): List<CashbackCategory> = cashbackCats.mapNotNull { (id, text) ->
        val bp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(text) ?: return@mapNotNull null
        if (bp.v <= 0) null else CashbackCategory(id, bp)
    }

    /** Черновик условий кэшбэка для подписи под полями: считается то, что видно на экране, а не сохранённое. */
    fun draftCashback(): Cashback = Cashback(
        rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashbackRate) ?: Bp(0),
        categories = categoryRates(),
        limit = parseRubText(cashbackLimit) ?: Kop(0),
        day = parseCashbackDay(cashbackDay) ?: 10,
    )

    fun build(): Account? {
        val title = name.trim()
        if (title.isEmpty()) return null
        val bal = parseRubText(balance) ?: Kop(0)
        val d = parseRubText(debt) ?: Kop(0)
        val lim = parseRubText(limit) ?: Kop(0)
        val credit = kind == Account.Kind.CREDIT_CARD
        if (!credit && d.v > 0) return null
        val base = account?.card
        val terms = if (credit) {
            CardTerms(
                mode = base?.mode ?: GraceMode.MONTHS,
                grace = grace.trim().toIntOrNull()?.coerceIn(0, 120) ?: 0,
                statementDay = (statementDay.trim().toIntOrNull() ?: 1).coerceIn(1, 31),
                minDay = (minDay.trim().toIntOrNull() ?: 25).coerceIn(1, 31),
                rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(rate) ?: Bp(0),
                minPctBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(minPct) ?: Bp(0),
                minFixed = parseRubText(minFixed) ?: Kop(0),
                cashRateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashRate) ?: Bp(0),
                cashCommissionBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(cashFeePct) ?: Bp(0),
                cashCommissionMin = parseRubText(cashFeeMin) ?: Kop(0),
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
            )
        } else {
            null
        }
        return Account(
            id = account?.id ?: AccountId("acc-" + title.lowercase().replace(' ', '-') + "-" + (0..999).random()),
            name = title,
            bank = bank.trim(),
            colorIndex = colorIndex,
            kind = kind,
            balance = bal,
            rateBp = com.wolfpaw.consigliere.ui.screens.money.parseBpText(savedRate) ?: Bp(0),
            savings = savings,
            debt = if (credit) d else Kop(0),
            limit = if (credit) lim else Kop(0),
            card = terms,
            currency = currency,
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

    ExplainSheet(if (isNew) "Новый счёт" else "Счёт", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Field("Название", name, "account-name") { name = it }
            Field("Банк", bank, "account-bank") { bank = it }
            AccountColorRow(colorIndex) { colorIndex = it }
            KitLabel("Банк и цвет нужны только списку счетов: буква банка в кружке цвета. На расчёт не влияет.")

            Text("Вид счёта", color = Kit.Muted, fontSize = KitType.Label.sp)
            accountKinds.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        KindChip(k.title, kind == k, "account-kind-" + k.name.lowercase(), Modifier.weight(1f)) { kind = k }
                    }
                    repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (kind == Account.Kind.DEPOSIT) {
                KitLabel("Срок вклада в модели не задаётся: ставка действует, пока вы её не измените.")
            }

            CheckToggle("Накопления", savings, "account-savings") { savings = it }
            if (savings) {
                KitLabel("Счёт защищён: жизнь его не трогает, платить с него нельзя, только переводить.")
            }

            // Для рубля список валют свёрнут: это обычный случай. Счёт в чужой валюте открывается развёрнутым.
            CurrencyPick(currency, startOpen = account?.currency?.let { !isRouble(it) } ?: false, "account-currency") {
                currency = it
            }
            KitLabel("Суммы счёта в валюте счёта: остаток, долг и лимит.")

            // У карты остаток это переплата сверх долга, а не свободный лимит. Свободный лимит
            // показан ниже строкой «доступно»: это разные числа, и путать их нельзя.
            Field(
                if (kind == Account.Kind.CREDIT_CARD) "Свои деньги (переплата)" else "Остаток своих денег",
                balance,
                "account-balance",
            ) { balance = it }
            if (kind == Account.Kind.CREDIT_CARD) {
                KitLabel(
                    "Обычно здесь 0. Это только сумма сверх долга, а не остаток до лимита. " +
                        "Доступно до лимита считается как лимит минус долг.",
                )
            }
            Field("Ставка на остаток, % годовых", savedRate, "account-rate") { savedRate = it }
            KitLabel(
                "Проценты приходят доходом последнего дня месяца: остаток × ставка × дни месяца / дни года. " +
                    "Движения по плану остаток не меняют, сверка остатка меняет его с первого числа следующего месяца. " +
                    "Ноль значит без процентов.",
            )

            if (kind == Account.Kind.CREDIT_CARD) {
                // Переплата это свои деньги карты: излишек погашения не сгорает и не становится долгом.
                val onCard = (if (isNew) null else account)?.let { card ->
                    state.engine?.cardMoneyOn(card, state.asOf)?.let { card to it }
                }
                if (onCard != null) {
                    val (card, money) = onCard
                    cardOwnLabel(money, card.currency)?.let { KitLabel(it) }
                    KitLabel(cardAvailableLabel(money, card.currency))
                }
                Field("Долг по карте", debt, "account-debt") { debt = it }
                Field("Лимит карты", limit, "account-limit") { limit = it }
                KitTitle("Условия карты")
                Field("Ставка после льготы, % годовых", rate, "card-rate") { rate = it }
                Field("Льгота, месяцев", grace, "card-grace") { grace = it }
                Field("Минимум, % от долга", minPct, "card-min-pct") { minPct = it }
                Field("Минимум, сумма", minFixed, "card-min-fixed") { minFixed = it }
                Field("День выписки", statementDay, "card-statement-day") { statementDay = it }
                Field("День платежа", minDay, "card-min-day") { minDay = it }
                KitLabel("Проценты считаются по дням от долга. Пока идёт льгота, процентов нет.")
                KitTitle("Условия снятия")
                Field("Ставка снятия, % годовых", cashRate, "card-cash-rate") { cashRate = it }
                Field("Комиссия снятия, % от суммы", cashFeePct, "card-cash-fee") { cashFeePct = it }
                Field("Комиссия снятия, минимум", cashFeeMin, "card-cash-fee-min") { cashFeeMin = it }
                CheckToggle("Льгота на снятие", cashGrace, "card-cash-grace") { cashGrace = it }
                KitLabel(
                    "Комиссия это большее из процента и минимума. Она увеличивает долг карты, " +
                        "а снятая сумма доходом не становится: деньги заняты у банка. " +
                        "Ставка снятия идёт на всю занятую сумму, то есть на снятое вместе с комиссией, " +
                        "с дня снятия до погашения, а с льготой на снятие проценты начинаются после льготы карты.",
                )
            }

            if (kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD) {
                val categories = defaultCategories(profile)
                val names = categories.associate { it.id to it.name }
                KitTitle("Кэшбэк")
                Field("Кэшбэк, % с покупок", cashbackRate, "cashback-rate") { cashbackRate = it }
                Field("Лимит кэшбэка в месяц", cashbackLimit, "cashback-limit") { cashbackLimit = it }
                Field("День выплаты", cashbackDay, "cashback-day") { cashbackDay = it }
                KitButton(
                    if (cashbackCatsOpen) "Свернуть" else "Категории",
                    Modifier.fillMaxWidth().testTag("cashback-categories"), fullWidth = true,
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

            error?.let {
                Text(it, Modifier.fillMaxWidth().testTag("account-error"), color = Kit.Danger, fontSize = KitType.Label.sp, lineHeight = 18.sp)
            }

            if (!isNew) {
                // Сверка открывается из карточки этого счёта, а не только с главного.
                KitButton(
                    "Сверить остаток",
                    Modifier.fillMaxWidth().testTag("account-reconcile"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    onClose()
                    state.reconcileOpen = true
                }
            }
            KitButton(if (isNew) "Добавить" else "Сохранить", Modifier.fillMaxWidth().testTag("account-save"), fullWidth = true) {
                val cardKind = kind == Account.Kind.CREDIT_CARD || kind == Account.Kind.DEBIT_CARD
                if (cardKind && parseCashbackDay(cashbackDay) == null) {
                    error = "День выплаты кэшбэка это число от 1 до 31, а не «" + cashbackDay.trim() + "»"
                } else {
                    val acc = build()
                    if (acc == null) {
                        error = "Проверьте название и суммы: пустое название, кривое число или долг у счёта без кредитной карты"
                    } else {
                        val id = acc.id
                        state.edit { p ->
                            if (isNew) {
                                p.copy(accounts = p.accounts + acc)
                            } else {
                                p.copy(accounts = p.accounts.map { if (it.id == id) acc else it })
                            }
                        }
                        onClose()
                    }
                }
            }
            if (!isNew) {
                // «Наличные» создаются автоматически и не удаляются (слова владельца 04.12).
                if (account!!.kind == Account.Kind.CASH) {
                    KitLabel("Счёт «Наличные» создаётся автоматически и не удаляется: без него трата не к чему привязать.")
                } else {
                    KitButton("Удалить счёт", Modifier.fillMaxWidth().testTag("account-delete"), fullWidth = true) { onDelete(account) }
                }
            }
        }
    }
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
        value = if (expanded) "свернуть" else "изменить",
        valueColor = Kit.Accent,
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
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color)
                    .clickable { onPick(number) }
                    .testTag("account-color-" + number)
                    .semantics {
                        contentDescription = "Цвет " + number + if (selected == number) ", выбран" else ""
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected == number) {
                    Text("✓", color = Kit.OnCobalt, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
