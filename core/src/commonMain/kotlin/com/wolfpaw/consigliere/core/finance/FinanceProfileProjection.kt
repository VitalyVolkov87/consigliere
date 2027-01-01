package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.ClosedPart
import com.wolfpaw.consigliere.core.model.OneOff
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OpSource
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.cashAccountId
import com.wolfpaw.consigliere.core.model.observationOrder

/** Начало месяца [this] со сдвигом [n] месяцев (n >= 0). */
internal fun YearMonth.shiftBy(n: Int): YearMonth {
    val z = y * 12 + (m - 1) + n
    return YearMonth(z / 12, z % 12 + 1)
}

/**
 * Входы первого среза, уже порождённые из Profile и asOf. Ни одно поле не взято из старого
 * расчёта: календарь это только Bill, ручные операции и разовые покупки, сверки это
 * FinanceLedger по наблюдениям, а деньги считаны из startMoney, наблюдений и движений.
 */
internal data class FinanceProfileProjection(
    val gaps: List<FinanceGap> = emptyList(),
    val calendar: FinanceCalendar = FinanceCalendar(emptyList()),
    val ledgerMoves: List<FinanceMove> = emptyList(),
    val bankEvents: List<FinanceOperation> = emptyList(),
    val checkpoints: List<FinanceCheckpoint> = emptyList(),
    val checks: List<FinanceCheckRow> = emptyList(),
    val spentByMonth: Map<YearMonth, Kop> = emptyMap(),
    val financedByMonth: Map<YearMonth, Kop> = emptyMap(),
    val financedByDate: Map<Date, Kop> = emptyMap(),
    val routedByMonth: Map<YearMonth, Kop> = emptyMap(),
    val cashReserves: List<FinanceMove> = emptyList(),
    val buysByMonth: Map<YearMonth, Kop> = emptyMap(),
    /** Траты по дням: чтобы разнести потраченное по частям закрытого месяца. */
    val spentByDate: Map<Date, Kop> = emptyMap(),
    /** Закрытые части месяца из Profile.closedParts: лимит части заморожен, её границы сохраняются. */
    val closedPartsByMonth: Map<YearMonth, List<ClosedPart>> = emptyMap(),
    val opening: Kop? = null,
    val onAccounts: Kop? = null,
    val accounts: List<FinanceSnapshotAccount> = emptyList(),
    val plannedSpends: Map<YearMonth, List<FinancePlannedSpend>> = emptyMap(),
    val salaryPayments: List<FinanceSalaryPayment> = emptyList(),
    /** Расчётные листки работ по месяцам начисления из того же генератора, что и выплаты. */
    val payslips: List<FinancePayslip> = emptyList(),
    val loans: List<FinanceLoanSummary> = emptyList(),
    val loanSchedule: List<FinanceLoanScheduleRow> = emptyList(),
    val cards: List<FinanceCardSummary> = emptyList(),
    val cardSchedule: List<FinanceCardScheduleRow> = emptyList(),
    /** Долг карты перед платежом цели по месяцам: нужда ступени погашения долга карты. */
    val cardGoalNeed: Map<YearMonth, Map<String, Kop>> = emptyMap(),
    val cardGraceDue: List<FinanceCardGraceDue> = emptyList(),
    val cardGraceDeadlines: List<FinanceCardGraceDue> = emptyList(),
    val cardPayments: List<FinanceCardPayment> = emptyList(),
    val cardCashback: List<FinanceCardCashback> = emptyList(),
    val receipts: List<FinanceReceipt> = emptyList(),
    val seriesEntries: List<FinanceSeriesEntry> = emptyList(),
    val payslipFacts: List<FinancePayslipFact> = emptyList(),
    val withholdingLines: List<FinanceWithholdingLine> = emptyList(),
    val deductionYears: List<FinanceDeductionYear> = emptyList(),
    /** Остатки счетов с галочкой накоплений на конец каждого месяца окна. */
    val capitalSavings: Map<YearMonth, Kop> = emptyMap(),
)

/** Только для проходов одного calculateWindow. Данные не переживают смену профиля или даты. */
internal class ProjectionInputs(val profile: Profile, val asOf: Date, val window: FinanceWindow) {
    private val last by lazy(LazyThreadSafetyMode.NONE) { asOf.ym.shiftBy(window.calculationMonths - 1) }
    val payroll by lazy(LazyThreadSafetyMode.NONE) { profileWorkIncome(profile, profile.startMonth, last, asOf) }
    val series by lazy(LazyThreadSafetyMode.NONE) { profileSeries(profile, profile.startMonth, asOf.ym, last) }
    val receipts by lazy(LazyThreadSafetyMode.NONE) { profileReceipts(profile, profile.startMonth, asOf.ym, last) }
    // Назначения на погашение карт могут меняться на каждом шаге очереди.
    // Повторно используем только расчёт без таких целей и платежей.
    val ordinaryCards by lazy(LazyThreadSafetyMode.NONE) {
        profileCreditCards(profile, profile.startMonth, asOf.ym, asOf, last, scheduled = series.cardPayments)
    }
}

/**
 * Проекция Profile в чистые входы Finance* без старого Engine.
 *
 * ## Что поддерживается
 *
 * - Окно: месяц [asOf] и [FinanceWindow.months] месяцев вперёд; ограничитель каждого месяца
 *   смотрит [FinanceWindow.span] месяцев. Календарь строится на `months + span - 1` месяцев.
 * - Один счёт или несколько: виды CASH, ACCOUNT, DEPOSIT, DEBIT_CARD, WALLET, BROKER (и кредитная
 *   карта в границах следующего пункта); вид не решает, свободные это деньги или накопления, за это
 *   отвечает галочка. Валюта RUB; ставка 0, без кэшбэка, истории изменений, долга и лимита.
 *   Идентификаторы счетов уникальны. Галочка накоплений у обычного счёта поддержана: такой счёт
 *   остаётся в счетах снимка со своим остатком, но его деньги не входят ни в свободные деньги,
 *   ни в жизнь, ни в доступное на счетах.
 * - Начало плана это первое число месяца `startDate` (месячный план; день внутри месяца границей
 *   не является). При одном счёте его начальный остаток это `startMoney` (старые профили хранят
 *   начало только там), а у единственного счёта с галочкой накоплений его `Account.balance`.
 *   При нескольких счетах начальный остаток каждого это его `Account.balance` (и `debt` карты),
 *   а `startMoney` обязан быть суммой остатков свободных счетов, без накоплений: так его считает
 *   мастер; иначе `OPENING_UNKNOWN`. Начальный остаток это срез на начало плана: наблюдения позже
 *   сравниваются с ним как сверка.
 * - Наблюдения это срезы на конец дня D; для FinanceLedger они лежат на начале дня D + 1.
 *   Срез может быть частичным: отсутствующий в нём счёт не обнуляется, а сохраняет последнее
 *   известное значение (так же считает FinanceLedger). Из нескольких наблюдений счёта за день
 *   действует последнее по observationOrder. Даты от первого числа месяца старта до [asOf].
 * - Любое число Bill: идентификаторы уникальны, базовая сумма и суммы истории `terms`
 *   положительны, счёт либо обычный из среза (не кредитная карта), либо не задан. Платёж без
 *   счёта это общая сумма месяца: строка календаря и платежи месяца его видят, а остатки счетов
 *   он не двигает (так мастер создаёт коммуналку). Платёж идёт в каждый
 *   активный месяц по правилам Bill.active: `from` и `until` включительно, `every` от якоря
 *   `from` (январь 2000 без `from`). День платежа зажимается по длине месяца, сумма берётся
 *   на дату платежа по истории `terms`, платежи раньше `profile.startDate` не входят.
 * - Операции пользователя и строки выписки с сохранённым происхождением: SPEND с отрицательной суммой, INCOME и REFUND с
 *   положительной, TRANSFER с отрицательной суммой, `to` на другой поддерживаемый счёт, без
 *   комиссии. REFUND с `refundOf` ссылается на SPEND этого профиля. Даты от месяца старта до
 *   [asOf]. RECONCILE, FEE, IMPORT, будущие даты и `ratePpm != 0` - gap; операции с кредитной
 *   картой разбирает генератор карт (включая снятие и комиссию в `fee`).
 * - Заранее записанная трата: SPEND обычного (не кредитного) счёта с датой позже [Op.recordedAt].
 *   Это такой же план месяца, как OneOff SPEND (решение владельца 20.12): сумма входит в
 *   `spentByMonth` через покупки месяца, строка `oneoff:op:<id>` есть в календаре и в
 *   `plannedSpends`, но не в ручных операциях, поэтому считается ровно один раз и до своей даты,
 *   и после неё. Дата обязана быть внутри показанного окна; иначе - gap. Остальные будущие даты
 *   (и будущий доход/перевод) по-прежнему дают `OPERATION_OUT_OF_SLICE`.
 * - Разовые записи раньше первого числа месяца старта в план не входят и молча пропускаются:
 *   это прошлое до начала расчёта, как и в старом плане.
 * - OneOff `SPEND`: сумма положительна, счёт задан, дата внутри показанного окна. Для
 *   поддерживаемой кредитной карты ещё `CARD_PAY` с суммой (не полное погашение) со счёта-источника.
 *   `INCOME`: сумма положительна, счёт получения `to` обычный из среза и не кредитная карта,
 *   лишних полей нет; без `to` доход падает на «Наличные» ([Profile.cashAccountId]); если
 *   такого счёта в профиле нет, это gap. Доход приходит в свою дату и входит в календарь, книгу и снимок.
 *   PREPAY и полное погашение - gap.
 * - Работа: одна, счёт задан и входит в счета; пятидневка или шестидневка без почасовой оплаты.
 *   История графика `Job.scheduleHistory` действует с первого числа своего месяца (до первой
 *   записи - первая). Условия работы могут меняться по датам; аванс
 *   за дни 1-15, долей или суммой; день выплаты, перенос с выходного и декабрьский день
 *   зарплаты поддержаны. Отпуска уменьшают отработанные дни оклада и аванса, отпускные
 *   считаются по среднему заработку (ст. 139 ТК, ПП 922), оплачиваемым календарным дням без
 *   праздников, приходят за 3 дня до начала с переносом с выходного и входят в основную базу
 *   НДФЛ по дате выплаты. Разовая гарантированная премия и работа в выходной поддержаны.
 *   Регулярные гарантированные премии без даты выплаты приходят с зарплатой в свои месяцы:
 *   фиксированная сумма или процент от оклада, «за отработанные» и признак коэффициентов
 *   учтены. Сверхурочные в рабочий день оплачиваются по ст. 152 ТК и входят в базу коэффициентов.
 *   Правки календаря [Profile.calendarEdits] меняют рабочие дни и норму часов, а с ними оклад,
 *   аванс, отпускные и перенос дней выплат. Отпуск без сохранения уменьшает отработанные дни
 *   оклада и аванса. Приём внутри среза и увольнение [Job.endedOn] поддержаны: дни после
 *   последнего рабочего дня не оплачиваются, отпуск и больничный обрезаются, аванс раньше дня
 *   увольнения не платится, а зарплата приходит не позже последнего рабочего дня (ст. 140 ТК).
 *   Сменный и вахтовый график, почасовая оплата и часовые ставки дают gap.
 *   НДФЛ - накопленная база года по прогрессивной шкале
 *   (13/15/18/20/22 основной и 13/15 районной); базы до начала учёта `baseMain`/`baseDistrict`
 *   берутся, если учёт начат не с января и работа шла до него, иначе не действуют.
 *   Доходы идут на счёт работы в календарь, книгу, сверки и доступность.
 * - Кредиты: один или несколько простых кредитов со счётом из среза; аннуитет или
 *   дифференцированный платёж, ставка и история ставок, история платежа, срок, день платежа и
 *   `startsOn`. Проценты, тело и остаток считает FinanceCalendarDebt. Обычный платёж, досрочка
 *   снежного кома (`snowball == true`, день `prepayDay` 1..31) и регулярная сумма `prepay` с
 *   месяца `prepayFrom` идут в календарь, книгу, сверки и доступность; остаток на дату и строки
 *   графика есть в снимке. Порядок долгов задаёт `strategy`: `custom` по списку `prepayOrder` и
 *   дальше по профилю, `rate` по самой высокой ставке, `small` по меньшему остатку, `free` по
 *   меньшему числу месяцев до закрытия. Общая схема `prepayEffect` (срок или платёж) и своя
 *   схема, день и минимум досрочки у кредита сильнее общего. Отсрочки, каникулы,
 *   рефинансирование и история изменений [Loan.changes] кроме дня и минимума досрочки дают
 *   `LOAN_OUT_OF_SLICE`.
 * - Кредитные карты: рублёвая карта без накоплений и ставки на свои деньги; условия
 *   известны, история ставки/минимума, лимита и кэшбэка счета поддержана, льгота всех режимов и льгота
 *   снятия поддержаны, есть полное погашение, снятие наличных, перевод с карты и кэшбэк. Строк банка и выписок нет. Долг на начало входит группой
 *   FinanceCredit, свои деньги карты в счета и книгу, кэшбэк гасит долг и излишек даёт свои
 *   деньги карты.
 *   Проценты считаются по ставке из условий (база 365) на границах месяцев и на дату снимка.
 *   В снимке есть `cards`, `cardSchedule` и `cardGraceDue` (сроки льготы в пределах 14 дней);
 *   минимум выписки не считается без её долга. Выписки, строки банка, возврат
 *   и доход дают `CREDIT_CARD_OUT_OF_SLICE`. Наблюдение карты на конец дня меняет её свои
 *   деньги и долг с этой даты (долг расхождения становится правкой), прошлое не переписывается.
 * - Доходы сверх работы: источники дохода [Profile.incomes] с историей изменений, ставкой налога
 *   и счётом; приходят полной суммой в свой день, налог отдельной строкой 28-го числа
 *   следующего месяца со счёта источника. Пенсии [Profile.pensions] с индексациями по датам
 *   доставки, без налога. Всё это даёт `INCOME_OUT_OF_SLICE`, если счёт не задан или вне среза.
 *   Разовые доходы [OneOffKind.INCOME] входят сюда же. Подробности у profileReceipts.
 * - Серии повторов: версии условий [SeriesVersion] с полуинтервалом действия по исходной дате,
 *   сеткой месяцев `anchorMonth`/`everyMonths`, зажатием дня по месяцу и своим шагом в днях
 *   `everyDays` от первой записи серии; исключения [SeriesException] `SKIP` и `REPLACE`
 *   по исходной дате. Вхождения траты и дохода дают строки календаря и операции книги, перевод
 *   с фиксированной суммой двигает деньги между своими счетами. Ссылки
 *   `series:<id>:<исходная дата>`, в снимке они лежат в `seriesEntries`. Режим
 *   `COVER_SHORTFALL` зависит от остатков. Погашение карты проходит через расчёт долга. Пересечения версий дают
 *   `SERIES_OUT_OF_SLICE`. Подробности у profileSeries.
 * - Факты строк [Profile.facts]: сумма и дата плановой строки (Bill, серия, зарплата, кредит,
 *   доход, пенсия, налог, разовый доход или трата) заменяются фактом, нулевой факт убирает
 *   строку. Ключи старого файла без месяца дополняются месяцем плановой даты, старый ключ
 *   премии без названия находит премию этого дня. Факт меняет деньги, а не начисление:
 *   оклад, НДФЛ и график кредита остаются расчётными, расхождение покажет сверка. Факты на
 *   переводы, кредитные карты, кэшбэк, проценты и вычет дают `FACT_OUT_OF_SLICE`.
 * - Факты расчётных листков [Profile.payslipFacts]: строки документа, НДФЛ и выплаты месяца
 *   переносятся в снимок ([FinanceSnapshot.payslipFacts]) как данные экрана «Листок». Деньги
 *   они не меняют: листок-факт показывается вместо расчётного листка, а календарь и выплаты
 *   идут по условиям работы и фактам плановых строк. Дубль месяца одной работы даёт
 *   `PAYSLIP_FACT_OUT_OF_SLICE`; листки до начала плана и после горизонта допустимы, как
 *   история документа.
 * - Закрытые части месяца [Profile.closedParts]: снимок прошлого. Части до окна и за
 *   горизонтом расчёта - история, на снимок не влияют. В окне поддерживается закрытая часть,
 *   которая уже закончилась к [asOf] и лежит внутри одного месяца: её границы сохраняются, а
 *   лимит `allotted` заморожен и не отменяется ни ёмкостью, ни нехваткой. Жизнь месяца не ниже
 *   суммы закрытых частей, открытые промежутки делят остаток по дням; потраченное и покупки
 *   разносятся по датам своих частей. Закрытая часть, которая ещё не закончилась, пересекает
 *   начало окна, выходит за месяц, повторяется или пересекается с другой, даёт
 *   `PROFILE_FIELD_OUT_OF_SLICE`.
 * - Удержания из выплат [Profile.withholdings] поддержаны: доля с каждой выплаты, твёрдая сумма
 *   раз в месяц, порядок удержаний и один предел на выплату (70% при алиментах, иначе 50%,
 *   ст. 138 ТК). База это заработок (аванс, зарплата, премии, отпускные, больничные) и пенсия;
 *   аренда, кэшбэк и проценты не удерживаются. Удержанное идёт отдельной строкой календаря
 *   `withhold:<id>:<выплата>` и проводкой с того счёта, куда пришла выплата; начисление и доход
 *   не переписываются. Строки с удержанным и непокрытым есть в [FinanceSnapshot.withholdings].
 * - Выравнивание поддержано в обоих режимах ТЗ 7.2 и 7.3: `alignMoney = false` и записи
 *   `alignTerms` с `false` ведут месяц без выравнивания (L = max(0, X - Z), `FinanceBalance.unalignedLimit`),
 *   `true` и отсутствие выбора - ровная жизнь по 12-месячному окну. Даты `alignTerms` действуют
 *   со своего месяца; у старого одиночного `alignMoney` граница та же, что в `alignTimeline`.
 *   Остальные параметры: уровни, минимумы, подушки, накопления, налоги, валютные курсы, вложения,
 *   свои цели - по умолчанию или пусты. День досрочки `prepayDay` (1..31),
 *   ежемесячная сумма `prepay` с месяца `prepayFrom`, её схема `prepayEffect` и стратегии
 *   `custom`/`rate`/`small`/`free` со своим порядком `prepayOrder` поддержаны. Явный выбор
 *   `fixedSide = FixedSide.PREPAY`
 *   поддержан: жизнь идёт по расчёту, а записанный `levelTerms` при нём на числа не действует
 *   (желаемый уровень не берётся). Записанный `levelTerms` и выбор `fixedSide = LIFE` держат
 *   уровень жизни: месяц тратит записанную сумму, а не ёмкость (`FinanceBalance.walkMonths`,
 *   `FinanceEngine.financeLevels`); в первый неполный месяц сумма делится по дням.
 *   Части месяца режутся по датам выплат работ (аванс и зарплата из последних условий, без
 *   переноса с выходного), а свой список `periodDays` заменяет эти даты. Минимальный остаток
 *   на жизнь `minFreeTerms` поддержан: это нижняя граница тревоги, а не перекройка плана.
 *   Часть с покупкой получает P + долю минимума по своим дням, недостающее перераспределяется
 *   из превышения других частей; остаток непокрытого виден в `FinanceWorkingResult.minShortfall`.
 *   Политика остатка `remainderPolicy` поддержана для `NONE`, `PREPAY` и `SAVINGS`: остаток
 *   `PREPAY` уходит в досрочку графика кредитов, остаток `SAVINGS` приходит готовым входом
 *   [savingsTransfers] и становится переводом на счёт накоплений (`FinanceEngine.kt`). Политика
 *   нехватки `shortagePolicy` поддержана для
 *   `CUT_LIFE` и `CUT_PREPAY`: FinanceEngine считает потолок регулярной досрочки по пробному
 *   проходу (`FinanceShortage.kt`) и передаёт его сюда входом `prepayCap`.
 * - Косметические поля (имя, заметка, категория, цвет, тема, порядок показа, подсказки) не
 *   влияют на числа. Старый порог перерасхода не применяется. `allocSide` это тоже запись выбора человека для экрана «Закрепить сумму», а не
 *   отдельный расчёт: старый движок её не читает, числа задают `goalsBudget`, `goalsFrom` и
 *   `growth`. Поэтому `GOALS` и `LIFE` принимаются без gap и снимок не меняют.
 * - Очереди досрочного погашения и свои цели поддержаны: `loanQueues`, `goalOrder` из ключей
 *   `queue:<id>` и `goal:<id>`, `goalsFrom`, `goalsBudget` и `growth` (NONE, FREED, AFTER_CLOSE).
 *   Сумма на цели делится по порядку ступеней, порядок кредитов внутри очереди задаёт
 *   `LoanQueue.strategy` (`rate`, `small`, `free`, иначе состав), а назначения месяца становятся
 *   адресной досрочкой `FinanceCalendarPrepayPlan.assigned`. Взносы своих целей приходят сюда
 *   готовыми `goalAssigned` и становятся календарём, операциями книги и движением счёта цели.
 *   Прирост считается по базовому графику без адресной досрочки; `goalCuts` уменьшают сумму на
 *   цели своего и следующих месяцев. Разбор и проверка этих полей живут в `financeQueuePlan`;
 *   подушка и накопления по-прежнему дают blocking gap.
 *
 * Всё остальное не игнорируется: [FinanceProfileProjection.gaps] содержит FinanceGap с
 * blocking=true и кодом, а calculate возвращает пустой снимок.
 *
 * ## Пустые месяцы
 *
 * FinanceBalance.ceiling требует, чтобы в каждом месяце окна выравнивания было хотя бы одно
 * движение. Месяц, в котором нет плановых движений (Bill, ручного дохода, дохода сверки и
 * разовой покупки), получает явную нулевую строку `finance:empty:<ym>` на последний день.
 * Это не трата и не выдуманные деньги: сумма 0 не меняет остаток, не попадает в доходы или
 * платежи и не меняет доход сверки. По правилу ограничителя конец такого месяца даёт ту же
 * границу floor(остаток / число прошедших месяцев), что уже дал конец предыдущего месяца;
 * поэтому явный ноль даёт ровно ту же максимальную ровную сумму, как если бы ограничитель
 * просто пропустил пустой месяц. Без такой строки FinanceBalance падает с require.
 */
internal fun projectFinance(
    profile: Profile,
    asOf: Date,
    window: FinanceWindow,
    queueMode: FinanceLoanMode = FinanceLoanMode.NORMAL,
    queueAssigned: Map<YearMonth, Map<String, Kop>> = emptyMap(),
    /**
     * Потолок регулярной досрочки по месяцам от политики нехватки (`CUT_LIFE`/`CUT_PREPAY`):
     * его считает FinanceShortage по пробному проходу и передаёт сюда как вход того же расчёта.
     * Пустая карта значит полную досрочку; в режимах дороги целей регулярной досрочки нет.
     */
    prepayCap: Map<YearMonth, Kop> = emptyMap(),
    /**
     * Остаток месяца политики PREPAY по месяцам: отдельный бюджет досрочки, который считает
     * FinanceEngine проходами. Пустая карта значит «остаток в досрочку не идёт».
     */
    remainder: Map<YearMonth, Kop> = emptyMap(),
    /**
     * Взносы своих целей по месяцам из дороги цели (`FinanceGoalRoad.goalsByMonth`): цель, дата,
     * сумма. Взнос это перевод на счёт цели: он становится строкой календаря, операцией книги и
     * движением счёта, поэтому уменьшает остаток месяца и доступность, но не доход и не трату.
     */
    goalAssigned: Map<YearMonth, List<FinanceGoalMove>> = emptyMap(),
    /** Карты с активной целью погашения долга и её платежи по месяцам из дороги целей. */
    cardGoalIds: Set<String> = emptySet(),
    cardAssigned: Map<YearMonth, Map<String, Kop>> = emptyMap(),
    /**
     * Остаток месяца политики SAVINGS по месяцам: сколько перевести на счёт накоплений последним
     * днём месяца. Считает FinanceEngine проходами до совпадения. Каждый перевод это строка
     * календаря `remainder:<месяц>` и перевод в книге со счёта на счёт: капитал не меняется,
     * а свободные деньги месяца уменьшаются на переведённое.
     */
    savingsTransfers: Map<YearMonth, Kop> = emptyMap(),
    shared: ProjectionInputs = ProjectionInputs(profile, asOf, window),
): FinanceProfileProjection {
    val gaps = ArrayList<FinanceGap>()

    fun gap(code: FinanceGapCode, detail: String, month: YearMonth? = null) {
        gaps += FinanceGap(code = code, blocking = true, month = month, detail = detail)
    }

    fun unsupported(name: String, condition: Boolean) {
        if (condition) gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, name)
    }

    if (window.months < 1 || window.span < 1 || window.months > 240 || window.span > 240 ||
        window.months + window.span - 1 > 480
    ) {
        gap(FinanceGapCode.WINDOW_INVALID, "months=${window.months}, span=${window.span}")
    }
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())

    val planStart: YearMonth = profile.startMonth
    val walkStart: YearMonth = asOf.ym
    val walkLast: YearMonth = walkStart.shiftBy(window.months - 1)
    val calcLast: YearMonth = walkStart.shiftBy(window.calculationMonths - 1)
    val firstDate: Date = planStart.first

    if (asOf < profile.startDate || walkStart < planStart) {
        gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "startDate позже asOf")
    }

    val accounts: List<Account> = profile.accounts
    if (accounts.isEmpty()) gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "нет счетов")
    val cardAccountIds = accounts.filter { it.kind == Account.Kind.CREDIT_CARD }.mapTo(HashSet()) { it.id.v }
    val accountIds = HashSet<String>()
    for (a in accounts) {
        if (!accountIds.add(a.id.v)) gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "повтор id ${a.id.v}")
        if (a.kind == Account.Kind.CREDIT_CARD) continue
        // Вид счёта не решает, свободные это деньги или накопления: это делает галочка savings.
        // Вклад, кошелёк и брокерский счёт это такие же обычные счета, как расчётный и дебетовая
        // карта: старый расчёт брал их по holdsFreeMoney, а мастер создаёт вклады и карты.
        // Условия кредитной карты проверяет отдельный счёт карт, сюда он не попадает.
        // Галочка накоплений поддержана: счёт остаётся обычным счётом снимка, а его свои деньги
        // на дату расчёта считаются уже отложенными для ступени накоплений в дороге целей.
        if (a.currency != "RUB") gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "счёт ${a.id.v}: валюта ${a.currency}")
        // Ставка на остаток поддержана: проценты и налог считает financeBalanceInterest.
        for (change in a.changes) {
            if (change.limit != null || change.savings != null || change.currency != null) {
                gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "счёт ${a.id.v}: история изменений")
            }
        }
        if (a.debt.v != 0L) gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "счёт ${a.id.v}: долг")
        if (a.limit.v != 0L) gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "счёт ${a.id.v}: лимит")
        if (a.card != null) gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "счёт ${a.id.v}: условия карты")
    }
    val singleAccount = accounts.size == 1
    // У нескольких счетов начало берётся из их остатков, а startMoney обязан быть суммой
    // остатков свободных счетов (без накоплений): так его считает мастер. У единственного счёта
    // startMoney остаётся опорным числом: старые профили и тесты хранят начало только в нём.
    if (!singleAccount) {
        val freeBalance = accounts.filter { !it.savings }.sumOf { it.balance.v }
        if (profile.startMoney.v != freeBalance) {
            gap(
                FinanceGapCode.OPENING_UNKNOWN,
                "startMoney ${profile.startMoney.v} не равен сумме остатков свободных счетов $freeBalance",
            )
        }
    }
    val savingsIds = accounts.filter { it.savings }.mapTo(HashSet()) { it.id.v }

    // Закрытые части месяца: снимок прошлого. Части до окна (и до начала плана) - история, в
    // окне их не видно; части за горизонтом расчёта на окно не влияют. В окне поддерживается
    // закрытая часть, которая уже закончилась к asOf и лежит внутри одного месяца: она задаёт
    // свои границы и замороженный лимит, а открытые промежутки становятся частями по дням.
    val closedPartsByMonth = LinkedHashMap<YearMonth, MutableList<ClosedPart>>()
    val closedStarts = HashSet<Date>()
    for (c in profile.closedParts) {
        if (c.start > c.end) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: начало ${c.start} позже конца ${c.end}")
            continue
        }
        if (c.start.ym != c.end.ym) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: часть ${c.start}..${c.end} выходит за месяц")
            continue
        }
        if (c.allotted.v < 0L) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: allotted ${c.allotted.v}")
            continue
        }
        if (c.end < walkStart.first || c.start > calcLast.last) continue
        if (c.start < walkStart.first) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: часть ${c.start}..${c.end} пересекает начало окна")
            continue
        }
        if (c.start.ym == profile.startDate.ym && c.start < profile.startDate) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: часть ${c.start}..${c.end} раньше начала плана ${profile.startDate}")
            continue
        }
        if (!closedStarts.add(c.start)) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: повтор начала ${c.start}")
            continue
        }
        if (c.end >= asOf) {
            gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: часть ${c.start}..${c.end} ещё не закончилась к $asOf")
            continue
        }
        closedPartsByMonth.getOrPut(c.start.ym) { ArrayList() } += c
    }
    for ((ym, list) in closedPartsByMonth) {
        val sorted = list.sortedBy { it.start }
        for (i in 1 until sorted.size) {
            if (sorted[i].start <= sorted[i - 1].end) {
                gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "closedParts: части $ym пересекаются")
            }
        }
    }

    // Свои цели и накопления поддержаны: активные ступени из goalOrder разбирает financeQueuePlan,
    // а их взносы приходят сюда готовыми [goalAssigned]. Неактивная цель денег не получает и на
    // числа не влияет, как в старом порядке ленты; инфляция остаётся режимом показа и план не меняет.
    // Записанный уровень жизни и выбор «жизнь» (FixedSide.LIFE) держат сумму жизни вручную:
    // месяц тратит записанный уровень, а не ёмкость. При явной фиксированной досрочке (PREPAY)
    // запись остаётся в профиле, но на числа не действует (старое правило fixedSideNow).
    // Своя жизнь, своя сумма и срок подушки считаются в FinanceCushion снимка: это не меняет
    // деньги месяца, а только складывает его постоянные платежи и жизнь. В ленту целей подушка
    // по-прежнему не входит: порядок с ключом "cushion" даёт gap в financeQueuePlan.
    // savingsMode, savingsTarget и savingsUntil разбирает financeQueuePlan: накопления в дороге
    // знают сумму (SUM) или дату (DATE), а поле другого режима старый расчёт не читает.
    // savingsAccount выбирает копилку для политики остатка SAVINGS: без такой политики поле
    // на числа не влияет и блокировать снимок не должно.
    // Политика остатка поддержана: PREPAY уходит в досрочку проходами FinanceEngine, SAVINGS
    // приходит сюда готовыми переводами [savingsTransfers] (FinanceRemainder.kt).
    if (profile.prepay.v < 0L) {
        gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "prepay ${profile.prepay.v}: отрицательная досрочка")
    }
    if (profile.prepayDay !in 1..31) {
        gap(FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, "prepayDay ${profile.prepayDay}")
    }
    // Снежный ком выключен: FinanceCalendarDebt уже умеет не добавлять freed в досрочку.
    // Освободившиеся платежи при freedToSavings уходят переводом на счёт накоплений ниже.
    unsupported("strategy", profile.strategy !in setOf("custom", "rate", "small", "free"))
    // goalBlocks это поле старых файлов до схемы 59: активные цели живут в goalOrder, а старый
    // движок goalBlocks не читает. Принимаем его без gap, как allocSide и mainChanges: числа
    // снимка от него не меняются.
    // Порядок целей, очереди кредитов, свои цели, накопления, goalsFrom, goalsBudget и growth
    // разбирает financeQueuePlan в FinanceEngine до этой проекции; подушка пока даёт blocking gap там же.
    // Политику нехватки `CUT_LIFE` и `CUT_PREPAY` применяет FinanceShortage в FinanceEngine:
    // сюда приходит уже посчитанный потолок досрочки [prepayCap]. Неизвестное имя политики
    // даёт blocking gap, чтобы не исполнять досрочку целиком по ошибке.
    unsupported("shortagePolicy", profile.shortagePolicy.name !in setOf("CUT_LIFE", "CUT_PREPAY"))
    // keyRateBp, keyRates, inflationBp и inflationOn в этом срезе на расчёт не влияют: ключевая
    // ставка нужна только процентам на остаток (счёт со ставкой по-прежнему gap ACCOUNT_OUT_OF_SLICE),
    // а инфляция только целям профиля (они по-прежнему gap). Поэтому поля принимаются без gap,
    // а не выдумывают числа.
    // Курсы валют нужны только счёту в валюте (или вложению), а такие счета и так дают gap
    // ACCOUNT_OUT_OF_SLICE. При одних рублёвых счетах курс рубля всегда один, и старый расчёт
    // записи rates не читает: они не меняют снимок и не должны его блокировать.
    unsupported("rates", profile.rates.isNotEmpty() && profile.accounts.any { it.currency != "RUB" })
    // Инструменты и портфели это прогноз доходности поверх счетов, а не движения денег:
    // капитал и свободные деньги считают счета один раз, портфель в снимке не задваивается.
    // Сумму портфеля экран берёт из тех же счетов снимка.
    // В журнале граница остатка всегда на начало дня. Остаток после списаний D
    // относится к границе D+1, сама разница сверки принадлежит дню D.
    val observations = profile.observations.map { it.forLedger(it.account.v in cardAccountIds) }
    val closingDays = profile.observations.filter { it.afterPayments }
        .mapTo(mutableSetOf()) { it.date.plusDays(1L) }
    val morningDays = profile.observations.filterNot { it.afterPayments }.mapTo(mutableSetOf()) { it.date }
    val closingOnly = closingDays - morningDays
    for (o in profile.observations) {
        if (o.date < firstDate || o.date > asOf) {
            gap(FinanceGapCode.OBSERVATION_OUT_OF_SLICE, "наблюдение ${o.id.v}: дата ${o.date}")
        }
        if (!accountIds.contains(o.account.v)) {
            gap(FinanceGapCode.OBSERVATION_OUT_OF_SLICE, "наблюдение ${o.id.v}: неизвестный счёт ${o.account.v}")
        }
        if (o.debt.v != 0L && o.account.v !in cardAccountIds) {
            gap(FinanceGapCode.OBSERVATION_OUT_OF_SLICE, "наблюдение ${o.id.v}: долг ${o.debt.v}")
        }
    }
    val billIds = HashSet<String>()
    for (bill: Bill in profile.bills) {
        if (!billIds.add(bill.id.v)) gap(FinanceGapCode.BILL_OUT_OF_SLICE, "bill ${bill.id.v}: повтор id")
        if (bill.amount.v <= 0L) gap(FinanceGapCode.BILL_OUT_OF_SLICE, "bill ${bill.id.v}: сумма")
        for (term in bill.terms) {
            if (term.amount.v <= 0L) {
                gap(FinanceGapCode.BILL_OUT_OF_SLICE, "bill ${bill.id.v}: terms, сумма ${term.amount.v}")
            }
        }
        if (bill.account == null) {
            // Мастер не спрашивает счёт у обязательного платежа: такой платёж остаётся общей
            // суммой месяца (FIN-MONEY-AGGREGATE), без привязки к остатку счёта, как взнос
            // старой цели без счёта. Строка календаря у него есть, проводки по счёту нет.
        } else if (cardAccountIds.contains(bill.account.v) &&
            accounts.firstOrNull { it.id == bill.account }?.card != null
        ) {
            gap(FinanceGapCode.BILL_OUT_OF_SLICE, "bill ${bill.id.v}: счёт кредитная карта")
        } else if (!accountIds.contains(bill.account.v)) {
            gap(FinanceGapCode.BILL_OUT_OF_SLICE, "bill ${bill.id.v}: счёт")
        }
    }

    val oneOffs: List<OneOff> = profile.oneOffs.filter { it.date >= firstDate }
    val oneOffIds = HashSet<String>()
    for (o in oneOffs) {
        if (!oneOffIds.add(o.id.v)) gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "повтор id ${o.id.v}")
        if (o.amount.v < 0L || (o.amount.v == 0L && !o.full)) {
            gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: сумма")
        }
        if (o.date > calcLast.last) gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: дата ${o.date}")
        when (o.kind) {
            OneOffKind.SPEND -> {
                // Пропущенный счёт обычной покупки это общий расход с неизвестным источником
                // (ТЗ 1.1): строка календаря и покупка месяца есть, проводки по счёту нет.
                if (o.account != null && !accountIds.contains(o.account.v)) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: счёт")
                }
                if (o.to != null || o.card != null || o.loan != null) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: лишние поля")
                }
            }
            OneOffKind.CARD_PAY -> {
                // Старые записи книги могли не хранить счёт-источник: для них источник выбирает
                // правило минимального платежа карты (B-761), а карта всё равно гасит долг.
                if (o.account != null && !accountIds.contains(o.account.v)) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: счёт")
                }
                if (o.to != null || o.loan != null) {
                    gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "oneoff ${o.id.v}: лишние поля погашения карты")
                }
            }
            OneOffKind.INCOME -> {
                val to = o.to ?: profile.cashAccountId()
                if (!accountIds.contains(to.v)) {
                    val name = if (o.to == null) "Наличные ${to.v}" else to.v
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: счёт $name не из среза")
                } else if (cardAccountIds.contains(to.v)) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: счёт ${to.v} кредитная карта")
                }
                if (o.account != null || o.card != null || o.loan != null) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "oneoff ${o.id.v}: разовый доход с лишними полями")
                }
            }
            OneOffKind.PREPAY -> {
                if (profile.loans.none { it.id == o.loan } || o.card != null || o.to != null ||
                    (o.account != null && accounts.none { it.id == o.account && it.holdsFreeMoney })) {
                    gap(FinanceGapCode.ONEOFF_OUT_OF_SLICE, "PREPAY: для досрочки нужен кредит и платёжный счёт")
                }
            }
        }
    }

    val manualOps = ArrayList<FinanceOperation>()
    val advanceSpends = ArrayList<Op>()
    val opIds = HashSet<String>()
    // У выписки свои признаки для защиты от повторного ввода. Проверки проводки общие.
    fun Op.isRecorded(): Boolean = source == OpSource.USER ||
        (source == OpSource.IMPORT && origin != null &&
            (kind == OpKind.SPEND || kind == OpKind.INCOME || kind == OpKind.TRANSFER))
    val spendOpIds = profile.ops.filter { it.kind == OpKind.SPEND && it.isRecorded() }
        .mapTo(HashSet()) { it.id.v }
    for (op: Op in profile.ops) {
        val id = op.id.v
        if (!opIds.add(id)) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "повтор id $id")
            continue
        }
        if (!op.isRecorded()) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: source=${op.source}")
            continue
        }
        val advance = op.kind == OpKind.SPEND && op.amount.v < 0L && op.date > op.recordedAt &&
            op.account.v !in cardAccountIds
        if (advance) {
            if (op.date < firstDate || op.date > calcLast.last) {
                gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: дата ${op.date}")
                continue
            }
            if (op.ratePpm != 0L) {
                gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: ratePpm")
                continue
            }
            if (op.fee.v != 0L) {
                gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: fee")
                continue
            }
            if (!accountIds.contains(op.account.v)) {
                gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: неизвестный счёт ${op.account.v}")
                continue
            }
            if (op.to != null || op.refundOf != null) {
                gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: лишние поля плановой траты")
                continue
            }
            advanceSpends += op
            continue
        }
        val futureTransfer = op.kind == OpKind.TRANSFER && op.date > asOf && op.date <= calcLast.last
        if (op.date < firstDate || (op.date > asOf && !futureTransfer)) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: дата ${op.date}")
            continue
        }
        if (op.ratePpm != 0L) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: ratePpm")
            continue
        }
        if (!accountIds.contains(op.account.v)) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: неизвестный счёт ${op.account.v}")
            continue
        }
        if (op.account.v in cardAccountIds || op.to?.v?.let { it in cardAccountIds } == true) {
            // Операции с кредитной картой разбирает profileCreditCards: покупка и взнос идут
            // в FinanceCredit, остальные виды дают точный blocking gap карты.
            continue
        }
        if (op.fee.v != 0L) {
            gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: fee")
            continue
        }
        when (op.kind) {
            OpKind.SPEND -> {
                if (op.amount.v >= 0L) {
                    gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: сумма SPEND должна быть отрицательной")
                    continue
                }
                manualOps += FinanceOperations.purchase(
                    id = "financeop:$id",
                    date = op.date,
                    account = op.account.v,
                    amount = Kop(-op.amount.v),
                    purpose = op.note,
                    entered = op.recordedAt,
                )
            }
            OpKind.INCOME -> {
                if (op.amount.v <= 0L) {
                    gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: сумма INCOME должна быть положительной")
                    continue
                }
                manualOps += FinanceOperation(
                    id = "financeincome:$id",
                    kind = FinanceOperationKind.INCOME,
                    date = op.date,
                    entered = op.recordedAt,
                    postings = listOf(FinancePosting(op.account.v, own = op.amount)),
                    purpose = op.note,
                )
            }
            OpKind.REFUND -> {
                if (op.amount.v <= 0L) {
                    gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: сумма REFUND должна быть положительной")
                    continue
                }
                val purchase = op.refundOf?.v
                if (purchase != null) {
                    if (!spendOpIds.contains(purchase)) {
                        gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: refundOf $purchase не SPEND профиля")
                        continue
                    }
                    manualOps += FinanceOperations.refund(
                        id = "financeop:$id",
                        date = op.date,
                        account = op.account.v,
                        amount = op.amount,
                        purchaseId = "financeop:$purchase",
                        purpose = op.note,
                        entered = op.recordedAt,
                    )
                } else {
                    manualOps += FinanceOperation(
                        id = "financeop:$id",
                        kind = FinanceOperationKind.REFUND,
                        date = op.date,
                        entered = op.recordedAt,
                        postings = listOf(FinancePosting(op.account.v, own = op.amount)),
                        purpose = op.note,
                    )
                }
            }
            OpKind.TRANSFER -> {
                val to = op.to?.v
                when {
                    op.amount.v >= 0L -> gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: сумма TRANSFER")
                    to == null -> gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: не задан to")
                    to == op.account.v -> gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: перевод на тот же счёт")
                    !accountIds.contains(to) -> gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: to $to")
                    else -> manualOps += FinanceOperations.transfer(
                        id = "financeop:$id",
                        date = op.date,
                        from = op.account.v,
                        to = to,
                        amount = Kop(-op.amount.v),
                        purpose = op.note,
                        entered = op.recordedAt,
                    )
                }
            }
            else -> gap(FinanceGapCode.OPERATION_OUT_OF_SLICE, "op $id: вид ${op.kind}")
        }
    }
    // Факты плановых строк: разбираем ключи до расчёта, применяем после сборки календаря и книги.
    val history = paymentHistory(profile.facts)
    for (problem in history.conflicts) {
        if (problem.choices.any { it.date.ym in planStart..calcLast }) {
            gap(FinanceGapCode.LOAN_OUT_OF_SLICE, problem.description(profile) + ". Выберите одну поправку на экране «Деньги».")
        }
    }
    val facts = FinanceFacts.resolve(profile, planStart, calcLast, history.facts)
    gaps += FinanceFacts.validate(facts, planStart, calcLast)
    val payslipFacts = ArrayList<FinancePayslipFact>(profile.payslipFacts.size)
    val payslipKeys = HashSet<Pair<String, YearMonth>>()
    for (pf in profile.payslipFacts) {
        if (!payslipKeys.add(pf.job.v to pf.ym)) {
            gap(
                FinanceGapCode.PAYSLIP_FACT_OUT_OF_SLICE,
                "листок ${pf.job.v} за ${pf.ym}: записан дважды",
            )
            continue
        }
        payslipFacts += FinancePayslipFact(
            jobId = pf.job.v,
            ym = pf.ym,
            gross = pf.gross,
            ndfl = pf.ndfl,
            lines = pf.lines.map { FinancePayslipFactLine(it.title, it.amount) },
            payments = pf.payments.map { FinancePayslipFactPayment(it.date, it.title, it.amount) },
        )
    }
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())

    // Старый порядок целей без суммы на цели: у каждой активной цели свой месячный взнос.
    // Считается до работы, кредитов и карт: это независимые обязательства месяца, как счета.
    val legacyGoals = if (financeLegacyGoalsOnly(profile)) {
        financeLegacyGoalPlan(profile, calcLast)
    } else {
        FinanceLegacyGoalPlan()
    }
    gaps += legacyGoals.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())

    require(shared.profile === profile && shared.asOf == asOf && shared.window == window)
    val work = shared.payroll
    gaps += work.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    val loanResult = profileLoans(
        profile, planStart, walkStart, asOf, calcLast,
        resolved = facts,
        mode = queueMode,
        assigned = queueAssigned,
        prepayCap = if (queueMode == FinanceLoanMode.NORMAL) prepayCap else emptyMap(),
        remainder = if (queueMode == FinanceLoanMode.NORMAL) remainder else emptyMap(),
    )
    gaps += loanResult.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    val seriesResult = shared.series
    gaps += seriesResult.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    val cardResult = if (cardGoalIds.isEmpty() && cardAssigned.isEmpty()) shared.ordinaryCards else profileCreditCards(
        profile, planStart, walkStart, asOf, calcLast,
        cardGoalIds = cardGoalIds,
        cardAssigned = cardAssigned,
        scheduled = seriesResult.cardPayments,
    )
    gaps += cardResult.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    val receiptResult = shared.receipts
    gaps += receiptResult.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    // Вычет по ипотеке считается по уже готовым графику кредитов и НДФЛ выплат: это доход
    // следующего года, поэтому его строки входят в календарь до применения фактов и книги.
    val deductionResult = profileDeduction(
        profile = profile,
        planStart = planStart,
        walkStart = walkStart,
        walkLast = walkLast,
        calcLast = calcLast,
        schedule = loanResult.allSchedule,
        salaryPayments = work.payments,
    )
    gaps += deductionResult.gaps
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())

    val manual = FinanceOperations.normalize(manualOps)
    val calendarOps = ArrayList<FinanceOperation>()
    val entries = ArrayList<FinanceCalendarEntry>()
    // Расходы без счёта за месяцы до окна: их нет в проводках счетов, но деньги они потратили,
    // поэтому остаток на начало окна меньше на их сумму.
    val pastUnbound = ArrayList<FinanceMove>()
    // Дату проводки переносим вместе со строкой календаря, в том числе из закрытого месяца.
    val carried = facts.filter { it.date.ym < walkStart && it.newDate.ym in walkStart..calcLast }
        .mapTo(hashSetOf()) { it.ref }
    for (bill: Bill in profile.bills) {
        val billAccount = bill.account?.v
        var month = planStart
        while (month <= calcLast) {
            if (bill.active(month)) {
                val date = month.day(bill.day)
                val amount = bill.amountOn(date)
                if (date >= profile.startDate && amount.v > 0L) {
                    val ref = "bill:${bill.id.v}:$month"
                    // Платёж без счёта остаётся общей суммой месяца: строка календаря есть,
                    // а проводки книги нет, поэтому остатки счетов он не двигает.
                    if (billAccount != null) {
                        calendarOps += FinanceOperation(
                            id = ref,
                            kind = FinanceOperationKind.EXPENSE,
                            date = date,
                            postings = listOf(FinancePosting(billAccount, own = Kop(-amount.v))),
                            purpose = bill.name,
                        )
                    }
                    if (month >= walkStart || ref in carried) {
                        entries += FinanceCalendarEntry(date, Kop(-amount.v), ref, month, bill.name)
                    } else if (billAccount == null) {
                        pastUnbound += FinanceMove(date, Kop(-amount.v), ref)
                    }
                }
            }
            month = month.next()
        }
    }
    for (o in oneOffs) {
        if (o.kind != OneOffKind.SPEND) continue
        val account = o.account?.v
        val ref = "financebuy:${o.id.v}"
        if (account != null) {
            calendarOps += FinanceOperation(
                id = ref,
                kind = FinanceOperationKind.EXPENSE,
                date = o.date,
                postings = listOf(FinancePosting(account, own = Kop(-o.amount.v))),
                purpose = o.title,
            )
        }
        if (o.date.ym >= walkStart || ref in carried) {
            entries += FinanceCalendarEntry(o.date, Kop(-o.amount.v), ref, o.date.ym, o.title)
        } else if (account == null) {
            pastUnbound += FinanceMove(o.date, Kop(-o.amount.v), ref)
        }
    }
    for (op in manual) {
        if (op.kind != FinanceOperationKind.INCOME || op.date.ym < walkStart) continue
        for (posting in op.postings) {
            if (posting.own.v != 0L) {
                entries += FinanceCalendarEntry(op.date, posting.own, op.id, op.date.ym, op.purpose)
            }
        }
    }
    for (op in advanceSpends) {
        val ref = "oneoff:op:${op.id.v}"
        val title = op.note.ifBlank { op.category.ifBlank { "Трата" } }
        calendarOps += FinanceOperation(
            id = ref,
            kind = FinanceOperationKind.EXPENSE,
            date = op.date,
            postings = listOf(FinancePosting(op.account.v, own = op.amount)),
            purpose = title,
        )
        if (op.date.ym >= walkStart) {
            entries += FinanceCalendarEntry(op.date, op.amount, ref, op.date.ym, title)
        }
    }
    entries += work.entries
    entries += loanResult.entries
    entries += cardResult.entries
    entries += receiptResult.entries
    entries += seriesResult.entries
    entries += deductionResult.entries

    // Взносы своих целей: деньги уходят на счёт цели в её день, остаются отложенными и не
    // считаются тратой месяца. Строка календаря и операция книги несут один ключ
    // `goal:<id>:<месяц>`, поэтому календарь, счёта и сверки видят одно движение. Взнос
    // накоплений `savings:<месяц>` это строка календаря без проводки: деньги остаются на счетах,
    // а сумма на цели месяца уменьшается на отложенное, как в старом плане.
    // Взнос подушки `cushion:<месяц>` устроен так же: 1-го числа строка без проводки, деньги
    // остаются на счетах, жизнь месяца меньше на отложенное.
    // Взносы старых целей без суммы на цели: строка календаря и, если у цели задан счёт,
    // расход с этого счёта. Без счёта взнос остаётся общей суммой месяца (FIN-MONEY-AGGREGATE).
    val legacyGoalOps = ArrayList<FinanceOperation>()
    for (move in legacyGoals.moves) {
        val date = move.ym.day(move.day)
        val title = "Цель: " + move.title
        val account = move.account
        if (account != null) {
            legacyGoalOps += FinanceOperation(
                id = move.ref,
                kind = FinanceOperationKind.EXPENSE,
                date = date,
                postings = listOf(FinancePosting(account, own = Kop(-move.amount.v))),
                purpose = title,
            )
        }
        if (date.ym >= walkStart) {
            entries += FinanceCalendarEntry(date, Kop(-move.amount.v), move.ref, move.ym, title)
        }
    }
    val goalOps = ArrayList<FinanceOperation>()
    for ((ym, moves) in goalAssigned) {
        for (move in moves) {
            if (move.step == "cushion") {
                val date = ym.day(1)
                if (date.ym >= walkStart) {
                    entries += FinanceCalendarEntry(
                        date, Kop(-move.amount.v), "cushion:$ym", ym, "Подушка",
                    )
                }
                continue
            }
            if (move.step == "savings") {
                val date = ym.day(1)
                if (date.ym >= walkStart) {
                    entries += FinanceCalendarEntry(
                        date, Kop(-move.amount.v), "savings:$ym", ym, "Накопления",
                    )
                }
                continue
            }
            if (move.step.startsWith("card:")) continue
            val goal = profile.goals.firstOrNull { "goal:" + it.id.v == move.step } ?: continue
            val account = goal.account?.v ?: continue
            val ref = "goal:" + goal.id.v + ":" + ym
            val date = ym.day(goal.day)
            val title = "Цель: " + goal.name
            goalOps += FinanceOperation(
                id = ref,
                kind = FinanceOperationKind.EXPENSE,
                date = date,
                postings = listOf(FinancePosting(account, own = Kop(-move.amount.v))),
                purpose = title,
            )
            if (date.ym >= walkStart) {
                entries += FinanceCalendarEntry(date, Kop(-move.amount.v), ref, ym, title)
            }
        }
    }

    // Политика остатка SAVINGS: остаток месяца переводом на счёт с галочкой накоплений последним
    // днём месяца. В календарь идёт одна строка `remainder:<месяц>` на списание (она уменьшает
    // свободные деньги месяца, как перевод в старом плане), а в книге перевод двигает оба счёта:
    // капитал не меняется, копилка растёт. Счёт-источник и копилка те же, что называет причина
    // политики (`financeRemainderReason`), поэтому «работает» и «куда идёт» не могут разойтись.
    val savingsOps = ArrayList<FinanceOperation>()
    if (savingsTransfers.isNotEmpty()) {
        val target = financeSavingsTarget(profile)
        val source = target?.let { savingsSource(profile.accounts, it.id) }
        if (target != null && source != null && source.id != target.id) {
            for ((ym, amount) in savingsTransfers) {
                if (amount.v <= 0L) continue
                val date = ym.last
                if (date.ym < walkStart) continue
                val ref = "remainder:$ym"
                savingsOps += FinanceOperations.transfer(
                    id = ref,
                    date = date,
                    from = source.id.v,
                    to = target.id.v,
                    amount = amount,
                    purpose = "Накопления",
                )
                entries += FinanceCalendarEntry(date, Kop(-amount.v), ref, ym, "Накопления")
            }
        }
    }

    val snowballSavings = ArrayList<FinanceOperation>()
    if (!profile.snowball && profile.freedToSavings && loanResult.freed.isNotEmpty()) {
        val target = financeSavingsTarget(profile)
        val source = target?.let { savingsSource(profile.accounts, it.id) }
        if (target != null && source != null && source.id != target.id) {
            var ym = planStart
            while (ym <= calcLast) {
                val amount = Kop(loanResult.freed.filter { it.from <= ym }.sumOf { it.amount.v })
                if (amount.v > 0L) {
                    val ref = "snowball:$ym"
                    snowballSavings += FinanceOperations.transfer(
                        id = ref,
                        date = ym.last,
                        from = source.id.v,
                        to = target.id.v,
                        amount = amount,
                        purpose = "Накопления",
                    )
                    if (ym >= walkStart) {
                        entries += FinanceCalendarEntry(ym.last, Kop(-amount.v), ref, ym, "Накопления")
                    }
                }
                ym = ym.next()
            }
        }
    }
    val balanceInterest = financeBalanceInterest(profile, planStart, walkStart, calcLast)
    entries += balanceInterest.entries
    val rawOps = manual + calendarOps + legacyGoalOps + goalOps + savingsOps + snowballSavings + work.operations + loanResult.operations +
        cardResult.operations + receiptResult.operations + seriesResult.operations + deductionResult.operations +
        balanceInterest.operations
    // Часть генераторов оставляет ранние операции только в книге счетов. Возвращаем
    // исходную строку до применения поправок, чтобы и сумма, и дата изменились один раз.
    if (carried.isNotEmpty()) {
        val listed = entries.mapTo(hashSetOf()) { it.ref }
        for (op in rawOps) {
            if (op.id !in carried || op.id in listed || op.date.ym >= walkStart) continue
            val amount = op.postings.sumOf { it.own.v }
            if (amount != 0L) entries += FinanceCalendarEntry(op.date, Kop(amount), op.id, op.date.ym, op.purpose)
        }
    }
    val opsApplied = FinanceFacts.applyOperations(rawOps, facts)
    gaps += opsApplied.gaps
    val entriesApplied = FinanceFacts.applyEntries(entries, facts)
    gaps += entriesApplied.gaps
    val matchedFacts = opsApplied.matched + entriesApplied.matched
    for (f in facts) {
        if (f.key !in matchedFacts && f.amount.v != 0L) {
            gaps += FinanceGap(
                FinanceGapCode.FACT_OUT_OF_SLICE,
                detail = "факт ${f.source} на ${f.date}: плановой строки нет",
            )
        }
    }
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    val seriesEntriesApplied = FinanceFacts.adjustedSeriesEntries(seriesResult.seriesEntries, facts, matchedFacts)
    // Удержания из выплат считаются после фактов: факт меняет сумму и дату выплаты, а удержание
    // берётся уже с фактической выплаты. База это заработок и пенсия, поэтому сюда идут только они.
    val adjustedSalary = FinanceFacts.adjustedPayments(work.payments, facts, matchedFacts)
    val adjustedReceipts = FinanceFacts.adjustedReceipts(receiptResult.receipts, facts, matchedFacts)
    val withheld = if (profile.withholdings.isEmpty()) FinanceProfileWithholdings() else {
        // Один индекс вместо обхода всего календаря для каждой выплаты.
        // При повторяющихся ключах сохраняем первое совпадение, как у firstOrNull.
        val titles = HashMap<Pair<String, Date>, String>()
        for (row in entriesApplied.entries) titles.getOrPut(row.ref to row.date) { row.title }
        val jobAccounts = profile.jobs.associate { it.id.v to it.account?.v }
        val withholdBase = ArrayList<FinanceWithholdPayment>()
        for (p in adjustedSalary) {
            val account = jobAccounts[p.jobId] ?: continue
            val title = titles[p.ref to p.date] ?: p.jobName
            withholdBase += FinanceWithholdPayment(p.date, title, p.amount, p.ref, account)
        }
        for (r in adjustedReceipts) {
            if (r.kind != FinanceReceiptKind.PENSION || r.amount.v <= 0L) continue
            val title = titles[r.ref to r.date] ?: r.title
            withholdBase += FinanceWithholdPayment(r.date, title, r.amount, r.ref, r.account.v)
        }
        financeWithholdings(profile, withholdBase)
    }
    val adjustedEntries = (entriesApplied.entries + withheld.entries).toList()
    entries.clear()
    entries.addAll(adjustedEntries)
    val baseOps = FinanceOperations.normalize(opsApplied.operations + withheld.operations)
    // Переводы «покрыть нехватку» считаются по уже собранным движениям остальных счетов и
    // добавляются операциями перевода: их сумма зависит от остатков получателя и источника.
    val coverOps = financeCoverTransfers(profile, seriesEntriesApplied, baseOps)
    val allOps = if (coverOps.isEmpty()) baseOps else FinanceOperations.normalize(baseOps + coverOps)
    // Фактическая сумма вхождения: у покрытия нехватки это сумма перевода из операции
    // `cover:<ref>`, а если перевода не было, ноль. Обычные серии показывают свою сумму.
    val coverPaid: Map<String, Kop> = coverOps.mapNotNull { op ->
        val ref = op.id.removePrefix("cover:")
        if (ref == op.id) return@mapNotNull null
        val amount = op.postings.firstOrNull { it.own.v < 0L }?.own?.v?.let { -it }
            ?: return@mapNotNull null
        ref to Kop(amount)
    }.toMap()
    val seriesEntriesShown = if (seriesEntriesApplied.any { it.mode == SeriesAmountMode.COVER_SHORTFALL }) {
        seriesEntriesApplied.map { entry ->
            if (entry.mode == SeriesAmountMode.COVER_SHORTFALL) {
                entry.copy(paid = coverPaid[entry.ref] ?: Kop(0))
            } else {
                entry
            }
        }
    } else {
        seriesEntriesApplied
    }

    // Обычный перевод даёт ноль. Когда одна сторона в накоплениях, меняется только
    // платёжный остаток. Готовые строки целей и автоматических накоплений не повторяем.
    if (savingsIds.isNotEmpty()) {
        val represented = entries.mapTo(HashSet()) { it.ref }
        for (op in allOps) {
            if (op.kind != FinanceOperationKind.TRANSFER || op.date.ym < walkStart ||
                op.date.ym > calcLast || op.id in represented ||
                !(op.id.startsWith("financeop:") || op.id.startsWith("series:") || op.id.startsWith("cover:series:"))) continue
            val change = op.postings.filterNot { it.account in savingsIds }.sumOf { it.own.v }
            if (change == 0L) continue
            entries += FinanceCalendarEntry(op.date, Kop(change), "owntransfer:" + op.id, op.date.ym,
                if (change > 0L) "Из накоплений" else "В накопления")
        }
    }

    // В сверке сохраняем обе стороны перевода как одну операцию. Для кредитки
    // показываем изменение доступного лимита, включая покупки на заёмные средства.
    val cardKeys = cardResult.operations.mapTo(hashSetOf()) { it.id }
    val bankEvents = allOps.filter { o ->
        o.date <= asOf && o.id !in cardKeys && o.kind != FinanceOperationKind.MONEY_CHECK &&
            o.kind != FinanceOperationKind.DEBT_CHECK && o.postings.any { it.own.v != 0L || it.debt.v != 0L }
    } + cardResult.bankEvents
    val movesByAccount = HashMap<String, MutableList<FinanceMove>>()
    for (op in allOps) {
        if (op.kind == FinanceOperationKind.MONEY_CHECK || op.kind == FinanceOperationKind.DEBT_CHECK) continue
        for (posting in op.postings) {
            if (posting.own.v != 0L) {
                movesByAccount.getOrPut(posting.account) { ArrayList() } += FinanceMove(op.date, posting.own, op.id)
            }
        }
    }
    // Сверка считает только свободные деньги: счета с галочкой накоплений в неё не входят, как и
    // в старом расчёте (там разница копилки жила отдельно в savingsDelta). Иначе рост копилки
    // становился бы доходом сверки, а её уменьшение тратой свободы. Перевод между своим счётом и
    // копилкой уже несёт свою строку календаря и книги, поэтому свободная часть перевода видна
    // как движение, а копилка остаётся при своих.
    val freeMoves = movesByAccount.filterKeys { it !in savingsIds }.values.flatten()
        .sortedWith(compareBy({ it.date }, { it.ref }))
    val freeAccounts = accounts.filter { !it.savings }

    // Начало плана задано явно, когда есть startMoney или остаток хоть одного счёта. Долг
    // кредитки начала свободных денег не задаёт. Профиль без явного начала, но с наблюдениями,
    // начинает счёт с первого наблюдения, как раньше: нулевой остаток в таком файле значит
    // «не заполнено», а не факт нуля.
    val openingExplicit = profile.startMoney.v != 0L || accounts.any { it.balance.v != 0L }
    val allowOpeningBalance = singleAccount || openingExplicit || observations.isEmpty()
    val checkpoints = ArrayList<FinanceCheckpoint>()
    if (singleAccount) {
        val only = accounts[0]
        // Начальный остаток единственного свободного счёта это startMoney. Единственный
        // накопительный счёт в сверку свободы не входит: его остаток живёт только в счёте снимка.
        if (!only.savings) {
            val debt = if (only.kind == Account.Kind.CREDIT_CARD) only.debt else Kop(0)
            checkpoints += FinanceCheckpoint(
                date = planStart.first,
                order = 0,
                lines = listOf(FinanceLine(only.id.v, profile.startMoney, debt)),
            )
        }
    } else if (allowOpeningBalance && freeAccounts.isNotEmpty()) {
        // Несколько счетов: начало на первое число месяца старта из остатков каждого свободного
        // счёта и долга карты. Наблюдения позже сравниваются с этим началом как сверка; копилка
        // в сверку свободы не входит.
        checkpoints += FinanceCheckpoint(
            date = planStart.first,
            order = 0,
            lines = freeAccounts.map { a ->
                FinanceLine(a.id.v, a.balance, if (a.kind == Account.Kind.CREDIT_CARD) a.debt else Kop(0))
            },
        )
    }
    for (date in observations.map { it.date }.distinct().sorted()) {
        val latest = LinkedHashMap<String, Observation>()
        for (o in observations.filter { it.date == date }.sortedWith(observationOrder)) {
            latest[o.account.v] = o
        }
        val lines = freeAccounts.mapNotNull { a ->
            latest[a.id.v]?.let { FinanceLine(a.id.v, it.balance, it.debt) }
        }
        if (lines.isEmpty()) continue
        // Срез наблюдения это остаток на начало дня [date] (ТЗ 2.0, 4.2 и 5.1): движения
        // самого дня в него ещё не входят, а разница принадлежит дню завершающей сверки.
        checkpoints += FinanceCheckpoint(date, 0, lines)
    }
    // Наблюдение одного счёта не отменяет движения по другим. Перед сравнением доводим
    // оставшиеся счета до того же утра, не сохраняя вымышленных наблюдений в профиле.
    val comparableChecks = checkpoints.map { checkpoint ->
        val present = checkpoint.lines.mapTo(mutableSetOf()) { it.account }
        val missing = freeAccounts.filterNot { it.id.v in present }.mapNotNull { account ->
            val last = observations.filter { it.account == account.id && it.date < checkpoint.date }
                .maxWithOrNull(observationOrder)
            val base = last?.balance ?: if (allowOpeningBalance) account.balance else return@mapNotNull null
            val change = FinanceLedger.movesIn(movesByAccount[account.id.v].orEmpty(),
                last?.date ?: planStart.first, checkpoint.date)
            FinanceLine(account.id.v, Kop(base.v + change), last?.debt ?: account.debt)
        }
        checkpoint.copy(lines = checkpoint.lines + missing)
    }
    val checks = FinanceLedger.reconcile(freeMoves, comparableChecks).map { row ->
        if (row.date in closingOnly) row.copy(date = row.date.plusDays(-1L), afterPayments = true)
        else row
    }

    for (row in checks) {
        if (row.diff.v > 0L && (row.afterPayments || row.date != walkStart.first)) {
            val date = row.date
            if (date.ym >= walkStart) {
                entries += FinanceCalendarEntry(date, row.diff, "financecheck:$date", date.ym, "Разница сверки")
            }
        }
    }

    val fixedMonths = entries.asSequence().filterNot {
        it.ref.startsWith("oneoff:op:") || it.ref.startsWith("financebuy:")
    }.map { it.date.ym }.toSet()
    var month = walkStart
    while (month <= calcLast) {
        if (month !in fixedMonths) {
            entries += FinanceCalendarEntry(month.last, Kop(0), "finance:empty:$month", month, "")
        }
        month = month.next()
    }
    entries.sortWith(compareBy({ it.date }, { it.ref }))
    val calendar = FinanceCalendar(entries)

    // Траты месяца по дням: из них же складывается месячная сумма. Разбивка по дням нужна,
    // чтобы закрытая часть месяца и открытые части получили своё потраченное.
    val spentDate = HashMap<Date, Long>()
    fun addSpent(date: Date, amount: Long) {
        if (amount != 0L) spentDate[date] = (spentDate[date] ?: 0L) + amount
    }
    for (op in manual) addSpent(op.date, op.budget.v)
    for ((date, amount) in cardResult.spentByDate) addSpent(date, amount.v)
    for (row in checks) {
        if (row.diff.v < 0L && (row.afterPayments || row.date != walkStart.first)) addSpent(row.date, -row.diff.v)
    }
    val spent = HashMap<YearMonth, Long>()
    for ((date, amount) in spentDate) spent[date.ym] = (spent[date.ym] ?: 0L) + amount
    val buys = HashMap<YearMonth, Long>()
    for (o in oneOffs) {
        if (o.kind == OneOffKind.SPEND) buys[o.date.ym] = (buys[o.date.ym] ?: 0L) + o.amount.v
    }
    for (op in advanceSpends) {
        buys[op.date.ym] = (buys[op.date.ym] ?: 0L) + (-op.amount.v)
    }

    // Свои деньги на счёте на начало дня [day]: последний известный остаток (наблюдение или
    // начальный остаток счёта) плюс движения с его даты по день перед [day]. Начальный остаток
    // это startMoney у единственного обычного счёта и Account.balance у остальных и у накоплений.
    // У единственного накопительного счёта с пустым Account.balance начало берётся из startMoney:
    // старый файл с одним счётом хранит всё начало только там, иначе деньги пропадали бы молча.
    // В профиле без явного начала остаток счёта не выдумывается: null значит «неизвестно».
    fun ownAt(a: Account, day: Date): Kop? {
        val last = observations.filter { it.account == a.id && it.date <= day }.maxWithOrNull(observationOrder)
        if (last != null) {
            val moved = FinanceLedger.movesIn(movesByAccount[a.id.v].orEmpty(), last.date, day)
            return Kop(last.balance.v + moved)
        }
        val autoCash = a.id == com.wolfpaw.consigliere.core.model.CASH_ACCOUNT_ID &&
            profile.observations.none { it.account == a.id }
        if (!allowOpeningBalance && !autoCash && a.openedOn == null) return null
        if (!allowOpeningBalance && !autoCash && a.openedOn?.let { it < walkStart.first } == true) return null
        val base = when {
            !singleAccount -> a.balance.v
            a.savings -> if (a.balance.v != 0L) a.balance.v else profile.startMoney.v
            else -> profile.startMoney.v
        }
        val moved = FinanceLedger.movesIn(movesByAccount[a.id.v].orEmpty(), planStart.first, day)
        return Kop(base + moved)
    }

    val capitalSavings = LinkedHashMap<YearMonth, Kop>()
    var capitalMonth = walkStart
    while (capitalMonth <= calcLast) {
        val endOfDay = capitalMonth.last.plusDays(1L)
        var save = 0L
        for (a in accounts) {
            if (a.kind == Account.Kind.CREDIT_CARD || !a.savings) continue
            val own = ownAt(a, endOfDay) ?: continue
            save += own.v
        }
        capitalSavings[capitalMonth] = Kop(save)
        capitalMonth = capitalMonth.next()
    }

    val accountLines = ArrayList<FinanceSnapshotAccount>()
    for (a in accounts) {
        val own = ownAt(a, asOf.plusDays(1L))
        if (own == null) {
            gap(FinanceGapCode.OPENING_UNKNOWN, "счёт ${a.id.v}: нет наблюдения до конца дня $asOf")
            continue
        }
        accountLines += FinanceSnapshotAccount(a.id, a.name, own)
    }
    // Свободные деньги плана и снимка считают только счета без галочки накоплений: деньги
    // накоплений отложенные, они видны своим остатком на счёте и ступенью накоплений.
    var openingSum = 0L
    var openingKnown = true
    var onSum = 0L
    var onKnown = true
    for (a in freeAccounts) {
        val atStart = ownAt(a, walkStart.first)
        if (atStart == null) openingKnown = false else openingSum += atStart.v
        val atEnd = ownAt(a, asOf.plusDays(1L))
        if (atEnd == null) onKnown = false else onSum += atEnd.v
    }
    if (!openingKnown) gap(FinanceGapCode.OPENING_UNKNOWN, "нет среза на начало окна ${walkStart.first}")
    if (!onKnown) gap(FinanceGapCode.OPENING_UNKNOWN, "нет среза на конец дня $asOf")
    if (gaps.isNotEmpty()) return FinanceProfileProjection(gaps = gaps.toList())
    // Расходы без счёта до окна уже случились: они уменьшают деньги на начало окна так же,
    // как покупка без счёта внутри окна уменьшает покупку месяца.
    val opening = Kop(openingSum + pastUnbound.sumOf { it.amount.v })
    val onAccounts = Kop(onSum)
    // Отрицательный остаток известен. Он уменьшает доступность и переходит
    // в следующие месяцы так же, как любой другой остаток.

    val plannedSpends = HashMap<YearMonth, List<FinancePlannedSpend>>()
    for ((ym, list) in oneOffs.filter { it.kind == OneOffKind.SPEND }.groupBy { it.date.ym }) {
        plannedSpends[ym] = list.sortedBy { it.date }.map { FinancePlannedSpend(it.date, it.amount, it.id.v, it.title) }
    }
    for ((ym, list) in advanceSpends.groupBy { it.date.ym }) {
        val extra = list.map {
            FinancePlannedSpend(
                date = it.date,
                amount = Kop(-it.amount.v),
                id = "op:${it.id.v}",
                title = it.note.ifBlank { it.category.ifBlank { "Трата" } },
            )
        }
        plannedSpends[ym] = (plannedSpends[ym].orEmpty() + extra).sortedBy { it.date }
    }
    for (buy in cardResult.reserved) {
        val ym = buy.date.ym
        buys[ym] = (buys[ym] ?: 0L) + buy.amount.v
        plannedSpends[ym] = (plannedSpends[ym].orEmpty() + buy).sortedBy { it.date }
    }
    // Факт разовой траты меняет покупку месяца: сумму в buys и строку plannedSpends.
    for (f in facts) {
        if (f.key !in matchedFacts) continue
        val isOneOff = f.ref.startsWith("financebuy:")
        val isAdvance = f.ref.startsWith("oneoff:op:")
        if (!isOneOff && !isAdvance) continue
        val oldYm = f.date.ym
        val newYm = f.newDate.ym
        val newAmount = kotlin.math.abs(f.amount.v)
        val oldAmount: Long
        val planId: String
        if (isOneOff) {
            val id = f.ref.removePrefix("financebuy:")
            val o = oneOffs.firstOrNull { it.kind == OneOffKind.SPEND && it.id.v == id && it.date == f.date }
            oldAmount = o?.amount?.v ?: 0L
            planId = id
        } else {
            val id = f.ref.removePrefix("oneoff:op:")
            val o = advanceSpends.firstOrNull { it.id.v == id && it.date == f.date }
            oldAmount = if (o != null) -o.amount.v else 0L
            planId = "op:$id"
        }
        if (oldAmount > 0L) {
            buys[oldYm] = (buys[oldYm] ?: 0L) - oldAmount
            if (newAmount > 0L) buys[newYm] = (buys[newYm] ?: 0L) + newAmount
        }
        val oldList = plannedSpends[oldYm].orEmpty()
        val oldPlan = oldList.firstOrNull { it.id == planId }
        if (oldPlan != null) {
            plannedSpends[oldYm] = oldList.filterNot { it.id == planId }
            if (newAmount > 0L) {
                val moved = FinancePlannedSpend(f.newDate, Kop(newAmount), planId, oldPlan.title)
                plannedSpends[newYm] = (plannedSpends[newYm].orEmpty() + moved).sortedBy { it.date }
            }
        }
    }

    return FinanceProfileProjection(
        gaps = emptyList(),
        calendar = calendar,
        ledgerMoves = freeMoves,
        bankEvents = bankEvents,
        checkpoints = comparableChecks,
        checks = checks,
        spentByMonth = spent.mapValues { Kop(it.value) },
        routedByMonth = cardResult.routed,
        cashReserves = cardResult.cashReserves,
        financedByDate = cardResult.financedByDate,
        financedByMonth = cardResult.financedByDate.entries.groupBy { it.key.ym }
            .mapValues { (_, rows) -> Kop(rows.sumOf { it.value.v }) },
        buysByMonth = buys.mapValues { Kop(it.value) },
        spentByDate = spentDate.mapValues { Kop(it.value) },
        closedPartsByMonth = closedPartsByMonth.mapValues { it.value.sortedBy { c -> c.start } },
        opening = opening,
        onAccounts = onAccounts,
        accounts = accountLines,
        plannedSpends = plannedSpends,
        salaryPayments = adjustedSalary,
        payslips = journalPayslips(work, adjustedSalary),
        loans = loanResult.loans,
        loanSchedule = loanResult.schedule,
        cards = cardResult.cards,
        cardSchedule = cardResult.schedule,
        cardGoalNeed = cardResult.goalNeed,
        cardGraceDue = cardResult.graceDue,
        cardGraceDeadlines = cardResult.graceDeadlines,
        cardPayments = cardResult.payments,
        cardCashback = cardResult.cashback,
        receipts = FinanceFacts.adjustedReceipts(
            receiptResult.receipts + deductionResult.receipts,
            facts,
            matchedFacts,
        ),
        seriesEntries = seriesEntriesShown,
        payslipFacts = payslipFacts,
        withholdingLines = withheld.lines,
        deductionYears = deductionResult.years,
        capitalSavings = capitalSavings,
    )
}

/** Временная граница для расчёта. Исходная дата наблюдения остаётся в профиле. */
internal fun Observation.forLedger(card: Boolean = false): Observation {
    if (!afterPayments) return this
    val delta = pendingMoves.values.sumOf { it.v }
    val closing = copy(date = date.plusDays(1L), afterPayments = false, pendingMoves = emptyMap())
    if (delta == 0L) return closing
    if (!card) return closing.copy(balance = balance + Kop(delta))
    val net = balance.v - debt.v + delta
    return closing.copy(balance = Kop(net.coerceAtLeast(0L)), debt = Kop((-net).coerceAtLeast(0L)))
}
