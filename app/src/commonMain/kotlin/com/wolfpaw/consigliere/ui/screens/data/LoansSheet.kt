package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceCalendarDebt
import com.wolfpaw.consigliere.core.finance.FinanceCalendarLoan
import com.wolfpaw.consigliere.core.finance.FinanceCalendarLoanKind
import com.wolfpaw.consigliere.core.finance.financeLoanPayments
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanChange
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.loansInDisplayOrder
import com.wolfpaw.consigliere.core.model.withLoanChange
import com.wolfpaw.consigliere.core.model.LoanTerms
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.LoanView
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.parseDateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Кредиты (4.19, 3.19, 3.20, п. 8): список, добавление, правка, история условий и удаление.
 *
 * Экран не считает деньги сам. Месяц закрытия и переплату считает чистый график
 * ([FinanceCalendarDebt.run]), тот же, что строит снимок, поэтому подсказка в карточке и месяцы
 * плана не могут разойтись.
 *
 * История условий только дописывается: запись «с даты» действует со своей даты, а прошлые месяцы
 * остаются как были. Поэтому у кредита с историей базовая ставка и платёж не правятся из карточки:
 * иначе пересчиталось бы прошлое. Ставку и платёж меняет запись с даты.
 *
 * Удаление запрещено, если к кредиту привязана разовая досрочка: ссылка `OneOff.loan` повисла бы
 * в никуда, а деньги в плане поменялись бы молча. Правило то же, что у счёта: сначала привязки.
 */
@Composable
fun LoansSheet(state: AppState, onClose: () -> Unit, openId: String? = null) {
    val profile = state.profile ?: return
    // Числа списка берутся из одного снимка: остаток на сегодня и платёж в месяц.
    val loans = state.financeSnapshot?.let { loansSheetModel(it) }
    var editing by remember { mutableStateOf<String?>(openId) }
    var adding by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        val current = profile.loans.firstOrNull { it.id.v == editing }
        LoanForm(
            state = state,
            loan = current,
            prepayLinks = if (current == null) {
                0
            } else {
                profile.oneOffs.count { it.kind == OneOffKind.PREPAY && it.loan == current.id }
            },
            onClose = {
                adding = false
                editing = null
            },
        )
        return
    }

    ExplainSheet("Кредиты", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (loans == null) {
                KitCard(Modifier.testTag("loans-blocked")) {
                    KitLabel("Расчёт неполный: суммы по кредитам не показаны.")
                }
            } else if (profile.loans.isEmpty()) {
                KitLabel("Кредитов нет. Платежи по ним не отнимают деньги на жизнь.")
            } else {
                val monthly = loans.monthly
                KitCard {
                    KitTitle("Мои кредиты")
                    KitRow(
                        "итого",
                        Modifier.testTag("loans-total"),
                        value = loanCount(loans.openCount) + " · " + rubText(monthly) + "\u00A0₽ в месяц",
                    )
                }
                KitButton("Добавить кредит", Modifier.fillMaxWidth().testTag("loans-add"), fullWidth = true) { adding = true }
                profile.loansInDisplayOrder().forEach { loan ->
                    // Остаток на сегодня, а не сумма из профиля: тот же расчёт, что в «Обязательствах»
                    // и в карточке кредита, иначе два экрана называют разные числа про один долг.
                    val left = loans.numbersOf(loan.id)?.balanceOn
                    LoanCard(loan, state.asOf, left, profile.accounts) { editing = loan.id.v }
                }
            }
            KitLabel(
                "Проценты считаются от остатка на начало месяца. Досрочки задаются разовыми операциями: " +
                    "с ними кредит закроется раньше.",
            )
        }
    }
}

/**
 * Карточка кредита в списке: остаток, ставка, платёж, день, счёт списания и срок.
 * Нажатие открывает карточку на правку.
 */
@Composable
private fun LoanCard(loan: Loan, asOf: Date, left: Kop?, accounts: List<Account>, onOpen: () -> Unit) {
    val rate = loan.rateOn(asOf)
    val payment = loan.paymentOn(asOf)
    val account = accounts.firstOrNull { it.id == loan.account }?.let { "списание: " + it.name } ?: "без счёта списания"
    KitCard(
        modifier = Modifier.testTag("loan-card-" + loan.id.v),
        onClick = onOpen,
        talk = "Кредит " + loan.name + ", открыть карточку",
    ) {
        KitRow(
            loan.name,
            Modifier.testTag("loan-rest-" + loan.id.v),
            value = if (left == null) "сумма не рассчитана" else rubText(left) + "\u00A0₽",
        )
        val hint = payoffHint(
            loan.balance, rate, payment, loan.day, asOf.ym, loan.skipMonthsFrom(asOf.ym),
            loan.kind, loan.termMonths, loan.graceFrom, loan.graceMonths,
            startsOn = loan.startsOn,
        )
        KitLabel(paymentLine(loan, rate, asOf))
        if (loan.kind == PaymentKind.DIFFERENTIATED) {
            val diffLine = if (hint.first.v > 0L || hint.last.v > 0L) {
                diffPaymentsLine(hint.first, hint.last)
            } else {
                "платёж не рассчитан"
            }
            KitLabel(diffLine, Modifier.testTag("loan-first-last-" + loan.id.v))
        }
        KitLabel(account)
        if (loan.mortgage) {
            KitLabel("ипотека: проценты дают вычет", Modifier.testTag("loan-mortgage-" + loan.id.v))
        }
        if (loan.view != LoanView.CONSUMER && !(loan.view == LoanView.MORTGAGE && loan.mortgage)) {
            KitLabel(loanViewLabel(loan.view), Modifier.testTag("loan-view-" + loan.id.v))
        }
        if (loan.prepayEffect != null) {
            KitLabel(
                "досрочка: " + prepayEffectLabel(loan.prepayEffect),
                Modifier.testTag("loan-prepay-effect-" + loan.id.v),
            )
        }

        val skips = skipLine(loan.skipMonths)
        if (skips.isNotEmpty()) KitLabel(skips, Modifier.testTag("loan-skips-" + loan.id.v))
        val grace = graceLine(loan.graceFrom, loan.graceMonths)
        if (grace.isNotEmpty()) KitLabel(grace, Modifier.testTag("loan-grace-" + loan.id.v))
        KitLabel(closeLine(loan, asOf, hint), color = Kit.Faint)
    }
}

/**
 * Строка платежа в карточке кредита. У аннуитета платёж один на весь срок, поэтому пишется
 * просто платёж. У дифференцированного платёж каждый месяц свой: называем вид и день, а сами
 * платежи идут следующей строкой, чтобы «платёж» не выдавал первое число за постоянное.
 */
internal fun paymentLine(loan: Loan, rate: Bp, asOf: Date): String = when (loan.kind) {
    PaymentKind.ANNUITY ->
        bpText(rate) + "% годовых · платёж " + rubText(loan.paymentOn(asOf)) + "\u00A0₽ · " + loan.day + " числа"

    PaymentKind.DIFFERENTIATED -> bpText(rate) + "% годовых · дифференцированный · " + loan.day + " числа"
}

/** Платежи дифференцированного кредита словами: первый месяц и последний. */
internal fun diffPaymentsLine(first: Kop, last: Kop): String =
    "платёж " + rubText(first) + "\u00A0₽ в первый месяц, " + rubText(last) + "\u00A0₽ в последний"

/** Срок кредита словами: явная дата закрытия, расчётный месяц или отказ словами. */
private fun closeLine(loan: Loan, asOf: Date, hint: PayoffHint): String {
    val closed: Date? = loan.closedOn
    if (closed != null) return (if (closed > asOf) "закроется " else "закрыт ") + dateText(closed)
    val end = hint.end
    if (end != null) return "закроется примерно в " + end
    return hint.problem ?: "дата закрытия неизвестна"
}

/**
 * Карточка кредита: числа, счёт списания, даты, расчётная подсказка, история условий и удаление.
 *
 * Пустые необязательные поля (дата выдачи, исходная сумма, дата окончания) значат «не знаю»:
 * их можно не заполнять, и это не ошибка. Обязательные проверяются текстом, а не блокировкой кнопки,
 * чтобы человек видел, что именно не так.
 */
@Composable
private fun LoanForm(
    state: AppState,
    loan: Loan?,
    prepayLinks: Int,
    onClose: () -> Unit,
) {
    val profile = state.profile ?: return
    val isNew = loan == null
    val key = loan?.id
    var name by remember(key) { mutableStateOf(loan?.name ?: "") }
    var workday by remember(key) { mutableStateOf(loan?.nextWorkday) }
    var balanceText by remember(key) { mutableStateOf(loan?.balance?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var rateText by remember(key) { mutableStateOf(loan?.let { bpText(it.rateBp) } ?: "") }
    var kind by remember(key) { mutableStateOf(loan?.kind ?: PaymentKind.ANNUITY) }
    // Вид кредита это слово в списке и отчёте (`B-334`). На расчёт и вычет не влияет.
    var view by remember(key) { mutableStateOf(loan?.view ?: LoanView.CONSUMER) }
    // Своя схема досрочки у кредита (`B-362`): null значит общая настройка профиля.
    var prepayEffect by remember(key) { mutableStateOf(loan?.prepayEffect) }
    // Ипотека даёт вычет по процентам (решение владельца 28.11, `B-41`). Отметка живёт на кредите:
    // название человек вправе выбрать любое, а догадываться по слову «ипотека» нельзя.
    var mortgage by remember(key) { mutableStateOf(loan?.mortgage ?: false) }
    var paymentText by remember(key) { mutableStateOf(loan?.payment?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var termText by remember(key) { mutableStateOf(loan?.termMonths?.takeIf { it > 0 }?.toString() ?: "") }
    var dayText by remember(key) { mutableStateOf((loan?.day ?: 25).toString()) }
    // Свой день и свой минимум досрочки у кредита (ответ владельца 05.12). Пусто значит
    // общий день из листа «Досрочка» и минимума нет.
    var prepayDayText by remember(key) {
        mutableStateOf(loan?.prepayDay?.takeIf { it in 1..31 }?.toString() ?: "")
    }
    var prepayMinText by remember(key) {
        mutableStateOf(loan?.prepayMinimum?.takeIf { it.v > 0L }?.let { rubText(it) } ?: "")
    }
    var accountId by remember(key) { mutableStateOf<AccountId?>(loan?.account) }
    var issuedText by remember(key) { mutableStateOf(loan?.issuedOn?.let { dateText(it) } ?: dateText(state.asOf)) }
    var amountText by remember(key) { mutableStateOf(loan?.amount?.takeIf { it.v > 0 }?.let { rubText(it) } ?: "") }
    var closedText by remember(key) { mutableStateOf(loan?.closedOn?.let { dateText(it) } ?: "") }
    var accountProblem by remember(key) { mutableStateOf<String?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var askDelete by remember(key) { mutableStateOf(false) }
    var termsDate by remember(key) { mutableStateOf("") }
    var termsRate by remember(key) { mutableStateOf("") }
    var termsPayment by remember(key) { mutableStateOf("") }
    var termsMessage by remember(key) { mutableStateOf<String?>(null) }
    var termsOk by remember(key) { mutableStateOf(false) }
    var loanHistDate by remember(key) { mutableStateOf("") }
    var loanHistDay by remember(key) { mutableStateOf("") }
    var loanHistKind by remember(key) { mutableStateOf<PaymentKind?>(null) }
    var loanHistTerm by remember(key) { mutableStateOf("") }
    var loanHistPrepayDay by remember(key) { mutableStateOf("") }
    var loanHistPrepayMin by remember(key) { mutableStateOf("") }
    var loanHistMortgage by remember(key) { mutableStateOf<Boolean?>(null) }
    var loanHistMsg by remember(key) { mutableStateOf<String?>(null) }
    var loanHistOk by remember(key) { mutableStateOf(false) }
    var skipText by remember(key) { mutableStateOf("") }
    var skipMessage by remember(key) { mutableStateOf<String?>(null) }
    var skipOk by remember(key) { mutableStateOf(false) }
    var graceFromText by remember(key) { mutableStateOf(loan?.graceFrom?.let { skipMonthField(it) } ?: "") }
    var graceLenText by remember(key) { mutableStateOf(loan?.graceMonths?.takeIf { it > 0 }?.toString() ?: "") }
    var graceMessage by remember(key) { mutableStateOf<String?>(null) }
    var graceOk by remember(key) { mutableStateOf(false) }

    // Подсказку считает ядро: месяц закрытия и переплата те же, что будут в плане.
    // Отсрочка в подсказке срока: прожитые месяцы уже в остатке, поэтому берём с текущего.
    val savedSkips = loan?.skipMonthsFrom(state.asOf.ym).orEmpty()
    val savedGraceFrom = loan?.graceFrom
    val savedGraceMonths = loan?.graceMonths ?: 0
    val typedTerm = termText.trim().toIntOrNull()?.coerceIn(0, 600) ?: 0
    val hint = remember(
        balanceText, rateText, paymentText, termText, dayText, kind, state.asOf,
        savedSkips, savedGraceFrom, savedGraceMonths, loan?.startsOn,
    ) {
        val rest = parseRubText(balanceText)
        val bp = if (rateText.isBlank()) Bp(0) else parseBp(rateText)?.let { Bp(it.coerceIn(0, 10_000)) }
        val pay = parseRubText(paymentText) ?: Kop(0)
        val day = dayText.trim().toIntOrNull()?.coerceIn(1, 31) ?: 25
        if (rest != null && bp != null) {
            payoffHint(
                rest, bp, pay, day, state.asOf.ym, savedSkips, kind, typedTerm,
                savedGraceFrom, savedGraceMonths, startsOn = loan?.startsOn,
            )
        } else {
            null
        }
    }
    val restNow = parseRubText(balanceText)
    val amountNow = parseRubText(amountText)
    val old = loan

    /** Сохранение карточки. Ставка и платёж у кредита с историей не меняются: их меняет запись с даты. */
    fun save() {
        // Счёт обязателен (решение владельца 30.11, `B-156`): старый кредит просит счёт при первой правке.
        accountMissing(hasAccounts = profile.accounts.isNotEmpty(), picked = accountId != null)?.let {
            error = it
            return
        }
        val title = name.trim()
        if (title.isEmpty()) {
            error = "Введите название кредита."
            return
        }
        if (balanceText.contains('-')) {
            error = "Остаток не может быть отрицательным."
            return
        }
        val rest = parseRubText(balanceText)
        if (rest == null) {
            error = "Введите остаток: он должен быть больше нуля."
            return
        }
        if (rateText.contains('-')) {
            error = "Ставка не может быть отрицательной."
            return
        }
        val bp = if (rateText.isBlank()) 0 else parseBp(rateText)
        if (bp == null) {
            error = "Ставку пишите числом: например 14,9."
            return
        }
        if (bp !in 0..10_000) {
            error = "Ставка от 0 до 100 процентов годовых."
            return
        }
        // У дифференцированного платежа платёж не вводится: его считает ядро из остатка, ставки и срока.
        val term = if (kind == PaymentKind.DIFFERENTIATED) {
            val typed = termText.trim().toIntOrNull()
            if (typed == null || typed !in 1..600) {
                error = "Срок от 1 до 600 месяцев: сколько платежей осталось."
                return
            }
            typed
        } else {
            0
        }
        val payTyped = if (kind == PaymentKind.DIFFERENTIATED) Kop(0) else parseRubText(paymentText)
        if (kind == PaymentKind.ANNUITY && payTyped == null) {
            error = "Платёж должен быть больше нуля."
            return
        }
        val day = dayText.trim().toIntOrNull()
        if (day == null || day !in 1..31) {
            error = "День платежа от 1 до 31."
            return
        }
        val prepayDay = parseLoanPrepayDay(prepayDayText)
        if (prepayDay == null) {
            error = "День досрочки от 1 до 31 или пусто."
            return
        }
        val prepayMin = if (prepayMinText.isBlank()) Kop(0) else parseRubText(prepayMinText)
        if (prepayMin == null || prepayMin.v < 0L) {
            error = "Минимальная досрочка не читается."
            return
        }
        if (issuedText.isBlank()) {
            error = "Введите дату начала кредита: с неё считается график."
            return
        }
        val issued = parseDateText(issuedText)
        if (issued == null) {
            error = "Дата начала кредита не распознана. Пишите так: 21.11.2026."
            return
        }
        val closed = if (closedText.isBlank()) null else parseDateText(closedText)
        if (closedText.isNotBlank() && closed == null) {
            error = "Дата окончания не распознана. Пишите так: 21.11.2026."
            return
        }
        if (closed != null && closed <= issued) {
            error = "Дата окончания раньше даты выдачи. Проверьте даты."
            return
        }
        if (amountText.contains('-')) {
            error = "Исходная сумма не может быть отрицательной."
            return
        }
        val amount = if (amountText.isBlank()) Kop(0) else parseRubText(amountText)
        if (amount == null) {
            error = "Исходную сумму не удалось прочитать. Пишите числом."
            return
        }
        val chosen = accountId
        if (chosen != null && profile.accounts.firstOrNull { it.id == chosen }?.savings == true) {
            error = "С защищённого счёта платить нельзя. Выберите другой счёт."
            return
        }
        // У дифференцированного платежа поле платежа в модели это первый платёж: его считает ядро,
        // чтобы старые места, читающие одно число, показывали не ноль. График это число не использует.
        val built = Loan(
            id = old?.id ?: nextLoanId(profile.loans),
            name = title,
            balance = rest,
            rateBp = Bp(bp),
            payment = payTyped ?: Kop(0),
            day = day,
            prepayDay = prepayDay,
            prepayMinimum = prepayMin,
            terms = old?.terms.orEmpty(),
            changes = old?.changes.orEmpty(),
            nextWorkday = workday,
            account = chosen,
            issuedOn = issued,
            amount = amount,
            balanceOn = old?.balanceOn,
            startsOn = old?.startsOn,
            closedOn = closed,
            kind = kind,
            termMonths = term,
            // Отсрочка и льгота правятся своими кнопками и живут в тех же полях: карточка их не теряет.
            skipMonths = old?.skipMonths.orEmpty(),
            graceFrom = old?.graceFrom,
            graceMonths = old?.graceMonths ?: 0,
            mortgage = mortgage,
            view = view,
            prepayEffect = prepayEffect,
        )
        val pay: Kop = if (kind == PaymentKind.DIFFERENTIATED) loanPaymentNow(built, state.asOf) else built.payment
        val changedMoney = if (kind == PaymentKind.DIFFERENTIATED) {
            old != null && (old.rateBp.v != bp || old.kind != kind || old.termMonths != term)
        } else {
            old != null && (old.rateBp.v != bp || old.payment.v != pay.v || old.kind != kind)
        }
        if (old != null && old.terms.isNotEmpty() && changedMoney) {
            error = if (kind == PaymentKind.DIFFERENTIATED) {
                "У кредита есть история условий: ставку меняет запись с даты, а не правка карточки. " +
                    "Иначе прошлые месяцы пересчитаются."
            } else {
                "У кредита есть история условий: ставку и платёж меняет запись с даты, " +
                    "а не правка карточки. Иначе прошлые месяцы пересчитаются."
            }
            return
        }
        val saved = if (kind == PaymentKind.DIFFERENTIATED) built.copy(payment = pay) else built
        state.edit { p ->
            if (old == null) {
                p.copy(loans = p.loans + saved)
            } else {
                p.copy(loans = p.loans.map { if (it.id == saved.id) saved else it })
            }
        }
        onClose()
    }

    /** Новая запись условий. История только дописывается: дата строго больше предыдущей. */
    fun addTerms() {
        val current = old
        if (current == null) return
        val from = parseDateText(termsDate)
        if (from == null) {
            termsOk = false
            termsMessage = "Дата не распознана. Пишите так: 25.01.2027."
            return
        }
        val last = current.terms.maxOfOrNull { it.from }
        if (last != null && from <= last) {
            termsOk = false
            termsMessage = "История только дописывается: дата должна быть позже " + dateText(last) + "."
            return
        }
        if (termsRate.contains('-')) {
            termsOk = false
            termsMessage = "Ставка не может быть отрицательной."
            return
        }
        val bp = parseBp(termsRate)
        if (bp == null) {
            termsOk = false
            termsMessage = "Ставку пишите числом: например 17,5."
            return
        }
        if (bp !in 0..10_000) {
            termsOk = false
            termsMessage = "Ставка от 0 до 100 процентов годовых."
            return
        }
        // У дифференцированного кредита платежа в записи нет: тело делится из срока, запись меняет ставку.
        val pay = if (current.kind == PaymentKind.DIFFERENTIATED) {
            current.paymentOn(from)
        } else {
            val typed = parseRubText(termsPayment)
            if (typed == null) {
                termsOk = false
                termsMessage = "Платёж должен быть больше нуля."
                return
            }
            typed
        }
        val record = LoanTerms(from, Bp(bp), pay)
        state.edit { p ->
            p.copy(
                loans = p.loans.map { l ->
                    if (l.id == current.id) {
                        l.copy(terms = (l.terms + record).sortedBy { t -> t.from })
                    } else {
                        l
                    }
                },
            )
        }
        termsDate = ""
        termsRate = ""
        termsPayment = ""
        termsOk = true
        termsMessage = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
    }

    /** Записать месяц отсрочки. Месяц в прошлом и повтор отклоняются словами, а не молча. */
    fun addSkip() {
        val current = old ?: return
        val month = parseSkipMonth(skipText)
        if (month == null) {
            skipOk = false
            skipMessage = "Месяц не распознан. Пишите так: 03.2027."
            return
        }
        val problem = skipMonthProblem(
            month, state.asOf, current.skipMonths, current.closedOn, current.inGrace(month),
        )
        if (problem != null) {
            skipOk = false
            skipMessage = problem
            return
        }
        state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withSkipMonth(month) else l })
        }
        skipText = ""
        skipOk = true
        skipMessage = "Отсрочка на " + skipMonthTitle(month) + " записана: платёж этого месяца не спишется."
    }

    /**
     * Записать льготный период: начало и срок. Границы проверяются словами: начало не в прожитом
     * месяце, срок от 1 до 36 месяцев, месяц не занят отсрочкой.
     */
    fun setGrace() {
        val current = old ?: return
        val from = parseSkipMonth(graceFromText)
        if (from == null) {
            graceOk = false
            graceMessage = "Месяц не распознан. Пишите так: 03.2027."
            return
        }
        val months = parseGraceMonths(graceLenText)
        if (months == null) {
            graceOk = false
            graceMessage = "Срок пишется числом месяцев, например 6."
            return
        }
        val problem = graceProblem(
            from, months, state.asOf, current.skipMonths,
            current.graceFrom, current.graceMonths, current.closedOn,
        )
        if (problem != null) {
            graceOk = false
            graceMessage = problem
            return
        }
        state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withGracePeriod(from, months) else l })
        }
        graceOk = true
        graceMessage = graceSetMessage(from, months)
    }

    /** Снять период целиком. Так можно, только пока он не начался: прожитое не переписывается. */
    fun removeGrace() {
        val current = old ?: return
        state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withoutGracePeriod() else l })
        }
        graceOk = true
        graceMessage = graceRemoveMessage()
    }

    /** Закончить период текущим месяцем: прожитые месяцы остаются как были, вперёд платежа нет. */
    fun endGrace() {
        val current = old ?: return
        val from = current.graceFrom ?: return
        val months = graceMonthsThroughToday(from, state.asOf)
        if (months < 1) {
            removeGrace()
            return
        }
        state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withGracePeriod(from, months) else l })
        }
        graceOk = true
        graceMessage = graceEndMessage(graceLastOf(from, months))
    }

    /** Снять отсрочку. Прожитый месяц не правится: иначе пересчиталось бы прошлое. */
    fun removeSkip(month: YearMonth) {
        val current = old ?: return
        if (month < state.asOf.ym) {
            skipOk = false
            skipMessage = "Прожитый месяц не правится: прошлое не пересчитывается."
            return
        }
        state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withoutSkipMonth(month) else l })
        }
        skipOk = true
        skipMessage = "Отсрочка на " + skipMonthTitle(month) + " снята: платёж вернулся в график."
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(if (isNew) "Новый кредит" else "Кредит", onClose) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                LoanField("Название", name, "loan-name") { name = it }
                LoanField("Остаток долга", balanceText, "loan-balance") { balanceText = it }
                LoanField("Ставка, % годовых", rateText, "loan-rate") { rateText = it }

                // Вид платежа решает владелец (решение 28.11, `B-37`): аннуитет или дифференцированный.
                Text("Вид платежа", color = Kit.Muted, fontSize = KitType.Label.sp)
                ChoiceChips(
                    options = PaymentKind.values().toList(),
                    selected = kind,
                    label = { paymentKindLabel(it) },
                    tag = { "loan-kind-" + it.name.lowercase() },
                    onPick = { kind = it; error = null },
                )
                KitLabel(paymentKindHint(kind))

                // Вид кредита это только слово в списке и отчёте (`B-334`): расчёт и вычет
                // живут отдельно, поэтому вид и галочка ипотеки не связаны.
                Text("Вид кредита", color = Kit.Muted, fontSize = KitType.Label.sp)
                ChoiceChips(
                    options = LoanView.values().toList(),
                    selected = view,
                    label = { loanViewLabel(it) },
                    tag = { "loan-view-" + it.name.lowercase() },
                    onPick = { view = it; error = null },
                )
                KitLabel("На расчёт не влияет: вид нужен для слов в списке и отчёте.")

                // Ипотека: отметка нужна вычету по процентам, без неё он не считается.
                Text("Ипотека", color = Kit.Muted, fontSize = KitType.Label.sp)
                ChoiceChips(
                    options = listOf(false, true),
                    selected = mortgage,
                    label = { if (it) "Да, ипотека" else "Нет" },
                    tag = { "loan-mortgage-" + it },
                    onPick = { mortgage = it; error = null },
                )
                KitLabel(
                    if (mortgage) {
                        "Проценты по этому кредиту дают вычет. Включается в «Настройках», раздел «Вычет по ипотеке»."
                    } else {
                        "Отметьте, если проценты по кредиту дают налоговый вычет."
                    },
                )

                // Своя схема досрочки (`B-362`): своя сильнее общей из листа «Досрочка».
                Text("Схема досрочки", color = Kit.Muted, fontSize = KitType.Label.sp)
                ChoiceChips(
                    options = listOf<PrepayEffect?>(null, PrepayEffect.TERM, PrepayEffect.PAYMENT),
                    selected = prepayEffect,
                    label = { prepayEffectLabel(it) },
                    tag = { "loan-prepay-effect-" + (it?.name?.lowercase() ?: "common") },
                    onPick = { prepayEffect = it; error = null },
                )
                KitLabel("«Как в настройке» значит общее правило из листа «Досрочка».")

                if (kind == PaymentKind.DIFFERENTIATED) {
                    LoanField("Срок, сколько платежей осталось", termText, "loan-term") { termText = it }
                } else {
                    LoanField("Платёж в месяц", paymentText, "loan-payment") { paymentText = it }
                }
                LoanField("День платежа, число месяца", dayText, "loan-day") { dayText = it }
                com.wolfpaw.consigliere.ui.kit.KitSwitchRow(
                    "В выходной списать в следующий рабочий день",
                    workday ?: com.wolfpaw.consigliere.core.finance.loanWorkdayDefault(name),
                    tag = "loan-workday",
                ) { workday = it }
                LoanField("День досрочки, число месяца", prepayDayText, "loan-prepay-day") { prepayDayText = it }
                KitLabel("Пусто значит общий день из листа «Досрочка». Свой день нужен, когда банк принимает досрочку только в этот день.")
                LoanField("Минимальная досрочка у банка, руб", prepayMinText, "loan-prepay-minimum") { prepayMinText = it }
                val minimumNow = parseRubText(prepayMinText)
                prepayMinimumHint(minimumNow ?: Kop(0))?.let { KitLabel(it) }

                val shown = hint
                if (shown != null) {
                    val end = shown.end
                    if (end != null) {
                        if (kind == PaymentKind.DIFFERENTIATED) {
                            KitRow(
                                "платёж в первый месяц",
                                Modifier.testTag("loan-hint-first"),
                                value = rubText(shown.first) + "\u00A0₽",
                            )
                            KitRow(
                                "платёж в последний месяц",
                                Modifier.testTag("loan-hint-last"),
                                value = rubText(shown.last) + "\u00A0₽",
                            )
                        }
                        KitRow("закроется примерно в", Modifier.testTag("loan-hint-end"), value = end)
                        KitRow("переплата", Modifier.testTag("loan-hint-interest"), value = rubText(shown.over) + "\u00A0₽")
                    }
                    val problem = shown.problem
                    if (problem != null) {
                        Text(
                            problem,
                            Modifier.fillMaxWidth().testTag("loan-hint-problem"),
                            color = Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                } else {
                    KitLabel("Введите остаток и ставку: покажу месяц закрытия и переплату.")
                }

                Text("Счёт списания", color = Kit.Muted, fontSize = KitType.Label.sp)
                if (profile.accounts.isEmpty()) KitLabel(ACCOUNT_FIRST)
                KitChipFlow {
                    profile.accountsInDisplayOrder().forEach { acc ->
                        val savings = acc.savings
                        LoanChip(
                            text = if (savings) acc.name + " (накопления)" else acc.name,
                            selected = accountId == acc.id,
                            tag = "loan-account-" + acc.id.v,
                            onClick = {
                                if (savings) {
                                    accountProblem =
                                        "С защищённого счёта платить нельзя. Выберите другой счёт."
                                } else {
                                    accountId = acc.id
                                    accountProblem = null
                                }
                            },
                        )
                    }
                }
                accountProblem?.let {
                    Text(
                        it,
                        Modifier.fillMaxWidth().testTag("loan-account-error"),
                        color = Kit.Danger,
                        fontSize = KitType.Label.sp,
                        lineHeight = 18.sp,
                    )
                }
                if (profile.accounts.isEmpty()) {
                    KitLabel("Кредит можно записать без счёта списания: тогда платёж идёт из общей суммы.")
                }

                KitTitle("Даты и сверка")
                LoanField("Дата начала кредита", issuedText, "loan-issued") { issuedText = it }
                LoanField("Исходная сумма кредита, можно пусто", amountText, "loan-amount") { amountText = it }
                LoanField("Дата окончания, можно пусто", closedText, "loan-closed") { closedText = it }
                KitLabel("Дата окончания значит, что с этого дня платежей по кредиту нет.")

                if (restNow != null && amountNow != null) {
                    if (restNow > amountNow) {
                        Text(
                            "Остаток больше исходной суммы. Проверьте числа: возможно, сумма введена с ошибкой.",
                            Modifier.fillMaxWidth().testTag("loan-check-hint"),
                            color = Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    } else {
                        KitLabel(
                            "Выплачено " + rubText(amountNow - restNow) + "\u00A0₽ из " + rubText(amountNow) + "\u00A0₽.",
                        )
                    }
                }

                error?.let {
                    Text(
                        it,
                        Modifier.fillMaxWidth().testTag("loan-error"),
                        color = Kit.Danger,
                        fontSize = KitType.Label.sp,
                        lineHeight = 18.sp,
                    )
                }

                KitButton(
                    if (isNew) "Добавить" else "Сохранить",
                    Modifier.fillMaxWidth().testTag("loan-save"), fullWidth = true,
                ) { save() }

                if (old != null) {
                    KitTitle("История условий")
                    KitRow(
                        "с начала учёта",
                        value = termLine(old.rateBp, old.payment, old.kind),
                    )
                    old.terms.sortedBy { it.from }.forEach { term ->
                        KitRow(
                            "с " + dateText(term.from),
                            Modifier.testTag("loan-term-" + dateText(term.from)),
                            value = termLine(term.rateBp, term.payment, old.kind),
                        )
                    }
                    KitLabel(
                        "История только дописывается: запись действует со своей даты, прошлые месяцы " +
                            "не пересчитываются.",
                    )
                    LoanField("С какой даты", termsDate, "loan-terms-date") { termsDate = it }
                    if (old.kind == PaymentKind.DIFFERENTIATED) {
                        LoanField("Ставка, %", termsRate, "loan-terms-rate") { termsRate = it }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LoanField("Ставка, %", termsRate, "loan-terms-rate", Modifier.weight(1f)) { termsRate = it }
                            LoanField("Платёж", termsPayment, "loan-terms-payment", Modifier.weight(1f)) {
                                termsPayment = it
                            }
                        }
                    }
                    termsMessage?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("loan-terms-message"),
                            color = if (termsOk) Kit.Green else Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    KitQuietButton("Добавить запись", Modifier.fillMaxWidth().testTag("loan-terms-add")) { addTerms() }

                    KitTitle("История прочих условий с даты")
                    KitLabel(
                        "День платежа, вид платежа, срок, день и минимум досрочки, ипотека. " +
                            "Ставка и платёж меняются записью выше. Пустое поле значит «не менять».",
                    )
                    old.changes.sortedBy { it.from }.forEach { ch ->
                        val parts = ArrayList<String>()
                        ch.day?.let { parts += "день платежа " + it }
                        ch.kind?.let { parts += paymentKindLabel(it) }
                        ch.termMonths?.let { parts += "срок " + it + " мес" }
                        ch.prepayDay?.let { parts += "день досрочки " + it }
                        ch.prepayMinimum?.let { parts += "минимум досрочки " + rubText(it) + " ₽" }
                        ch.mortgage?.let { parts += if (it) "ипотека" else "не ипотека" }
                        KitRow("с " + dateText(ch.from), value = parts.joinToString(", "))
                    }
                    LoanField("С какой даты", loanHistDate, "loan-hist-date") { loanHistDate = it }
                    LoanField("Новый день платежа, можно пусто", loanHistDay, "loan-hist-day") { loanHistDay = it }
                    ChoiceChips(
                        options = listOf<PaymentKind?>(null, PaymentKind.ANNUITY, PaymentKind.DIFFERENTIATED),
                        selected = loanHistKind,
                        label = { it?.let { k -> paymentKindLabel(k) } ?: "Вид не менять" },
                        tag = { "loan-hist-kind-" + (it?.name?.lowercase() ?: "keep") },
                        onPick = { loanHistKind = it },
                    )
                    LoanField("Новый срок в месяцах, можно пусто", loanHistTerm, "loan-hist-term") { loanHistTerm = it }
                    LoanField("Новый день досрочки, можно пусто", loanHistPrepayDay, "loan-hist-prepay-day") { loanHistPrepayDay = it }
                    LoanField("Новый минимум досрочки, ₽, можно пусто", loanHistPrepayMin, "loan-hist-prepay-min") { loanHistPrepayMin = it }
                    ChoiceChips(
                        options = listOf<Boolean?>(null, true, false),
                        selected = loanHistMortgage,
                        label = { when (it) { null -> "Ипотека не менять"; true -> "Ипотека"; false -> "Не ипотека" } },
                        tag = { "loan-hist-mortgage-" + (it?.toString() ?: "keep") },
                        onPick = { loanHistMortgage = it },
                    )
                    loanHistMsg?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("loan-hist-msg"),
                            color = if (loanHistOk) Kit.Green else Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    KitQuietButton("Добавить запись", Modifier.fillMaxWidth().testTag("loan-hist-save")) {
                        val from = parseDateText(loanHistDate)
                        val last = old.changes.maxOfOrNull { it.from } ?: old.issuedOn
                        val any = loanHistDay.isNotBlank() || loanHistKind != null || loanHistTerm.isNotBlank() ||
                            loanHistPrepayDay.isNotBlank() || loanHistPrepayMin.isNotBlank() || loanHistMortgage != null
                        when {
                            from == null -> {
                                loanHistOk = false
                                loanHistMsg = "Дата не распознана. Пишите так: 25.01.2027."
                            }
                            last != null && from <= last -> {
                                loanHistOk = false
                                loanHistMsg = "История только дописывается: дата должна быть позже " + dateText(last) + "."
                            }
                            !any -> {
                                loanHistOk = false
                                loanHistMsg = "Заполните хотя бы одно новое значение."
                            }
                            else -> {
                                var problem: String? = null
                                val dayV = if (loanHistDay.isBlank()) null else loanHistDay.trim().toIntOrNull()?.takeIf { it in 1..31 }.also {
                                    if (it == null) problem = "День платежа от 1 до 31."
                                }
                                val termV = if (loanHistTerm.isBlank()) null else loanHistTerm.trim().toIntOrNull()?.takeIf { it in 1..600 }.also {
                                    if (it == null) problem = "Срок от 1 до 600 месяцев."
                                }
                                val prepayDayV = if (loanHistPrepayDay.isBlank()) null else loanHistPrepayDay.trim().toIntOrNull()?.takeIf { it in 1..31 }.also {
                                    if (it == null) problem = "День досрочки от 1 до 31."
                                }
                                val prepayMinV = if (loanHistPrepayMin.isBlank()) null else parseRubText(loanHistPrepayMin).also {
                                    if (it == null) problem = "Минимальная досрочка не разобрана."
                                }
                                if (problem != null) {
                                    loanHistOk = false
                                    loanHistMsg = problem
                                } else {
                                    val change = LoanChange(
                                        from = from, day = dayV, kind = loanHistKind, termMonths = termV,
                                        prepayDay = prepayDayV, prepayMinimum = prepayMinV, mortgage = loanHistMortgage,
                                    )
                                    state.edit { p ->
                                        p.copy(loans = p.loans.map { l -> if (l.id == old.id) l.withLoanChange(change) else l })
                                    }
                                    loanHistDate = ""
                                    loanHistDay = ""
                                    loanHistKind = null
                                    loanHistTerm = ""
                                    loanHistPrepayDay = ""
                                    loanHistPrepayMin = ""
                                    loanHistMortgage = null
                                    loanHistOk = true
                                    loanHistMsg = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
                                }
                            }
                        }
                    }

                    KitTitle("Отсрочка платежа")
                    KitLabel(skipMonthRule(loanPaymentNow(old, state.asOf)))
                    old.skipMonths.sorted().forEach { month ->
                        val past = month < state.asOf.ym
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            KitRow(
                                skipMonthTitle(month),
                                Modifier.weight(1f).testTag("loan-skip-" + month.y + "-" + month.m),
                                value = if (past) "прожитый месяц" else null,
                            )
                            if (!past) {
                                KitButton(
                                    "Убрать",
                                    Modifier.testTag("loan-skip-remove-" + month.y + "-" + month.m),
                                    secondary = true,
                                    small = true,
                                ) { removeSkip(month) }
                            }
                        }
                    }
                    LoanField("Месяц отсрочки, например 03.2027", skipText, "loan-skip-month") { skipText = it }
                    KitQuietButton("Добавить месяц", Modifier.fillMaxWidth().testTag("loan-skip-add")) { addSkip() }
                    skipMessage?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("loan-skip-message"),
                            color = if (skipOk) Kit.Green else Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }

                    // Льготный период, он же кредитные каникулы (решение владельца 28.11, `B-38`).
                    // Начало и срок задаёт человек: по закону кредитные каникулы бывают до 36 месяцев,
                    // поэтому срок ограничен, а не бесконечен.
                    KitTitle("Льготный период")
                    KitLabel(graceRule())
                    val graceFrom = old.graceFrom
                    val graceLen = old.graceMonths
                    if (graceFrom != null && graceLen >= 1) {
                        val graceOver = graceLastOf(graceFrom, graceLen) < state.asOf.ym
                        KitLabel(
                            graceLine(graceFrom, graceLen) + if (graceOver) " · прошёл" else "",
                            Modifier.testTag("loan-grace-saved"),
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!graceOver && graceFrom <= state.asOf.ym) {
                                Box(Modifier.weight(1f)) {
                                    KitButton(
                                        "Закончить",
                                        Modifier.testTag("loan-grace-end"),
                                        secondary = true,
                                        small = true,
                                        fullWidth = true,
                                    ) { endGrace() }
                                }
                            }
                            if (graceFrom > state.asOf.ym) {
                                Box(Modifier.weight(1f)) {
                                    KitButton(
                                        "Убрать",
                                        Modifier.testTag("loan-grace-remove"),
                                        secondary = true,
                                        small = true,
                                        fullWidth = true,
                                    ) { removeGrace() }
                                }
                            }
                        }
                    }
                    LoanField("С какого месяца, например 03.2027", graceFromText, "loan-grace-from") {
                        graceFromText = it
                    }
                    LoanField("Сколько месяцев", graceLenText, "loan-grace-months") { graceLenText = it }
                    KitQuietButton("Записать период", Modifier.fillMaxWidth().testTag("loan-grace-add")) { setGrace() }
                    graceMessage?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("loan-grace-message"),
                            color = if (graceOk) Kit.Green else Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }

                    if (prepayLinks > 0) {
                        KitLabel(
                            "Кредит нельзя удалить: по нему запланировано разовых досрочек: " + prepayLinks +
                                ". Сначала удалите их в разделе разовых операций.",
                            color = Kit.Warn,
                        )
                    }
                    EditButton("Удалить кредит", "loan-delete", Modifier.fillMaxWidth(), danger = true) {
                        if (prepayLinks > 0) {
                            error = "Кредит нельзя удалить: по нему запланировано разовых досрочек: " +
                                prepayLinks + ". Сначала удалите их в разделе разовых операций."
                        } else {
                            askDelete = true
                        }
                    }
                }
            }
        }

        if (askDelete) {
            KitConfirm(
                tag = "loan-delete-dialog",
                title = "Удалить кредит «" + (name.trim().ifBlank { old?.name ?: "Кредит" }) + "»?",
                sub = "Платежи по нему уйдут из плана: деньги на жизнь станут больше на " +
                    rubText(old?.let { loanPaymentNow(it, state.asOf) } ?: Kop(0)) + "\u00A0₽ в месяц.",
                confirmTag = "loan-delete-confirm",
                cancelTag = "loan-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    val id = old?.id
                    if (id != null) {
                        state.edit { p -> p.copy(loans = p.loans.filterNot { it.id == id }) }
                    }
                    askDelete = false
                    onClose()
                },
            )
        }
    }
}

/**
 * Подсказка расчёта: месяц закрытия, переплата и платежи по числам карточки. Считает ядро тем же
 * графиком, что и план, поэтому карточка и план не могут разойтись.
 *
 * У аннуитета платёж не больше процентов за месяц значит, что остаток не уменьшается: говорим словами.
 * У дифференцированного платёж не задаётся, поэтому такой проверки нет, а срок задаёт человек.
 */
internal class PayoffHint(
    val end: String?,
    val over: Kop,
    val problem: String?,
    /** Первый платёж графика: у дифференцированного он больше всех остальных. */
    val first: Kop = Kop(0),
    /** Последний платёж графика: у дифференцированного он меньше всех остальных. */
    val last: Kop = Kop(0),
)

internal fun payoffHint(
    balance: Kop,
    rateBp: Bp,
    payment: Kop,
    day: Int,
    from: YearMonth,
    skipMonths: List<YearMonth> = emptyList(),
    kind: PaymentKind = PaymentKind.ANNUITY,
    termMonths: Int = 0,
    graceFrom: YearMonth? = null,
    graceMonths: Int = 0,
    startsOn: Date? = null,
): PayoffHint {
    if (kind == PaymentKind.DIFFERENTIATED && termMonths < 1) {
        return PayoffHint(null, Kop(0), "Введите срок: без него дифференцированный платёж не считается.")
    }
    val graceEnd = if (graceFrom != null && graceMonths >= 1) graceLastOf(graceFrom, graceMonths) else null
    val paused = skipMonths.any { it >= from } || (graceEnd != null && graceEnd >= from)
    if (paused) {
        return PayoffHint(
            end = null,
            over = Kop(0),
            problem = "Отсрочка платежа и льготный период не входят в чистый расчёт: " +
                "срок и переплата не показаны.",
        )
    }
    if (balance.v <= 0L) {
        return PayoffHint(monthTitle(from.m) + " " + from.y, Kop(0), null, payment, payment)
    }
    val rule = FinanceCalendarLoan(
        id = "probe",
        balance = balance,
        rateBp = rateBp.v,
        payment = payment,
        day = day.coerceIn(1, 31),
        termMonths = termMonths,
        kind = if (kind == PaymentKind.ANNUITY) {
            FinanceCalendarLoanKind.ANNUITY
        } else {
            FinanceCalendarLoanKind.DIFFERENTIATED
        },
        startsOn = startsOn,
    )
    // Проценты месяца берутся у чистого графика: у кредита, открытого не в день платежа, они по дням (`B-485`).
    val monthInterest = probeMonthInterest(rule, from)
    if (kind == PaymentKind.ANNUITY && payment.v <= monthInterest.v) {
        return PayoffHint(
            end = null,
            over = Kop(0),
            problem = "Проценты за первый месяц " + rubText(monthInterest) +
                "\u00A0₽. С таким платежом остаток не уменьшается, кредит не закроется.",
        )
    }
    val run = FinanceCalendarDebt.run(listOf(rule), from, 600)
    val paid = run.rows.map { it.payment }.filter { it.v > 0L }
    val first = paid.firstOrNull() ?: payment
    val last = paid.lastOrNull() ?: payment
    val end = run.rows.firstOrNull { it.closed }?.ym
        ?: return PayoffHint(
            null, run.interest, "За 50 лет кредит не закроется. Проверьте платёж.", first, last,
        )
    return PayoffHint(monthTitle(end.m) + " " + end.y, run.interest, null, first, last)
}

/** Проценты месяца [from] по чистому графику, без ставок и истории: только текущие условия пробы. */
private fun probeMonthInterest(rule: FinanceCalendarLoan, from: YearMonth): Kop {
    val first = rule.firstPayMonth()
    val ready = if (first != null && from < first) rule.copy(startsOn = null) else rule
    return FinanceCalendarDebt.run(listOf(ready), from, 1).rows.firstOrNull()?.interest ?: Kop(0)
}

/** Платёж кредита в месяц даты [asOf]: у аннуитета договорный, у дифференцированного первый. */
private fun loanPaymentNow(loan: Loan, asOf: Date): Kop = when (loan.kind) {
    PaymentKind.ANNUITY -> loan.paymentOn(asOf)
    PaymentKind.DIFFERENTIATED -> {
        val probe = loan.copy(startsOn = null)
        financeLoanPayments(probe, asOf.ym, 1).firstOrNull() ?: Kop(0)
    }
}

/** Сколько месяцев отсрочки у кредита осталось с месяца [from] включительно: прошлые не считаются. */
private fun Loan.skipMonthsFrom(from: YearMonth): List<YearMonth> =
    skipMonths.filter { it >= from }.sorted()

/** Записать месяц отсрочки: один месяц это одна запись, повтор ничего не меняет. */
private fun Loan.withSkipMonth(ym: YearMonth): Loan =
    if (skips(ym)) this else copy(skipMonths = (skipMonths + ym).sorted())

/** Снять отсрочку с месяца [ym]: платёж этого месяца возвращается в график. */
private fun Loan.withoutSkipMonth(ym: YearMonth): Loan = copy(skipMonths = skipMonths.filter { it != ym })

/** Записать льготный период: с месяца [from] на [months] месяцев. */
private fun Loan.withGracePeriod(from: YearMonth, months: Int): Loan = copy(graceFrom = from, graceMonths = months)

/** Снять льготный период целиком. */
private fun Loan.withoutGracePeriod(): Loan = copy(graceFrom = null, graceMonths = 0)

/** «14,9» в базисные пункты: 1490. Мусор и минус дают null. */
private fun parseBp(text: String): Int? {
    val cleaned = text.trim().replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }
    if (cleaned.isEmpty()) return null
    val parts = cleaned.split('.')
    if (parts.size > 2) return null
    val whole = parts[0].toIntOrNull() ?: return null
    if (whole < 0) return null
    if (whole > 10_000) return 10_001
    val frac = if (parts.size == 2 && parts[1].isNotEmpty()) {
        parts[1].take(2).padEnd(2, '0').toIntOrNull() ?: return null
    } else {
        0
    }
    return whole * 100 + frac
}

/** Ставка без хвостовых нулей: 20 и 14,9. */
private fun bpText(bp: Bp): String {
    val whole = bp.v / 100
    val frac = bp.v % 100
    return when {
        frac == 0 -> whole.toString()
        frac % 10 == 0 -> whole.toString() + "," + (frac / 10)
        else -> whole.toString() + "," + frac.toString().padStart(2, '0')
    }
}

/**
 * Свой день досрочки из карточки кредита: пусто значит 0 (общий день из листа «Досрочка»),
 * иначе число от 1 до 31. Null значит опечатка в поле.
 */
internal fun parseLoanPrepayDay(text: String): Int? =
    if (text.isBlank()) 0 else text.trim().toIntOrNull()?.takeIf { it in 1..31 }

/** Свободный идентификатор кредита: не повторяет уже занятые. */
private fun nextLoanId(loans: List<Loan>): LoanId {
    val used = loans.map { it.id.v }.toSet()
    var n = loans.size + 1
    while (used.contains("loan-$n")) n++
    return LoanId("loan-$n")
}

/** Русское число с существительным: 1 кредит, 2 кредита, 5 кредитов. */
private fun loanCount(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) {
        "кредитов"
    } else {
        when (n % 10) {
            1 -> "кредит"
            2, 3, 4 -> "кредита"
            else -> "кредитов"
        }
    }
    return "$n $word"
}

/**
 * Строка истории условий: «17,9% · 20 000 ₽». У дифференцированного кредита платежа в записи нет,
 * потому что тело делится из срока: показываем только ставку, чтобы не выдавать её за платёж.
 */
private fun termLine(rate: Bp, payment: Kop, kind: PaymentKind): String =
    if (kind == PaymentKind.DIFFERENTIATED) bpText(rate) + "%" else bpText(rate) + "% · " + rubText(payment) + "\u00A0₽"

/** Подпись вида платежа на чипе выбора. */
internal fun paymentKindLabel(kind: PaymentKind): String = when (kind) {
    PaymentKind.ANNUITY -> "Аннуитет"
    PaymentKind.DIFFERENTIATED -> "Дифференцированный"
}

/** Подпись вида кредита (`B-334`). */
internal fun loanViewLabel(view: LoanView): String = when (view) {
    LoanView.CONSUMER -> "Потребительский"
    LoanView.MORTGAGE -> "Ипотека"
    LoanView.PRIVATE -> "Частный заём"
}

/** Подпись схемы досрочки у кредита (`B-362`). */
internal fun prepayEffectLabel(effect: PrepayEffect?): String = when (effect) {
    null -> "Как в настройке"
    PrepayEffect.TERM -> "Сокращать срок"
    PrepayEffect.PAYMENT -> "Уменьшать платёж"
}

/** Что выбранный вид платежа значит словами: человек выбирает, а не угадывает по названию. */
internal fun paymentKindHint(kind: PaymentKind): String = when (kind) {
    PaymentKind.ANNUITY -> "Аннуитет: платёж один и тот же весь срок."
    PaymentKind.DIFFERENTIATED ->
        "Дифференцированный: тело равными долями, проценты на остаток. Платёж каждый месяц меньше."
}

/** Поле формы: подпись и однострочный ввод. */
@Composable
private fun LoanField(
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = label },
        )
    }
}

/** Выбор счёта списания: накопительный счёт помечен и выбрать его нельзя. */
@Composable
private fun LoanChip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, talk = "Счёт списания " + text, onClick = onClick)
}
