package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.IncomeEstimate
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.icon

/**
 * Значок и подпись карточки выбора.
 *
 * Ревью 28.11 (`B-69`): в карточках выбора не было ни одного значка и ни одной подписи, поэтому выбор
 * вида работы, дохода и удержания читался как список голых слов. Значки берутся из готового набора
 * [KitIcon], новых картинок не заводим: набор на 23 формы.
 *
 * Подпись короткая, до 24 знаков: карточка стоит в половине строки, при шрифте 2,0 третья строка
 * подписи уже не влезает. Ни один текст здесь не решает денег: это только слова выбора.
 */

/** Значок вида подработки. */
internal fun incomeIcon(kind: IncomeKind): KitIcon = when (kind) {
    IncomeKind.SELF_EMPLOYED -> KitIcon.BOLT
    IncomeKind.CONTRACT -> KitIcon.BARS
    IncomeKind.RENT -> KitIcon.WALLET
    IncomeKind.ALLOWANCE -> KitIcon.PERSON
    IncomeKind.OTHER -> KitIcon.DOT
}

/** Подпись вида подработки: чем один вид отличается от другого. */
internal fun incomeHint(kind: IncomeKind): String = when (kind) {
    IncomeKind.SELF_EMPLOYED -> "заказы, налог 4 или 6 %"
    IncomeKind.CONTRACT -> "оплата по актам"
    IncomeKind.RENT -> "квартира или дом"
    IncomeKind.ALLOWANCE -> "пособие, пенсия"
    IncomeKind.OTHER -> "что-то ещё"
}

/** Значок оценки диапазона: от осторожного минимума до своего числа. */
internal fun estimateIcon(estimate: IncomeEstimate): KitIcon = when (estimate) {
    IncomeEstimate.MIN -> KitIcon.DOT
    IncomeEstimate.AVG -> KitIcon.BARS
    IncomeEstimate.MAX -> KitIcon.UP
    IncomeEstimate.OWN -> KitIcon.PERSON
}

/**
 * Подпись оценки без повтора её названия: на чипе уже стоит «Минимум» или «Средняя», и второе
 * такое же слово в подписи ничего не добавляло бы. Здесь объяснено, чем вариант отличается.
 */
internal fun estimateHint(estimate: IncomeEstimate): String = when (estimate) {
    IncomeEstimate.MIN -> "осторожный план"
    IncomeEstimate.AVG -> "середина"
    IncomeEstimate.MAX -> "если придёт всё"
    IncomeEstimate.OWN -> "любое число"
}

/** Значок режима работы: от режима зависит норма дней месяца. */
internal fun workIcon(mode: WorkMode): KitIcon = when (mode) {
    WorkMode.FIVE -> KitIcon.CAL
    WorkMode.SIX -> KitIcon.BARS
    WorkMode.SHIFT -> KitIcon.CLOCK
    WorkMode.WATCH -> KitIcon.TARGET
}

/** Подпись режима работы словами договора. */
internal fun workHint(mode: WorkMode): String = when (mode) {
    WorkMode.FIVE -> "пн–пт"
    WorkMode.SIX -> "пн–сб"
    WorkMode.SHIFT -> "2/2, сутки через трое"
    WorkMode.WATCH -> "15/15, с дорогой"
}

/** Значок вида удержания из зарплаты. */
internal fun withholdIcon(kind: WithholdKind): KitIcon = when (kind) {
    WithholdKind.ALIMONY -> KitIcon.PERSON
    WithholdKind.WRIT -> KitIcon.WARN
    WithholdKind.UNION -> KitIcon.CHECK
    WithholdKind.LOAN -> KitIcon.CASH
    WithholdKind.VOLUNTARY -> KitIcon.PLUS
}

/** Подпись вида удержания. */
internal fun withholdHint(kind: WithholdKind): String = when (kind) {
    WithholdKind.ALIMONY -> "на детей"
    WithholdKind.WRIT -> "по решению суда"
    WithholdKind.UNION -> "профсоюз"
    WithholdKind.LOAN -> "заём, ущерб"
    WithholdKind.VOLUNTARY -> "по желанию"
}

/**
 * Подсказка в поле «Получатель» для выбранного вида удержания. Раньше там всегда стояло
 * «на двоих детей», даже у профсоюза и банка (слова владельца 04.12).
 */
internal fun withholdPayeeHint(kind: WithholdKind): String = when (kind) {
    WithholdKind.ALIMONY -> "на двоих детей"
    WithholdKind.WRIT -> "банк или взыскатель"
    WithholdKind.UNION -> "профсоюз"
    WithholdKind.LOAN -> "банк или человек"
    WithholdKind.VOLUNTARY -> "кому перечислять"
}

/**
 * Значок вида счёта уже живёт в ките вместе с названием: у дебетовой и кредитной карты он один,
 * другого карточного значка в наборе нет, различает их подпись.
 */
internal fun accountIcon(kind: Account.Kind): KitIcon = kind.icon

/**
 * Варианты темы в вопросе мастера (решение владельца 29.11, `B-142`).
 *
 * Тёмная первая: она же и стоит по умолчанию у профиля без поля, поэтому человек видит выбранным
 * то, с чем откроется приложение. Слова те же, что в настройках: их даёт `themeTitle`.
 */
internal fun wizardThemeChoices(): List<ThemeKind> =
    listOf(ThemeKind.DARK, ThemeKind.LIGHT, ThemeKind.SYSTEM)
