package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceMonthMoney
import com.wolfpaw.consigliere.core.finance.financeMonthMoney
import com.wolfpaw.consigliere.core.model.AllocSide
import com.wolfpaw.consigliere.core.model.FixedSide
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.parseRubSumText

/**
 * Какое из двух чисел свободных денег закреплено в карточке «Деньги месяца» (решение владельца
 * 09.12, `B-412`).
 *
 * Слово «закрепить» здесь значит одно: одно число держится, второе получает остаток. В профиле
 * за это отвечает [Profile.fixedSide]: LIFE значит «держатся свободные траты», PREPAY значит
 * «держится сумма на цели». То же поле читает движок, поэтому карточка не заводит второй настройки.
 */
internal enum class PinnedSide(val title: String) {
    SPEND("Свободные траты"),
    GOALS("Цели"),
}

/**
 * Что стоит в закреплённом поле: сумма на цели из профиля или свободные траты месяца.
 *
 * [planned] это сумма на цели, которую план даёт в этом месяце. Она нужна, когда своя сумма
 * ещё не записана: тогда человек видит, сколько цели получают сейчас, и может это закрепить.
 * [monthLevel] это расчёт свободных трат месяца: без записи уровня поле показывает его.
 */
internal fun pinnedValueOf(
    profile: Profile,
    side: PinnedSide,
    ym: YearMonth,
    monthLevel: Kop,
    planned: Kop?,
): Kop = when (side) {
    // До месяца начала стратегии сумма на цели не действует: в этом месяце на цели 0.
    // Без своей суммы показываем сумму на цели из досрочки.
    // Расчёт месяца остаётся последним: так поле не пишет нуль там, где человек задал досрочку.
    PinnedSide.GOALS -> if (goalStartLater(profile, ym) != null) {
        Kop(0)
    } else {
        profile.goalsBudget
            ?: profile.goalMonthly.takeIf { it.v > 0L }
            ?: planned
            ?: Kop(0)
    }
    // Свободные траты живут историей по датам: у месяца своя запись, без записи идёт расчёт.
    PinnedSide.SPEND -> profile.levelOn(ym) ?: monthLevel
}

/** Месяц начала суммы на цели, если он позже выбранного: тогда в выбранном месяце на цели ноль. */
internal fun goalStartLater(profile: Profile, ym: YearMonth): YearMonth? =
    profile.goalsFrom?.takeIf { it > ym && profile.goalsBudget?.v != 0L }

/**
 * Сумма на цели «по расчёту» для карточки «Деньги месяца»: её даёт дорога целей снимка.
 *
 * До месяца начала стратегии и без дороги null: тогда поле целей показывает 0, а не
 * выдуманную сумму. Урезание цели и прирост уже учтены в бюджете месяца дороги.
 */
internal fun plannedForPin(money: FinanceMonthMoney): Kop? = money.planned

/**
 * Слова после нажатия «Закрепить сумму»: снятая своя сумма говорит «по расчёту»,
 * а не «закреплено», иначе пустое поле выглядит как новое закрепление другой суммы.
 */
internal fun pinnedSavedWords(side: PinnedSide, pinned: Kop, clearedGoals: Boolean): String =
    if (side == PinnedSide.GOALS && clearedGoals) {
        "Своя сумма снята: расчёт даёт " + rubText(pinned) + "\u00A0₽ на цели"
    } else if (side == PinnedSide.GOALS && pinned.v == 0L) {
        "Взносы на цели отменены."
    } else {
        "Закреплено: " + side.title.lowercase() + " " + rubText(pinned) + "\u00A0₽"
    }

/** Что человек видит во втором поле: свободно минус закреплённое. Минус не прячется. */
internal fun floatingLeft(free: Kop, pinned: Kop): Kop = Kop(free.v - pinned.v)

/** Какой стороной профиль закреплён сейчас. */
internal fun pinnedSideOf(profile: Profile): PinnedSide =
    if (profile.fixedSideNow == FixedSide.PREPAY) PinnedSide.GOALS else PinnedSide.SPEND

/**
 * Отказ словами, если сумму закрепить нельзя. null значит «можно».
 *
 * Правило владельца: закрепить больше свободных денег месяца нельзя. Отказ называется числом,
 * чтобы человек видел, сколько свободно, и в профиль при отказе не пишется ничего.
 */
internal fun pinRefusal(amount: Kop, free: Kop): String? = when {
    amount.v < 0L -> "Сумма не может быть отрицательной."
    // Ноль значит «ничего не закрепляем»: он меньше любых свободных денег, даже отрицательных.
    amount.v > 0L && amount.v > free.v ->
        "Больше свободных денег месяца нельзя: свободно " + rubText(free) + "\u00A0₽."
    else -> null
}

/**
 * Профиль с закреплённой суммой с выбранного месяца [ym].
 * Для целей это [Profile.goalsBudget] и месяц начала [Profile.goalsFrom]: число действует
 * с выбранного месяца, до него на цели ноль. Для свободных трат запись уровня с первого дня месяца.
 * [amount] null значит «своей суммы нет»: пустое поле целей возвращает расчёт по свободным деньгам.
 *
 * [AllocSide] пишется следом за тем же решением: поле осталось в файле прошлых сборок, и держать
 * в нём противоположный ответ нельзя. Функция чистая, поэтому правило проверяется тестом без экрана.
 */
internal fun pinnedProfile(profile: Profile, side: PinnedSide, ym: YearMonth, amount: Kop?): Profile =
    when (side) {
        PinnedSide.GOALS -> profile.copy(
            goalsBudget = amount,
            // С месяца начала плана лишней записи нет: null и есть его начало.
            goalsFrom = ym.takeIf { it != profile.startMonth },
            fixedSide = FixedSide.PREPAY,
            allocSide = AllocSide.GOALS,
        )

        PinnedSide.SPEND -> {
            requireNotNull(amount) { "свободные траты без суммы не бывает" }
            profile.withLevel(ym.first, amount).copy(
                fixedSide = FixedSide.LIFE,
                allocSide = AllocSide.LIFE,
            )
        }
    }

/**
 * Что человек ввёл в поле суммы на цели: пустое поле значит «по расчёту» ([Empty]),
 * ноль это число «на цели ничего» ([Set]), неразобранный текст это [Bad].
 */
internal sealed interface GoalBudgetField {
    data object Empty : GoalBudgetField
    data class Set(val amount: Kop) : GoalBudgetField
    data object Bad : GoalBudgetField
}

/** Разбор поля суммы на цели: «0» это ноль рублей, пустое поле это «по расчёту». */
internal fun parseGoalBudgetField(text: String): GoalBudgetField = when {
    text.isBlank() -> GoalBudgetField.Empty
    else -> parseRubSumText(text)?.let { GoalBudgetField.Set(it) } ?: GoalBudgetField.Bad
}

/**
 * Шаг месяца внутри плана: назад не раньше текущего месяца, вперёд не позже конца плана.
 *
 * В прошлое карточка не шагает: там уже всё случилось, и правка задним числом переписала бы
 * прошлое. Смотреть вперёд можно на весь горизонт.
 */
internal fun stepMonth(plan: List<YearMonth>, now: YearMonth, selected: YearMonth, delta: Int): YearMonth {
    if (plan.isEmpty()) return selected
    val from = plan.indexOfFirst { it >= now }.let { if (it < 0) plan.lastIndex else it }
    val at = plan.indexOf(selected).let { if (it < 0) from else it }
    return plan[(at + delta).coerceIn(from, plan.lastIndex.coerceAtLeast(from))]
}

/** Название месяца для подписи остатка: «декабрь 2026». */
internal fun monthWords(ym: YearMonth): String = monthTitle(ym.m).lowercase() + " " + ym.y

/**
 * Заголовок второй строки карточки: это остаток свободных денег месяца.
 *
 * Слова владельца 12.12 (`B-484`): строка «На цели» называется «Осталось». Вторая сторона
 * остаётся «На свободные траты»: там закреплена сумма на цели, и остаток достаётся тратам.
 */
internal fun leftRowTitle(side: PinnedSide): String =
    if (side == PinnedSide.GOALS) "На свободные траты" else "Осталось"

/** Выбранный для просмотра месяц сюда не передаётся. Дата начала хранится явно. */
internal fun contributionPlan(
    profile: Profile, first: YearMonth, amount: Kop, growth: GoalGrowth, now: YearMonth,
): Profile {
    require(amount.v >= 0L)
    return pinnedProfile(profile, PinnedSide.GOALS, first, amount).copy(
        goalsFrom = first.takeIf { amount.v > 0L },
        growth = growth,
        // Исключения из старого журнала не должны менять новый план. История остаётся.
        journalTargets = profile.journalTargets.filter { it.ym < now },
    )
}

@Composable
private fun MonthSelector(
    ym: YearMonth, first: YearMonth, last: YearMonth, tag: String, onMonth: (YearMonth) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitIconButton(KitIcon.LEFT, "Предыдущий месяц", Modifier.testTag("$tag-prev"), enabled = ym > first) {
            onMonth(ym.prev())
        }
        KitText(monthWords(ym), Modifier.weight(1f).testTag("$tag-title"), size = KitType.Title, align = TextAlign.Center)
        KitIconButton(KitIcon.RIGHT, "Следующий месяц", Modifier.testTag("$tag-next"), enabled = ym < last) {
            onMonth(ym.next())
        }
    }
}

@Composable
private fun ContributionCard(
    state: AppState, profile: Profile, snapshot: FinanceSnapshot, now: YearMonth,
) {
    val amount = profile.goalsBudget?.takeIf { it.v > 0L }
    val start = if (amount == null) now else maxOf(profile.startMonth, profile.goalsFrom ?: now)
    val last = snapshot.months.last().ym
    var editing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    KitCard(Modifier.testTag("goals-contributions")) {
        KitTitle("План взносов")
        if (profile.journalTargets.any { it.ym >= now }) {
            KitLabel("В старом плане есть суммы по месяцам. При сохранении или отмене взносов они будут заменены.", color = Kit.Warn)
        }
        if (!editing) {
            if (amount == null) {
                KitLabel(if (profile.goalsBudget == null) "Выберите первый месяц и сумму для всех следующих взносов." else "Взносы отключены.")
            } else {
                KitRow("Первый месяц", value = monthWords(start))
                KitRow("Взнос в месяц", value = rubText(amount) + " ₽")
                KitLabel(when (profile.growth) {
                    GoalGrowth.NONE -> "Взнос остаётся постоянным."
                    GoalGrowth.AFTER_CLOSE -> "После погашения каждого кредита его платёж увеличивает взнос со следующего месяца."
                    GoalGrowth.FREED -> "Разница при снижении кредитных платежей добавляется к взносу."
                })
            }
            if (cancelling) {
                KitLabel("Отключить взносы по всему плану? Цели, их порядок и проведённые операции сохранятся.")
                KitButton("Отключить взносы", Modifier.fillMaxWidth().testTag("goals-pin-confirm"), fullWidth = true) {
                    val outcome = state.edit { contributionPlan(it, start, Kop(0), it.growth, now) }
                    if (outcome !is SaveOutcome.Failed) cancelling = false
                }
                KitButton("Оставить план", secondary = true, fullWidth = true) { cancelling = false }
            } else {
                KitButton(if (amount == null) "Настроить взносы" else "Изменить план",
                    Modifier.fillMaxWidth().testTag("goals-plan-edit"), fullWidth = true) { editing = true }
                if (amount != null) {
                    KitButton("Отменить взносы", Modifier.fillMaxWidth().testTag("goals-pin-cancel"),
                        secondary = true, fullWidth = true) { cancelling = true }
                }
            }
        } else {
            var first by remember { mutableStateOf(start) }
            var typed by remember { mutableStateOf(amount?.let { rubText(it) }.orEmpty()) }
            var growth by remember { mutableStateOf(profile.growth) }
            var problem by remember { mutableStateOf<String?>(null) }
            val money = financeMonthMoney(snapshot, maxOf(first, now))
            KitLabel("Первый месяц взносов", color = Kit.Text)
            MonthSelector(first, minOf(start, now), maxOf(start, last), "goals-start") {
                first = if (it < now && it > start) { if (first == start) now else start } else it
                problem = null
            }
            KitField("Ежемесячный взнос", typed, { typed = it; problem = null },
                unit = "₽", numeric = true, tag = "goals-pin-field")
            if (money != null) KitLabel("После обязательных платежей за " + monthWords(money.ym) +
                " остаётся " + rubText(money.free) + " ₽.")
            GrowthChoice(growth) { growth = it; problem = null }
            val sum = parseRubSumText(typed)
            if (sum != null && sum.v > 0L) {
                KitLabel("С " + monthFrom(first) + " каждый месяц по " + rubText(sum) + " ₽" +
                    if (growth == GoalGrowth.NONE) "." else " плюс прибавка по кредитам.", color = Kit.Text)
            }
            problem?.let { KitLabel(it, Modifier.testTag("goals-pin-problem"), color = Kit.Danger) }
            KitButton("Сохранить план", Modifier.fillMaxWidth().testTag("goals-pin-save"), fullWidth = true) {
                if (sum == null || sum.v <= 0L) {
                    problem = "Введите ежемесячный взнос больше нуля."
                    return@KitButton
                }
                if (money == null) {
                    problem = "Для первого месяца ещё нет расчёта."
                    return@KitButton
                }
                problem = pinRefusal(sum, money.free)
                if (problem != null) return@KitButton
                val outcome = state.edit { contributionPlan(it, first, sum, growth, now) }
                if (outcome is SaveOutcome.Failed) problem = outcome.message else editing = false
            }
            KitButton("Отмена", secondary = true, fullWidth = true) { editing = false }
        }
    }
}

@Composable
internal fun MonthMoneyCard(
    state: AppState,
    nowYm: YearMonth,
    selected: YearMonth,
    onMonth: (YearMonth) -> Unit,
    onStrategy: () -> Unit,
    onRemainder: () -> Unit,
) {
    val snapshot = (state.financePlanReady ?: state.financeSnapshot)?.takeIf { !it.blocked } ?: return
    val profile = state.profile ?: return
    val month = snapshot.months.firstOrNull { it.ym == selected } ?: return
    val money = financeMonthMoney(snapshot, month.ym) ?: return
    ContributionCard(state, profile, snapshot, nowYm)
    KitCard(Modifier.testTag("goals-month-money")) {
        KitTitle("Прогноз по месяцам")
        MonthSelector(month.ym, nowYm, snapshot.months.last().ym, "goals-month", onMonth)
        val startsLater = goalStartLater(profile, month.ym)
        if (startsLater != null) {
            KitLabel("Взносы начнутся с " + monthFrom(startsLater) + ".", Modifier.testTag("goals-pin-later"))
        }
        val row = month.row
        KitRow("Доходы", Modifier.testTag("goals-month-income"), value = rubText(money.income) + " ₽")
        KitRow("Обязательные платежи", Modifier.testTag("goals-month-must"), value = rubText(money.mustPay) + " ₽")
        KitRow("После платежей", Modifier.testTag("goals-month-free"), value = rubText(money.free) + " ₽")
        if (profile.goalsBudget != null) KitRow("Взнос по плану", value = rubText(money.planned ?: Kop(0)) + " ₽")
        KitRow("Досрочно", value = rubText(row.flows.early) + " ₽")
        KitRow("На другие цели", value = rubText(row.flows.goals) + " ₽")
        KitRow("На жизнь", value = rubText(row.cap) + " ₽")
        var spending by remember(month.ym) { mutableStateOf(false) }
        KitRow("Свободные траты", expanded = spending, onClick = { spending = !spending })
        if (spending) {
            var typed by remember { mutableStateOf(rubText(profile.levelOn(month.ym) ?: money.level)) }
            var problem by remember { mutableStateOf<String?>(null) }
            KitField("Лимит с " + monthFrom(month.ym), typed, { typed = it; problem = null },
                unit = "₽", numeric = true, tag = "goals-spend-field")
            problem?.let { KitLabel(it, color = Kit.Danger) }
            KitButton("Сохранить лимит", secondary = true, fullWidth = true) {
                val sum = parseRubSumText(typed)
                if (sum == null) {
                    problem = "Введите сумму."
                    return@KitButton
                }
                problem = pinRefusal(sum, money.free)
                if (problem != null) return@KitButton
                val outcome = state.edit { pinnedProfile(it, PinnedSide.SPEND, month.ym, sum) }
                if (outcome is SaveOutcome.Failed) problem = outcome.message else spending = false
            }
        }
    }
    KitCard {
        KitRow("Порядок и досрочка", Modifier.testTag("goals-strategy-open"), onClick = onStrategy)
        KitRow("Куда направить остаток", onClick = onRemainder)
    }
}
