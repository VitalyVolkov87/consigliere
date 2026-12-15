package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Goal
import com.wolfpaw.consigliere.core.model.GoalId
import com.wolfpaw.consigliere.core.model.GoalOp
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.goalNeedAt
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditHint
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.dateLabel
import com.wolfpaw.consigliere.ui.screens.money.monthName
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.parseRubText
import com.wolfpaw.consigliere.ui.screens.goals.goalPricesLine

/**
 * Цели и подушка (3.21, 3.22, 3.23): на что человек копит, сколько это стоит в месяц и когда наберётся.
 *
 * Взнос цели это обычное обязательство плана: движок уже вычитает его из денег месяца, поэтому сумма
 * на жизнь меньше на взнос. Здесь нет второго расчёта, только слова и запись в профиль.
 *
 * Главное правило файла. Цель хранит четыре числа: сколько нужно, взнос в месяц, последний месяц и день.
 * Отдельного «уже есть» в модели нет, и это не потеря: «уже есть» это то, что эти числа уже закрыли,
 * сколько нужно минус взнос за месяцы от текущего до последнего включительно. Так число в списке и в правке
 * одно и то же, через месяц оно растёт на взнос, а к последнему месяцу совпадает со суммой цели.
 *
 * Счёт цели спрашивается только свободный: взнос уходит со счёта, с которого можно платить, а с накоплений
 * платить нельзя, поэтому привязка к накоплениям объясняется словами и не сохраняется.
 *
 * Лист не прокручивается сам: ExplainSheet прокручивает своё содержимое.
 */
@Composable
fun GoalsSheet(
    state: AppState,
    onClose: () -> Unit,
    openGoal: Goal? = null,
    /** Вход «Добавить цель» открывает форму сразу, а не список целей с подушкой (`B-404`). */
    addNew: Boolean = false,
) {
    val profile = state.profile ?: return
    var adding by remember { mutableStateOf(addNew) }
    // С ленты карточка цели открывает сразу свою форму: одним касанием, а не списком (04.12).
    var editing by remember(openGoal) { mutableStateOf<Goal?>(openGoal) }
    var message by remember { mutableStateOf<String?>(null) }
    val now = state.asOf.ym

    if (adding || editing != null) {
        GoalForm(
            state = state,
            goal = editing,
            onClose = { adding = false; editing = null },
            onDeleted = { name -> message = "Цель «" + name + "» удалена, взнос больше не вычитается из плана." },
        )
        return
    }

    ExplainSheet("Цели", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (profile.goals.isEmpty()) {
                KitLabel("Своих целей пока нет: кредиты и досрочка уже в плане.")
            } else {
                GoalsTotal(profile.goals)
                // Ближайшая цель сверху (решение владельца 03.12, пункт 6Б): порядок заведения
                // не должен прятать то, что наступит раньше.
                goalsByLastDate(profile.goals).forEach { g ->
                    GoalCard(
                        goal = g,
                        profile = profile,
                        now = now,
                        open = { editing = g },
                    )
                }
                KitLabel(
                    "Уже есть это сумма цели минус взносы за месяцы от текущего до последнего включительно.",
                )
            }

            message?.let { text ->
                Text(
                    text,
                    Modifier.fillMaxWidth().testTag("goals-message"),
                    color = Kit.Accent,
                    fontSize = KitType.Label.sp,
                    lineHeight = 18.sp,
                )
            }

            KitButton("Добавить цель", Modifier.fillMaxWidth().testTag("goals-add"), fullWidth = true) { adding = true }
            KitLabel("Взнос цели это обязательство плана: он уже вычтен из суммы на жизнь.")

            CushionCard(state)
        }
    }
}

/** Итог списка: «3 цели · 12 000 в месяц». */
@Composable
private fun GoalsTotal(goals: List<Goal>) {
    val total = Kop(goals.sumOf { it.monthly.v })
    Text(
        goalWord(goals.size) + " · " + rubText(total) + "\u00A0₽ в месяц",
        Modifier.fillMaxWidth().testTag("goals-total").semantics {
            contentDescription = goalWord(goals.size) + ", " + rubText(total) + " рублей в месяц"
        },
        color = Kit.Text,
        fontSize = KitType.Emphasis.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Карточки целей по последней дате: ближайшая сверху, при равной дате порядок заведения. */
internal fun goalsByLastDate(goals: List<Goal>): List<Goal> =
    goals.sortedWith(compareBy<Goal> { it.until.y * 12 + it.until.m })

/** Одна цель списком: название, сколько нужно, сколько уже есть, взнос, срок и счёт. */
@Composable
private fun GoalCard(goal: Goal, profile: Profile, now: YearMonth, open: () -> Unit) {
    val account = accountName(profile.accounts, goal.account)
    val already = alreadyOf(goal, now)
    val pricesLine = goalPricesLine(
        goal.target,
        profile.goalNeed(goal),
        profile.goalPricesOn(goal),
        goal.until,
        profile.inflation,
    )
    KitCard(
        modifier = Modifier.testTag("goals-card-" + goal.id.v),
        onClick = open,
        talk = "Цель " + goal.name + ", открыть",
    ) {
        KitTitle(goal.name)
        KitRow("нужно всего", value = if (goal.target.v > 0L) rubText(goal.target) + "\u00A0₽" else "без суммы")
        KitRow("уже есть", value = if (goal.target.v > 0L) rubText(already) + "\u00A0₽" else "без суммы")
        if (goal.ops.isNotEmpty()) {
            KitRow(
                "взносы в журнале",
                value = goal.ops.size.toString() + " · " + rubText(Kop(goal.ops.sumOf { it.amount.v })) + "\u00A0₽",
            )
        }
        KitRow("в месяц", value = rubText(goal.monthly) + "\u00A0₽")
        KitRow("последний месяц", value = monthTitle(goal.until.m) + " " + goal.until.y + ", " + goal.day + " числа")
        KitRow("счёт", value = account ?: "без счёта")
        if (pricesLine.isNotEmpty()) {
            KitLabel(pricesLine, Modifier.testTag("goals-card-prices-" + goal.id.v))
        }
    }
}

/**
 * Подушка на три месяца жизни (3.23): деньги на случай потери дохода.
 *
 * В каждом месяце только постоянные платежи: счета, кредиты и карты, плюс жизнь. Разовые траты,
 * досрочка, цели и налоги не входят (`B-152`). Сумма складывается по трём ближайшим месяцам плана,
 * а не умножается с одного. Своё число жизни заменяет план во всех трёх месяцах.
 */
@Composable
internal fun CushionCard(state: AppState, showTitle: Boolean = true) {
    val profile = state.profile ?: return
    val month = state.currentMonth
    val cushion = state.engine?.cushion
    val months = cushion?.months.orEmpty()
    val need = cushion?.need ?: Kop(0)
    val own = cushion?.ownLife
    val free = month?.let { Kop(it.incomeSum.v - it.obligationSum.v - it.level.v) } ?: Kop(0)
    // Копилка в чужой валюте входит в рубли только по курсу на дату экрана.
    val savings = Kop(
        profile.accounts.filter { it.savings }.sumOf {
            com.wolfpaw.consigliere.core.rateFor(profile.rates, it.currency, state.asOf).rub(it.balance.v).v
        },
    )
    var typed by remember(own) { mutableStateOf(own?.let { rubText(it) } ?: "") }
    var problem by remember { mutableStateOf<String?>(null) }

    KitCard(Modifier.testTag("cushion-card")) {
        // В листе заголовок «Подушка» уже стоит сверху: второй такой же внутри карточки не нужен.
        if (showTitle) KitTitle("Подушка на " + profile.cushionMonths + " месяцев жизни")
        KitLabel("Деньги на случай потери дохода: счета, кредиты и карты плюс жизнь без новых поступлений.")
        KitLabel("Срок подушки", Modifier.testTag("cushion-months-label"))
        // Слова владельца 09.12: случайные 2, 3, 6, 7, 12 убраны. Срок выбирается шагом,
        // от 1 до 24 месяцев: любое число, а не набор.
        Row(
            Modifier.fillMaxWidth().testTag("cushion-months-stepper"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitIconButton(KitIcon.LEFT, "На месяц меньше", Modifier.testTag("cushion-months-minus")) {
                state.edit { p -> p.copy(cushionMonths = (p.cushionMonths - 1).coerceAtLeast(1)) }
            }
            KitText(
                monthsWord(profile.cushionMonths),
                Modifier.weight(1f),
                color = Kit.Text,
                size = KitType.Emphasis,
                align = androidx.compose.ui.text.style.TextAlign.Center,
            )
            KitIconButton(KitIcon.RIGHT, "На месяц больше", Modifier.testTag("cushion-months-plus")) {
                state.edit { p -> p.copy(cushionMonths = (p.cushionMonths + 1).coerceAtMost(24)) }
            }
        }
        // Своя сумма заменяет расчёт: поле видно только тогда, когда галочка стоит.
        val ownSum = profile.cushionOwn?.takeIf { it.v > 0L }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitCheck(on = ownSum != null, tag = "cushion-own-check", talk = "Своя сумма подушки") {
                state.edit { p -> p.copy(cushionOwn = if (ownSum == null) need else null) }
            }
            KitLabel("Своя сумма", color = Kit.Text)
        }
        if (ownSum != null) {
            var ownText by remember(ownSum) { mutableStateOf(rubText(ownSum)) }
            KitField(
                "Сумма подушки",
                ownText,
                { text -> ownText = text },
                unit = "₽",
                numeric = true,
                tag = "cushion-own-sum",
            )
            KitButton("Сохранить сумму", Modifier.fillMaxWidth().testTag("cushion-own-save"), fullWidth = true) {
                val sum = com.wolfpaw.consigliere.ui.screens.money.parseRubText(ownText)
                if (sum != null && sum.v > 0L) state.edit { p -> p.copy(cushionOwn = sum) }
            }
        }
        if (months.isEmpty()) {
            KitLabel("Плана ещё нет: подушку считать не из чего.")
            return@KitCard
        }
        months.forEachIndexed { index, m ->
            MoneyRow(
                label = monthTitle(m.ym.m) + " " + m.ym.y,
                value = rubText(m.total) + "\u00A0₽",
                tag = "cushion-month-" + (index + 1),
                caption = "платежи " + rubText(m.mustPay) + "\u00A0₽ · жизнь " + rubText(m.life) + "\u00A0₽",
            )
        }
        MoneyRow("итого за " + months.size + " " + com.wolfpaw.consigliere.core.goal.monthsWord(months.size), rubText(need) + "\u00A0₽", tag = "cushion-total")
        KitLabel(
            if (own == null) {
                "Жизнь берётся из плана каждого месяца. Разовые траты, досрочка, цели и налоги в подушку не входят."
            } else {
                "Жизнь берётся из своего минимума: " + rubText(own) + "\u00A0₽ в каждом месяце."
            },
        )
        KitField(
            "Свой минимум на жизнь",
            typed,
            { text -> typed = text; problem = null },
            unit = "₽",
            numeric = true,
            placeholder = "как в плане",
            tag = "cushion-life",
        )
        problem?.let {
            Text(
                it,
                Modifier.fillMaxWidth().testTag("cushion-life-error"),
                color = Kit.Danger,
                fontSize = KitType.Label.sp,
                lineHeight = 18.sp,
            )
        }
        KitButton("Сохранить", Modifier.fillMaxWidth().testTag("cushion-life-save"), fullWidth = true) {
            val sum = if (typed.isBlank()) Kop(0) else parseRubText(typed)
            if (sum == null || typed.contains('-')) {
                problem = "Нужна сумма в рублях, например 50 000"
            } else {
                state.edit { p -> p.copy(cushionLife = if (sum.v > 0L) sum else null) }
                problem = null
            }
        }
        if (own != null) {
            KitButton(
                "Сбросить",
                Modifier.fillMaxWidth(),
                secondary = true,
                fullWidth = true,
                description = "Вернуть жизнь из плана",
            ) { state.edit { p -> p.copy(cushionLife = null) } }
        }
        if (free.v > 0L) {
            MoneyRow("свободно в месяц", rubText(free) + " ₽", tag = "cushion-free")
        }
        if (savings.v > 0L) {
            MoneyRow("уже на накоплениях", rubText(savings) + " ₽", tag = "cushion-savings")
        }
        KitLabel("Включается галочкой «Подушка» в «Блоках». Куда идут излишки месяца, решает «Остаток месяца».")
    }
}

/**
 * Лист подушки с ленты «Целей» (слова владельца 04.12: подушка должна вести в правку).
 *
 * Числа те же, что в листе «Цели»: размер считает движок по трём месяцам плана, а человек может
 * заменить жизнь своим минимумом и сохранить. Галочка «Подушка» в «Блоках» ставит её на ленту. Второго расчёта здесь нет.
 */
@Composable
fun CushionSheet(state: AppState, onClose: () -> Unit) {
    ExplainSheet("Подушка", onClose) {
        CushionCard(state, showTitle = false)
    }
}

/**
 * Форма цели: добавление и правка. Обязательных полей три: название, взнос и срок (срок считается
 * по взносу, если оставить поле пустым). Сумма цели может быть пустой: тогда цель это только взнос.
 */
@Composable
private fun GoalForm(
    state: AppState,
    goal: Goal?,
    onClose: () -> Unit,
    onDeleted: (String) -> Unit,
) {
    val profile = state.profile ?: return
    val engine = state.engine ?: return
    val isNew = goal == null
    val now = state.asOf.ym
    val key = goal?.id?.v

    var name by remember(key) { mutableStateOf(goal?.name ?: "") }
    var needText by remember(key) { mutableStateOf(goal?.target?.takeIf { it.v > 0L }?.let { rubText(it) } ?: "") }
    var savedText by remember(key) { mutableStateOf(goal?.let { goalAlreadyText(it, now) } ?: "") }
    var monthlyText by remember(key) { mutableStateOf(goal?.monthly?.takeIf { it.v > 0L }?.let { rubText(it) } ?: "") }
    var untilText by remember(key) { mutableStateOf(goal?.let { monthText(it.until) } ?: "") }
    var dayText by remember(key) { mutableStateOf((goal?.day ?: DEFAULT_DAY).toString()) }
    var accountId by remember(key) { mutableStateOf(goal?.account) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var askDelete by remember(key) { mutableStateOf(false) }

    val need = parseRubText(needText) ?: Kop(0)
    val saved = parseRubText(savedText) ?: Kop(0)
    val monthly = parseRubText(monthlyText) ?: Kop(0)
    val until = parseMonthText(untilText)
    val free = profile.accounts.filter { !it.savings }
    val savingsTied = accountId?.let { id -> profile.accounts.firstOrNull { it.id == id }?.savings } == true

    fun build(): Goal? {
        val title = name.trim()
        val target = parseRubText(needText) ?: Kop(0)
        val alreadyHave = parseRubText(savedText) ?: Kop(0)
        val contribution = parseRubText(monthlyText) ?: Kop(0)
        val month = parseMonthText(untilText)
        val day = dayText.trim().toIntOrNull()

        // Счёт обязателен (решение владельца 30.11, `B-156`): старая цель просит счёт при первой правке.
        accountMissing(hasAccounts = profile.accounts.isNotEmpty(), picked = accountId != null)?.let {
            error = it
            return null
        }
        if (title.isEmpty()) {
            error = "Название не может быть пустым."
            return null
        }
        if (isNegative(needText) || isNegative(savedText) || isNegative(monthlyText)) {
            error = "Суммы не могут быть отрицательными."
            return null
        }
        if ((needText.isNotBlank() && parseRubText(needText) == null) ||
            (savedText.isNotBlank() && parseRubText(savedText) == null) ||
            (monthlyText.isNotBlank() && parseRubText(monthlyText) == null)
        ) {
            error = "Сумма не разобрана: пишите 12 000 или 12000,50."
            return null
        }
        if (target.v > 0L && alreadyHave.v > target.v) {
            error = "Уже есть больше, чем нужно: " + rubText(alreadyHave) + "\u00A0₽ против " + rubText(target) + "\u00A0₽."
            return null
        }
        if (contribution.v <= 0L) {
            error = "Взнос в месяц должен быть больше нуля, иначе цель не откладывается."
            return null
        }
        if (day == null || day !in 1..31) {
            error = "День взноса от 1 до 31."
            return null
        }
        if (untilText.isNotBlank() && month == null) {
            error = "Месяц окончания не разобран: пишите 06.2027."
            return null
        }
        if (month != null && month < now) {
            error = "Месяц окончания не может быть раньше текущего: " + monthTitle(now.m) + " " + now.y + "."
            return null
        }
        if (savingsTied) {
            error = "На накопления цель не привязать: с защищённого счёта платить нельзя, выберите свободный счёт."
            return null
        }
        if (month == null && target.v <= 0L) {
            error = "Без суммы нужен месяц окончания: иначе взнос считается бессрочным."
            return null
        }

        val left = Kop((target.v - alreadyHave.v).coerceAtLeast(0L))
        // Срок по взносу считается у движка с учётом роста суммы на цели (`B-540`).
        val finish = month ?: engine.goalForecast(
            need = target, saved = alreadyHave, monthly = contribution, from = now, until = null,
        ).finish ?: shift(now, (ceilMonths(left, contribution) - 1).coerceAtLeast(0))

        return Goal(
            id = goal?.id ?: nextGoalId(profile.goals),
            name = title,
            monthly = contribution,
            until = finish,
            day = day,
            account = accountId,
            target = target,
            saved = alreadyHave,
            // Сумма вписана в ценах этого месяца. Правка суммы переставляет цены: человек вводит
            // новое число сегодня, а не в ценах старой вписи. Остальные поля цены не двигают.
            pricesOn = if (goal == null || target != goal.target) now else goal.pricesOn,
            // Журнал взносов не теряется при правке остальных полей цели.
            ops = goal?.ops ?: emptyList(),
        )
    }

    ExplainSheet(if (isNew) "Новая цель" else "Цель", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Field("Название", name, "goal-name", "Название цели") { name = it }

            Field("Сколько нужно, ₽", needText, "goal-target", "Сколько нужно, сумма цели") { needText = it }
            // Цель в сегодняшних деньгах (B-59): пока человек вводит сумму и месяц, он сразу видит,
            // сколько это будет стоить к сроку. Число даёт ядро, экран только складывает подпись.
            if (profile.inflationOn && need.v > 0L && until != null) {
                val pricesLine = goalPricesLine(
                    entered = need,
                    need = goalNeedAt(need, now, until, profile.inflation),
                    pricesOn = now,
                    until = until,
                    bp = profile.inflation,
                )
                if (pricesLine.isNotEmpty()) KitLabel(pricesLine, Modifier.testTag("goal-prices-preview"))
            }
            Field("Уже есть, ₽", savedText, "goal-saved", "Уже есть, сколько уже отложено") { savedText = it }
            if (goal != null && goal.ops.isNotEmpty()) {
                EditNote(
                    "Здесь сумма на день заведения цели. Взносы из журнала прибавляются отдельно: " +
                        rubText(Kop(goal.ops.sumOf { it.amount.v })) + "\u00A0₽, их вводить сюда не надо.",
                )
            }
            Field("Взнос в месяц, ₽", monthlyText, "goal-monthly", "Взнос в месяц") { monthlyText = it }

            Field(
                "Месяц окончания",
                untilText,
                "goal-until",
                "Месяц окончания, например 06.2027",
            ) { untilText = it }
            val inSix = shift(now, 6)
            val inYear = shift(now, 12)
            KitChipFlow {
                QuickMonth("+6 месяцев", "goal-until-six", inSix) { untilText = monthText(inSix) }
                QuickMonth("+12 месяцев", "goal-until-twelve", inYear) { untilText = monthText(inYear) }
                QuickMonth("Очистить", "goal-until-clear", now) { untilText = "" }
            }
            EditNote("Месяц и год, например 06.2027. Пусто: приложение посчитает срок по взносу.")

            Field("День взноса", dayText, "goal-day", "День взноса, от 1 до 31") { text ->
                dayText = text.filter { it.isDigit() }.take(2)
            }

            EditNote("Счёт, с которого идёт взнос")
            KitChipFlow {
                free.forEach { acc ->
                    Chip(
                        text = acc.name,
                        selected = accountId == acc.id,
                        tag = "goal-account-" + acc.id.v,
                        description = "Счёт цели " + acc.name,
                    ) { accountId = acc.id }
                }
            }
            if (free.isEmpty()) EditNote(ACCOUNT_FIRST)
            if (savingsTied) {
                EditHint("К цели привязаны накопления. С защищённого счёта платить нельзя, выберите свободный счёт.")
            }

            if (goal != null) {
                GoalOpsHistory(state, goal, profile.accounts)
            }

            GoalPreview(engine = engine, need = need, saved = saved, monthly = monthly, until = until, now = now)

            error?.let { text ->
                Text(
                    text,
                    Modifier.fillMaxWidth().testTag("goal-error"),
                    color = Kit.Danger,
                    fontSize = KitType.Label.sp,
                    lineHeight = 18.sp,
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton("Сохранить", "goal-save", Modifier.weight(1f)) {
                    val built = build()
                    if (built != null) {
                        state.edit { p ->
                            if (isNew) {
                                p.copy(goals = p.goals + built)
                            } else {
                                p.copy(goals = p.goals.map { if (it.id == built.id) built else it })
                            }
                        }
                        onClose()
                    }
                }
                EditButton("Отмена", "goal-cancel", Modifier.weight(1f), plain = true) { onClose() }
            }
            if (!isNew) {
                EditButton("Удалить цель", "goal-delete", Modifier.fillMaxWidth(), danger = true) { askDelete = true }
            }
        }
    }

    val removing = goal
    if (askDelete && removing != null) {
        KitConfirm(
            tag = "goal-delete-dialog",
            title = "Удалить «" + removing.name + "»?",
            sub = "Взнос " + rubText(removing.monthly) + "\u00A0₽ в месяц уйдёт из плана, сумма на жизнь станет больше.",
            confirmTag = "goal-delete-confirm",
            cancelTag = "goal-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                state.edit { p -> p.copy(goals = p.goals.filterNot { it.id == removing.id }) }
                askDelete = false
                onDeleted(removing.name)
                onClose()
            },
        )
    }
}

/**
 * Подсказка формы (3.21): когда наберётся при текущем взносе, сколько месяцев осталось и что делать,
 * если срок важнее взноса. Если суммы нет, честно сказано, что считается только взнос.
 */
@Composable
private fun GoalPreview(
    engine: Engine,
    need: Kop,
    saved: Kop,
    monthly: Kop,
    until: YearMonth?,
    now: YearMonth,
) {
    Column(
        Modifier.fillMaxWidth().testTag("goal-preview"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (need.v <= 0L) {
            EditNote("Цель без суммы: считается только взнос.")
            return@Column
        }
        val left = Kop((need.v - saved.v).coerceAtLeast(0L))
        if (left.v <= 0L) {
            EditNote("Сумма уже набрана: взнос остаётся обязательством, пока цель не закрыта.")
            return@Column
        }
        if (monthly.v <= 0L) {
            EditNote("Осталось накопить " + rubText(left) + "\u00A0₽. Впишите взнос, и приложение скажет месяц.")
            return@Column
        }
        // Число берётся у движка с учётом роста суммы на цели (`B-540`), лист его не считает.
        val forecast = engine.goalForecast(
            need = need, saved = saved, monthly = monthly, from = now, until = until,
        )
        val months = forecast.months.takeIf { forecast.finish != null } ?: ceilMonths(left, monthly)
        val finish = forecast.finish ?: shift(now, (months - 1).coerceAtLeast(0))
        Text(
            "Наберётся к " + monthName(finish.m) + " " + finish.y,
            Modifier.testTag("goal-preview-finish"),
            color = Kit.Accent,
            fontSize = KitType.Body.sp,
        )
        EditNote("До цели " + monthsWord(months) + " и " + rubText(left) + "\u00A0₽ к накоплению.")
        if (until != null) {
            val monthsInTerm = monthsUntil(now, until)
            if (monthsInTerm <= 0) {
                EditHint("Срок уже прошёл: месяц окончания не может быть раньше текущего.")
            } else {
                val needPerMonth = ceilMoney(left, monthsInTerm)
                EditNote(
                    "До срока " + monthsWord(monthsInTerm) + ". Чтобы уложиться, нужно " +
                        rubText(needPerMonth) + "\u00A0₽ в месяц.",
                )
                // «Уже есть» это факт, его никто не пересчитывает. Проверяем только, хватит ли взносов до срока.
                val willHave = forecast.atUntil ?: saved
                if (need.v > 0L && willHave.v < need.v) {
                    EditHint(
                        "К сроку наберётся " + rubText(willHave) + "\u00A0₽ из " + rubText(need) +
                            "\u00A0₽. Увеличьте взнос или отодвиньте месяц.",
                    )
                }
            }
        }
    }
}

/** Месяц словами для поля: «06.2027». */
private fun monthText(ym: YearMonth): String = ym.m.toString().padStart(2, '0') + "." + ym.y

/** «6.2027», «06/2027» или «2027-06» в месяц. Кривой ввод не превращается в случайный месяц. */
private fun parseMonthText(text: String): YearMonth? {
    val pieces = text.trim().split('.', ',', '/', '-', ' ', '\u202F', '\u00A0').filter { it.isNotBlank() }
    if (pieces.size != 2) return null
    val a = pieces[0].trim().toIntOrNull() ?: return null
    val b = pieces[1].trim().toIntOrNull() ?: return null
    return when {
        a in 1..12 && b in 1900..2200 -> YearMonth(b, a)
        b in 1..12 && a in 1900..2200 -> YearMonth(a, b)
        else -> null
    }
}

/** Минус в поле значит отрицательную сумму, а разбор такой ввод отбрасывает: отказ называется словами. */
private fun isNegative(text: String): Boolean = text.contains('-') || text.contains('\u2212')

/** Месяцев от текущего до месяца цели включительно: ноябрь 2026 и июнь 2027 это 8. */
private fun monthsUntil(now: YearMonth, until: YearMonth): Int =
    ((until.y - now.y) * 12 + (until.m - now.m) + 1).coerceAtLeast(0)

/**
 * Сколько по цели уже отложено: сумма на день заведения плюс журнал взносов (B-53).
 * Одно число для списка, правки и плана, иначе они показывали бы разные суммы.
 */
private fun alreadyOf(goal: Goal, now: YearMonth): Kop = goal.savedTotal()

/**
 * Взносы цели в листе правки (B-53): история пополнений и взятий, где лежат деньги цели и запись нового
 * взноса. Прогресс остаётся полосой в карточке цели, кольца нет: решение владельца 28.11.
 *
 * Удалять можно только последнюю запись журнала: прошлое не пересчитывается.
 */
@Composable
private fun GoalOpsHistory(state: AppState, goal: Goal, accounts: List<Account>) {
    var amountText by remember(goal.id) { mutableStateOf("") }
    var withdrawal by remember(goal.id) { mutableStateOf(false) }
    var accountId by remember(goal.id) { mutableStateOf(goal.account) }
    var hint by remember(goal.id) { mutableStateOf<String?>(null) }
    var askDelete by remember(goal.id) { mutableStateOf(false) }
    val holdings = remember(goal.ops, accounts) { goalHoldings(goal, accounts) }

    EditNote("Взносы цели")
    if (goal.ops.isEmpty()) {
        EditNote("Журнала ещё нет: отложенное считается по сумме «Уже есть».")
    } else {
        if (holdings.isNotEmpty()) {
            Text(
                "Где лежат деньги цели",
                Modifier.fillMaxWidth(),
                color = Kit.Text,
                fontSize = KitType.Label.sp,
                fontWeight = FontWeight.SemiBold,
            )
            holdings.forEach { (name, sum) ->
                MoneyRow(name, rubText(sum) + "\u00A0₽", tag = "goal-hold-" + name)
            }
        }
        goal.ops.withIndex().sortedByDescending { it.value.date }.forEach { (index, op) ->
            val where = accounts.firstOrNull { it.id == op.account }?.name ?: "без счёта"
            Row(
                Modifier.fillMaxWidth().testTag("goal-op-" + index),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    dateLabel(op.date) + " · " + (if (op.amount.v > 0L) "пополнение" else "взято") + " · " + where,
                    Modifier.weight(1f),
                    color = Kit.Muted,
                    fontSize = KitType.Small.sp,
                    maxLines = 1,
                )
                Text(
                    (if (op.amount.v > 0L) "+" else "−") + rubText(Kop(kotlin.math.abs(op.amount.v))) + "\u00A0₽",
                    color = if (op.amount.v > 0L) Kit.Green else Kit.Danger,
                    fontSize = KitType.Label.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (index == goal.ops.lastIndex) {
                    Text(
                        "Удалить",
                        Modifier
                            .accessibleClick(
                                onClick = { askDelete = true },
                                description = "Удалить последний взнос цели " + goal.name,
                            )
                            .testTag("goal-op-delete-" + index),
                        color = Kit.Danger,
                        fontSize = KitType.Small.sp,
                    )
                }
            }
        }
    }

    Field("Взнос, ₽", amountText, "goal-op-amount", "Сумма взноса цели") { amountText = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(
            text = "Пополнить",
            selected = !withdrawal,
            tag = "goal-op-into",
            description = "Записать пополнение цели",
        ) { withdrawal = false }
        Chip(
            text = "Взять",
            selected = withdrawal,
            tag = "goal-op-out",
            description = "Записать взятие из цели",
        ) { withdrawal = true }
    }
    EditNote(if (withdrawal) "Взятое возвращается в свободные деньги и уходит из цели." else "Пополнение прибавляется к отложенному, деньги остаются на счёте.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditButton(if (withdrawal) "Взять из цели" else "Пополнить цель", "goal-op-save", Modifier.weight(1f)) {
            val amount = parseRubText(amountText)
            val signed = when {
                amount == null || amount.v <= 0L -> null
                withdrawal -> Kop(-amount.v)
                else -> amount
            }
            hint = when {
                signed == null -> "Сумма взноса должна быть больше нуля."
                signed.v + goal.savedTotal().v < 0L -> "Взять больше, чем отложено, нельзя."
                else -> null
            }
            if (hint == null && signed != null) {
                val op = GoalOp(date = state.asOf, amount = signed, account = accountId)
                state.edit { p ->
                    p.copy(
                        goals = p.goals.map { g -> if (g.id == goal.id) g.copy(ops = g.ops + op) else g },
                    )
                }
                amountText = ""
            }
        }
    }
    hint?.let { text -> EditHint(text) }

    if (askDelete) {
        val last = goal.ops.lastOrNull()
        if (last == null) {
            askDelete = false
        } else {
            KitConfirm(
                tag = "goal-op-delete-dialog",
                title = "Удалить последний взнос?",
                sub = dateLabel(last.date) + ", " + rubText(Kop(kotlin.math.abs(last.amount.v))) + "\u00A0₽. Отложенное изменится на эту сумму.",
                confirmTag = "goal-op-delete-confirm",
                cancelTag = "goal-op-delete-cancel",
                onCancel = { askDelete = false },
                onConfirm = {
                    state.edit { p ->
                        p.copy(goals = p.goals.map { g -> if (g.id == goal.id) g.copy(ops = g.ops.dropLast(1)) else g })
                    }
                    askDelete = false
                },
            )
        }
    }
}

/**
 * Где лежат деньги цели: сумма журнала по каждому счёту. Начальная сумма «уже есть» счёта не знает,
 * поэтому в разбивку не входит: она пришла одним числом, без места.
 */
internal fun goalHoldings(goal: Goal, accounts: List<Account>): List<Pair<String, Kop>> =
    goal.ops
        .groupBy { it.account }
        .map { (id, list) ->
            val name = accounts.firstOrNull { it.id == id }?.name ?: "без счёта"
            name to Kop(list.sumOf { it.amount.v })
        }
        .filter { it.second.v != 0L }
        .sortedByDescending { it.second.v }

/** Месяц сдвинут на [months]: ноль это тот же месяц. */
private fun shift(ym: YearMonth, months: Int): YearMonth {
    val total = ym.y * 12 + (ym.m - 1) + months
    return YearMonth(total / 12, total % 12 + 1)
}

/** Сколько месячных взносов нужно, чтобы закрыть сумму. Ноль взносов и ноль суммы дают ноль. */
private fun ceilMonths(need: Kop, monthly: Kop): Int {
    if (need.v <= 0L || monthly.v <= 0L) return 0
    return ((need.v + monthly.v - 1) / monthly.v).toInt().coerceIn(1, MAX_MONTHS)
}

/** Взнос, который закрывает сумму за [months] месяцев, с округлением вверх до копейки. */
private fun ceilMoney(need: Kop, months: Int): Kop {
    if (need.v <= 0L || months <= 0) return Kop(0)
    return Kop((need.v + months - 1) / months)
}

/** «8 месяцев»: число с существительным в нужной форме. */
private fun monthsWord(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) {
        "месяцев"
    } else {
        when (n % 10) {
            1 -> "месяц"
            2, 3, 4 -> "месяца"
            else -> "месяцев"
        }
    }
    return "$n $word"
}

/** «3 цели»: число с существительным в нужной форме. */
private fun goalWord(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) {
        "целей"
    } else {
        when (n % 10) {
            1 -> "цель"
            2, 3, 4 -> "цели"
            else -> "целей"
        }
    }
    return "$n $word"
}

private fun accountName(accounts: List<Account>, id: AccountId?): String? =
    id?.let { wanted -> accounts.firstOrNull { it.id == wanted }?.name }

/** Свободный счёт: с него можно платить. Накопления сюда не входят, с них платить нельзя. */
private fun freeAccount(profile: Profile): Account? =
    profile.accounts.firstOrNull { !it.savings }

/** День взноса по умолчанию: после зарплаты, если работа известна. */
private fun contributionDay(profile: Profile): Int =
    profile.jobs.maxByOrNull { it.terms.last().from }?.terms?.last()?.salaryDay ?: DEFAULT_DAY

/** Свободный номер цели: не повторяет уже занятые. */
private fun nextGoalId(goals: List<Goal>): GoalId {
    val used = goals.map { it.id.v }.toSet()
    var n = goals.size + 1
    while (used.contains("goal-$n")) n++
    return GoalId("goal-$n")
}

/** Значение «уже есть» для поля правки: сумма на день заведения, без журнала взносов. */
private fun goalAlreadyText(goal: Goal, now: YearMonth): String {
    val already = goal.saved
    return if (already.v > 0L) rubText(already) else ""
}

@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}

/** Быстрый срок: одна кнопка вместо набора месяца руками. */
@Composable
private fun QuickMonth(text: String, tag: String, value: YearMonth, onClick: () -> Unit) {
    KitChip(
        text = text,
        selected = false,
        tag = tag,
        talk = text + ", " + monthTitle(value.m) + " " + value.y,
        onClick = onClick,
    )
}

@Composable
private fun Chip(text: String, selected: Boolean, tag: String, description: String, onClick: () -> Unit) {
    KitChip(text = text, selected = selected, tag = tag, talk = description, onClick = onClick)
}

/** День взноса по умолчанию: десятое число, как в модели. */
private const val DEFAULT_DAY = 10

/** Потолок срока: пятьдесят лет. Дальше месяц окончания это опечатка, а не цель. */
private const val MAX_MONTHS = 600
