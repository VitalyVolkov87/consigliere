package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.ui.kit.KitType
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
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.IncomeEstimate
import com.wolfpaw.consigliere.core.model.IncomeId
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.data.draft.DraftAccount
import com.wolfpaw.consigliere.data.draft.DraftBonusPeriod
import com.wolfpaw.consigliere.data.draft.DraftIncome
import com.wolfpaw.consigliere.data.draft.DraftJob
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
import com.wolfpaw.consigliere.ui.screens.money.payDayText
import com.wolfpaw.consigliere.ui.screens.money.payslipPaysOf

/**
 * Шаги мастера, которых не было в первой версии: работа по частям (кто, сколько платят, как вы работаете,
 * премия, дни выплат, расчётный листок), подработка и удержания.
 *
 * Все шаги правят один черновик ([WizardDraftStore]) и ничего не пишут в профиль: он собирается только
 * по «Открыть» на последнем шаге (требование 61). Ни один шаг не запирает переход: пустое поле значит
 * «не задано», красным помечено только то, что посчитать нельзя.
 */

/** Шаг «Источники дохода и работа»: работы карточками. Работу можно не заводить (источники дохода необязательны). */
@Composable
internal fun IncomeStep(draft: WizardDraft) {
    WizardNote("Отметьте всё, что есть. Мест работы может быть несколько, каждое посчитаем отдельно.")
    WizardNote("Можно пропустить: тогда доходов в плане не будет, останутся только расходы. Это нормально.")
    draft.jobs.forEachIndexed { i, job -> WorkCard(i, job) }
    // Кнопка стоит сразу после карточек и до пояснений: на низком экране прежняя ссылка
    // уходила за нижнюю панель, и работу было некуда добавить (слова владельца 04.12).
    KitButton(
        "Добавить работу",
        Modifier.testTag("wizard-job-add"),
        secondary = true,
        fullWidth = true,
        icon = KitIcon.PLUS,
    ) {
        WizardDraftStore.change { it.copy(jobs = it.jobs + DraftJob()) }
    }
    WizardNote("Оклад, коэффициенты и дни выплат спросим на следующих шагах. Подработка настраивается отдельным шагом.")
}

/** Шаг «Подработка»: доход не с работы. Свои поля и свой налог, поэтому отдельный шаг. */
@Composable
internal fun ExtraIncomeStep(draft: WizardDraft, asOf: Date) {
    WizardNote("Второе место дохода: заказы, аренда, другое. Шаг можно пропустить.")
    draft.incomes.forEachIndexed { i, income -> IncomeCard(i, income, draft.accounts, asOf) }
    KitButton(
        "Добавить подработку",
        Modifier.testTag("wizard-income-add"),
        secondary = true,
        fullWidth = true,
        icon = KitIcon.PLUS,
    ) {
        WizardDraftStore.change { it.copy(incomes = it.incomes + DraftIncome()) }
    }
    if (draft.incomes.isEmpty()) {
        WizardNote("Без подработки в плане будут только доходы с работы.")
    } else {
        WizardNote(
            "Ставка налога пишется в процентах: у самозанятости это НПД 4 процента. " +
                "Ноль значит «налог не удерживают», например когда его платит заказчик.",
        )
    }
}

/** Карточка работы на первом шаге: название, чтобы работа жила своей карточкой. Условия на следующих шагах. */
@Composable
private fun WorkCard(index: Int, job: DraftJob) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        CardHeader("Работа ${index + 1}", "wizard-job-remove-$index") {
            WizardDraftStore.change { it.withoutJob(index) }
        }
        WizardField("Название работы", job.name, "wizard-job-name-$index", placeholder = "Основная работа") { v ->
            WizardDraftStore.change { d -> d.withJob(index) { it.copy(name = v) } }
        }
    }
}

/** Карточка подработки: вид, сумма до налога, день, ставка налога и счёт. */
@Composable
private fun IncomeCard(index: Int, income: DraftIncome, accounts: List<DraftAccount>, asOf: Date) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        CardHeader("Подработка ${index + 1}", "wizard-income-remove-$index") {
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
        // Сумма бывает разной: те же две границы и четыре оценки, что в листе «Данных» (`B-99`).
        // Сумму для плана считает `incomePlanAmount`, а он зовёт `plannedIncome`: второго счёта нет.
        KitLabel("Сумма до налога")
        WizardChips {
            WizardChoice(
                title = "Одна сумма",
                selected = !income.range,
                tag = "wizard-income-range-$index-off",
                icon = KitIcon.CASH,
                hint = "каждый месяц столько",
            ) { WizardDraftStore.change { d -> d.withIncome(index) { it.copy(range = false) } } }
            WizardChoice(
                title = "От и до",
                selected = income.range,
                tag = "wizard-income-range-$index-on",
                icon = KitIcon.BARS,
                hint = "сумма бывает разной",
            ) { WizardDraftStore.change { d -> d.withIncome(index) { it.copy(range = true) } } }
        }
        if (income.range) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "От",
                    value = income.amount,
                    tag = "wizard-income-amount-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(amount = moneyInput(v)) } } }
                WizardField(
                    label = "До",
                    value = income.amountTo,
                    tag = "wizard-income-amount-to-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(amountTo = moneyInput(v)) } } }
            }
            KitLabel("Что брать в расчёт")
            IncomeEstimate.entries.chunked(2).forEach { row ->
                WizardChips {
                    row.forEach { estimate ->
                        WizardChoice(
                            title = estimate.label,
                            selected = income.estimate == estimate,
                            tag = "wizard-income-estimate-$index-${estimate.name}",
                            icon = estimateIcon(estimate),
                            hint = estimateHint(estimate),
                        ) {
                            WizardDraftStore.change { d -> d.withIncome(index) { it.copy(estimate = estimate) } }
                        }
                    }
                    repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (income.estimate == IncomeEstimate.OWN) {
                WizardField(
                    label = "Своя сумма до налога",
                    value = income.ownAmount,
                    tag = "wizard-income-own-$index",
                    numeric = true,
                    suffix = "₽",
                    placeholder = "12 000",
                ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(ownAmount = moneyInput(v)) } } }
            }
        } else {
            WizardField(
                label = "Сумма до налога",
                value = income.amount,
                tag = "wizard-income-amount-$index",
                numeric = true,
                suffix = "₽",
            ) { v -> WizardDraftStore.change { d -> d.withIncome(index) { it.copy(amount = moneyInput(v)) } } }
        }
        income.plannedAmount()?.let { planned ->
            WizardNote("Для плана: " + rubText(planned) + "\u00A0₽ в месяц.", color = Kit.Text)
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
        if (income.kind == IncomeKind.CONTRACT) {
            WizardNote("У договора ГПХ налог обычно удерживает заказчик: тогда ставка ноль, а сумма уже на руки.")
        } else {
            WizardNote("НПД 4 процента ставится по умолчанию: столько забирает налог на профессиональный доход.")
        }
        if (accounts.isNotEmpty()) {
            KitLabel("Счёт")
            accounts.indices.toList().chunked(2).forEach { pair ->
                WizardChips {
                    pair.forEach { at ->
                        val account = accounts[at]
                        WizardChoice(
                            title = account.name.trim().ifBlank { "Счёт ${at + 1}" },
                            selected = income.accountAt == at,
                            tag = "wizard-income-account-$index-" + at,
                            icon = accountIcon(account.kind),
                            hint = account.kind.title,
                        ) {
                            WizardDraftStore.change { d -> d.withIncome(index) { it.copy(accountAt = at) } }
                        }
                    }
                    repeat(2 - pair.size) { Spacer(Modifier.weight(1f)) }
                }
            }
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
internal fun SalaryStep(draft: WizardDraft, asOf: Date) {
    if (draft.jobs.isEmpty()) {
        WizardNote("Работ пока нет: этот шаг можно пропустить. Работу можно добавить на первом шаге.")
        return
    }
    WizardNote("Оклад вводится до налога, как в трудовом договоре. Надбавки вводятся в процентах.")
    draft.jobs.forEachIndexed { i, job ->
        Column(
            Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            NoRemoveHeader(job.name.trim().ifBlank { "Работа ${i + 1}" })
            WizardField(
                label = "С какого дня платится оклад",
                value = job.startFrom,
                tag = "wizard-job-start-$i",
                placeholder = dateText(draft.startOn(asOf)),
            ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(startFrom = dateInput(v)) } } }
            WizardNote("Пусто значит с точки отсчёта мастера. Раньше этой даты зарплаты в плане не будет.")
            WizardField(
                label = "Оклад в месяц, до налога",
                value = job.salary,
                tag = "wizard-job-salary-$i",
                numeric = true,
                suffix = "₽",
                placeholder = "50 000",
            ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(salary = moneyInput(v)) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Районный, %",
                    value = job.district,
                    tag = "wizard-job-district-$i",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(district = percentInput(v)) } } }
                WizardField(
                    label = "Северный, %",
                    value = job.north,
                    tag = "wizard-job-north-$i",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(north = percentInput(v)) } } }
            }
            percentProblem("Районный", job.district)?.let { WizardNote(it, color = Kit.Danger) }
            percentProblem("Северный", job.north)?.let { WizardNote(it, color = Kit.Danger) }
            if (job.salary.isBlank()) {
                WizardNote("Работа начнёт давать доход, когда появится оклад.")
            }
        }
    }
    WizardNote("Не помните: возьмите расчётный листок, там есть все строки.")
}

/** Шаг «График работы»: режим и цикл смен. От режима зависит норма дней месяца. */
@Composable
internal fun ScheduleStep(draft: WizardDraft) {
    if (draft.jobs.isEmpty()) {
        WizardNote("Работ пока нет: этот шаг можно пропустить. Работу можно добавить на первом шаге.")
        return
    }
    WizardNote("От режима зависит, сколько рабочих дней в месяце и сколько придёт.")
    draft.jobs.forEachIndexed { i, job ->
        val byCycle = job.mode == WorkMode.SHIFT || job.mode == WorkMode.WATCH
        Column(
            Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            NoRemoveHeader(job.name.trim().ifBlank { "Работа ${i + 1}" })
            KitLabel("Режим")
            WorkMode.entries.chunked(2).forEach { row ->
                WizardChips {
                    row.forEach { mode ->
                        WizardChoice(
                            title = workModeTitle(mode),
                            selected = job.mode == mode,
                            tag = "wizard-job-mode-$i-${mode.name}",
                            icon = workIcon(mode),
                            hint = workHint(mode),
                        ) {
                            WizardDraftStore.change { d -> d.withJob(i) { it.copy(mode = mode) } }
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
                        tag = "wizard-job-cycle-on-$i",
                        numeric = true,
                        placeholder = if (watch) "15" else "2",
                        modifier = Modifier.weight(1f),
                    ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(cycleOn = countInput(v)) } } }
                    WizardField(
                        label = if (watch) "Дней дома" else "Дней отдыха",
                        value = job.cycleOff,
                        tag = "wizard-job-cycle-off-$i",
                        numeric = true,
                        placeholder = if (watch) "15" else "2",
                        modifier = Modifier.weight(1f),
                    ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(cycleOff = countInput(v)) } } }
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
        }
    }
    WizardNote("Пятидневка берёт производственный календарь, сменный график и вахта считаются по циклу.")
}

/** Шаг «Премии»: одна ставка в процентах от оклада и отметка о негарантированной премии. */
@Composable
internal fun BonusStep(draft: WizardDraft) {
    if (draft.jobs.isEmpty()) {
        WizardNote("Работ пока нет, поэтому и премий нет: без работы премию считать не от чего.")
        return
    }
    WizardNote("Если премий нет, просто нажмите «Дальше». Ноль значит «премий нет».")
    draft.jobs.forEachIndexed { i, job ->
        Column(
            Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            NoRemoveHeader(job.name.trim().ifBlank { "Работа ${i + 1}" })
            WizardField(
                label = "Премия, % от оклада",
                value = job.bonus,
                tag = "wizard-job-bonus-$i",
                numeric = true,
                placeholder = "0",
            ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(bonus = percentInput(v)) } } }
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
                        tag = "wizard-job-bonus-period-$i-${period.name}",
                        icon = KitIcon.CASH,
                        // Подсказки у трёх кнопок убраны (`B-316`): строка «март, июнь, сентябрь,
                        // декабрь» переносилась и делала среднюю кнопку выше соседних.
                    ) {
                        WizardDraftStore.change { d -> d.withJob(i) { it.copy(bonusPeriod = period) } }
                    }
                }
            }
            if (job.bonusPeriod == DraftBonusPeriod.YEARLY) {
                WizardField(
                    label = "Месяц годовой премии",
                    value = job.bonusMonth,
                    tag = "wizard-job-bonus-month-$i",
                    numeric = true,
                    placeholder = "12",
                ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(bonusMonth = countInput(v)) } } }
            }
            WizardCheck(
                text = "Премия не гарантирована",
                checked = !job.bonusGuaranteed,
                tag = "wizard-job-bonus-free-$i",
            ) { notGuaranteed ->
                WizardDraftStore.change { d -> d.withJob(i) { it.copy(bonusGuaranteed = !notGuaranteed) } }
            }
            WizardNote("Отмеченная премия исключается из осторожного плана до подтверждения.")
            percentProblem("Премия", job.bonus)?.let { WizardNote(it, color = Kit.Danger) }
        }
    }
}

/** Шаг «Даты выплат»: числа месяца, как в договоре. Переносы на рабочие дни приложение сделает само. */
@Composable
internal fun PaydaysStep(draft: WizardDraft) {
    if (draft.jobs.isEmpty()) {
        WizardNote("Работ пока нет: этот шаг можно пропустить. Работу можно добавить на первом шаге.")
        return
    }
    WizardNote("Числа месяца, как в договоре. Переносы на рабочие дни приложение сделает само.")
    draft.jobs.forEachIndexed { i, job ->
        Column(
            Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            NoRemoveHeader(job.name.trim().ifBlank { "Работа ${i + 1}" })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Аванс",
                    value = job.advanceDay,
                    tag = "wizard-job-advance-$i",
                    numeric = true,
                    placeholder = "25",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(advanceDay = dayInput(v)) } } }
                WizardField(
                    label = "Зарплата",
                    value = job.salaryDay,
                    tag = "wizard-job-payday-$i",
                    numeric = true,
                    placeholder = "10",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withJob(i) { it.copy(salaryDay = dayInput(v)) } } }
            }
            dayProblem("Аванс", job.advanceDay)?.let { WizardNote(it, color = Kit.Danger) }
            dayProblem("Зарплата", job.salaryDay)?.let { WizardNote(it, color = Kit.Danger) }
        }
    }
    WizardNote("В коротком месяце день 31 встанет на последний день месяца. Выходной или праздник значит платёж раньше.")
}

/**
 * Шаг «Расчётный листок»: сначала строки листка по введённым условиям работы, ниже удержания.
 *
 * Листок считает тот же [Engine], что и экран «Деньги», поэтому числа на шаге и после «Открыть» совпадают.
 * Удержания стоят здесь потому, что это строки того же листка: зарплата, из которой удержали
 * (в документе мастера удержания настраиваются до проверки листка). Шаг можно пропустить целиком.
 */
@Composable
internal fun PayslipStep(draft: WizardDraft, asOf: Date) {
    val start = draft.startOn(asOf)
    WizardNote("Удержание считается от суммы после налога: то есть от того, что уже пришло человеку.")
    if (draft.jobs.isEmpty()) {
        WizardNote("Работ пока нет, поэтому и листка нет. Удержания начнут действовать, когда появится зарплата.")
    } else {
        val profile = draft.toProfile(asOf)
        val engine = remember(profile, asOf) { Engine(profile, asOf = asOf) }
        // Листок можно посмотреть за любой месяц условий оклада (слова владельца 05.12, `B-317`).
        // По умолчанию открыт текущий месяц: ответ владельца 05.12.
        profile.jobs.forEachIndexed { index, job ->
            var month by remember(job.id) { mutableStateOf(asOf.ym) }
            val months = remember(job.id, asOf.y, asOf.m) { payslipMonths(job, asOf) }
            PayslipMonthPick(months, month, index) { month = it }
            PayslipPreview(engine, job.name, job.id, month)
        }
        // Личный календарь работы: здесь же, потому что отпуск и больничный меняют именно листок.
        WizardCalendarCard(draft, asOf, engine)
    }
    KitLabel("УДЕРЖАНИЯ ИЗ ЗАРПЛАТЫ")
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
private fun PayslipPreview(engine: Engine, jobTitle: String, jobId: JobId, ym: YearMonth) {
    val slip = remember(engine, jobId, ym) { engine.payslip(jobId, ym) }
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitLabel(jobTitle + " · " + monthTitle(ym.m) + " " + ym.y)
        if (slip == null) {
            WizardNote("Листка за этот месяц нет: считать нечего.")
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
                (if (salary) "Зарплата " else "Аванс ") + payDayText(pay.date),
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
        WithholdKind.entries.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { kind ->
                    WizardChoice(
                        title = withholdKindTitle(kind),
                        selected = withholding.kind == kind,
                        tag = "wizard-withhold-kind-$index-${kind.name}",
                        icon = withholdIcon(kind),
                        hint = withholdHint(kind),
                    ) {
                        WizardDraftStore.change { d -> d.withWithholding(index) { it.copy(kind = kind) } }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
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
internal fun dateInput(text: String): String =
    text.filter { it.isDigit() || it == '.' || it == '-' || it == '/' }.take(10)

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
