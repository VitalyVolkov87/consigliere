package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import androidx.compose.ui.text.font.FontWeight
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.IncomeScenario
import com.wolfpaw.consigliere3.core.engine.IncomeScenarioKind
import com.wolfpaw.consigliere3.core.engine.scenarioColumns
import com.wolfpaw.consigliere3.core.engine.scenarioGain
import com.wolfpaw.consigliere3.core.engine.IncomeScenarioResult
import com.wolfpaw.consigliere3.core.engine.SavedScenario
import com.wolfpaw.consigliere3.core.engine.scenarioTitle
import com.wolfpaw.consigliere3.ui.Scenarios

import com.wolfpaw.consigliere3.core.engine.incomeScenario
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.KitCheck
import com.wolfpaw.consigliere3.ui.Checks
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * «Сценарий дохода»: что будет с деньгами, если работа пропадёт, доход упадёт на несколько месяцев
 * или оклад вырастет (решение владельца 28.11 по `B-58`: временный расчёт, профиль не меняется).
 *
 * Своего расчёта у листа нет: [incomeScenario] считает тот же `Engine` дважды, на профиле и на копии,
 * поэтому числа совпадают с планом. Здесь только выбор вида сценария, даты, срока и оклада.
 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun IncomeScenarioSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val jobs = profile.jobs
    var kind by remember { mutableStateOf(IncomeScenarioKind.JOB_LOSS) }
    var jobId by remember { mutableStateOf(jobs.firstOrNull()?.id) }
    var day by remember { mutableStateOf(state.asOf) }
    var calendarOpen by remember { mutableStateOf(false) }
    var monthsText by remember { mutableStateOf("3") }
    // Ставка нового кредита словами: «10,5» это 10,5 процента годовых.
    var rateText by remember { mutableStateOf("20") }
    val job = jobs.firstOrNull { it.id == jobId }
    var salaryText by remember(job?.id) { mutableStateOf(job?.terms?.lastOrNull()?.let { rubText(it.salary) } ?: "") }
    // При переходе на покупку, трату или кредит оклад работы не подходит: сумма там другая,
    // и подставленное число человек прочитал бы как ответ.
    androidx.compose.runtime.LaunchedEffect(kind) {
        if (!kind.isIncome) salaryText = ""
    }
    // Какой сохранённый сценарий сейчас правят: сохранение заменит его, а не заведёт второй (`B-230`).
    var editingId by remember { mutableStateOf<String?>(null) }

    val incomeKind = kind.isIncome
    val amountNow = parseRubText(salaryText) ?: Kop(0)
    // У покупки и траты работы нет: считается сравнение двух столбцов, а не сценарий дохода.
    val otherResult = remember(kind, day, amountNow, profile) {
        if (incomeKind) {
            null
        } else {
            val saved = SavedScenario(
                id = "preview",
                title = kind.label,
                kind = kind,
                jobId = jobs.firstOrNull()?.id ?: com.wolfpaw.consigliere3.core.model.JobId(""),
                from = day,
                months = if (kind == IncomeScenarioKind.CREDIT) {
                    monthsText.filter { it.isDigit() }.toIntOrNull() ?: 12
                } else {
                    0
                },
                salary = amountNow,
                rateBp = parseRubText(rateText)?.v?.toInt() ?: 0,
            )
            scenarioColumns(profile, state.asOf, listOf(null, saved))
        }
    }
    val result = if (incomeKind) {
        job?.let { j ->
            incomeScenario(
                profile,
                IncomeScenario(
                    kind = kind,
                    jobId = j.id,
                    from = day,
                    months = if (kind == IncomeScenarioKind.TEMP_DROP) monthsText.filter { it.isDigit() }.toIntOrNull() ?: 0 else 0,
                    salary = amountNow,
                ),
                state.asOf,
            )
        }
    } else {
        null
    }

    ExplainSheet(if (incomeKind) "Сценарий дохода" else kind.label, onClose) {
        OpNote("Считается на копии профиля: сам профиль не меняется ни на копейку.")

        if (incomeKind && jobs.isEmpty()) {
            OpInfo("Сценарий дохода считается по работе: заведите её в «Данных», раздел «Работа».")
            return@ExplainSheet
        }

        OpLabel("Что проверяем")
        // Шесть видов в один ряд не влезают на 411 dp: подписи «Снижение на время» и «Новый кредит»
        // шире трети экрана. Поэтому виды идут сеткой с переносом, а не обрезаются краем.
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IncomeScenarioKind.entries.forEach { k ->
                OpChip(k.label, kind == k, "scenario-kind-" + k.name.lowercase()) { kind = k }
            }
        }

        if (incomeKind && jobs.size > 1) {
            OpLabel("Работа")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                jobs.forEach { j -> OpChip(j.name, j.id == jobId, "scenario-job-" + j.id.v) { jobId = j.id } }
            }
        }

        OpLabel(
            when (kind) {
                IncomeScenarioKind.JOB_LOSS -> "Последний рабочий день"
                IncomeScenarioKind.PURCHASE -> "Дата покупки"
                IncomeScenarioKind.SPEND -> "С какого дня платим"
                IncomeScenarioKind.CREDIT -> "Дата выдачи"
                else -> "С какого дня"
            },
        )
        OpDateDrop(day, state.asOf, "scenario-date") { calendarOpen = true }

        if (kind == IncomeScenarioKind.TEMP_DROP) {
            NumberField(
                label = "Сколько месяцев",
                value = monthsText,
                tag = "scenario-months",
                description = "Сколько месяцев длится снижение",
            ) { monthsText = it.filter { ch -> ch.isDigit() }.take(3) }
            SalaryField(salaryText, "Оклад в эти месяцы, руб") { salaryText = it }
        }
        if (kind == IncomeScenarioKind.RAISE) {
            SalaryField(salaryText, "Новый оклад, руб") { salaryText = it }
        }
        if (kind == IncomeScenarioKind.PURCHASE) {
            SalaryField(salaryText, "Сумма покупки, руб") { salaryText = it }
        }
        if (kind == IncomeScenarioKind.SPEND) {
            SalaryField(salaryText, "Сколько в месяц, руб") { salaryText = it }
        }
        if (kind == IncomeScenarioKind.CREDIT) {
            SalaryField(salaryText, "Сумма кредита, руб") { salaryText = it }
            NumberField(
                label = "Срок, месяцев",
                value = monthsText,
                tag = "scenario-credit-term",
                description = "Срок кредита в месяцах",
            ) { monthsText = it.filter { ch -> ch.isDigit() }.take(3) }
            NumberField(
                label = "Ставка, процентов годовых",
                value = rateText,
                tag = "scenario-credit-rate",
                description = "Ставка кредита",
            ) { text -> rateText = text.filter { ch -> ch.isDigit() || ch == ',' }.take(6) }
        }

        // Один раздел на все правила (решение владельца 01.12, `B-223`): сценарии дохода
        // и проверки покупок списком, с галочками, правкой и отменой.
        val chosenJob = job
        OpLabel("Все правила")
        if (Scenarios.items.isEmpty()) {
            OpNote("Сценариев дохода нет. Сохраните этот, чтобы вернуться к нему одной кнопкой.")
        }
        Scenarios.items.forEach { saved ->
            val active = Scenarios.activeId == saved.id
            Row(
                Modifier.fillMaxWidth().testTag("scenario-saved-" + saved.id),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Галочка включает сценарий в план и выключает его. Это и есть перенос в план.
                KitCheck(
                    on = active,
                    tag = "scenario-check-" + saved.id,
                    talk = if (active) "Сценарий " + saved.title + " включён" else "Сценарий " + saved.title,
                ) { Scenarios.activate(if (active) null else saved.id) }
                Column(Modifier.weight(1f)) {
                    KitText(saved.title, color = Kit.Text, size = KitType.Emphasis)
                    KitText(
                        if (active) "План считается по нему" else "План считается как есть",
                        color = if (active) Kit.Accent else Kit.Muted,
                        size = KitType.Small,
                    )
                }
                KitText(
                    "править",
                    color = Kit.Accent,
                    size = KitType.Small,
                    modifier = Modifier
                        .heightIn(min = Kit.Touch)
                        .accessibleClick(
                            {
                                // Правка возвращает поля формы к сохранённым: человек меняет числа и сохраняет снова.
                                editingId = saved.id
                                kind = saved.kind
                                jobId = saved.jobId
                                day = saved.from
                                monthsText = if (saved.months > 0) saved.months.toString() else "3"
                                if (saved.salary.v > 0) salaryText = rubText(saved.salary)
                            },
                            "Править сценарий " + saved.title,
                        )
                        .testTag("scenario-edit-" + saved.id),
                )
                KitText(
                    "удалить",
                    color = Kit.Danger,
                    size = KitType.Small,
                    modifier = Modifier
                        .heightIn(min = Kit.Touch)
                        .accessibleClick({ Scenarios.remove(saved.id) }, "Удалить сценарий " + saved.title)
                        .testTag("scenario-remove-" + saved.id),
                )
            }
        }
        // Проверки покупок живут в том же разделе: человек видит все правила одним списком.
        if (Checks.items.isNotEmpty()) {
            KitText(
                "Проверки покупок: " + Checks.items.size +
                    if (Checks.enabled) ", считаются в плане" else ", выключены",
                color = Kit.Muted,
                size = KitType.Small,
            )
            Checks.items.forEach { check ->
                KitText(
                    check.title + " · " + rubText(check.amount) + " ₽ · " + checkDay(check.date),
                    color = Kit.Text,
                    size = KitType.Label,
                    modifier = Modifier.testTag("scenario-check-list-" + check.id),
                )
            }
            KitText(
                "Изменить, удалить и перенести в план: лист «Что будет, если».",
                color = Kit.Muted,
                size = KitType.Small,
            )
        }
        KitButton(
            "Сохранить сценарий",
            Modifier.testTag("scenario-save"),
            fullWidth = true,
            onClick = {
                val built = SavedScenario(
                    id = editingId ?: Scenarios.nextId(Scenarios.items),
                    title = scenarioTitle(kind, day),
                    kind = kind,
                    jobId = chosenJob?.id ?: jobs.firstOrNull()?.id
                        ?: com.wolfpaw.consigliere3.core.model.JobId(""),
                    from = day,
                    months = when (kind) {
                        IncomeScenarioKind.TEMP_DROP ->
                            monthsText.filter { it.isDigit() }.toIntOrNull() ?: 0
                        IncomeScenarioKind.CREDIT ->
                            monthsText.filter { it.isDigit() }.toIntOrNull() ?: 12
                        else -> 0
                    },
                    salary = parseRubText(salaryText) ?: Kop(0),
                    rateBp = parseRubText(rateText)?.v?.toInt() ?: 0,
                )
                // Правка сохранённого заменяет его по номеру, новый заводится только с нуля (`B-230`).
                editingId?.let { Scenarios.replace(it, built) } ?: Scenarios.save(built)
                editingId = null
            },
        )

        // Итог сравнения для покупки и траты: две колонки, разница к концу горизонта.
        otherResult?.let { columns ->
            val before = columns.getOrNull(0)
            val after = columns.getOrNull(1)
            if (before != null && after != null && before.end.isNotEmpty() && after.end.isNotEmpty()) {
                val gain = scenarioGain(before, after)
                KitText(
                    "К концу: как есть " + rubText(before.last) + " ₽, со сценарием " +
                        rubText(after.last) + " ₽",
                    color = Kit.Text,
                    size = KitType.Body,
                    weight = FontWeight.SemiBold,
                )
                if (gain != null) {
                    KitText(
                        "Разница: " + (if (gain.v < 0L) "−" else "+") +
                            rubText(Kop(kotlin.math.abs(gain.v))) + " ₽",
                        Modifier.testTag("scenario-other-gain"),
                        color = if (gain.v < 0L) Kit.Danger else Kit.Green,
                        size = KitType.Emphasis,
                        weight = FontWeight.SemiBold,
                    )
                }
            } else {
                OpNote("Сценарий не применился: дата раньше начала учёта или сумма нулевая.")
            }
            return@ExplainSheet
        }

        val answer = result
        if (answer == null) return@ExplainSheet
        if (!answer.applicable) {
            OpNote(answer.note)
        } else {
            ScenarioHorizon(answer)
        }
    }

    if (calendarOpen) {
        OpCalendar(
            asOf = state.asOf,
            selected = day,
            ops = profile.ops,
            onPick = { picked ->
                day = picked
                calendarOpen = false
            },
            onClose = { calendarOpen = false },
        )
    }
}

/**
 * Результат сценария таблицей на горизонте (решение владельца 01.12, `B-212`).
 *
 * До волны 99 лист показывал четыре строки «что изменится», и владелец сказал, что по ним не видно,
 * что человека ждёт. Теперь под сценарием те же месяцы, что в таблице «Плана»: жизнь и деньги на конец
 * месяца, а отмечены те месяцы, где сценарий что-то меняет. Слова о том, когда денег перестанет
 * хватать, остаются под таблицей: это вывод, а не число.
 *
 * Своего расчёта у таблицы нет: месяцы приходят из [IncomeScenarioResult], его считает тот же `Engine`.
 */
@Composable
private fun ScenarioHorizon(answer: IncomeScenarioResult) {
    val text = scenarioText(answer)
    if (text.note != null) {
        OpNote(text.note)
        return
    }
    OpLabel("Месяцы плана под сценарием")
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TableHead("Месяц", Modifier.weight(0.34f))
        TableHead("Жизнь", Modifier.weight(0.33f), end = true)
        TableHead("Конец", Modifier.weight(0.33f), end = true)
    }
    answer.months.forEach { m ->
        val marked = scenarioRowMarked(m)
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("scenario-month-" + m.ym)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Месяц " + m.ym + ", жизнь " + rubText(m.lifeAfter) +
                        " рублей, деньги на конец " + rubText(m.endAfter) + " рублей" +
                        if (marked) ", сценарий" else ""
                }
                .padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitText(
                monthShortText(m.ym),
                color = if (marked) Kit.Text else Kit.Muted,
                size = KitType.Small,
                modifier = Modifier.weight(0.34f),
            )
            KitText(
                rubText(m.lifeAfter) + " ₽",
                color = when {
                    m.lifeAfter.v < m.lifeBefore.v -> Kit.Warn
                    else -> Kit.Muted
                },
                size = KitType.Small,
                modifier = Modifier.weight(0.33f),
                align = androidx.compose.ui.text.style.TextAlign.End,
            )
            KitText(
                rubText(m.endAfter) + " ₽",
                color = when {
                    m.endAfter.v < 0L -> Kit.Danger
                    marked -> Kit.Accent
                    else -> Kit.Muted
                },
                size = KitType.Small,
                modifier = Modifier.weight(0.33f),
                align = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
    text.info?.let { OpInfo(it) }
    OpNote("Профиль не меняется: чтобы сценарий стал планом, условия работы правятся в «Данных».")
}

/** Заголовок столбца таблицы сценария: тихий, мелкий, по правому краю для чисел. */
@Composable
private fun TableHead(
    text: String,
    modifier: Modifier,
    end: Boolean = false,
) {
    KitText(
        text,
        color = Kit.Muted,
        size = KitType.Small,
        modifier = modifier,
        align = if (end) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start,
    )
}

/** Месяц коротко: «дек 26». Год нужен: план живёт годами. */
internal fun monthShortText(ym: com.wolfpaw.consigliere3.core.YearMonth): String {
    val names = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    return names[(ym.m - 1).coerceIn(0, 11)] + " " + (ym.y % 100).toString().padStart(2, '0')
}

/** Поле суммы: рубли и копейки, ввод цифрами. */
@Composable
private fun SalaryField(value: String, label: String, onChange: (String) -> Unit) {
    Field(label, value, "scenario-salary", label) { onChange(it) }
}

/** Поле целого числа: срок сценария. */
@Composable
private fun NumberField(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Field(
        label = label,
        value = value,
        tag = tag,
        description = description,
        keyboard = KeyboardType.Number,
    ) { onChange(it) }
}

@Composable
internal fun Field(
    label: String,
    value: String,
    tag: String,
    description: String,
    keyboard: KeyboardType = KeyboardType.Decimal,
    onChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        KitText(label, color = Kit.Muted, size = KitType.Label)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
            textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Emphasis.sp),
            cursorBrush = SolidColor(Kit.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
