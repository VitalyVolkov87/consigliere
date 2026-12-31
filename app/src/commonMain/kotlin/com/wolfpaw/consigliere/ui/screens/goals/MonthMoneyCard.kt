package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.RemainderPolicy
import com.wolfpaw.consigliere.ui.kit.KitChevron
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.moneyAmountSp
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
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.JournalLoan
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
        // Старая поправка бессрочна и иначе уменьшит даже новый взнос.
        goalCuts = emptyList(),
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

/** Календарь с монетой отмечает регулярный взнос. Числа прогноза остаются в отдельной карточке. */
@Composable
private fun ContributionMark() {
    Box(Modifier.size(54.dp)) {
        Box(Modifier.size(46.dp).background(Kit.Green.copy(alpha = 0.13f), RoundedCornerShape(Kit.RadiusSmall)),
            contentAlignment = Alignment.Center) {
            KitIconView(KitIcon.CAL, Kit.Green, 30.dp)
        }
        Box(Modifier.align(Alignment.BottomEnd).size(28.dp).background(Kit.Surface, CircleShape)
            .padding(3.dp).background(Kit.Green, CircleShape), contentAlignment = Alignment.Center) {
            KitText("₽", color = Kit.Surface, size = 14f / LocalDensity.current.fontScale, weight = FontWeight.Bold)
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
    var cancelError by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().testTag("goals-contributions").clip(RoundedCornerShape(Kit.Radius))
            .background(Kit.Surface)
            .background(Brush.linearGradient(listOf(Kit.Green.copy(alpha = 0.12f), Kit.Surface, Kit.Accent.copy(alpha = 0.06f))))
            .padding(Kit.Space16),
        verticalArrangement = Arrangement.spacedBy(Kit.Space12),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Kit.Space12)) {
            ContributionMark()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                KitText("План взносов", color = Kit.Text, size = KitType.Title, weight = FontWeight.Bold)
                val status = when {
                    editing -> "Настройка"
                    amount == null && profile.goalsBudget != null -> "Взносы отключены"
                    amount == null -> "Ежемесячно"
                    else -> "С " + monthFrom(start)
                }
                KitText(status, color = Kit.Green, size = KitType.Label, weight = FontWeight.SemiBold)
            }
        }
        if (profile.goalCuts.isNotEmpty()) {
            val cut = profile.goalCutOn(start.coerceAtLeast(now))
            if (cut.v > 0L && amount != null) {
                KitLabel("На свободные траты перенесено " + rubText(cut) + " ₽ в месяц.", color = Kit.Warn)
            }
            KitLabel("При сохранении нового плана или отмене взносов прежние уменьшения будут сброшены.")
        }
        if (profile.journalTargets.any { it.ym >= now }) {
            KitLabel("В старом плане есть суммы по месяцам. При сохранении или отмене взносов они будут заменены.", color = Kit.Warn)
        }
        if (!editing) {
            if (amount == null) {
                KitText("Выберите месяц старта и сумму. После погашения кредита его платёж можно добавлять к взносу.",
                    color = Kit.Muted, size = KitType.Body)
            } else {
                ForecastDivider()
                KitLabel("Базовый взнос в месяц")
                val value = rubText(amount) + " ₽"
                KitText(value, Modifier.testTag("goals-base-amount"), weight = FontWeight.Bold,
                    size = moneyAmountSp(if (value.length < 15) 28f else 22f, LocalDensity.current.fontScale))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                    KitIconView(if (profile.growth == GoalGrowth.NONE) KitIcon.LOCK else KitIcon.BARS, Kit.Green, 20.dp)
                    KitText(when (profile.growth) {
                        GoalGrowth.NONE -> "Фиксированная сумма"
                        GoalGrowth.AFTER_CLOSE -> "После закрытия кредита его платёж добавится со следующего месяца."
                        GoalGrowth.FREED -> "При снижении платежей по кредитам разница добавится к взносу и останется в нём."
                    }, Modifier.weight(1f), color = Kit.Muted, size = KitType.Label)
                }
            }
            if (cancelling) {
                KitLabel("Отключить взносы по всему плану? Цели, их порядок и проведённые операции сохранятся.")
                cancelError?.let { KitLabel(it, color = Kit.Danger) }
                KitButton("Отключить взносы", Modifier.fillMaxWidth().testTag("goals-pin-confirm"), fullWidth = true, danger = true) {
                    val outcome = state.edit { contributionPlan(it, start, Kop(0), it.growth, now) }
                    cancelError = (outcome as? SaveOutcome.Failed)?.message
                    if (cancelError == null) cancelling = false
                }
                KitButton("Оставить план", secondary = true, fullWidth = true) { cancelling = false }
            } else if (amount == null) {
                KitButton("Настроить взносы", Modifier.fillMaxWidth().testTag("goals-plan-edit"),
                    icon = KitIcon.SLIDERS, fullWidth = true) { editing = true }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = maxWidth.value < 264f * LocalDensity.current.fontScale
                    val actions: @Composable (Modifier) -> Unit = { modifier ->
                        KitButton("Изменить", modifier.testTag("goals-plan-edit"), fullWidth = true,
                            description = "Изменить план взносов") { editing = true }
                        KitButton("Отключить", modifier.testTag("goals-pin-cancel"), fullWidth = true,
                            description = "Отключить взносы", secondary = true) { cancelError = null; cancelling = true }
                    }
                    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) { actions(Modifier) }
                    else Row(horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) { actions(Modifier.weight(1f)) }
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

/** Показываем распределённые деньги отдельно от назначенного взноса. */
@Composable
private fun ForecastHeader(
    month: YearMonth, first: YearMonth, last: YearMonth, total: Kop,
    startsLater: YearMonth?, onMonth: (YearMonth) -> Unit,
) {
    val ink = Kit.PeriodText
    val accent = Kit.OnPeriodGood
    val muted = Kit.PeriodMuted
    val scale = LocalDensity.current.fontScale
    val amount = rubText(total) + " ₽"
    Column(Modifier.fillMaxWidth()
        .background(Brush.linearGradient(listOf(Kit.PeriodBg, Kit.PeriodEnd)))
        .padding(horizontal = Kit.Space16).padding(bottom = Kit.Space16)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitIconView(KitIcon.CAL, accent, 18.dp)
            KitText(monthWords(month).replaceFirstChar { it.uppercase() },
                Modifier.weight(1f).padding(start = Kit.Space8).testTag("goals-month-title"),
                color = ink, weight = FontWeight.SemiBold, size = KitType.Emphasis)
            ForecastArrow(false, month > first) { onMonth(month.prev()) }
            ForecastArrow(true, month < last) { onMonth(month.next()) }
        }
        Box(Modifier.fillMaxWidth().padding(top = Kit.Space4)) {
            if (amount.length < 15 && scale < 1.5f) {
                Box(Modifier.align(Alignment.CenterEnd).size(56.dp)
                    .background(accent.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                    KitIconView(KitIcon.TARGET, accent, 38.dp, stroke = 2.5f)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                KitText("На цели и досрочку", color = muted, size = KitType.Body)
                KitText(amount, Modifier.testTag("goals-month-total"), color = ink,
                    size = moneyAmountSp(if (amount.length < 15) 29f else 23f, scale),
                    weight = FontWeight.Bold)
            }
        }
        if (startsLater != null) {
            KitText("Взносы начнутся с " + monthFrom(startsLater) + ".",
                Modifier.padding(top = Kit.Space8).testTag("goals-pin-later"), color = muted, size = KitType.Label)
        }
    }
}

@Composable
private fun ForecastArrow(next: Boolean, enabled: Boolean, click: () -> Unit) {
    val label = if (next) "Следующий месяц" else "Предыдущий месяц"
    Box(Modifier.size(Kit.Touch).testTag(if (next) "goals-month-next" else "goals-month-prev")
        .then(if (enabled) Modifier.accessibleClick(click, label) else Modifier),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).background(Kit.PeriodText.copy(alpha = if (enabled) 0.14f else 0.05f), CircleShape),
            contentAlignment = Alignment.Center) {
            KitIconView(if (next) KitIcon.RIGHT else KitIcon.LEFT,
                Kit.PeriodText.copy(alpha = if (enabled) 1f else 0.35f), 16.dp)
        }
    }
}

@Composable
private fun ForecastPart(title: String, value: Kop, icon: KitIcon, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kit.Space4)) {
            KitIconView(icon, if (icon == KitIcon.BOLT) Kit.Accent else Kit.Violet, 16.dp)
            KitText(title, color = Kit.Muted, size = KitType.Label)
        }
        KitText(rubText(value) + " ₽", size = KitType.Title, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun ForecastDivider() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
}

@Composable
private fun GoalSetting(
    icon: KitIcon, label: String, detail: String, tag: String, click: () -> Unit,
) {
    val tint = if (icon == KitIcon.SLIDERS) Kit.Accent else Kit.Green
    Row(Modifier.fillMaxWidth().testTag(tag).accessibleClick(click, "$label. $detail")
        .padding(horizontal = Kit.Space16, vertical = Kit.Space12),
        horizontalArrangement = Arrangement.spacedBy(Kit.Space12), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(Kit.RadiusSmall)),
            contentAlignment = Alignment.Center) { KitIconView(icon, tint, 20.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
            KitText(label, weight = FontWeight.SemiBold, size = KitType.Emphasis)
            KitText(detail, color = Kit.Muted, size = KitType.Label)
        }
        KitChevron()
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
    val row = month.row
    val early = row.flows.early
    val other = row.flows.goals
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(Kit.Radius)).background(Kit.Surface)
    Column(card.testTag("goals-month-money")) {
        ForecastHeader(month.ym, nowYm, snapshot.months.last().ym, early + other,
            goalStartLater(profile, month.ym), onMonth)
        Column(Modifier.fillMaxWidth().padding(horizontal = Kit.Space16)) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Kit.Space12)) {
                val scale = LocalDensity.current.fontScale
                val longest = maxOf(rubText(early).length, rubText(other).length)
                if (maxWidth.value < maxOf(255f, (longest + 2) * 21f) * scale) {
                    Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                        ForecastPart("Досрочно", early, KitIcon.BOLT, Modifier.fillMaxWidth())
                        ForecastPart("Другие цели", other, KitIcon.TARGET, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ForecastPart("Досрочно", early, KitIcon.BOLT, Modifier.weight(1f))
                        Spacer(Modifier.size(1.dp, Kit.CompactButton).background(Kit.Line))
                        ForecastPart("Другие цели", other, KitIcon.TARGET, Modifier.weight(1f).padding(start = Kit.Space12))
                    }
                }
            }
            ForecastDivider()
            var spending by remember(month.ym) { mutableStateOf(false) }
            KitRow("На жизнь", Modifier.testTag("goals-spend-open"), value = rubText(row.cap) + " ₽",
                expanded = spending, onClick = { spending = !spending })
            if (spending) {
                Column(Modifier.fillMaxWidth().padding(bottom = Kit.Space12), verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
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
            ForecastDivider()
            var details by remember { mutableStateOf(false) }
            KitRow("Как рассчитано", Modifier.testTag("goals-month-details"),
                expanded = details, onClick = { details = !details })
            if (details) {
                KitRow("Доходы", Modifier.testTag("goals-month-income"), value = rubText(money.income) + " ₽")
                KitRow("Обязательные платежи", Modifier.testTag("goals-month-must"), value = rubText(money.mustPay) + " ₽")
                KitRow("После платежей", Modifier.testTag("goals-month-free"), value = rubText(money.free) + " ₽")
                val prior = snapshot.months.firstOrNull { it.ym == month.ym.prev() }
                if (prior != null) {
                    val changes = prepaymentChanges(prior.journal.loans, month.journal.loans)
                    if (changes.isNotEmpty()) {
                        ForecastDivider()
                        KitRow("Досрочно месяц назад", value = rubText(prior.row.flows.early) + " ₽")
                        KitLabel("Изменения к " + monthTo(prior.ym))
                        for (change in changes) {
                            val sign = if (change.delta.v > 0L) "+" else ""
                            KitRow(change.name, value = sign + rubText(change.delta) + " ₽")
                            change.reason?.let { KitLabel(it, Modifier.padding(bottom = Kit.Space8)) }
                        }
                    }
                }
                val road = money.contributions
                if (road != null) {
                    ForecastDivider()
                    for ((label, amount) in goalBudgetRows(profile, road, early, other)) {
                        KitRow(label, value = rubText(amount) + " ₽")
                        if (label == RELEASED_LABEL) {
                            for ((id, increase) in road.growthByLoan) {
                                val name = profile.loans.firstOrNull { it.id.v == id }?.name ?: continue
                                KitLabel(name + " · +" + rubText(increase) + " ₽",
                                    Modifier.padding(start = Kit.Space12, bottom = Kit.Space8))
                            }
                        }
                    }
                    KitLabel("Бюджет делится между досрочкой и другими целями. В досрочку также могут попасть разовые взносы и остаток месяца.",
                        Modifier.padding(bottom = Kit.Space12))
                } else {
                    KitLabel("Здесь показаны платежи месяца. Регулярного взноса на цели в этом месяце нет.",
                        Modifier.padding(bottom = Kit.Space12))
                }
            }
        }
    }
    Column(card) {
        GoalSetting(KitIcon.SLIDERS, "Порядок и досрочка", "День платежа · " + profile.prepayDay + " числа",
            "goals-strategy-open", onStrategy)
        Box(Modifier.padding(horizontal = Kit.Space16)) { ForecastDivider() }
        GoalSetting(KitIcon.WALLET, "Остаток месяца", when (profile.remainderPolicy) {
            RemainderPolicy.NONE -> "Оставлять на счёте"
            RemainderPolicy.PREPAY -> "Направлять в досрочку"
            RemainderPolicy.SAVINGS -> "Переводить в накопления"
        }, "goals-remainder-open", onRemainder)
    }
}

private const val RELEASED_LABEL = "Освободилось по кредитам"

internal fun goalBudgetRows(
    profile: Profile, month: com.wolfpaw.consigliere.core.finance.FinanceGoalMonth, early: Kop, other: Kop,
): List<Pair<String, Kop>> = buildList {
    val base = profile.goalsBudget
    val growth = when (profile.growth) {
        GoalGrowth.NONE -> Kop(0)
        GoalGrowth.FREED -> month.freed
        GoalGrowth.AFTER_CLOSE -> month.closed
    }
    val cut = profile.goalCutOn(month.ym)
    if (profile.journalTargets.any { it.ym == month.ym }) {
        add("Отдельная сумма месяца" to month.budget)
    } else if (base != null && base.v > 0L && base.v + growth.v - cut.v == month.budget.v) {
        add("Базовый взнос" to base)
        if (growth.v > 0L) add(RELEASED_LABEL to growth)
        if (cut.v > 0L) add("Перенесено на жизнь" to -cut)
    }
    if (size != 1) add("Бюджет на цели" to month.budget)
    val left = month.budget - early - other
    if (left.v > 0L) add("Осталось в бюджете целей" to left)
    if (left.v < 0L) add("Сверх бюджета целей" to -left)
}

internal data class PrepaymentChange(val name: String, val delta: Kop, val reason: String?)

internal fun prepaymentChanges(before: List<JournalLoan>, after: List<JournalLoan>): List<PrepaymentChange> {
    val past = before.associateBy { it.id }
    val current = after.associateBy { it.id }
    return (past.keys + current.keys).mapNotNull { id ->
        val old = past[id]
        val next = current[id]
        val delta = (next?.early ?: Kop(0)) - (old?.early ?: Kop(0))
        if (delta.v == 0L) return@mapNotNull null
        val reason = when {
            old?.closed == true -> "Погашен в прошлом месяце"
            next?.closed == true -> "Погашение в выбранном месяце"
            else -> null
        }
        PrepaymentChange(next?.name ?: requireNotNull(old).name, delta, reason)
    }
}
