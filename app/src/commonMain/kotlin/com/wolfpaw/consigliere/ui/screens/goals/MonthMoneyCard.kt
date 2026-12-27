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
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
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
 * Автоподставленный ноль на целях нельзя закрепить не глядя: пока человек не изменил поле, нажатие
 * объясняет, а не пишет `goalsBudget = 0` и не отменяет будущий план. Явный ввод 0 после правки допустим.
 */
internal fun autoZeroRefusal(startsLater: Boolean, edited: Boolean): String? =
    if (startsLater && !edited) {
        "Сумма на цели в этом месяце ещё не действует: поле показывает 0 по расчёту. " +
            "Чтобы закрепить 0 и отменить будущий план, впишите 0 сами."
    } else null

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

/**
 * Карточка «Деньги месяца»: доходы, обязательные, свободно и два поля из этих свободных денег.
 *
 * Числа приходят из одного чистого снимка: `financeMonthMoney` собирает доходы, обязательные
 * и свободные деньги месяца по календарю, жизнь месяца берёт из `row.cap`, а сумму на цели из
 * дороги целей. Экран ничего не пересчитывает, он складывает готовые числа в подписи.
 * Закреплённое поле пишет в профиль, второе это остаток и потому не поле ввода.
 */
@Composable
internal fun MonthMoneyCard(
    state: AppState,
    nowYm: YearMonth,
    /** Месяц выбирает экран: тот же месяц называют карточки ниже (`B-484`). */
    selected: YearMonth,
    onMonth: (YearMonth) -> Unit,
    onStrategy: () -> Unit,
    onRemainder: () -> Unit,
) {
    val snapshot = (state.financePlanReady ?: state.financeSnapshot)?.takeIf { !it.blocked } ?: return
    val profile = state.profile ?: return
    val months = snapshot.months
    if (months.isEmpty()) return

    val month = months.firstOrNull { it.ym == selected }
        ?: months.firstOrNull { it.ym == nowYm }
        ?: return
    val money = financeMonthMoney(snapshot, month.ym) ?: return
    val plan = months.map { it.ym }
    var side by remember(profile.fixedSideNow) { mutableStateOf(pinnedSideOf(profile)) }
    val planned = plannedForPin(money)
    val pinned = pinnedValueOf(profile, side, month.ym, money.level, planned)
    // Месяц раньше начала стратегии: сумма на цели ещё не действует, показываем это словами.
    val startsLater = if (side == PinnedSide.GOALS) goalStartLater(profile, month.ym) else null
    var typed by remember(side, month.ym, pinned.v) { mutableStateOf(rubText(pinned)) }
    // Признак, что человек сам изменил поле: автоподставленный ноль нельзя закрепить не глядя.
    var edited by remember(side, month.ym, pinned.v) { mutableStateOf(false) }
    // Подпись о закреплении и отказ живут до смены месяца или стороны: иначе после смены месяца
    // висело бы «Закреплено: цели 0 ₽» с числом уже другого месяца.
    var problem by remember(side, month.ym) { mutableStateOf<String?>(null) }
    var saved by remember(side, month.ym) { mutableStateOf(false) }
    val left = floatingLeft(money.free, pinned)
    val words = monthWords(month.ym)
    val first = plan.firstOrNull { it >= nowYm } ?: plan.first()
    val last = plan.last()

    var editing by remember(month.ym) { mutableStateOf(false) }
    KitCard(Modifier.testTag("goals-month-money")) {


        // Месяц выбирается шагами: текст «03.2027» человек разбирал с ошибками (слова владельца 09.12).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitIconButton(
                KitIcon.LEFT,
                "Прошлый месяц",
                Modifier.testTag("goals-month-prev"),
                enabled = month.ym > first,
            ) { onMonth(stepMonth(plan, nowYm, month.ym, -1)) }
            KitText(
                words,
                Modifier.weight(1f).testTag("goals-month-title"),
                size = KitType.Title,
                align = TextAlign.Center,
            )
            KitIconButton(
                KitIcon.RIGHT,
                "Следующий месяц",
                Modifier.testTag("goals-month-next"),
                enabled = month.ym < last,
            ) { onMonth(stepMonth(plan, nowYm, month.ym, 1)) }
        }

        val row = month.row
        val goals = row.flows.early + row.flows.goals
        com.wolfpaw.consigliere.ui.kit.OverviewPanel(
            "На цели и досрочные платежи", rubText(goals) + " ₽",
            "На жизнь в этом месяце  " + rubText(row.cap) + " ₽")
        if (row.flows.early.v > 0) KitRow("Досрочно", value = rubText(row.flows.early) + " ₽")
        if (row.flows.goals.v > 0) KitRow("Другие цели", value = rubText(row.flows.goals) + " ₽")
        KitRow("Изменить распределение", expanded = editing, onClick = { editing = !editing })
        if (editing) {
        KitRow("Доходы", Modifier.testTag("goals-month-income"), value = rubText(money.income) + "\u00A0₽")
        KitRow("Обязательные", Modifier.testTag("goals-month-must"), value = rubText(money.mustPay) + "\u00A0₽")
        KitRow("После обязательных платежей", Modifier.testTag("goals-month-free"), value = rubText(money.free) + "\u00A0₽")
        KitLabel("Это разница доходов и обязательных платежей за месяц. Бюджет учитывает также остаток и будущие платежи.")

        KitLabel("Выберите, какую сумму задать вручную. Вторую рассчитает приложение.", color = Kit.Text)
        KitChipFlow(Modifier.testTag("goals-pin-side")) {
            PinnedSide.entries.forEach { entry ->
                KitChip(
                    entry.title,
                    selected = side == entry,
                    tag = "goals-pin-" + entry.name.lowercase(),
                ) { side = entry; problem = null; saved = false }
            }
        }
        if (startsLater != null) {
            KitLabel(
                "Сумма на цели действует с " + monthFrom(startsLater) + ": в " + monthIn(month.ym) +
                    " на цели 0\u00A0₽.",
                Modifier.fillMaxWidth().testTag("goals-pin-later"),
                color = Kit.Text,
            )
        }
        KitField(
            "Закреплено: " + side.title.lowercase(),
            typed,
            { text -> typed = text; edited = true; problem = null; saved = false },
            unit = "₽",
            numeric = true,
            tag = "goals-pin-field",
        )
        KitLabel(
            "Число действует с выбранного месяца, пока вы его не измените. Остаток пересчитывается " +
                "для каждого месяца. Пусто значит по расчёту, 0 значит на цели ничего не отдавать.",
        )
        KitRow(
            leftRowTitle(side),
            Modifier.testTag("goals-month-left"),
            value = rubText(left) + "\u00A0₽",
        )
        KitLabel(
            "остаток на " + words + ", меняется по месяцам",
            Modifier.testTag("goals-month-left-words"),
        )

        problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("goals-pin-problem"), color = Kit.Danger) }
        if (saved && problem == null) {
            KitLabel(
                pinnedSavedWords(side, pinned, clearedGoals = profile.goalsBudget == null),
                color = Kit.Accent,
            )
        }
        KitButton(
            "Закрепить сумму",
            Modifier.fillMaxWidth().testTag("goals-pin-save"),
            fullWidth = true,
        ) {
            val field = parseGoalBudgetField(typed)
            val refuse = when {
                field is GoalBudgetField.Bad -> "Сумма не разобрана: пишите 30 000 или 30000,50."
                field is GoalBudgetField.Empty && side != PinnedSide.GOALS ->
                    "Сумма не разобрана: пишите 30 000 или 30000,50."
                field is GoalBudgetField.Set ->
                    autoZeroRefusal(startsLater != null, edited) ?: pinRefusal(field.amount, money.free)
                else -> null
            }
            if (refuse != null) {
                problem = refuse
                saved = false
                return@KitButton
            }
            val amount = (field as? GoalBudgetField.Set)?.amount
            state.edit { p -> pinnedProfile(p, side, month.ym, amount) }
            problem = null
            saved = true
        }

        KitButton(
            "Настроить стратегию",
            Modifier.fillMaxWidth().testTag("goals-strategy-open"),
            secondary = true,
            fullWidth = true,
        ) { onStrategy() }
        KitRow("Куда направить остаток", onClick = onRemainder)
        }
    }
}
