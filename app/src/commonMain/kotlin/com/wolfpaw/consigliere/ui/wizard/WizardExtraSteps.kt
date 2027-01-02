package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.dateText
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.IncomeId
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.PensionKind
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.core.model.netAfterTax
import com.wolfpaw.consigliere.data.draft.DraftAccount
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.data.draft.DraftBonusPeriod
import com.wolfpaw.consigliere.data.draft.DraftIncome
import com.wolfpaw.consigliere.data.draft.DraftJob
import com.wolfpaw.consigliere.data.draft.DraftJobKind
import com.wolfpaw.consigliere.data.draft.DraftWithholding
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.title
import com.wolfpaw.consigliere.ui.screens.money.PayslipPayKind
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.payslipOf
import com.wolfpaw.consigliere.ui.screens.money.payslipPaysOf
import com.wolfpaw.consigliere.ui.screens.money.title as payslipPayTitle

/**
 * Шаги мастера по веткам (слова владельца 12.12, `B-516`).
 *
 * Прежний мастер шёл плоским списком: доходы, график, оклад, премии, дни выплат, расчётный листок,
 * подработка. Фрилансер проходил пять пустых экранов, потому что оклада у него нет. Теперь первый шаг
 * это список источников, кнопка «Добавить работу» ведёт по ветке выбранного типа, а «Готово»
 * возвращает к списку: можно завести вторую работу тем же путём.
 *
 * Ветка трудового договора: название и тип, оклад, дни выплат.
 * Почасовая: название и тип, ставка в час, дни выплат. Сдельная, ГПХ, самозанятость,
 * ИП, авторские, аренда и пособие: название и тип, сумма с днём и ставкой налога. Пенсия: название и тип,
 * сумма с днём, видом и счётом.
 *
 * Все шаги правят один черновик ([WizardDraftStore]) и ничего не пишут в профиль: он собирается только
 * по «Открыть» на последнем шаге (требование 61). Пустое поле значит «не задано», красным помечено
 * только то, что посчитать нельзя.
 */

/** Шаг «Источники дохода и работа»: список источников списком, каждая карточка ведёт в свою ветку. */
@Composable
internal fun IncomeStep(draft: WizardDraft, asOf: Date) {
    WizardNote("Отметьте всё, что есть. Мест работы и источников дохода может быть несколько, каждое посчитаем отдельно.")
    WizardNote("Можно не заполнять: тогда доходов в плане не будет, останутся только расходы. Это нормально.")
    draft.jobs.forEachIndexed { i, job -> SourceCard(i, job) }
    // Доход не по окладу из черновика прежней версии: карточка остаётся на месте и правится здесь же,
    // чтобы бросок мастера не потерял ввод. Новый доход заводится веткой через «Добавить работу».
    draft.withholdings.forEachIndexed { i, w -> WithholdingCard(i, w, draft.startOn(asOf)) }
    draft.incomes.forEachIndexed { i, income -> LegacyIncomeCard(i, income, draft.accounts, asOf) }
    // Кнопка стоит сразу после карточек и до пояснений: на низком экране прежняя ссылка
    // уходила за нижнюю панель, и работу было некуда добавить (слова владельца 04.12).
    KitButton(
        "Добавить работу",
        Modifier.testTag("wizard-job-add"),
        secondary = true,
        fullWidth = true,
        icon = KitIcon.PLUS,
    ) {
        WizardDraftStore.addJob()
    }
    WizardNote(
        "Здесь и работа, и доход, и пенсия: тип выбирается на первом шаге ветки. " +
            "Трудовой договор спрашивает оклад и дни выплат, почасовая ставку в час и дни выплат, остальные типы сумму и налог.",
    )
    if (draft.jobs.isEmpty() && draft.incomes.isEmpty()) {
        WizardNote("Работ и доходов пока нет. «Добавить работу» начнёт ветку первого источника.")
    }
}

/**
 * Карточка источника в списке: название, тип, ключевое число и кнопка «Изменить».
 *
 * Сами поля живут в ветке: список должен оставаться коротким, чтобы на экране было видно все источники,
 * а не один оклад. Нажатие на «Изменить» открывает ветку этого источника на первом шаге.
 */
@Composable
private fun SourceCard(index: Int, job: DraftJob) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                KitText(jobTitle(job, index), color = Kit.Text, size = KitType.Emphasis, weight = FontWeight.Medium)
                KitText(job.kind.label, color = Kit.Muted, size = KitType.Label, lineHeight = KitType.NoteLine)
            }
            WizardLink("Изменить", "wizard-job-edit-$index", color = Kit.Accent) {
                WizardDraftStore.openBranch(index)
            }
        }
        KitText(sourceLine(job), color = Kit.Text, size = KitType.Body)
        workProblem(job)?.let { WizardNote(it, color = Kit.Danger) }
    }
}

/** Название источника на экране: пустое поле подписано номером, а не остаётся пустой строкой. */
internal fun jobTitle(job: DraftJob, index: Int): String =
    job.name.trim().ifBlank { if (job.kind.hasTable) "Работа ${index + 1}" else "Источник ${index + 1}" }

/**
 * Строка источника: одно ключевое число, чтобы список читался без раскрытия ветки.
 * Ноль не печатается: «0 ₽ в месяц» выглядит посчитанным доходом, которого нет.
 */
internal fun sourceLine(job: DraftJob): String {
    val amount = parseKop(job.amount)
    return when (job.kind) {
        DraftJobKind.EMPLOYMENT -> {
            val salary = parseKop(job.salary)
            if (salary.v > 0L) "Оклад " + rubText(salary) + "\u00A0₽ до налога" else "Впишите оклад"
        }

        DraftJobKind.HOURLY -> {
            val rate = parseKop(job.hourlyRate)
            if (rate.v > 0L) rubText(rate) + "\u00A0₽ в час" else "Впишите ставку в час"
        }

        DraftJobKind.PENSION ->
            if (amount.v > 0L) {
                rubText(amount) + "\u00A0₽ в месяц, " + job.pensionKind.label.lowercase()
            } else {
                "Впишите сумму пенсии"
            }

        else ->
            if (amount.v > 0L) {
                rubText(amount) + "\u00A0₽ в месяц, " + taxWords(job.tax)
            } else {
                "Впишите сумму дохода"
            }
    }
}

/** Ставка налога словами: «налог 4 процента», «налог 13 процентов», «без налога». */
private fun taxWords(tax: String): String {
    val bp = parseBp(tax)
    if (bp.v <= 0) return if (tax.isBlank()) "налог впишете сами" else "без налога"
    val whole = bp.v / 100
    val fraction = bp.v % 100
    // Дробная ставка пишется с запятой: 13,5 процента, а не 13 процентов.
    val number = if (fraction == 0) {
        whole.toString()
    } else {
        whole.toString() + "," + fraction.toString().padStart(2, '0').trimEnd('0')
    }
    val word = if (fraction != 0 || (whole % 10 in 2..4 && whole % 100 !in 12..14)) "процента" else "процентов"
    return "налог " + number + " " + word
}

/**
 * Шаг «Название и тип»: первый шаг любой ветки (слова владельца 12.12).
 *
 * Здесь только название и тип: остальные поля спрашиваются шагами ветки, по одному смыслу на экран.
 * Смена типа меняет и маршрут: у трудового договора впереди оклад и дни выплат, у аренды только сумма.
 * Введённое не теряется: номер шага подрезает ветка, поля остаются в черновике.
 */
@Composable
internal fun KindStep(index: Int, job: DraftJob) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        // Название источника уже стоит строкой в шапке мастера: внутри карточки только «Убрать»,
        // а не повтор того же названия.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            WizardLink("Убрать", "wizard-job-remove-$index", color = Kit.Muted) {
                WizardDraftStore.removeJob(index)
            }
        }
        WizardField("Название работы", job.name, "wizard-job-name-$index", placeholder = "Основная работа") { v ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(name = v) } }
        }
        KitLabel("Тип работы или дохода")
        // Перечень утверждён владельцем 12.12 (`B-523`). Карточки идут по две в ряд: десять типов
        // в одну колонку заняли бы всю высоту экрана до полей.
        DraftJobKind.entries.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { kind ->
                    WizardChoice(
                        title = kindChipTitle(kind),
                        selected = job.kind == kind,
                        tag = "wizard-job-kind-$index-${kind.name}",
                        icon = kindIcon(kind),
                        hint = kindHint(kind),
                        talk = kind.label,
                    ) {
                        WizardDraftStore.change { d ->
                            d.withJob(index) { it.withKind(kind) }
                        }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        WizardNote(nextStepsWords(job.kind))
    }
}

/** Что спросим дальше: длина ветки берётся из фактического [branchRoute], а не пишется числом. */
internal fun nextStepsWords(kind: DraftJobKind): String {
    val count = branchRoute(kind).size
    return "Вся ветка " + branchLengthWord(count) + ": " + branchStepNames(kind) + branchTail(kind)
}

/** «два шага», «три шага»: счёт берётся из фактического маршрута. */
private fun branchLengthWord(count: Int): String = when (count) {
    2 -> "два шага"
    3 -> "три шага"
    else -> "$count шагов"
}

/** Шаги ветки словами после «эта карточка». */
private fun branchStepNames(kind: DraftJobKind): String = when (kind) {
    DraftJobKind.EMPLOYMENT -> "эта карточка, оклад и дни выплат"
    DraftJobKind.HOURLY -> "эта карточка, ставка в час, дни выплат"
    DraftJobKind.PENSION -> "эта карточка, потом сумма, день, вид и счёт"
    else -> "эта карточка, сумма с днём и ставка налога"
}

/** Замечание после списка шагов. */
private fun branchTail(kind: DraftJobKind): String = when (kind) {
    DraftJobKind.PENSION -> ". Налога у пенсии нет"
    DraftJobKind.EMPLOYMENT, DraftJobKind.HOURLY -> ""
    else -> ". Аванса и табеля у такого дохода нет"
}

/** Шаг «Ставка в час»: без ставки почасовая не даёт плану ни копейки. */
@Composable
internal fun RateStep(index: Int, job: DraftJob) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "Ставка в час, до налога",
            value = job.hourlyRate,
            tag = "wizard-job-hourly-$index",
            numeric = true,
            suffix = "₽",
            placeholder = "600",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(hourlyRate = moneyInput(v)) } } }
        WizardNote("Норму часов возьмём из графика работы: пятидневка, смены или вахта.")
        if (job.hourlyRate.isNotBlank() && parseKop(job.hourlyRate).v <= 0L) {
            WizardNote("Ставка больше нуля: иначе строке нечего дать плану.", color = Kit.Danger)
        } else if (job.hourlyRate.isBlank()) {
            WizardNote("Строка без ставки в план не идёт: впишите её, когда она станет известна.")
        }
    }
}

/**
 * Шаг «Сумма и день»: ветка семи доходных типов.
 *
 * Сдельная, ГПХ, самозанятость, ИП, авторские, аренда и пособие спрашивают одно и то же: примерную
 * сумму в месяц до налога, день выплаты и счёт. Сумму заранее не знает никто, поэтому в план идёт
 * названная, а конец месяца её уточняет фактом. Ставка налога стоит своим шагом (`B-530`).
 */
@Composable
internal fun IncomeBranchStep(index: Int, job: DraftJob, accounts: List<DraftAccount>) {
    if (job.kind.incomeKind == null) return
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "Примерная сумма в месяц, до налога",
            value = job.amount,
            tag = "wizard-job-amount-$index",
            numeric = true,
            suffix = "₽",
            placeholder = "80 000",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(amount = moneyInput(v)) } } }
        WizardField(
            label = "День выплаты",
            value = job.payDay,
            tag = "wizard-job-payday-$index",
            numeric = true,
            placeholder = "15",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(payDay = dayInput(v)) } } }
        AccountPicker(accounts, job.accountAt, "wizard-job-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(accountAt = at) } }
        }
        WizardNote("Одна выплата в месяц в свой день: аванса и табеля у такого дохода нет.")
        val problem = sumProblem(job)
        if (problem != null) {
            WizardNote(problem, color = Kit.Danger)
        } else if (job.amount.isBlank()) {
            WizardNote("Строка без суммы в план не идёт: впишите сумму, когда она станет известна.")
        }
    }
}

/**
 * Шаг «Ставка налога»: последний шаг ветки семи доходных типов (`B-530`, ответ владельца 13.12,
 * вариант В: «ставка спрашивается отдельным шагом мастера с подсказкой по виду»).
 *
 * Готовое число не подставляется: у ИП, авторских, аренды, ГПХ и пособия ставка зависит от режима,
 * договора и вычетов, и подставленная ставка была бы угадыванием. Вместо числа стоит подсказка,
 * сколько бывает обычно, а человек вписывает свою.
 */
@Composable
internal fun TaxStep(index: Int, job: DraftJob) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "Ставка налога, %",
            value = job.tax,
            tag = "wizard-job-tax-$index",
            numeric = true,
            placeholder = "13",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(tax = percentInput(v)) } } }
        WizardNote(taxHint(job.kind))
        if (job.kind.defaultTax == "4") {
            WizardNote("4 процента уже стоят в поле: это ставка НПД, и её можно поменять.")
        }
        val sum = parseKop(job.amount)
        val problem = percentProblem("Ставка налога", job.tax)
        when {
            problem != null -> WizardNote(problem, color = Kit.Danger)
            job.tax.isBlank() -> WizardNote(
                "Пустое поле значит налог ноль: доход пойдёт в план целиком. Впишите ставку, " +
                    "если налог забирают из этой суммы.",
            )

            sum.v > 0L -> {
                val net = netAfterTax(sum, Bp(parseBp(job.tax).v.coerceIn(0, 10_000)))
                WizardNote(
                    "На руки примерно " + rubText(net) + " ₽, налог " + rubText(Kop(sum.v - net.v)) +
                        " ₽ из этой же суммы.",
                    color = Kit.Text,
                )
            }
        }
    }
}

/** Шаг «Пенсия»: сумма, день, вид и счёт. Налога у пенсии нет, индексации живут в листе пенсии. */
@Composable
internal fun PensionStep(index: Int, job: DraftJob, accounts: List<DraftAccount>) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "Пенсия в месяц",
            value = job.amount,
            tag = "wizard-job-amount-$index",
            numeric = true,
            suffix = "₽",
            placeholder = "25 000",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(amount = moneyInput(v)) } } }
        WizardField(
            label = "День пенсии",
            value = job.payDay,
            tag = "wizard-job-payday-$index",
            numeric = true,
            placeholder = "10",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(payDay = dayInput(v)) } } }
        KitLabel("Вид пенсии")
        PensionKind.entries.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { kind ->
                    WizardChoice(
                        title = pensionChipTitle(kind),
                        selected = job.pensionKind == kind,
                        tag = "wizard-job-pension-$index-${kind.name}",
                        icon = pensionIcon(kind),
                        talk = kind.label,
                    ) {
                        WizardDraftStore.change { d -> d.withJob(index) { it.copy(pensionKind = kind) } }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        AccountPicker(accounts, job.accountAt, "wizard-job-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(accountAt = at) } }
        }
        WizardNote("Пенсия не облагается налогом: в план идёт вся сумма. Индексации добавите в листе пенсии.")
        dayProblem("День пенсии", job.payDay)?.let { WizardNote(it, color = Kit.Danger) }
        if (job.amount.isBlank()) {
            WizardNote("Строка без суммы в план не идёт: впишите сумму, когда она станет известна.")
        }
    }
}

/** Счёт источника: строки по два в ряд, как у видов дохода. Пустой список ничего не рисует. */
@Composable
private fun AccountPicker(accounts: List<DraftAccount>, accountAt: Int, tagPrefix: String, onPick: (Int) -> Unit) {
    if (accounts.isEmpty()) return
    KitLabel("Счёт")
    accounts.indices.toList().chunked(2).forEach { pair ->
        WizardChips {
            pair.forEach { at ->
                val account = accounts[at]
                WizardChoice(
                    title = account.name.trim().ifBlank { "Счёт ${at + 1}" },
                    selected = accountAt == at,
                    tag = tagPrefix + at,
                    icon = accountIcon(account.kind),
                    hint = account.kind.title,
                ) { onPick(at) }
            }
            repeat(2 - pair.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/**
 * Тип работы меняется вместе со ставкой налога по умолчанию.
 *
 * Своё число не теряется: если человек уже вписал ставку, она остаётся. Меняется только умолчание,
 * и только у ИП и авторских оно пустое: их ставка зависит от режима и вычетов (`B-530`).
 */
private fun DraftJob.withKind(kind: DraftJobKind): DraftJob {
    val untouched = tax.isBlank() || tax == "4"
    return copy(kind = kind, tax = if (untouched) kind.defaultTax else tax)
}

/**
 * Причина, по которой строка не попадёт в план: null значит «посчитается».
 *
 * Пустая сумма ошибкой не считается: ничего не обязательно, строка просто не даёт дохода.
 * Красным помечено только то, что нельзя посчитать: ноль, день вне месяца, ставка больше ста процентов.
 */
internal fun workProblem(job: DraftJob): String? =
    sumProblem(job) ?: percentProblem("Ставка налога", job.tax)

/** Сумма и день выплаты: то, что спрашивает шаг «Сумма и день», без ставки налога. */
private fun sumProblem(job: DraftJob): String? {
    if (job.kind.incomeKind == null) return null
    if (job.amount.isNotBlank() && parseKop(job.amount).v <= 0L) {
        return "Сумма дохода больше нуля: иначе строке нечего дать плану."
    }
    return dayProblem("День выплаты", job.payDay)
}

/**
 * Карточка дохода, начатого до волны 252: вид, сумма, день, налог и счёт правятся здесь же.
 *
 * Новый доход заводится веткой через «Добавить работу»; эта карточка нужна, чтобы бросок мастера
 * с прежним черновиком не потерял числа и их можно было поправить.
 */
@Composable
private fun LegacyIncomeCard(index: Int, income: DraftIncome, accounts: List<DraftAccount>, asOf: Date) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        CardHeader("Доход ${index + 1}", "wizard-income-remove-$index") {
            WizardDraftStore.change { it.withoutIncome(index) }
        }
        KitLabel("Вид дохода")
        IncomeKind.entries.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { kind ->
                    WizardChoice(
                        title = incomeKindTitle(kind),
                        selected = income.kind == kind,
                        tag = "wizard-income-kind-$index-${kind.name}",
                        icon = incomeIcon(kind),
                        hint = incomeHint(kind),
                    ) {
                        WizardDraftStore.change { d -> d.withIncome(index) { it.copy(kind = kind) } }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        WizardField("Название", income.name, "wizard-income-name-$index", placeholder = incomeKindTitle(income.kind)) { v ->
            WizardDraftStore.change { d -> d.withIncome(index) { it.copy(name = v) } }
        }
        // Сумма одна (решение владельца 12.12, `B-483`, `B-512`): диапазона «от и до» на экране больше нет.
        WizardField(
            label = "Примерная сумма в месяц, до налога",
            value = income.amount,
            tag = "wizard-income-amount-$index",
            numeric = true,
            suffix = "₽",
            placeholder = "25 000",
        ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(amount = moneyInput(v)) } } }
        // Старый черновик мог прийти с диапазоном: сумму для плана он сохраняет прежнюю,
        // чтобы бросок мастера не переписал план молча.
        if (income.range) {
            WizardNote(
                "Этот черновик начат с диапазоном: в плане прежняя сумма " +
                    rubText(income.plannedAmount() ?: Kop(0)) + "\u00A0₽. Одна сумма выше заменит её.",
            )
        }
        if (parseKop(income.amount).v > 0L) {
            income.plannedAmount()?.let { planned ->
                WizardNote("Для плана: " + rubText(planned) + "\u00A0₽ в месяц.", color = Kit.Text)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "День месяца",
                value = income.day,
                tag = "wizard-income-day-$index",
                numeric = true,
                placeholder = "27",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(day = dayInput(v)) } } }
            WizardField(
                label = "Ставка налога, %",
                value = income.tax,
                tag = "wizard-income-tax-$index",
                numeric = true,
                placeholder = "4",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(tax = percentInput(v)) } } }
        }
        AccountPicker(accounts, income.accountAt, "wizard-income-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withIncome(index) { it.copy(accountAt = at) } }
        }
        val net = incomeNet(income, asOf)
        if (net != null) {
            WizardNote("На руки примерно " + rubText(net) + "\u00A0₽: налог забирается из этой же суммы.")
        }
        val problem = income.problem()
        if (problem != null) {
            WizardNote(problem, color = Kit.Danger)
        } else if (income.amount.isBlank()) {
            WizardNote("Строка без суммы в план не идёт: впишите сумму, когда она станет известна.")
        }
    }
}

/** Шаг «Оклад и надбавки»: сколько платят до налога и какие коэффициенты. */
@Composable
internal fun SalaryStep(draft: WizardDraft, asOf: Date, index: Int) {
    val job = draft.jobs.getOrNull(index) ?: return
    WizardNote("Оклад вводится до налога, как в трудовом договоре. Надбавки вводятся в процентах.")
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "С какого дня платится оклад",
            value = job.startFrom,
            tag = "wizard-job-start-$index",
            placeholder = dateText(draft.startOn(asOf)),
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(startFrom = dateInput(v)) } } }
        WizardNote("Пусто значит с точки отсчёта мастера. Раньше этой даты зарплаты в плане не будет.")
        WizardField(
            label = "Оклад в месяц, до налога",
            value = job.salary,
            tag = "wizard-job-salary-$index",
            numeric = true,
            suffix = "₽",
            placeholder = "50 000",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(salary = moneyInput(v)) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "Районный, %",
                value = job.district,
                tag = "wizard-job-district-$index",
                numeric = true,
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(district = percentInput(v)) } } }
            WizardField(
                label = "Северный, %",
                value = job.north,
                tag = "wizard-job-north-$index",
                numeric = true,
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(north = percentInput(v)) } } }
        }
        percentProblem("Районный", job.district)?.let { WizardNote(it, color = Kit.Danger) }
        percentProblem("Северный", job.north)?.let { WizardNote(it, color = Kit.Danger) }
        if (job.salary.isBlank()) {
            WizardNote("Работа начнёт давать доход, когда появится оклад.")
        }
        WizardNote("Не помните: возьмите расчётный листок, там есть все строки.")
    }
}

/** Шаг «График работы»: режим и цикл смен. От режима зависит норма дней месяца. */
@Composable
internal fun ScheduleStep(draft: WizardDraft, index: Int) {
    val job = draft.jobs.getOrNull(index) ?: return
    val byCycle = job.mode == WorkMode.SHIFT || job.mode == WorkMode.WATCH
    WizardNote("От режима зависит, сколько рабочих дней в месяце и сколько придёт.")
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        KitLabel("Режим")
        WorkMode.entries.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { mode ->
                    WizardChoice(
                        title = workModeTitle(mode),
                        selected = job.mode == mode,
                        tag = "wizard-job-mode-$index-${mode.name}",
                        icon = workIcon(mode),
                        hint = workHint(mode),
                    ) {
                        WizardDraftStore.change { d -> d.withJob(index) { it.copy(mode = mode) } }
                    }
                }
            }
        }
        if (byCycle) {
            val watch = job.mode == WorkMode.WATCH
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = if (watch) "Дней на вахте" else "Дней работы",
                    value = job.cycleOn,
                    tag = "wizard-job-cycle-on-$index",
                    numeric = true,
                    placeholder = if (watch) "15" else "2",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(cycleOn = countInput(v)) } } }
                WizardField(
                    label = if (watch) "Дней дома" else "Дней отдыха",
                    value = job.cycleOff,
                    tag = "wizard-job-cycle-off-$index",
                    numeric = true,
                    placeholder = if (watch) "15" else "2",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(cycleOff = countInput(v)) } } }
            }
            val onDays = job.cycleOn.filter { it.isDigit() }.toIntOrNull() ?: 0
            val offDays = job.cycleOff.filter { it.isDigit() }.toIntOrNull() ?: 0
            if (!(onDays > 0 && offDays > 0)) {
                WizardNote(
                    if (watch) "Вахта: введите дни вахты и дни дома, оба больше нуля."
                    else "Цикл: введите число дней работы и отдыха, оба больше нуля.",
                    color = Kit.Warn,
                )
            }
        }
        WizardNote("Пятидневка берёт производственный календарь, сменный график и вахта считаются по циклу.")
    }
}

/** Шаг «Премии»: одна ставка в процентах от оклада и отметка о негарантированной премии. */
@Composable
internal fun BonusStep(draft: WizardDraft, index: Int) {
    val job = draft.jobs.getOrNull(index) ?: return
    WizardNote("Если премий нет, просто нажмите «Дальше». Ноль значит «премий нет».")
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        WizardField(
            label = "Премия, % от оклада",
            value = job.bonus,
            tag = "wizard-job-bonus-$index",
            numeric = true,
            placeholder = "0",
        ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(bonus = percentInput(v)) } } }
        KitLabel("Как часто платят")
        WizardChips {
            DraftBonusPeriod.entries.forEach { period ->
                WizardChoice(
                    // Короткие слова вместо переноса (слова владельца 05.12, `B-315`, `B-316`):
                    // «Каждый месяц» на узкой кнопке обрезалось до «Кажд…». Полное имя читает
                    // диктор, заголовок «Как часто платят» объясняет смысл.
                    title = when (period) {
                        DraftBonusPeriod.MONTHLY -> "Месяц"
                        DraftBonusPeriod.QUARTERLY -> "Квартал"
                        DraftBonusPeriod.YEARLY -> "Год"
                    },
                    talk = when (period) {
                        DraftBonusPeriod.MONTHLY -> "Каждый месяц"
                        DraftBonusPeriod.QUARTERLY -> "Раз в квартал"
                        DraftBonusPeriod.YEARLY -> "Раз в год"
                    },
                    selected = job.bonusPeriod == period,
                    tag = "wizard-job-bonus-period-$index-${period.name}",
                    icon = KitIcon.CASH,
                    // Подсказки у трёх кнопок убраны (`B-316`): строка «март, июнь, сентябрь,
                    // декабрь» переносилась и делала среднюю кнопку выше соседних.
                ) {
                    WizardDraftStore.change { d -> d.withJob(index) { it.copy(bonusPeriod = period) } }
                }
            }
        }
        if (job.bonusPeriod == DraftBonusPeriod.YEARLY) {
            WizardField(
                label = "Месяц годовой премии",
                value = job.bonusMonth,
                tag = "wizard-job-bonus-month-$index",
                numeric = true,
                placeholder = "12",
            ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(bonusMonth = countInput(v)) } } }
        }
        WizardCheck(
            text = "Премия не гарантирована",
            checked = !job.bonusGuaranteed,
            tag = "wizard-job-bonus-free-$index",
        ) { notGuaranteed ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(bonusGuaranteed = !notGuaranteed) } }
        }
        WizardNote("Отмеченная премия исключается из осторожного плана до подтверждения.")
        percentProblem("Премия", job.bonus)?.let { WizardNote(it, color = Kit.Danger) }
    }
}

/** Шаг «Даты выплат»: числа месяца, как в договоре. Переносы на рабочие дни приложение сделает само. */
@Composable
internal fun PaydaysStep(draft: WizardDraft, index: Int) {
    val job = draft.jobs.getOrNull(index) ?: return
    WizardNote("Числа месяца, как в договоре. Переносы на рабочие дни приложение сделает само.")
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        NoRemoveHeader(jobTitle(job, index))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "Аванс",
                value = job.advanceDay,
                tag = "wizard-job-advance-$index",
                numeric = true,
                placeholder = "25",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(advanceDay = dayInput(v)) } } }
            WizardField(
                label = "Зарплата",
                value = job.salaryDay,
                tag = "wizard-job-payday-$index",
                numeric = true,
                placeholder = "10",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withJob(index) { it.copy(salaryDay = dayInput(v)) } } }
        }
        PaymentAccountPicker(draft.accounts, job.accountAt, "wizard-pay-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(accountAt = at) } }
        }
        dayProblem("Аванс", job.advanceDay)?.let { WizardNote(it, color = Kit.Danger) }
        dayProblem("Зарплата", job.salaryDay)?.let { WizardNote(it, color = Kit.Danger) }
        WizardNote("В коротком месяце день 31 встанет на последний день месяца. Выходной или праздник значит платёж раньше.")
    }
}

/**
 * Шаг «Расчётный листок»: строки листка этой работы по введённым условиям и удержания.
 *
 * Листок берётся из того же FinanceSnapshot, что и экран «Листок»: черновик превращается в профиль,
 * чистый FinanceEngine считает снимок, payslipOf достаёт из него листок месяца. Второго расчёта нет,
 * поэтому числа на шаге и после «Открыть» совпадают.
 * Удержания стоят здесь потому, что это строки того же листка: зарплата, из которой удержали.
 * Удержания общие для всех работ профиля, поэтому список одинаков в ветке любой работы.
 */
@Composable
internal fun PayslipStep(draft: WizardDraft, asOf: Date, index: Int) {
    val job = draft.jobs.getOrNull(index) ?: return
    val start = draft.startOn(asOf)
    val jobId = JobId("job-${index + 1}")
    val profile = draft.toProfile(asOf)
    val inProfile = profile.jobs.firstOrNull { it.id == jobId }
    WizardNote("Удержание считается от суммы после налога: то есть от того, что уже пришло человеку.")
    if (inProfile == null) {
        WizardNote("Листка пока нет: впишите оклад или ставку в час на прошлых шагах ветки.")
    } else {
        val snapshot = wizardSnapshot(profile, asOf) { FinanceBook.calculate(profile, asOf).overview }
        // Листок можно посмотреть за любой месяц условий оклада (слова владельца 05.12, `B-317`).
        // По умолчанию открыт текущий месяц: ответ владельца 05.12.
        var month by remember(jobId, asOf.y, asOf.m) { mutableStateOf(asOf.ym) }
        val months = remember(jobId, asOf.y, asOf.m) { payslipMonths(inProfile, asOf) }
        PayslipMonthPick(months, month, index) { month = it }
        if (snapshot != null) PayslipPreview(snapshot, inProfile.name, inProfile.id, month)
        // Личный календарь работы: здесь же, потому что отпуск и больничный меняют именно листок.
        WizardCalendarCard(draft, asOf)
    }
    KitLabel("УДЕРЖАНИЯ ИЗ ЗАРАБОТКА И ПЕНСИИ")
    // С волны 292 база удержания определена владельцем (`B-538`): заработок и пенсия.
    WizardNote("Считается с аванса, зарплаты, премий, больничных, отпускных и пенсии. Аренда, кэшбэк и проценты по вкладу в базу не входят.")
    WizardNote("Больше половины выплаты удержать нельзя: остаток перенесётся на следующий раз. Шаг можно пропустить.")
    draft.withholdings.forEachIndexed { i, withholding -> WithholdingCard(i, withholding, start) }
    WizardLink("Добавить удержание", "wizard-withhold-add", color = Kit.Accent) {
        WizardDraftStore.change { it.copy(withholdings = it.withholdings + DraftWithholding()) }
    }
    val empty = draft.withholdings.count { parseBp(it.share).v <= 0 && parseKop(it.amount).v <= 0L }
    if (empty > 0) {
        WizardNote(
            "Удержаний без доли и без суммы: $empty. В профиль они не попадут, пока не задать правило.",
            color = Kit.Warn,
        )
    }
}

/**
 * Расчётный листок работы на текущий месяц: то же, что человек увидит в листке на «Деньгах».
 * Ничего не вводит и не сохраняет: это показ уже введённых условий.
 */
/** Ряд месяцев листка: от начала оклада и на полгода вперёд (`B-317`).
 *
 * Месяцев бывает много (оклад задан на годы назад), поэтому ряд листается вбок. Подпись короткая:
 * «дек 2026». Нажатие показывает листок этого месяца в той же карточке ниже.
 */
@Composable
private fun PayslipMonthPick(months: List<YearMonth>, selected: YearMonth, jobIndex: Int, onPick: (YearMonth) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitText("Листок за месяц", color = Kit.Muted, size = KitType.Label)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            months.forEach { ym ->
                KitChip(
                    text = payslipMonthLabel(ym),
                    selected = ym == selected,
                    tag = "wizard-payslip-month-$jobIndex-" + ym,
                ) { onPick(ym) }
            }
        }
    }
}

@Composable
private fun PayslipPreview(snapshot: FinanceSnapshot, jobTitle: String, jobId: JobId, ym: YearMonth) {
    val slip = remember(snapshot, jobId, ym) { payslipOf(snapshot, jobId, ym) }
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitLabel(jobTitle + " · " + monthTitle(ym.m) + " " + ym.y)
        if (slip == null) {
            WizardNote(
                if (snapshot.blocked) {
                    "Расчёт неполный: листок пока не рассчитан."
                } else {
                    "Листка за этот месяц нет: считать нечего."
                },
            )
            return@Column
        }
        PayLine("Отработано", slip.workedDays.toString() + " из " + slip.normDays + " дней")
        PayLine("Оклад по дням", rubText(slip.base) + "\u00A0₽")
        if (slip.bonus.v > 0L) PayLine("Премия", rubText(slip.bonus) + "\u00A0₽")
        if (slip.district.v > 0L) PayLine("Районный", rubText(slip.district) + "\u00A0₽")
        if (slip.north.v > 0L) PayLine("Северная", rubText(slip.north) + "\u00A0₽")
        PayLine("Начислено", rubText(slip.gross) + "\u00A0₽", strong = true)
        PayLine("НДФЛ", "−" + rubText(slip.ndfl) + "\u00A0₽")
        // Выплаты по порядку дат (слова владельца 05.12, `B-317`): 10.12 раньше 25.12.
        payslipPaysOf(slip).forEach { pay ->
            val salary = pay.kind == PayslipPayKind.SALARY
            PayLine(
                pay.payslipPayTitle(),
                rubText(pay.amount) + "\u00A0₽",
                strong = salary,
            )
        }
    }
}

/** Строка листка: подпись слева, значение справа. */
@Composable
private fun PayLine(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitText(
            label,
            Modifier.weight(1f),
            color = Kit.Muted,
            size = KitType.Label,
            lineHeight = KitType.NoteLine,
        )
        KitText(
            value,
            color = Kit.Text,
            size = if (strong) KitType.Emphasis else KitType.Body,
            weight = if (strong) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

/** Карточка удержания: вид, правило в доле или сумме, сроки и получатель. */
@Composable
private fun WithholdingCard(index: Int, withholding: DraftWithholding, start: Date) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        CardHeader("Удержание ${index + 1}", "wizard-withhold-remove-$index") {
            WizardDraftStore.change { it.withoutWithholding(index) }
        }
        KitLabel("Вид удержания")
        // Во всю ширину: «Исполнительный лист» в половину ряда обрезался многоточием.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WithholdKind.entries.forEach { kind ->
                WizardChoiceWide(
                    title = withholdKindTitle(kind),
                    selected = withholding.kind == kind,
                    tag = "wizard-withhold-kind-$index-${kind.name}",
                    icon = withholdIcon(kind),
                    hint = withholdHint(kind),
                ) {
                    WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(kind = kind) } }
                }
            }
        }
        WizardField("Название", withholding.name, "wizard-withhold-name-$index", placeholder = withholdKindTitle(withholding.kind)) { v ->
            WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(name = v) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "Доля, %",
                value = withholding.share,
                tag = "wizard-withhold-share-$index",
                numeric = true,
                placeholder = "25",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(share = percentInput(v)) } } }
            WizardField(
                label = "Или сумма",
                value = withholding.amount,
                tag = "wizard-withhold-amount-$index",
                numeric = true,
                suffix = "₽",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(amount = moneyInput(v)) } } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "С какого дня",
                value = withholding.from,
                tag = "wizard-withhold-from-$index",
                placeholder = dateText(start),
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(from = dateInput(v)) } } }
            WizardField(
                label = "По какой день",
                value = withholding.until,
                tag = "wizard-withhold-until-$index",
                placeholder = "бессрочно",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(until = dateInput(v)) } } }
        }
        WizardField(
            "Получатель",
            withholding.payee,
            "wizard-withhold-payee-$index",
            placeholder = withholdPayeeHint(withholding.kind),
        ) { v ->
            WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(payee = v) } }
        }
        val problem = withholding.problem(start)
        if (problem != null) {
            WizardNote(problem, color = Kit.Danger)
        } else {
            withholding.warning()?.let { WizardNote(it, color = Kit.Warn) }
        }
    }
}

/** Шапка карточки с кнопкой «Убрать»: строка списка убирается целиком. */
@Composable
private fun CardHeader(title: String, removeTag: String, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitLabel(title, Modifier.weight(1f))
        WizardLink("Убрать", removeTag, color = Kit.Muted, onClick = onRemove)
    }
}

/** Шапка карточки без «Убрать»: работа убирается на первом шаге, здесь только её условия. */
@Composable
private fun NoRemoveHeader(title: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitLabel(title, Modifier.weight(1f))
    }
}

/** Процент из поля в пределах ста: больше ста процентов надбавки не бывает. */
private fun percentProblem(label: String, text: String): String? =
    if (text.isNotBlank() && parseBp(text).v > 10_000) "$label больше 100 процентов: проверьте число." else null

/** День месяца из поля: 1..31. Пустое поле ошибкой не считается. */
private fun dayProblem(label: String, text: String): String? {
    val value = text.trim().toIntOrNull() ?: return null
    return if (value in 1..31) null else "$label: день от 1 до 31."
}

/** Текст в поле даты: цифры и разделители, больше десяти знаков не нужно. */
internal fun dateInput(text: String): String = text.trim()

/** Что останется на руки с суммы, которая идёт в план: диапазон берёт выбранную оценку. */
private fun incomeNet(income: DraftIncome, asOf: Date): Kop? {
    val planned = income.plannedAmount() ?: return null
    if (planned.v <= 0L) return null
    if (parseBp(income.tax).v > 10_000) return null
    return IncomeSource(
        id = IncomeId("preview"),
        kind = income.kind,
        name = income.name,
        from = asOf,
        amount = planned,
        day = 1,
        taxBp = Bp(parseBp(income.tax).v),
    ).net()
}

@Composable
internal fun PaymentAccountPicker(accounts: List<DraftAccount>, selected: Int, tag: String, onPick: (Int) -> Unit) {
    val options = paymentAccounts(accounts)
    val current = selected.takeIf { it in options } ?: options.entries.first { it.value.kind == Account.Kind.CASH }.key
    if (options.size == 1) {
        KitLabel("Счёт · " + options.getValue(current).name)
        return
    }
    KitLabel("Счёт")
    options.entries.chunked(2).forEach { pair ->
        WizardChips {
            pair.forEach { (at, account) ->
                WizardChoice(
                    title = account.name, selected = at == current, tag = tag + at,
                    icon = accountIcon(account.kind), hint = account.kind.title,
                ) { onPick(at) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
