package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.data.draft.DraftJobKind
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

/**
 * Подпись вида пенсии на чипе. «По потере кормильца» в половину строки не влезает и обрезается
 * до «По потере кормил...». Полное имя уходит диктору.
 */
internal fun pensionChipTitle(kind: com.wolfpaw.consigliere.core.model.PensionKind): String = when (kind) {
    com.wolfpaw.consigliere.core.model.PensionKind.SURVIVOR -> "По кормильцу"
    else -> kind.label
}

/** Значок вида пенсии: макет 4.16 знает пять видов. */
internal fun pensionIcon(kind: com.wolfpaw.consigliere.core.model.PensionKind): KitIcon = when (kind) {
    com.wolfpaw.consigliere.core.model.PensionKind.OLD_AGE -> KitIcon.CAL
    com.wolfpaw.consigliere.core.model.PensionKind.DISABILITY -> KitIcon.PERSON
    com.wolfpaw.consigliere.core.model.PensionKind.SURVIVOR -> KitIcon.PERSON
    com.wolfpaw.consigliere.core.model.PensionKind.SOCIAL -> KitIcon.CHECK
    com.wolfpaw.consigliere.core.model.PensionKind.OTHER -> KitIcon.DOT
}

/** Значок вида подработки. */
internal fun incomeIcon(kind: IncomeKind): KitIcon = when (kind) {
    IncomeKind.SELF_EMPLOYED -> KitIcon.BOLT
    IncomeKind.CONTRACT -> KitIcon.BARS
    IncomeKind.PIECEWORK -> KitIcon.CHECK
    IncomeKind.IP -> KitIcon.BANK
    IncomeKind.ROYALTY -> KitIcon.INFO
    IncomeKind.RENT -> KitIcon.WALLET
    IncomeKind.ALLOWANCE -> KitIcon.PERSON
    IncomeKind.OTHER -> KitIcon.DOT
}

/** Подпись вида подработки: чем один вид отличается от другого. */
internal fun incomeHint(kind: IncomeKind): String = when (kind) {
    IncomeKind.SELF_EMPLOYED -> "заказы и подработка"
    IncomeKind.CONTRACT -> "оплата по актам"
    IncomeKind.PIECEWORK -> "за результат"
    IncomeKind.IP -> "свой налог"
    IncomeKind.ROYALTY -> "гонорар"
    IncomeKind.RENT -> "квартира или дом"
    IncomeKind.ALLOWANCE -> "пособие, пенсия"
    IncomeKind.OTHER -> "что-то ещё"
}

/**
 * Подпись типа на чипе. Полное имя длиннее половины строки: «Трудовой договор» обрезался
 * до «Трудовой дого...». На чипе стоит короткое слово, полное имя уходит диктору.
 */
internal fun kindChipTitle(kind: DraftJobKind): String = when (kind) {
    DraftJobKind.EMPLOYMENT -> "Оклад"
    else -> kind.label
}

/** Значок типа работы или дохода. Одиннадцати новых картинок нет: формы берутся из готового набора. */
internal fun kindIcon(kind: DraftJobKind): KitIcon = when (kind) {
    DraftJobKind.EMPLOYMENT -> KitIcon.WALLET
    DraftJobKind.HOURLY -> KitIcon.CLOCK
    DraftJobKind.PIECEWORK -> KitIcon.BOLT
    DraftJobKind.CIVIL -> KitIcon.BARS
    // Мишень, а не галочка: галочка рядом с выбранным типом читалась как отметка выбора (`B-531`).
    DraftJobKind.SELF_EMPLOYED -> KitIcon.TARGET
    DraftJobKind.IP -> KitIcon.BANK
    DraftJobKind.ROYALTY -> KitIcon.INFO
    DraftJobKind.RENT -> KitIcon.CARD
    DraftJobKind.ALLOWANCE -> KitIcon.PERSON
    DraftJobKind.PENSION -> KitIcon.CAL
}

/**
 * Подпись типа: в каком виде он попадёт в профиль.
 *
 * У трудового договора и почасовой дальше идут оклад или ставка в час и дни выплат. У остальных
 * сумма с днём и свой налог. Пенсия не облагается налогом и живёт отдельной сущностью.
 */
internal fun kindHint(kind: DraftJobKind): String = when (kind) {
    DraftJobKind.EMPLOYMENT -> "оклад и дни выплат"
    DraftJobKind.HOURLY -> "ставка в час"
    DraftJobKind.PIECEWORK -> "за результат"
    DraftJobKind.CIVIL -> "оплата по актам"
    DraftJobKind.SELF_EMPLOYED -> "НПД"
    DraftJobKind.IP -> "свой налог"
    DraftJobKind.ROYALTY -> "гонорар"
    DraftJobKind.RENT -> "квартира или дом"
    DraftJobKind.ALLOWANCE -> "от государства"
    DraftJobKind.PENSION -> "каждый месяц"
}

/**
 * Подсказка к ставке налога по виду дохода (`B-530`, ответ владельца 13.12, вариант В).
 *
 * Числа здесь не решают денег: ставку вписывает человек, а подсказка называет то, что бывает обычно.
 * Аренда, ГПХ и авторские идут с НДФЛ 13 процентов, ИП на упрощёнке с 6, самозанятость и сдельная
 * по НПД с 4, пособие чаще не облагается. Вычет расходов по авторским назван словами: приложение
 * не считает его за человека.
 */
internal fun taxHint(kind: DraftJobKind): String = when (kind) {
    DraftJobKind.SELF_EMPLOYED -> "Самозанятые платят НПД: 4 процента."
    DraftJobKind.PIECEWORK -> "Сдельная чаще всего на НПД: 4 процента."
    DraftJobKind.IP -> "У ИП свой режим: на упрощёнке обычно 6 процентов."
    DraftJobKind.RENT -> "С аренды платят НДФЛ: 13 процентов."
    DraftJobKind.CIVIL -> "С договора ГПХ обычно НДФЛ 13 процентов, если налог удерживает заказчик."
    DraftJobKind.ROYALTY -> "С авторских обычно НДФЛ 13 процентов, с вычетом расходов налог меньше."
    DraftJobKind.ALLOWANCE -> "Пособие чаще не облагается налогом: ставка 0."
    // Работа и пенсия налог этим шагом не спрашивают: у оклада налог считает расчётный листок.
    DraftJobKind.EMPLOYMENT -> "У оклада налог считается в расчётном листке."
    DraftJobKind.HOURLY -> "У почасовой налог считается в расчётном листке."
    DraftJobKind.PENSION -> "Пенсия налогом не облагается."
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
 * Подсказка в поле «Получатель». Одна на все виды удержания (слова владельца 05.12, `B-319`):
 * «Во всех видах удержаний в поле получатель стоит по умолчанию На двоих детей (я уже говорил
 * убрать этот бред)». Подсказка называет, что писать, и не придумывает за человека получателя.
 */
internal fun withholdPayeeHint(kind: WithholdKind): String = "кому перечислять"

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
