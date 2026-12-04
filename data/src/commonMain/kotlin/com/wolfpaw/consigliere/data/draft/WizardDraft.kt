package com.wolfpaw.consigliere.data.draft

import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.IncomeEstimate
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.WorkMode
import kotlinx.serialization.Serializable

/**
 * Черновик мастера: то, что человек ввёл, но ещё не открыл. Живёт в модуле данных, потому что это
 * отдельный файл со своей версией схемы, а не часть финансового профиля (требование 61).
 *
 * Значения хранятся текстом, как их набрали: возврат на шаг назад показывает ровно то же, а разбор
 * в копейки происходит в одном месте, в мастере, и только когда число нужно расчёту.
 *
 * У каждого поля есть значение по умолчанию. Поэтому черновик, записанный прошлой версией мастера,
 * читается без правок: недостающие поля получают «не задано», а не ошибку.
 */
@Serializable
data class WizardDraft(
    /** Точка отсчёта текстом; пусто значит «сегодня»: приложение ничего не придумывает, но и не спрашивает. */
    val startDate: String = "",
    /** Деньги на начало общей суммой. */
    val money: String = "",
    val accounts: List<DraftAccount> = emptyList(),
    val jobs: List<DraftJob> = emptyList(),
    val incomes: List<DraftIncome> = emptyList(),
    val withholdings: List<DraftWithholding> = emptyList(),
    val bills: List<DraftBill> = emptyList(),
    val loans: List<DraftLoan> = emptyList(),
    /**
     * Личный календарь мастера: отпуска, больничные, дни за свой счёт и работа в выходной.
     * Слова владельца 05.12 (`B-318`): «проставить свои отпуска, отгулы и прочее»; уточнение:
     * «Должен быть рабочий день в выходной с оплатой в двойном размере либо с выдачей отгула
     * и отгул за свой счет». Схема черновика 8.
     */
    val absences: List<DraftAbsence> = emptyList(),
    /**
     * Правки производственного календаря: региональный праздник, перенос, свой выходной.
     * Слова владельца 05.12 (`B-320`): «выходной нужен для региональных праздников и если человек
     * сам будет править производственный календарь». Схема черновика 9.
     */
    val calendarEdits: List<DraftCalendarEdit> = emptyList(),
    /**
     * Тема оформления из вопроса мастера (решение владельца 29.11, `B-142`). По умолчанию тёмная:
     * тот же выбор, что у профиля без поля темы, поэтому пропущенный вопрос не меняет вид приложения.
     * Схема черновика 3.
     */
    val theme: ThemeKind = ThemeKind.DARK,
)

/**
 * Счёт в черновике. Вид задаёт, какие поля нужны: у кредитной карты есть лимит, долг и полные условия льготы,
 * у остальных только остаток. Накопления это галочка: она может стоять у любого вида.
 */
@Serializable
data class DraftAccount(
    val name: String = "",
    val kind: Account.Kind = Account.Kind.ACCOUNT,
    val savings: Boolean = false,
    val balance: String = "",
    val limit: String = "",
    val debt: String = "",
    /**
     * Ставка процентов на остаток, годовых (решение владельца 01.12, `B-92`). Спрашивается
     * у дебетовых и накопительных счетов; у кредитной карты вместо неё [rate]. Схема черновика 5.
     */
    val interest: String = "",
    /** Ставка после льготы, процентов годовых. */
    val rate: String = "",
    /** Льгота в месяцах; ноль значит «льготы нет». */
    val grace: String = "",
    /** Минимальный платёж: доля от долга в процентах. */
    val minPct: String = "",
    /** Минимальный платёж: твёрдая сумма в рублях. */
    val minFixed: String = "",
    /** День выписки по карте. */
    val statementDay: String = "",
    /** День минимального платежа по карте. */
    val minDay: String = "",
)

/** Как часто платят премию. Слова владельца 04.12: месячная, квартальная и годовая. */
@Serializable
enum class DraftBonusPeriod { MONTHLY, QUARTERLY, YEARLY }

/** Работа в черновике: оклад, дни аванса и зарплаты, коэффициенты в процентах, режим и премия. */
@Serializable
data class DraftJob(
    val name: String = "",
    val salary: String = "",
    /**
     * С какого дня платится оклад. Пусто значит «с точки отсчёта мастера»: прежнее поведение.
     * Поле нужно, чтобы программа не начисляла зарплату за месяцы до начала работы (слова владельца 04.12).
     */
    val startFrom: String = "",
    val advanceDay: String = "",
    val salaryDay: String = "",
    val district: String = "",
    val north: String = "",
    /** Режим работы: от него зависит норма дней месяца. */
    val mode: WorkMode = WorkMode.FIVE,
    /** Цикл смен или вахты: сколько дней работы и сколько дней отдыха подряд. */
    val cycleOn: String = "",
    val cycleOff: String = "",
    /** Премия в процентах от оклада. */
    val bonus: String = "",
    /** Как часто платится премия: каждый месяц, раз в квартал или раз в год. */
    val bonusPeriod: DraftBonusPeriod = DraftBonusPeriod.MONTHLY,
    /** Месяц годовой премии, 1..12. Для месячной и квартальной не читается. */
    val bonusMonth: String = "12",
    /** Премия гарантирована договором; снятая отметка значит «в осторожный план не идёт». */
    val bonusGuaranteed: Boolean = true,
)

/**
 * Подработка или другой доход: то, что приходит в свой день месяца и не является работой.
 * Сумма вводится до налога, ставка налога пишется в процентах, потому что человек видит её в приложении банка.
 *
 * Сумма бывает разной: тогда у неё две границы и выбранная оценка, как в листе «Данных» (`B-99`).
 * Верхняя граница читается только при [range]: текст в поле сохраняется и при выключенном диапазоне,
 * поэтому переключение туда-обратно не теряет ввод.
 */
@Serializable
data class DraftIncome(
    val name: String = "",
    val kind: IncomeKind = IncomeKind.SELF_EMPLOYED,
    /** Нижняя граница до налога, а без диапазона единственная сумма. */
    val amount: String = "",
    /** Сумма бывает разной: в план идёт выбранная оценка диапазона. */
    val range: Boolean = false,
    /** Верхняя граница до налога; без неё диапазон считается одной суммой. */
    val amountTo: String = "",
    /** Что берётся в план из диапазона: по умолчанию минимум, осторожный план (спецификация 2.14). */
    val estimate: IncomeEstimate = IncomeEstimate.MIN,
    /** Своя сумма до налога для оценки «Своя»; пусто значит нижняя граница. */
    val ownAmount: String = "",
    val day: String = "27",
    /** Ставка налога в процентах: НПД 4 процента по умолчанию. */
    val tax: String = "4",
    /** Номер счёта в черновике; -1 значит «не выбран». */
    val accountAt: Int = -1,
)

/**
 * Удержание в черновике: алименты, исполнительный лист, взнос, заём, добровольное.
 * Доля и твёрдая сумма могут быть вместе, но хотя бы одна из них должна быть задана.
 */
@Serializable
data class DraftWithholding(
    val name: String = "",
    val kind: WithholdKind = WithholdKind.ALIMONY,
    /** Доля выплаты в процентах. */
    val share: String = "",
    /** Твёрдая сумма раз в месяц. */
    val amount: String = "",
    /** С какого дня действует; пусто значит с точки отсчёта. */
    val from: String = "",
    /** По какой день включительно; пусто значит бессрочно. */
    val until: String = "",
    /** Получатель: «на двоих детей», «профсоюз», имя взыскателя. */
    val payee: String = "",
)

/**
 * Вид дня в личном календаре мастера.
 *
 * Отгул отдельным видом не заводится: по ТК это либо работа в выходной с одинарной оплатой и днём
 * отдыха (ст. 153), либо день за свой счёт. Так же считает зарплата в профиле.
 */
@Serializable
enum class DraftDayKind {
    VACATION,
    SICK,
    UNPAID,
    WEEKEND_DOUBLE,
    WEEKEND_DAYOFF,

    /** Сверхурочные часы в рабочий день: оплата по статье 152 ТК (ответ владельца 05.12, `B-320`). */
    OVERTIME,
    ;

    /** Название вида на экране. */
    val title: String
        get() = when (this) {
            VACATION -> "Отпуск"
            SICK -> "Больничный"
            UNPAID -> "За свой счёт"
            WEEKEND_DOUBLE -> "Работа в выходной, вдвое"
            WEEKEND_DAYOFF -> "Работа в выходной, с отгулом"
            OVERTIME -> "Сверхурочные"
        }
}

/**
 * Отметка личного календаря в черновике. Даты текстом, как все даты мастера: человек вводит
 * «10.12.2026», а разбор один на весь мастер.
 *
 * [jobAt] это номер работы в черновике: отпуск принадлежит работе, а не профилю целиком.
 * У работы в выходной [from] это день работы, а [dayOff] день отгула (только для `WEEKEND_DAYOFF`).
 * У сверхурочных [from] это день, а [hours] число часов текстом: «2» или «2,5».
 */
@Serializable
data class DraftAbsence(
    val jobAt: Int = 0,
    val kind: DraftDayKind = DraftDayKind.VACATION,
    val from: String = "",
    val to: String = "",
    val dayOff: String = "",
    val hours: String = "",
)

/**
 * Правка производственного календаря в черновике: день рабочий или нерабочий.
 *
 * Это не личный отпуск: праздник региона или перенос выходного действует на всех работах и меняет
 * норму дней месяца. В профиль идёт той же записью `CalendarEdit`, что и правка из «Данных».
 */
@Serializable
data class DraftCalendarEdit(
    val date: String = "",
    val working: Boolean = false,
)

/** Обязательный платёж в черновике. */
@Serializable
data class DraftBill(
    val name: String = "",
    val amount: String = "",
    val day: String = "",
)

/** Как задан кредит: по платежу из банка или по сумме, дате выдачи, ставке и сроку. */
@Serializable
enum class DraftLoanMode { PAYMENT, TERM }

@Serializable
data class DraftLoan(
    val name: String = "",
    /** Режим: по платежу из банка или по сроку и сумме выдачи. */
    val mode: DraftLoanMode = DraftLoanMode.PAYMENT,
    /** Вид платежа: аннуитет или дифференцированный. */
    val kind: PaymentKind = PaymentKind.ANNUITY,
    /** Остаток на сегодня для режима «по платежу». */
    val balance: String = "",
    /** Сумма выдачи для режима «по сроку». */
    val amount: String = "",
    /** Дата выдачи для режима «по сроку». */
    val issuedOn: String = "",
    /** Срок в месяцах для режима «по сроку» и для дифференцированного платежа. */
    val termMonths: String = "",
    val rate: String = "",
    val payment: String = "",
    val day: String = "",
)
