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
import com.wolfpaw.consigliere.core.finance.movesDebit
import com.wolfpaw.consigliere.core.finance.loanWorkdayDefault
import com.wolfpaw.consigliere.core.finance.loanDebitDate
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
import com.wolfpaw.consigliere.core.model.DisplayList
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.LoanView
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.canPayBills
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
 * ([com.wolfpaw.consigliere.core.finance.financeLoanProbe]), тот же, что строит снимок, поэтому подсказка в карточке и месяцы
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
                profile.oneOffs.count { it.loan == current.id }
            },
            onClose = {
                if (openId != null) onClose() else {
                    adding = false
                    editing = null
                }
            },
        )
        return
    }

    ExplainSheet("Кредиты", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (loans == null) {
                KitCard(Modifier.testTag("loans-blocked")) {
                    KitLabel("Выберите договор для правки. Прогноз временно недоступен.")
                    profile.loansInDisplayOrder().forEach { loan ->
                        KitRow(loan.name, onClick = { editing = loan.id.v })
                    }
                }
            } else if (profile.loans.isEmpty()) {
                KitLabel("Кредитов нет. Платежи по ним не отнимают деньги на жизнь.")
            } else {
                val monthly = loans.paidInMonth
                KitCard {
                    KitTitle("Мои кредиты")
                    KitRow(
                        "итого",
                        Modifier.testTag("loans-total"),
                        value = loanCount(loans.openCount) + " · " + rubText(monthly) + "\u00A0₽ за месяц",
                    )
                }
                KitButton("Добавить кредит", Modifier.fillMaxWidth().testTag("loans-add"), fullWidth = true) { adding = true }
                profile.loansInDisplayOrder().forEach { loan ->
                    // Остаток на сегодня, а не сумма из профиля: тот же расчёт, что в «Обязательствах»
                    // и в карточке кредита, иначе два экрана называют разные числа про один долг.
                    val numbers = loans.numbersOf(loan.id)
                    LoanCard(loan, state.asOf, numbers, profile.accounts) { editing = loan.id.v }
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
private fun LoanCard(loan: Loan, asOf: Date, numbers: LoanSheetNumbers?, accounts: List<Account>, onOpen: () -> Unit) {
    val rate = loan.rateOn(asOf)
    val left = numbers?.balanceOn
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
        KitLabel(bpText(rate) + "% годовых · по договору " + loan.dayOn(asOf) + " числа")
        KitLabel(if (loan.movesDebit) "В выходной перенос на рабочий день" else "Списание и в выходные")
        if (numbers != null) {
            KitRow("Платежи за месяц", value = rubText(numbers.payment) + "\u00A0₽")
            if (numbers.dates.isNotEmpty()) KitLabel("Списание " + numbers.dates.joinToString(", ") { dateText(it) })
            if (numbers.early.v > 0L) KitRow("Досрочно", value = rubText(numbers.early) + "\u00A0₽")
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
        numbers?.closedOn?.let { end ->
            KitLabel("Закрытие · " + monthTitle(end.m) + " " + end.y, color = Kit.Faint)
        }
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
    var issuedText by remember(key) { mutableStateOf(loan?.issuedOn?.let { dateText(it) } ?: if (isNew) dateText(state.asOf) else "") }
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
        balanceText, rateText, paymentText, termText, dayText, kind, state.asOf, workday, name,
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
                moveOnWeekend = workday ?: loanWorkdayDefault(name),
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
        if (rest == null || rest.v <= 0L) {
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
        if (kind == PaymentKind.ANNUITY && (payTyped == null || payTyped.v <= 0L)) {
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
        if (issuedText.isBlank() && (isNew || old?.issuedOn != null)) {
            error = "Введите дату начала кредита: с неё считается график."
            return
        }
        val issued = if (issuedText.isBlank()) null else parseDateText(issuedText)
        if (issued == null && issuedText.isNotBlank()) {
            error = "Дата начала кредита не распознана. Пишите так: 21.11.2026."
            return
        }
        val closed = if (closedText.isBlank()) null else parseDateText(closedText)
        if (closedText.isNotBlank() && closed == null) {
            error = "Дата окончания не распознана. Пишите так: 21.11.2026."
            return
        }
        if (closed != null && issued != null && closed <= issued) {
            error = "Дата окончания раньше даты выдачи. Проверьте даты."
            return
        }
        if (amountText.contains('-')) {
            error = "Исходная сумма не может быть отрицательной."
            return
        }
        val amount = if (amountText.isBlank()) Kop(0) else parseRubText(amountText)
        if (amount == null || amount.v < 0L) {
            error = "Исходную сумму не удалось прочитать. Пишите числом."
            return
        }
        val chosen = accountId
        if (profile.accounts.none { it.id == chosen && it.canPayBills() }) {
            error = "Выберите рублёвый счёт без кредитного лимита и отметки «Накопления»."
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
        val outcome = state.edit { p ->
            if (old == null) {
                p.copy(loans = p.loans + saved)
            } else {
                p.copy(loans = p.loans.map { if (it.id == saved.id) saved else it })
            }
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            error = outcome.message
            return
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
            if (typed == null || typed.v <= 0L) {
                termsOk = false
                termsMessage = "Платёж должен быть больше нуля."
                return
            }
            typed
        }
        val record = LoanTerms(from, Bp(bp), pay)
        val outcome = state.edit { p ->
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
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            termsOk = false
            termsMessage = outcome.message
            return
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
        val outcome = state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withSkipMonth(month) else l })
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            skipOk = false
            skipMessage = outcome.message
            return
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
        val outcome = state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withGracePeriod(from, months) else l })
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            graceOk = false
            graceMessage = outcome.message
            return
        }
        graceOk = true
        graceMessage = graceSetMessage(from, months)
    }

    /** Снять период целиком. Так можно, только пока он не начался: прожитое не переписывается. */
    fun removeGrace() {
        val current = old ?: return
        val outcome = state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withoutGracePeriod() else l })
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            graceOk = false
            graceMessage = outcome.message
            return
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
        val outcome = state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withGracePeriod(from, months) else l })
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            graceOk = false
            graceMessage = outcome.message
            return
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
        val outcome = state.edit { p ->
            p.copy(loans = p.loans.map { l -> if (l.id == current.id) l.withoutSkipMonth(month) else l })
        }
        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
            skipOk = false
            skipMessage = outcome.message
            return
        }
        skipOk = true
        skipMessage = "Отсрочка на " + skipMonthTitle(month) + " снята: платёж вернулся в график."
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(if (isNew) "Новый кредит" else "Кредит", onClose) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                LoanField("Название", name, "loan-name") { name = it }
                val roll = workday ?: loanWorkdayDefault(name)
                KitCard {
                    KitTitle("Списание в выходной")
                    ChoiceChips(
                        options = listOf(false, true),
                        selected = roll,
                        label = { if (it) "Перенести" else "В тот же день" },
                        tag = { "loan-workday-" + it },
                        onPick = { workday = it; error = null },
                    )
                    KitLabel(if (roll) "В выходные и праздники банк спишет платёж в следующий рабочий день."
                        else "Платёж пройдёт по графику, даже в выходной или праздник.")
                    val contractDay = dayText.toIntOrNull()?.takeIf { it in 1..31 }
                    if (contractDay != null) {
                        val due = state.asOf.ym.day(contractDay)
                        val actual = loanDebitDate(due, roll)
                        if (actual != due) KitLabel("По договору " + dateText(due) + ", с переносом " + dateText(actual) + ".")
                    }
                    if (workday != null) {
                        KitRow("Авто по названию", value = if (loanWorkdayDefault(name)) "С переносом" else "По графику",
                            onClick = { workday = null })
                    }
                }
                if (old != null) {
                    if (workday != old.nextWorkday) {
                        KitButton("Сохранить изменения", Modifier.fillMaxWidth().testTag("loan-save-early"),
                            secondary = true, fullWidth = true) { save() }
                        error?.let { KitLabel(it, color = Kit.Danger) }
                    }
                    val summary = state.financeSnapshot?.loans?.firstOrNull { it.id == old.id }
                    if (summary != null) {
                        KitRow("Долг сегодня", value = rubText(summary.balanceOn) + " ₽")
                        KitLabel("Ниже сумма на начало расчёта. Если её изменить, график будет рассчитан заново.")
                    }
                }
                LoanField(if (isNew) "Остаток долга" else "Исходный остаток на " + dateText(old?.balanceOn ?: old?.startsOn ?: profile.startDate), balanceText, "loan-balance") { balanceText = it }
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
                if (kind == PaymentKind.DIFFERENTIATED) {
                    LoanField("Срок, сколько платежей осталось", termText, "loan-term") { termText = it }
                } else {
                    LoanField("Платёж в месяц", paymentText, "loan-payment") { paymentText = it }
                }
                LoanField("День платежа, число месяца", dayText, "loan-day") { dayText = it }
                LoanField(if (isNew || old?.issuedOn != null) "Дата выдачи" else "Дата выдачи, если известна", issuedText, "loan-issued") { issuedText = it }
                Text("Счёт списания", color = Kit.Muted, fontSize = KitType.Label.sp)
                if (profile.accounts.isEmpty()) KitLabel(ACCOUNT_FIRST)
                KitChipFlow {
                    profile.accountsInDisplayOrder().filter { it.canPayBills() }.forEach { acc ->
                        LoanChip(acc.name, accountId == acc.id, "loan-account-" + acc.id.v) {
                            accountId = acc.id
                            accountProblem = null
                        }
                    }
                }
                if (profile.accounts.any { !it.canPayBills() }) KitLabel("Для списаний подходят рублёвые счета без кредитного лимита и отметки «Накопления».")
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
                    KitLabel("Сначала добавьте счёт для платежей.")
                }


                com.wolfpaw.consigliere.ui.kit.RevealSection("Вид кредита и ипотека", "loan-type-options", initial = false) {
                    Text("Название в списке", color = Kit.Muted, fontSize = KitType.Label.sp)
                    ChoiceChips(
                        options = LoanView.values().toList(),
                        selected = view,
                        label = { loanViewLabel(it) },
                        tag = { "loan-view-" + it.name.lowercase() },
                        onPick = { view = it; error = null },
                    )


                    // Ипотека: отметка нужна вычету по процентам, без неё он не считается.
                    KitLabel("На расчёт не влияет. Вычет по процентам задаётся отдельно.")
                    Text("Учитывать проценты для вычета", color = Kit.Muted, fontSize = KitType.Label.sp)
                    ChoiceChips(
                        options = listOf(false, true),
                        selected = mortgage,
                        label = { if (it) "Да" else "Нет" },
                        tag = { "loan-mortgage-" + it },
                        onPick = { mortgage = it; error = null },
                    )
                    if (mortgage) KitLabel("Проверьте раздел «Вычет по ипотеке» в настройках бюджета.")
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Досрочное погашение", "loan-extra-options", initial = false) {
                    Text("Схема досрочки", color = Kit.Muted, fontSize = KitType.Label.sp)
                    ChoiceChips(
                        options = listOf<PrepayEffect?>(null, PrepayEffect.TERM, PrepayEffect.PAYMENT),
                        selected = prepayEffect,
                        label = { prepayEffectLabel(it) },
                        tag = { "loan-prepay-effect-" + (it?.name?.lowercase() ?: "common") },
                        onPick = { prepayEffect = it; error = null },
                    )
                    KitLabel("«Как в настройке» значит общее правило из листа «Досрочка».")

                    LoanField("День досрочки, число месяца", prepayDayText, "loan-prepay-day") { prepayDayText = it }
                    KitLabel("Пусто значит общий день из листа «Досрочка». Свой день нужен, когда банк принимает досрочку только в этот день.")
                    LoanField("Минимальная досрочка у банка, руб", prepayMinText, "loan-prepay-minimum") { prepayMinText = it }
                    val minimumNow = parseRubText(prepayMinText)
                    prepayMinimumHint(minimumNow ?: Kop(0))?.let { KitLabel(it) }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Срок, проценты и исходная сумма", "loan-schedule-info", initial = false) {
                    if (old != null) {
                        val savedLoan = state.financePlanSnapshot?.loans?.firstOrNull { it.id == old.id }
                        if (savedLoan != null) {
                            KitLabel("По сохранённому графику, с учётом досрочных платежей.")
                            val until = savedLoan.closedOn
                            KitRow("Погашение", value = if (until == null) "За пределами плана"
                                else monthTitle(until.m) + " " + until.y)
                            KitRow("Проценты в графике", value = rubText(savedLoan.totals.interest) + " ₽")
                        } else KitLabel("График недоступен. Проверьте сумму и счёт списания.")
                    } else {
                        val shown = hint
                        if (shown != null) KitLabel("Условия договора без будущих досрочек. План с досрочками виден в журнале.")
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

                    }

                    LoanField("Исходная сумма кредита, можно пусто", amountText, "loan-amount") { amountText = it }
                    if (old?.closedOn != null) LoanField("Дата закрытия из старой версии", closedText, "loan-closed") { closedText = it }
                    if (old?.closedOn != null) KitLabel("Если кредит действует, очистите дату закрытия.")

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
                    com.wolfpaw.consigliere.ui.kit.RevealSection("Ставка и платёж с даты", "loan-more-terms", initial = false) {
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
                    }
                    com.wolfpaw.consigliere.ui.kit.RevealSection("Изменения договора", "loan-more-history", initial = false) {
                        KitLabel(
                            "Заполните только изменившиеся поля. " +
                                "Ставка и платёж меняются отдельно.",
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
                        LoanField("Новый день платежа", loanHistDay, "loan-hist-day") { loanHistDay = it }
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
                            val any = loanHistDay.isNotBlank() ||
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
                                            from = from, day = dayV,
                                            prepayDay = prepayDayV, prepayMinimum = prepayMinV, mortgage = loanHistMortgage,
                                        )
                                        val outcome = state.edit { p ->
                                            p.copy(loans = p.loans.map { l -> if (l.id == old.id) l.withLoanChange(change) else l })
                                        }
                                        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
                                            loanHistOk = false
                                            loanHistMsg = outcome.message
                                        } else {
                                            loanHistDate = ""
                                            loanHistDay = ""
                                            loanHistPrepayDay = ""
                                            loanHistPrepayMin = ""
                                            loanHistMortgage = null
                                            loanHistOk = true
                                            loanHistMsg = "Запись с " + dateText(from) + " добавлена. Прошлые месяцы не пересчитаны."
                                        }
                                    }
                                }
                            }
                        }
                    }
                    com.wolfpaw.consigliere.ui.kit.RevealSection("Пропустить платёж", "loan-more-skip", initial = false) {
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
                    }
                    com.wolfpaw.consigliere.ui.kit.RevealSection("Кредитные каникулы", "loan-more-grace", initial = false) {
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
                    }
                    if (prepayLinks > 0) {
                        KitLabel(
                            "С договором связаны разовые операции (" + prepayLinks +
                                "). Сначала проверьте их в ленте «Деньги».",
                            color = Kit.Warn,
                        )
                        val linked = profile.oneOffs.filter { it.loan == old?.id }.sortedBy { it.date }
                        linked.take(3).forEach { KitLabel(dateText(it.date) + " · " + it.title.ifBlank { "Досрочное погашение" }) }
                    } else {
                        EditButton("Удалить кредит", "loan-delete", Modifier.fillMaxWidth(), danger = true) {
                            askDelete = true
                        }
                    }
                }
            }
        }

        if (askDelete) {
            val groups = profile.loanQueues.filter { queue -> old != null && old.id in queue.loans }
            val effects = buildString {
                append("Договор и его график будут удалены. Для погашенного кредита лучше записать полное погашение.")
                if (groups.isNotEmpty()) {
                    append(" Договор исчезнет из групп: ")
                    append(groups.joinToString { "«" + it.name + "»" })
                    append(". Остальные кредиты сохранят порядок.")
                    if (groups.any { it.loans.size == 1 }) append(" Пустые группы исчезнут из очереди целей.")
                }
            }
            KitConfirm(
                tag = "loan-delete-dialog",
                title = "Удалить кредит «" + (name.trim().ifBlank { old?.name ?: "Кредит" }) + "»?",
                sub = effects,
                confirmTag = "loan-delete-confirm",
                cancelTag = "loan-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    val id = old?.id
                    askDelete = false
                    if (id != null) {
                        val outcome = state.edit { p -> p.withoutLoan(id) }
                        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else onClose()
                    }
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
    moveOnWeekend: Boolean = false,
): PayoffHint {
    if (kind == PaymentKind.DIFFERENTIATED && termMonths < 1) {
        return PayoffHint(null, Kop(0), "Введите срок: без него дифференцированный платёж не считается.")
    }
    if (balance.v <= 0L) {
        return PayoffHint(monthTitle(from.m) + " " + from.y, Kop(0), null, payment, payment)
    }
    val probe = com.wolfpaw.consigliere.core.finance.financeLoanProbe(
        Loan(id = com.wolfpaw.consigliere.core.model.LoanId("probe"), name = "Проба",
            balance = balance, rateBp = rateBp, payment = payment, day = day.coerceIn(1, 31),
            termMonths = termMonths, kind = kind, startsOn = startsOn, nextWorkday = moveOnWeekend,
            skipMonths = skipMonths, graceFrom = graceFrom, graceMonths = graceMonths),
        from,
    )
    val monthInterest = probe.firstInterest
    if (kind == PaymentKind.ANNUITY && payment.v <= monthInterest.v) {
        return PayoffHint(
            end = null,
            over = Kop(0),
            problem = "Проценты за первый месяц " + rubText(monthInterest) +
                "\u00A0₽. С таким платежом остаток не уменьшается, кредит не закроется.",
        )
    }
    val end = probe.end ?: return PayoffHint(
        null, probe.interest, "За 50 лет кредит не закроется. Проверьте платёж.", probe.first, probe.last,
    )
    return PayoffHint(monthTitle(end.m) + " " + end.y, probe.interest, null, probe.first, probe.last)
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
    val cleaned = text.trim().removeSuffix("%").trim().replace(',', '.')
    if (cleaned.isEmpty() || cleaned.any { !it.isDigit() && it != '.' }) return null
    val parts = cleaned.split('.')
    if (parts.size > 2 || parts.getOrNull(1).orEmpty().length > 2) return null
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

/** При выключенных взносах движок не проверяет состав очередей. Удаляем ссылки сразу. */
internal fun Profile.withoutLoan(id: LoanId): Profile {
    require(loans.any { it.id == id } && oneOffs.none { it.loan == id })
    val emptySteps = loanQueues.filter { id in it.loans && it.loans.all { member -> member == id } }
        .map { "queue:" + it.id }.toSet()
    return copy(
        loans = loans.filterNot { it.id == id },
        loanQueues = loanQueues.map { if (id in it.loans) it.copy(loans = it.loans.filterNot { member -> member == id }) else it },
        goalOrder = goalOrder.filterNot { it in emptySteps },
        prepayOrder = prepayOrder.filterNot { it == id },
        displayOrder = displayOrder.mapValues { (key, values) ->
            if (key == DisplayList.LOANS) values.filterNot { it == id.v } else values
        },
    )
}
