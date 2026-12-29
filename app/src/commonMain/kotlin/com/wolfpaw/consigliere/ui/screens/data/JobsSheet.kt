package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.Months
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Cycle
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.jobsInDisplayOrder
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SickLeave
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditLabel
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.monthName
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.parseDateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText
import com.wolfpaw.consigliere.core.finance.currentSchedule
import com.wolfpaw.consigliere.core.finance.scheduleFrom
import com.wolfpaw.consigliere.core.finance.indexedFromMonth
import com.wolfpaw.consigliere.core.finance.canIndexFrom

/**
 * Работы (4.02, 4.04, 4.05, 4.06, 4.07): список, условия, премии, отпуска, больничные и история условий.
 *
 * Главное правило файла. Условия работы не переписываются. Оклад, районный коэффициент, северная надбавка,
 * дни выплат и премии живут в записи [JobTerms] с датой, и правка это новая запись с даты, строго позже
 * предыдущей. Прошлые месяцы считаются по условиям своего времени, поэтому переписанное условие тихо
 * изменило бы уже прошедшие выплаты. Отсюда поле «новая ставка с даты»: пока оно пустое, а числа условия
 * не менялись, история остаётся как была.
 *
 * Второе правило. Работа, у которой есть выплаты в будущем или записи, не удаляется: её закрывают датой.
 * Удаление стирает историю выплат, а это прошлое человека (требование 18). Если привязок нет, приложение
 * спрашивает и удаляет.
 *
 * Третье правило. Ошибки ввода видны строкой и называют, что именно не так: пустое название, отрицательный
 * оклад, день выплаты вне 1..31, конец раньше начала, отпуск кончается раньше начала, дата новой ставки
 * не позже прошлой. Сохранение при этом не молчит: человек знает, почему ничего не записалось.
 *
 * Лист не прокручивается сам: [ExplainSheet] уже прокручивает своё содержимое, вложенная прокрутка даёт
 * бесконечные ограничения по высоте и падение.
 */
@Composable
fun JobsSheet(state: AppState, onClose: () -> Unit, openId: String? = null) {
    var editing by remember {
        mutableStateOf(openId?.let { id -> state.profile?.jobs?.firstOrNull { it.id.v == id } })
    }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val profile = state.profile ?: return

    if (adding || editing != null) {
        JobForm(
            state = state,
            job = editing,
            onClose = { adding = false; editing = null },
            onDeleted = { name -> message = "Работа «" + name + "» удалена, её выплаты ушли из плана." },
            onSaved = { text -> message = text },
        )
        return
    }

    ExplainSheet("Работы", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.jobs.isEmpty()) {
                KitLabel("Работ пока нет: план считается без дохода, а работа добавится позже.")
            }
            profile.jobsInDisplayOrder().forEach { job -> JobCard(job, profile.accounts) { editing = job } }

            message?.let { text ->
                Text(
                    text,
                    Modifier.fillMaxWidth().testTag("jobs-message"),
                    color = Kit.Accent,
                    fontSize = KitType.Label.sp,
                    lineHeight = 18.sp,
                )
            }

            KitButton("Добавить работу", Modifier.fillMaxWidth().testTag("jobs-add"), fullWidth = true) { adding = true }
            KitLabel(
                "Оклад и надбавки меняются новой записью с даты. Прошлые месяцы считаются по условиям своего времени.",
            )
        }
    }
}

/** Одна работа списком: название, оклад, дни выплат, режим и дата окончания, если она есть. */
@Composable
private fun JobCard(job: Job, accounts: List<Account>, open: () -> Unit) {
    val last = job.terms.last()
    val schedule = job.currentSchedule
    val payLine = buildList {
        add(
            if (schedule.hourly && last.hourlyRate.v > 0L) {
                "ставка " + rubText(last.hourlyRate) + "\u00A0₽ в час · выплаты " + last.advanceDay + " и " + last.salaryDay + " числа"
            } else {
                "оклад " + rubText(last.salary) + "\u00A0₽ · аванс " + last.advanceDay + ", зарплата " + last.salaryDay + " числа"
            },
        )
        decSalaryLine(last.decSalaryDay).takeIf { it.isNotEmpty() }?.let { add(it) }
    }.joinToString(" · ")
    val end = job.endedOn
    val tail = buildList {
        add(modeTitle(schedule.mode))
        if (end != null) add("конец " + longDate(end))
        // Куда приходит зарплата (решение владельца 29.11, `B-115`): счёт виден в списке, а не только в форме.
        job.account?.let { add("счёт " + accountName(accounts, it)) }
    }.joinToString(" · ")

    KitCard(
        modifier = Modifier.testTag("jobs-job-" + job.id.v),
        onClick = open,
        talk = "Работа " + job.name + ", " + payLine + ", " + tail + ". Открыть",
    ) {
        Text(job.name, color = Kit.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(payLine, color = Kit.Muted, fontSize = KitType.Label.sp, lineHeight = 18.sp)
        Text(tail, color = Kit.Muted, fontSize = KitType.Small.sp, lineHeight = 16.sp)
    }
}

/** Черновик периода: отпуска и больничного. Даты вводятся текстом, пустая строка это «нет даты». */
private data class PeriodDraft(val start: String, val end: String)

/** Черновик премии. Разовую выплату отличает указанная дата. */
private data class BonusDraft(
    val name: String,
    val sum: Boolean,
    val value: String,
    val onWorked: Boolean,
    val notGuaranteed: Boolean,
    val months: Set<Int>,
    val withCoefficients: Boolean = true,
    val payDate: String = "",
    val coefficientsWithSalary: Boolean = false,
)

/**
 * Форма работы. Поля идут в том порядке, в каком человек о них думает: как называется, сколько платят,
 * когда платят, как считается аванс, какой график, когда работа началась и кончилась, премии, отпуска,
 * история условий.
 */
@Composable
private fun JobForm(
    state: AppState,
    job: Job?,
    onClose: () -> Unit,
    onDeleted: (String) -> Unit,
    onSaved: (String) -> Unit,
) {
    val profile = state.profile ?: return
    val asOf = state.asOf
    val isNew = job == null
    val last = job?.terms?.lastOrNull()
    val scheduleNow = job?.currentSchedule

    var name by remember { mutableStateOf(job?.name.orEmpty()) }
    var salary by remember { mutableStateOf(last?.salary?.let { rubText(it) }.orEmpty()) }
    // Почасовая работа: ставка в час вместо оклада. Поля уже есть в модели и в расчёте зарплаты,
    // лист их не спрашивал, поэтому почасовую из мастера нельзя было ни увидеть, ни поправить.
    var hourly by remember { mutableStateOf(scheduleNow?.hourly ?: false) }
    var byNorm by remember { mutableStateOf(hourly && (last?.hourlyRate?.v ?: 0L) == 0L) }
    var hourlyRate by remember {
        mutableStateOf(last?.hourlyRate?.takeIf { it.v > 0L }?.let { rubText(it) }.orEmpty())
    }
    var district by remember { mutableStateOf(last?.districtBp?.let { factorText(it) } ?: "1") }
    var north by remember { mutableStateOf(last?.northBp?.let { percentText(it) }.orEmpty()) }
    var advanceDay by remember { mutableStateOf((last?.advanceDay ?: 25).toString()) }
    var salaryDay by remember { mutableStateOf((last?.salaryDay ?: 10).toString()) }
    var decSalary by remember { mutableStateOf(last?.decSalaryDay != null) }
    var decSalaryDay by remember { mutableStateOf(last?.decSalaryDay?.toString().orEmpty()) }
    var shiftPayday by remember { mutableStateOf(last?.shiftPayday ?: true) }
    var advanceByPercent by remember { mutableStateOf((last?.advancePctBp?.v ?: 0) > 0) }
    var advancePct by remember {
        mutableStateOf(last?.advancePctBp?.takeIf { it.v > 0 }?.let { percentText(it) }.orEmpty())
    }
    var mode by remember { mutableStateOf(scheduleNow?.mode ?: WorkMode.FIVE) }
    var cycleOn by remember { mutableStateOf(scheduleNow?.cycle?.on?.takeIf { it > 0 }?.toString().orEmpty()) }
    var cycleOff by remember { mutableStateOf(scheduleNow?.cycle?.off?.takeIf { it > 0 }?.toString().orEmpty()) }
    var cycleStart by remember {
        mutableStateOf(scheduleNow?.cycle?.start?.let { dateText(it) } ?: if (isNew) dateText(asOf) else "")
    }
    var started by remember {
        mutableStateOf(job?.startedAt?.let { dateText(it) } ?: if (isNew) dateText(asOf) else "")
    }
    var account by remember { mutableStateOf(job?.account) }
    var ended by remember { mutableStateOf(job?.endedOn?.let { dateText(it) }.orEmpty()) }
    var seniorityYears by remember {
        mutableStateOf(job?.seniorityMonths?.let { (it / 12).toString() }.orEmpty())
    }
    var seniorityExtraMonths by remember {
        mutableStateOf(job?.seniorityMonths?.let { m -> (m % 12).takeIf { it > 0 }?.toString() }.orEmpty())
    }
    var bonuses by remember { mutableStateOf(last?.bonuses.orEmpty().map { it.toDraft() }) }
    var vacations by remember {
        mutableStateOf(job?.vacations.orEmpty().map { PeriodDraft(dateText(it.start), dateText(it.end)) })
    }
    var weekend by remember {
        mutableStateOf(job?.weekendWork.orEmpty())
    }
    var weekendDate by remember { mutableStateOf("") }
    var weekendPay by remember { mutableStateOf(com.wolfpaw.consigliere.core.model.WeekendPay.DOUBLE) }
    var sick by remember {
        mutableStateOf(job?.sick.orEmpty().map { PeriodDraft(dateText(it.start), dateText(it.end)) })
    }
    var newFrom by remember { mutableStateOf("") }
    var raiseByPercent by remember { mutableStateOf(false) }
    var indexPct by remember { mutableStateOf("") }
    var indexMonth by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    /** Собирает работу из полей. Возвращает null, если есть что исправить, и показывает причину строкой. */
    fun build(): Job? {
        val problems = mutableListOf<String>()

        fun dateOf(text: String, label: String): Date? {
            if (text.isBlank()) return null
            val parsed = parseDateText(text)
            if (parsed == null) problems.add(label + ": дата в виде " + dateText(asOf) + ".")
            return parsed
        }

        val title = name.trim()
        if (title.isEmpty()) {
            problems.add("Название работы не может быть пустым.")
        } else if (profile.jobs.any { it.id != job?.id && sameName(it.name, title) }) {
            problems.add("Такое название уже есть. Выберите другое.")
        }

        if (hasMinus(salary)) problems.add("Оклад не может быть отрицательным.")
        val money = parseRubText(salary) ?: Kop(0)
        if (hasMinus(hourlyRate)) problems.add("Ставка в час не может быть отрицательной.")
        val hourlyKop = parseRubText(hourlyRate) ?: Kop(0)
        if (hourly && !byNorm && hourlyRate.isNotBlank() && hourlyKop.v <= 0L) {
            problems.add("Ставка в час больше нуля: иначе работе нечего дать плану.")
        }
        if ((!hourly || byNorm) && salary.isBlank()) problems.add("Впишите оклад в месяц.")
        if (hourly && !byNorm && hourlyRate.isBlank()) problems.add("Впишите ставку в час.")

        val districtBp = parseFactorBp(district)
        when {
            districtBp == null -> problems.add("Районный коэффициент пишется множителем: 1,2 значит надбавка 20%.")
            districtBp > 10_000 -> problems.add("Районный коэффициент больше 2 не бывает. Если надбавка 20%, пишите 1,2.")
        }

        if (hasMinus(north)) problems.add("Северная надбавка не может быть отрицательной.")
        val northBp = parsePercentBp(north)
        when {
            northBp == null -> problems.add("Северная надбавка пишется процентами: 16 значит надбавка 16%.")
            northBp > 10_000 -> problems.add("Северная надбавка не больше 100%.")
        }

        val advanceDayValue = advanceDay.trim().toIntOrNull()
        if (advanceDayValue == null || advanceDayValue !in 1..31) problems.add("День аванса от 1 до 31.")
        val salaryDayValue = salaryDay.trim().toIntOrNull()
        if (salaryDayValue == null || salaryDayValue !in 1..31) problems.add("День зарплаты от 1 до 31.")
        val decSalaryDayValue = if (decSalary) parseDecSalaryDay(decSalaryDay) else null
        if (decSalary) decSalaryProblem(decSalaryDay)?.let { problems.add(it) }

        val pctBp = parsePercentBp(advancePct)
        if (advanceByPercent) {
            when {
                pctBp == null -> problems.add("Доля аванса пишется процентами: 40 значит 40% оклада.")
                pctBp > 10_000 -> problems.add("Доля аванса не больше 100%.")
            }
        }

        val shift = mode == WorkMode.SHIFT || mode == WorkMode.WATCH
        val onDays = cycleOn.trim().toIntOrNull()
        val offDays = cycleOff.trim().toIntOrNull()
        if (shift) {
            if (onDays == null || onDays !in 1..31) {
                problems.add(
                    if (mode == WorkMode.WATCH) {
                        "Для вахты задайте цикл: сколько рабочих дней подряд."
                    } else {
                        "Для сменного графика задайте цикл: сколько рабочих дней подряд."
                    },
                )
            }
            if (offDays == null || offDays !in 1..31) problems.add("Сколько выходных дней подряд, от 1 до 31.")
        }
        val cycleStartDate = if (shift) dateOf(cycleStart, "Начало цикла") else null

        val startDate = dateOf(started, "Начало работы")
        val endDate = dateOf(ended, "Окончание работы")
        if (startDate != null && endDate != null && endDate < startDate) {
            problems.add("Работа не может кончиться раньше, чем началась.")
        }

        val bonusList = mutableListOf<Bonus>()
        bonuses.forEach { draft ->
            val bonusName = draft.name.trim().ifBlank { "Премия" }
            if (draft.sum && draft.payDate.isNotBlank() && parseDateText(draft.payDate) == null)
                problems.add("Проверьте дату выплаты «" + bonusName + "».")
            if (hasMinus(draft.value)) problems.add("Размер премии «" + bonusName + "» не может быть отрицательным.")
            if (draft.sum) {
                bonusList.add(
                    Bonus(
                        name = bonusName,
                        fixed = parseRubText(draft.value) ?: Kop(0),
                        guaranteed = !draft.notGuaranteed,
                        months = draft.months,
                        onWorked = draft.onWorked,
                        withCoefficients = draft.withCoefficients,
                        payDate = if (draft.sum) parseDateText(draft.payDate) else null,
                        coefficientsWithSalary = draft.coefficientsWithSalary,
                    ),
                )
            } else {
                val bp = parsePercentBp(draft.value) ?: 0
                if (bp > 10_000) problems.add("Премия «" + bonusName + "» не больше 100% от оклада.")
                bonusList.add(
                    Bonus(
                        name = bonusName,
                        bp = Bp(bp),
                        guaranteed = !draft.notGuaranteed,
                        months = draft.months,
                        onWorked = draft.onWorked,
                        withCoefficients = draft.withCoefficients,
                        payDate = if (draft.sum) parseDateText(draft.payDate) else null,
                        coefficientsWithSalary = draft.coefficientsWithSalary,
                    ),
                )
            }
        }

        val vacationList = periodList(vacations, "Отпуск", "Отпуск кончается раньше, чем начинается.", problems) { from, to ->
            Vacation(from, to)
        }
        val sickList = periodList(sick, "Больничный", "Больничный кончается раньше, чем начинается.", problems) { from, to ->
            SickLeave(from, to)
        }

        val indexing = raiseByPercent && (indexPct.isNotBlank() || indexMonth.isNotBlank())
        val oldTerms = job?.terms.orEmpty()
        val previous = oldTerms.lastOrNull()
        val candidateSalary = if (hourly && !byNorm) Kop(0) else money
        val candidateHourlyRate = if (hourly && !byNorm) hourlyKop else Kop(0)
        val payChanged = previous != null &&
            (previous.salary != candidateSalary || previous.hourlyRate != candidateHourlyRate)
        val candidate = (previous ?: JobTerms(from = startDate ?: asOf, salary = Kop(0))).copy(
            from = previous?.from ?: (startDate ?: asOf),
            salary = candidateSalary,
            hourlyRate = candidateHourlyRate,
            districtBp = Bp(districtBp ?: 0),
            northBp = Bp(northBp ?: 0),
            advanceDay = advanceDayValue ?: 25,
            salaryDay = salaryDayValue ?: 10,
            decSalaryDay = decSalaryDayValue,
            shiftPayday = shiftPayday,
            advancePctBp = Bp(if (advanceByPercent) (pctBp ?: 0) else 0),
            bonuses = bonusList,
            raiseForAll = if (payChanged && !indexing) false else previous?.raiseForAll ?: false,
            raiseBp = if (payChanged && !indexing) Bp(0) else previous?.raiseBp ?: Bp(0),
        )

        val changed = previous == null || candidate != previous
        var termsFrom = previous?.from ?: (startDate ?: asOf)
        if (previous != null && (changed || newFrom.isNotBlank())) {
            val asked = dateOf(newFrom, "Новая ставка")
            termsFrom = when {
                asked == null -> {
                    problems.add("Укажите, с какой даты новые условия: например " + dateText(asOf) + ".")
                    previous.from
                }
                asked <= previous.from -> {
                    problems.add(
                        "Новая ставка не может быть с " + longDate(asked) + ": прошлое условие действует с " +
                            longDate(previous.from) + ". Дата должна быть позже.",
                    )
                    previous.from
                }
                startDate != null && asked < startDate -> {
                    problems.add("Условие не может быть раньше приёма на работу: " + longDate(startDate) + ".")
                    asked
                }
                else -> asked
            }
        }

        // Дописываем только вперёд: старое условие остаётся как было, иначе переписалась бы история.
        val appendTerm = previous == null || termsFrom > previous.from
        val terms = when {
            previous == null -> listOf(candidate.copy(from = termsFrom))
            appendTerm -> oldTerms + candidate.copy(from = termsFrom)
            else -> oldTerms
        }

        val firstFrom = terms.first().from
        if (startDate != null && startDate > firstFrom) {
            problems.add(
                "Работа не может начаться " + longDate(startDate) + ": первое условие действует с " +
                    longDate(firstFrom) + ".",
            )
        }

        // Второй способ повышения (`B-60`): процент с месяца. Новую сумму считает ядро, здесь только ввод.
        val indexMonthValue = parseIndexMonth(indexMonth)
        val indexBpValue = parseIndexPercent(indexPct)
        if (indexing) {
            when {
                indexBpValue == null || indexBpValue !in 1..10_000 ->
                    problems.add(indexPercentProblem(indexPct) ?: "Процент индексации пишется числом: например 8.")
                indexMonthValue == null ->
                    problems.add(indexMonthProblem(indexMonth) ?: "Месяц это число от 1 до 12 и год: например 03.2027.")
                previous == null -> problems.add("Индексация нужна работе с историей условий.")
                (!hourly || byNorm) && money != previous.salary -> problems.add(
                    "В способе «Процентом с месяца» новый оклад не вводят: его считает процент. " +
                        "Верните прежний оклад или выберите «Суммой с даты».",
                )
                indexMonthValue.first <= previous.from -> problems.add(indexTooEarlyWords(previous.from))
            }
        }

        incomeAccountProblem(profile, "зарплата", account)?.let { problems.add(it) }

        if (problems.isNotEmpty()) {
            error = problems.joinToString(" ")
            return null
        }
        error = null

        val cycle = if (shift) {
            (scheduleNow?.cycle ?: Cycle()).copy(
                on = onDays ?: 0,
                off = offDays ?: 0,
                start = cycleStartDate ?: startDate ?: asOf,
            )
        } else {
            scheduleNow?.cycle ?: Cycle()
        }

        // Стаж нужен для больничного: 60, 80 или 100 процентов. Пусто значит "неизвестен".
        val seniorityTotal: Int? = if (seniorityYears.isBlank() && seniorityExtraMonths.isBlank()) {
            null
        } else {
            (seniorityYears.toIntOrNull() ?: 0) * 12 + (seniorityExtraMonths.toIntOrNull() ?: 0)
        }

        val base = job
        val result = if (base == null) {
            Job(
                id = nextJobId(profile),
                name = title,
                terms = terms,
                vacations = vacationList,
                sick = sickList,
                weekendWork = weekend,
                startedAt = startDate,
                endedOn = endDate,
                hourly = hourly,
                mode = mode,
                cycle = cycle,
                seniorityMonths = seniorityTotal,
                account = account,
            )
        } else {
            val edited = base.copy(
                name = title,
                terms = terms,
                vacations = vacationList,
                sick = sickList,
                weekendWork = weekend,
                startedAt = startDate,
                endedOn = endDate,
                seniorityMonths = seniorityTotal,
                account = account,
            )
            val scheduleChanged = scheduleNow == null ||
                scheduleNow.mode != mode || scheduleNow.hourly != hourly || scheduleNow.cycle != cycle
            if (scheduleChanged) {
                val effective = YearMonth(asOf.y, asOf.m).next().first
                edited.scheduleFrom(effective, mode, hourly, cycle)
            } else {
                edited.copy(hourly = hourly, mode = mode, cycle = cycle)
            }
        }

        // Проверки выше прошли: месяц и процент разобраны, месяц позже прежнего условия.
        return if (indexing && indexMonthValue != null && indexBpValue != null) {
            result.indexedFromMonth(indexMonthValue, Bp(indexBpValue), today = asOf)
        } else {
            result
        }
    }

    fun save() {
        val built = build() ?: return
        state.edit { p ->
            if (isNew) {
                p.copy(jobs = p.jobs + built)
            } else {
                p.copy(jobs = p.jobs.map { if (it.id == built.id) built else it })
            }
        }
        val before = job?.terms?.lastOrNull()
        val added = built.terms.lastOrNull()
        val bp = parseIndexPercent(indexPct)
        if (raiseByPercent && before != null && added != null && added.raiseForAll && added.from > before.from && bp != null) {
            onSaved(indexSavedWords(built.name, YearMonth(added.from.y, added.from.m), Bp(bp), before.salary, added.salary))
        }
        onClose()
    }

    /** Удаление: сначала объяснение, если работа занята, и только потом вопрос. */
    fun requestDelete() {
        val target = job ?: return
        val usage = jobDeleteBlocker(profile, target, hasFuturePayout(state.financeSnapshot, target))
        if (usage != null) {
            blocked = usage
        } else {
            blocked = null
            confirmDelete = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        ExplainSheet(if (isNew) "Новая работа" else "Работа", onClose) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                JobField("Название работы", name, "job-name", "Название работы") { name = it }

                // Счёт работы (решения владельца 29.11, `B-115` и `B-136`): зарплата и всё остальное
                // приходит на него, и без счёта работа больше не сохраняется.
                EditLabel("Счёт")
                if (profile.accounts.isEmpty()) {
                    EditNote(noAccountsHint())
                } else {
                    val accountChoices: List<AccountId?> = accountIdsOf(profile.accountsInDisplayOrder().filter { !it.savings && it.kind != Account.Kind.CREDIT_CARD })
                    ChoiceChips(
                        options = accountChoices,
                        selected = account,
                        label = { id -> id?.let { accountName(profile.accounts, it) }.orEmpty() },
                        tag = { id -> "job-account-" + (id?.v ?: "none") },
                        onPick = { account = it },
                    )
                    val chosen = account
                    if (chosen != null) {
                        EditNote(
                            "Зарплата, аванс, премия, отпускные и больничный придут на счёт «" +
                                accountName(profile.accounts, chosen) + "».",
                        )
                    } else {
                        EditNote(incomeAccountHint())
                    }
                }

                EditLabel("Оплата")
                ChoiceChips(
                    options = listOf("Оклад по дням", "Оклад по часам", "Ставка в час"),
                    selected = if (!hourly) "Оклад по дням" else if (byNorm) "Оклад по часам" else "Ставка в час",
                    label = { it },
                    tag = { when (it) {
                        "Оклад по дням" -> "job-pay-salary"
                        "Оклад по часам" -> "job-pay-norm"
                        else -> "job-pay-hourly"
                    } },
                    onPick = { hourly = it != "Оклад по дням" ; byNorm = it == "Оклад по часам" },
                )
                if (hourly && byNorm) EditNote("Оклад делится на норму часов месяца. Сокращённые дни учитываются по календарю.")
                if (hourly && !byNorm) {
                    JobField(
                        label = "Ставка в час, ₽",
                        value = hourlyRate,
                        tag = "job-hourly-rate",
                        description = "Ставка в час",
                        numeric = true,
                    ) { hourlyRate = moneyInput(it) }
                    EditNote("Норму часов берём из графика работы: пятидневка, смены или вахта.")
                } else {
                    JobField(
                        label = if (last != null) "Оклад в месяц, ₽ · с " + longDate(last.from) else "Оклад в месяц, ₽",
                        value = salary,
                        tag = "job-salary",
                        description = "Оклад в месяц",
                        numeric = true,
                    ) { salary = moneyInput(it) }
                }
                JobField("Начало работы", started, "job-started", "Дата начала работы") { started = dateInput(it) }
                JobField("Окончание, если уволились", ended, "job-ended", "Дата окончания работы") { ended = dateInput(it) }
                EditNote("Пусто в окончании: работа ещё идёт. Законченная работа остаётся в истории с датой.")

                com.wolfpaw.consigliere.ui.kit.RevealSection("Районные и северные надбавки", "job-options-region", initial = false) {
                    JobField(
                        "Районный коэффициент",
                        district,
                        "job-district",
                        "Районный коэффициент, множитель",
                        numeric = true,
                    ) { district = numberInput(it) }
                    EditNote("Множитель: 1,2 значит надбавка 20% к начислению.")
                    JobField(
                        "Северная надбавка, %",
                        north,
                        "job-north",
                        "Северная надбавка, процентов",
                        numeric = true,
                    ) { north = numberInput(it) }
                }
                EditLabel("Дни выплат")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        JobField("Аванс, число", advanceDay, "job-advance-day", "День аванса", numeric = true) {
                            advanceDay = digitsInput(it)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        JobField("Зарплата, число", salaryDay, "job-salary-day", "День зарплаты", numeric = true) {
                            salaryDay = digitsInput(it)
                        }
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Выходные и декабрь", "job-options-calendar", initial = false) {
                    JobToggle(
                        text = "Переносить с выходного",
                        checked = shiftPayday,
                        tag = "job-shift-payday",
                    ) { shiftPayday = it }
                    EditNote("Если день выплаты выходной, деньги придут в рабочий день до него.")
                    JobToggle(
                        text = DEC_SALARY_TITLE,
                        checked = decSalary,
                        tag = "job-dec-salary",
                    ) { decSalary = it }
                    if (decSalary) {
                        JobField(DEC_SALARY_DAY_LABEL, decSalaryDay, "job-dec-day", DEC_SALARY_DAY_HINT, numeric = true) {
                            decSalaryDay = digitsInput(it)
                        }
                    }
                    EditNote(
                        parseDecSalaryDay(decSalaryDay)?.takeIf { decSalary }?.let { decSalaryWords(it) } ?: DEC_SALARY_RULE,
                    )
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Размер аванса", "job-options-advance", initial = false) {
                    KitChipFlow {
                        JobChip(
                            text = "За отработанные дни",
                            selected = !advanceByPercent,
                            tag = "job-advance-worked",
                            description = "Аванс за отработанные дни",
                        ) { advanceByPercent = false }
                        JobChip(
                            text = "Доля оклада, %",
                            selected = advanceByPercent,
                            tag = "job-advance-percent",
                            description = "Аванс долей оклада",
                        ) { advanceByPercent = true }
                    }
                    if (advanceByPercent) {
                        JobField(
                            "Доля оклада, %",
                            advancePct,
                            "job-advance-pct",
                            "Доля аванса в процентах",
                            numeric = true,
                        ) { advancePct = numberInput(it) }
                    }
                    EditNote(
                        if (advanceByPercent) {
                            "Аванс это доля оклада без премий."
                        } else {
                            "Аванс это оклад за отработанные дни первой половины месяца с коэффициентами."
                        },
                    )
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("График работы", "job-options-schedule", initial = false) {
                    KitChipFlow {
                        JobChip("Пятидневка", mode == WorkMode.FIVE, "job-mode-five", "Режим пятидневка") {
                            mode = WorkMode.FIVE
                        }
                        JobChip("Шестидневка", mode == WorkMode.SIX, "job-mode-six", "Режим шестидневка") {
                            mode = WorkMode.SIX
                        }
                        JobChip("Сменный", mode == WorkMode.SHIFT, "job-mode-shift", "Режим сменный") {
                            mode = WorkMode.SHIFT
                        }
                        JobChip("Вахта", mode == WorkMode.WATCH, "job-mode-watch", "Режим вахта") {
                            mode = WorkMode.WATCH
                        }
                    }
                    if (mode == WorkMode.SHIFT || mode == WorkMode.WATCH) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                JobField("Рабочих дней", cycleOn, "job-cycle-on", "Рабочих дней в цикле", numeric = true) {
                                    cycleOn = digitsInput(it)
                                }
                            }
                            Box(Modifier.weight(1f)) {
                                JobField("Выходных дней", cycleOff, "job-cycle-off", "Выходных дней в цикле", numeric = true) {
                                    cycleOff = digitsInput(it)
                                }
                            }
                        }
                        JobField("Начало цикла", cycleStart, "job-cycle-start", "Дата начала цикла") {
                            cycleStart = dateInput(it)
                        }
                        EditNote("Цикл повторяется: рабочие дни подряд, потом выходные.")
                    }
                    if (job != null) {
                        val effective = YearMonth(asOf.y, asOf.m).next().first
                        EditNote(
                            "Новый режим, оплата по часам или цикл начнут действовать с " +
                                longDate(effective) + ": прошлые месяцы останутся прежними.",
                        )
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Стаж для больничного", "job-options-seniority", initial = false) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) {
                            JobField("Полных лет", seniorityYears, "job-seniority-years", "Полных лет стажа", numeric = true) {
                                seniorityYears = digitsInput(it)
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            JobField(
                                "Месяцев сверх того",
                                seniorityExtraMonths,
                                "job-seniority-months",
                                "Месяцев стажа сверх полных лет",
                                numeric = true,
                            ) { seniorityExtraMonths = digitsInput(it) }
                        }
                    }
                    EditNote("До 5 лет больничный платят 60 процентов, до 8 лет 80, дальше 100. Пусто значит стаж неизвестен, считаем 60 процентов.")
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Премии", "job-options-bonus", initial = false) {
                    if (bonuses.isEmpty()) {
                        EditNote("Премий нет. Это обычное дело: оклад и надбавки.")
                    }
                    bonuses.forEachIndexed { index, draft ->
                        BonusCard(
                            index = index,
                            draft = draft,
                            onChange = { changedDraft ->
                                bonuses = bonuses.toMutableList().also { it[index] = changedDraft }
                            },
                            onRemove = { bonuses = bonuses.filterIndexed { i, _ -> i != index } },
                        )
                    }
                    JobLink("Добавить премию", "job-bonus-add") {
                        bonuses = bonuses + BonusDraft(
                            name = "",
                            sum = false,
                            value = "",
                            onWorked = false,
                            notGuaranteed = false,
                            months = emptySet(),
                        )
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Отпуска", "job-options-vacation", initial = false) {
                    vacations.forEachIndexed { index, draft ->
                        PeriodCard(
                            title = "Отпуск " + (index + 1),
                            prefix = "job-vacation-" + index,
                            hint = "Отпуск",
                            draft = draft,
                            onChange = { changedDraft ->
                                vacations = vacations.toMutableList().also { it[index] = changedDraft }
                            },
                            onRemove = { vacations = vacations.filterIndexed { i, _ -> i != index } },
                        )
                    }
                    JobLink("Добавить отпуск", "job-vacation-add") {
                        vacations = vacations + PeriodDraft("", "")
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Больничные", "job-options-sick", initial = false) {
                    sick.forEachIndexed { index, draft ->
                        PeriodCard(
                            title = "Больничный " + (index + 1),
                            prefix = "job-sick-" + index,
                            hint = "Больничный",
                            draft = draft,
                            onChange = { changedDraft ->
                                sick = sick.toMutableList().also { it[index] = changedDraft }
                            },
                            onRemove = { sick = sick.filterIndexed { i, _ -> i != index } },
                        )
                    }
                    JobLink("Добавить больничный", "job-sick-add") {
                        sick = sick + PeriodDraft("", "")
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Работа в выходные", "job-options-weekend", initial = false) {
                    EditNote("Часы, надбавки и месяц выплаты меняются в разделе «Данные → Зарплата».")
                    weekend.forEachIndexed { index, w ->
                        MoneyRow(
                            label = longDate(w.date) + " · " + w.hours + " ч " +
                                if (w.pay == com.wolfpaw.consigliere.core.model.WeekendPay.DOUBLE) "× 2"
                                else if (w.dayOff == null) "× 1" else "с отгулом",
                            value = "убрать",
                            tag = "job-weekend-" + index,
                            onClick = { weekend = weekend.filterIndexed { i, _ -> i != index } },
                        )
                    }
                    JobField(
                        label = "Дата выходного",
                        value = weekendDate,
                        tag = "job-weekend-date",
                        description = "Дата работы в выходной",
                    ) { weekendDate = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        JobChip("Вдвое", weekendPay == com.wolfpaw.consigliere.core.model.WeekendPay.DOUBLE, "job-weekend-double", "Оплата вдвое") {
                            weekendPay = com.wolfpaw.consigliere.core.model.WeekendPay.DOUBLE
                        }
                        JobChip("С отгулом", weekendPay == com.wolfpaw.consigliere.core.model.WeekendPay.DAY_OFF, "job-weekend-off", "Оплата с отгулом") {
                            weekendPay = com.wolfpaw.consigliere.core.model.WeekendPay.DAY_OFF
                        }
                    }
                    JobLink("Добавить выходной", "job-weekend-add") {
                        val d = com.wolfpaw.consigliere.ui.screens.money.parseDateText(weekendDate)
                        if (d != null) {
                            weekend = weekend + com.wolfpaw.consigliere.core.model.WeekendWork(d, weekendPay)
                            weekendDate = ""
                        }
                    }
                }
                com.wolfpaw.consigliere.ui.kit.RevealSection("Изменение зарплаты и история", "job-options-history", initial = false) {
                    EditNote("Каждое изменение действует с даты, прошлое не переписывается.")
                    val shownTerms = job?.terms.orEmpty()
                    if (shownTerms.isEmpty()) {
                        EditNote("У новой работы будет одно условие, с даты начала.")
                    }
                    shownTerms.sortedByDescending { it.from }.forEachIndexed { index, term ->
                        TermRow(
                            title = "с " + longDate(term.from) + (if (term.from > asOf) ", будет" else "") +
                                indexHistoryMark(term.raiseForAll, term.raiseBp.v),
                            value = termsLine(term),
                            tag = "job-terms-" + index,
                        )
                    }
                    if (!isNew) {
                        EditLabel(RAISE_LABEL)
                        KitChipFlow {
                            JobChip(RAISE_BY_SUM, !raiseByPercent, "job-raise-sum", RAISE_BY_SUM) { raiseByPercent = false }
                            JobChip(
                                RAISE_BY_PERCENT,
                                raiseByPercent,
                                "job-raise-percent",
                                RAISE_BY_PERCENT,
                            ) { raiseByPercent = true }
                        }
                        EditNote(RAISE_RULE)
                        if (!raiseByPercent) {
                            JobField("Новая ставка с даты", newFrom, "job-terms-from", "Дата новых условий") {
                                newFrom = dateInput(it)
                            }
                            EditNote("Пусто: условия не меняются. Новое условие дописывается, прошлое остаётся.")
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) {
                                    JobField(
                                        INDEX_PERCENT_LABEL,
                                        indexPct,
                                        "job-index-pct",
                                        INDEX_PERCENT_HINT,
                                        numeric = true,
                                    ) { indexPct = numberInput(it) }
                                }
                                Box(Modifier.weight(1f)) {
                                    JobField(INDEX_MONTH_LABEL, indexMonth, "job-index-month", INDEX_MONTH_HINT) {
                                        indexMonth = monthInput(it)
                                    }
                                }
                            }
                            EditNote(indexPreview(job, indexPct, indexMonth, asOf) ?: indexMonthRuleWords(last?.from ?: asOf))
                        }
                    }
                }
                error?.let { text ->
                    Text(
                        text,
                        Modifier.fillMaxWidth().testTag("job-error"),
                        color = Kit.Danger,
                        fontSize = KitType.Label.sp,
                        lineHeight = 18.sp,
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditButton(if (isNew) "Добавить" else "Сохранить", "job-save", Modifier.weight(1f)) { save() }
                    EditButton("Отмена", "job-cancel", Modifier.weight(1f), plain = true) { onClose() }
                }

                if (!isNew) {
                    EditButton("Удалить работу", "job-delete", Modifier.fillMaxWidth(), danger = true) {
                        requestDelete()
                    }
                    blocked?.let { text ->
                        Text(
                            text,
                            Modifier.fillMaxWidth().testTag("job-delete-blocked"),
                            color = Kit.Warn,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }

        val removing = job
        if (confirmDelete && removing != null) {
            KitConfirm(
                tag = "job-delete-dialog",
                title = "Удалить «" + removing.name + "»?",
                sub = "Выплаты этой работы уйдут из плана, а история условий и отпусков исчезнет.",
                confirmTag = "job-delete-confirm",
                cancelTag = "job-delete-cancel",
                onCancel = { confirmDelete = false },
                onConfirm = {
                    state.edit { p -> p.copy(jobs = p.jobs.filterNot { it.id == removing.id }) }
                    confirmDelete = false
                    onDeleted(removing.name)
                    onClose()
                },
            )
        }
    }
}

/** Карточка премии: название, размер, отработанные дни, негарантированность и месяцы выплаты. */
@Composable
private fun BonusCard(
    index: Int,
    draft: BonusDraft,
    onChange: (BonusDraft) -> Unit,
    onRemove: () -> Unit,
) {
    val prefix = "job-bonus-" + index
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Премия " + (index + 1),
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = KitType.Body.sp,
                fontWeight = FontWeight.Medium,
            )
            JobLink("Убрать", prefix + "-remove", onRemove)
        }
        JobField("Название", draft.name, prefix + "-name", "Название премии") { onChange(draft.copy(name = it)) }
        KitChipFlow {
            JobChip("% от оклада", !draft.sum, prefix + "-pct", "Премия процентом от оклада") {
                onChange(draft.copy(sum = false))
            }
            JobChip("Сумма", draft.sum, prefix + "-sum", "Премия суммой") { onChange(draft.copy(sum = true)) }
        }
        JobField(
            label = if (draft.sum) "Сумма, ₽" else "Процент от оклада, %",
            value = draft.value,
            tag = prefix + "-value",
            description = if (draft.sum) "Сумма премии" else "Процент премии",
            numeric = true,
        ) { text ->
            onChange(draft.copy(value = if (draft.sum) moneyInput(text) else numberInput(text)))
        }
        if (draft.sum) JobField("Дата разовой выплаты", draft.payDate, prefix + "-once", "ДД.ММ.ГГГГ", numeric = true) {
            onChange(draft.copy(payDate = dateInput(it)))
        }
        JobToggle("Районная и северная надбавки", draft.withCoefficients, prefix + "-regional") {
            onChange(draft.copy(withCoefficients = it))
        }
        if (draft.sum && draft.payDate.isNotBlank()) {
            if (draft.withCoefficients) JobToggle("Надбавки вместе с зарплатой", draft.coefficientsWithSalary, prefix + "-regional-later") {
                onChange(draft.copy(coefficientsWithSalary = it))
            }
            EditNote("Разовая выплата не повторяется. Для льготы без надбавок отключите их выше.")
        } else {
            JobToggle("За отработанные дни", draft.onWorked, prefix + "-worked") {
                onChange(draft.copy(onWorked = it))
            }
            EditNote(if (draft.onWorked) "Премия за отработанные дни, а не за весь оклад." else "Премия от полного оклада.")
        }
        JobToggle("Не гарантирована", draft.notGuaranteed, prefix + "-unguaranteed") {
            onChange(draft.copy(notGuaranteed = it))
        }
        EditNote("Не гарантированную премию план не тратит заранее.")
        if (!draft.sum || draft.payDate.isBlank()) {
            Text("Месяцы", color = Kit.Muted, fontSize = KitType.Label.sp)
            KitChipFlow {
                (1..12).forEach { month ->
                    val on = month in draft.months
                    JobChip(
                        text = Months.short(month),
                        selected = on,
                        tag = prefix + "-month-" + month,
                        description = "Месяц " + monthTitle(month),
                    ) {
                        onChange(draft.copy(months = if (on) draft.months - month else draft.months + month))
                    }
                }
            }
            EditNote("Если не выбрать месяцы, премия повторяется каждый месяц.")
        }
    }
}

/** Карточка периода: отпуск или больничный, две даты и «Убрать». */
@Composable
private fun PeriodCard(
    title: String,
    prefix: String,
    hint: String,
    draft: PeriodDraft,
    onChange: (PeriodDraft) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = KitType.Body.sp,
                fontWeight = FontWeight.Medium,
            )
            JobLink("Убрать", prefix + "-remove", onRemove)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                JobField("С", draft.start, prefix + "-start", hint + ": дата начала") {
                    onChange(draft.copy(start = dateInput(it)))
                }
            }
            Box(Modifier.weight(1f)) {
                JobField("По", draft.end, prefix + "-end", hint + ": дата конца") {
                    onChange(draft.copy(end = dateInput(it)))
                }
            }
        }
    }
}

/** Поле формы: подпись сверху, ввод снизу, скруглённая подложка. Тег и подпись для чтения вслух. */
@Composable
private fun JobField(
    label: String,
    value: String,
    tag: String,
    description: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    onChange: (String) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            numeric = numeric,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}

/**
 * Чип выбора: режим, вид аванса, размер премии, месяц, способ повышения оклада.
 * Тот же кит-чип, что в остальных разделах «Данных» (`B-19`).
 */
@Composable
private fun JobChip(text: String, selected: Boolean, tag: String, description: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, talk = description, onClick = onClick)
}

/** Переключатель с квадратиком и галочкой: включено или нет, видно без чтения вслух. */
@Composable
private fun JobToggle(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .accessibleClick({ onChange(!checked) }, if (checked) text + ", включено" else text + ", выключено"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(if (checked) Kit.Cobalt else Kit.SurfaceHigh, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) KitIconView(KitIcon.CHECK, Kit.OnCobalt, 14.dp)
        }
        Text(text, color = Kit.Text, fontSize = KitType.Body.sp)
    }
}

/** Тихая ссылка в строке: «Убрать», «Добавить премию». Не спорит с главной кнопкой. */
@Composable
private fun JobLink(text: String, tag: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier
            .accessibleClick(onClick = onClick, description = text),
        color = Kit.Accent,
        fontSize = KitType.Body.sp,
    )
}

/**
 * Строка истории условий: дата сверху, условия под ней. Две строки, а не две колонки: условия длинные
 * (оклад, надбавки, дни выплат), и в колонке подпись даты ломалась по одной букве на строку.
 */
@Composable
private fun TermRow(title: String, value: String, tag: String) {
    Column(
        Modifier.fillMaxWidth().testTag(tag).padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        KitText(title, color = Kit.Muted, size = KitType.Label)
        KitText(value, color = Kit.Text, size = KitType.Body)
    }
}

/** Строка истории условий: «50 000 ₽ · районный 1,2 · северная 16%». */
private fun termsLine(term: JobTerms): String {
    val parts = mutableListOf(
        if (term.salary.v == 0L && term.hourlyRate.v > 0L) "ставка " + rubText(term.hourlyRate) + "\u00A0₽ в час"
        else "оклад " + rubText(term.salary) + "\u00A0₽",
    )
    if (term.districtBp.v > 0) parts.add("районный " + factorText(term.districtBp))
    if (term.northBp.v > 0) parts.add("северная " + percentText(term.northBp) + "%")
    parts.add(term.advanceDay.toString() + " и " + term.salaryDay + " числа")
    decSalaryLine(term.decSalaryDay).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
    return parts.joinToString(" · ")
}

/** Отпуска и больничные: собирает записи и говорит, какая строка не годится. */
private fun <T> periodList(
    drafts: List<PeriodDraft>,
    title: String,
    reversed: String,
    problems: MutableList<String>,
    build: (Date, Date) -> T,
): List<T> {
    val result = mutableListOf<T>()
    drafts.forEachIndexed { index, draft ->
        if (draft.start.isBlank() && draft.end.isBlank()) return@forEachIndexed
        val number = title + " " + (index + 1)
        if (draft.start.isBlank() || draft.end.isBlank()) {
            problems.add(number + ": нужны дата начала и дата конца.")
            return@forEachIndexed
        }
        val from = parseDateText(draft.start)
        val to = parseDateText(draft.end)
        if (from == null || to == null) {
            problems.add(number + ": дата в виде 21.11.2026.")
            return@forEachIndexed
        }
        if (to < from) {
            problems.add(reversed)
            return@forEachIndexed
        }
        result.add(build(from, to))
    }
    return result
}

/** Премия из профиля в черновик формы: сумма показывается суммой, процент процентом. */
private fun Bonus.toDraft(): BonusDraft = BonusDraft(
    name = name,
    sum = fixed.v > 0L,
    value = when {
        fixed.v > 0L -> rubText(fixed)
        bp.v > 0 -> percentText(bp)
        else -> ""
    },
    onWorked = onWorked,
    notGuaranteed = !guaranteed,
    months = months,
    withCoefficients = withCoefficients,
    payDate = payDate?.let { dateText(it) }.orEmpty(),
    coefficientsWithSalary = coefficientsWithSalary,
)

/** Свободный номер работы: не повторяет уже занятые. */
private fun nextJobId(profile: Profile): JobId {
    val used = profile.jobs.map { it.id.v }.toSet()
    var n = profile.jobs.size + 1
    while (used.contains("job-$n")) n++
    return JobId("job-$n")
}

/** Имена сравниваются без регистра, без крайних пробелов, «ё» равна «е». */
private fun sameName(a: String, b: String): Boolean =
    a.trim().lowercase().replace('ё', 'е') == b.trim().lowercase().replace('ё', 'е')

/** Есть ли в поле минус: разбор денег минус выбрасывает, а оклад отрицательным не бывает. */
private fun hasMinus(text: String): Boolean = text.contains('-') || text.contains('−')

/**
 * Районный коэффициент множителем в базисные пункты надбавки: 1,2 значит 2000.
 * Пустое поле это 1, то есть надбавки нет. Меньше единицы и кривой ввод дают null,
 * а слишком большой множитель сжимается до 10 001: проверка скажет, что больше 2 не бывает.
 */
private fun parseFactorBp(text: String): Int? {
    if (text.isBlank()) return 0
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' }.replace(',', '.')
    if (cleaned.none { it.isDigit() }) return null
    val parts = cleaned.split('.')
    val whole = parts[0].toLongOrNull() ?: return null
    val frac = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
    val bonus = whole * 100 + frac - 100
    if (bonus < 0L) return null
    if (bonus > 10_000L) return 10_001
    return (bonus * 100).toInt()
}

/** Проценты в базисные пункты: 16 значит 1600. Пустое поле это ноль. */
private fun parsePercentBp(text: String): Int? {
    if (text.isBlank()) return 0
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' }.replace(',', '.')
    if (cleaned.none { it.isDigit() }) return null
    val parts = cleaned.split('.')
    val whole = parts[0].toLongOrNull() ?: return null
    val frac = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
    val value = whole * 100 + frac
    if (value > 100_000L) return 100_001
    return value.toInt()
}

/** Проценты для поля: 16 вместо 16,00, 19,90 пишется как 19,9. */
private fun percentText(bp: Bp): String {
    val whole = bp.v / 100
    val frac = bp.v % 100
    return if (frac == 0) whole.toString() else (whole.toString() + "," + frac.toString().padStart(2, '0')).trimEnd('0')
}

/** Множитель для поля: 2000 базисных пунктов это 1,2. */
private fun factorText(bp: Bp): String {
    val hundredths = 100 + (bp.v + 50) / 100
    val whole = hundredths / 100
    val frac = hundredths % 100
    return if (frac == 0) whole.toString() else (whole.toString() + "," + frac.toString().padStart(2, '0')).trimEnd('0')
}

/** Дата словами с годом: «1 марта 2026». Год нужен: условия живут годами. */
// Дата держится одним куском: неразрывные пробелы не дают разорвать «1 января 2026» по букве
// и перенести год на другую строку (решение 01.12, `B-98`).
private fun longDate(d: Date): String =
    d.d.toString() + " " + monthName(d.m) + " " + d.y

/** Режим работы словами. */
private fun modeTitle(mode: WorkMode): String = when (mode) {
    WorkMode.FIVE -> "пятидневка"
    WorkMode.SIX -> "шестидневка"
    WorkMode.SHIFT -> "сменный график"
    WorkMode.WATCH -> "вахта"
}

/** Что можно набрать в денежном поле: цифры, запятая, точка и пробелы между разрядами. */
private fun moneyInput(text: String): String =
    text.filter { it.isDigit() || it == ',' || it == '.' || it == ' ' }.take(14)

/** Что можно набрать в поле процента или множителя. */
private fun numberInput(text: String): String = text.filter { it.isDigit() || it == ',' || it == '.' }.take(6)

/** Что можно набрать в поле дня месяца. */
private fun digitsInput(text: String): String = text.filter { it.isDigit() }.take(2)

/** Что можно набрать в поле даты. */
private fun dateInput(text: String): String =
    text.filter { it.isDigit() || it == '.' || it == '-' || it == '/' }.take(10)

/** Что можно набрать в поле месяца: цифры и разделитель между месяцем и годом. */
private fun monthInput(text: String): String =
    text.filter { it.isDigit() || it == '.' || it == '-' || it == '/' || it == ' ' }.take(8)

/**
 * Подпись под полями индексации: что станет с окладом до сохранения. Новую сумму считает ядро
 * (`Job.indexedFromMonth`), здесь только слова. null значит «показать правило ввода».
 */
private fun indexPreview(job: Job?, pct: String, month: String, today: Date): String? {
    if (job == null) return null
    val bp = parseIndexPercent(pct) ?: return null
    if (bp !in 1..10_000) return null
    val ym = parseIndexMonth(month) ?: return null
    if (!job.canIndexFrom(ym)) return null
    val before = job.terms.last().salary
    val after = job.indexedFromMonth(ym, Bp(bp), today).terms.last().salary
    return indexationWords(ym, Bp(bp), before, after)
}

/** Короткие названия месяцев для чипов. */
