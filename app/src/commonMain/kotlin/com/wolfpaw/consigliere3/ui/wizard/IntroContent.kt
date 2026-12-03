package com.wolfpaw.consigliere3.ui.wizard

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.ui.kit.KitIcon
import com.wolfpaw.consigliere3.ui.kit.fontStepOf
import com.wolfpaw.consigliere3.ui.kit.rubRoundText

/**
 * Содержание знакомства 1.01-1.05 отдельно от вида: подписи, рисунки и действия.
 *
 * Так правила держатся числами, а не глазами: `IntroContentTest` проверяет, что подпись кнопки
 * не длиннее двух слов (решение владельца 28.11, `B-85`), что на каждой странице с цифрами стоит
 * слово «Учебный пример» и что листок зарплаты складывается в напечатанное «Придёт».
 *
 * Знакомство денег не считает: все числа здесь это выдуманный пример, а не профиль человека.
 * Ни `Engine`, ни `Profile` этот файл не знает, и это тоже проверяется тестом.
 */

/**
 * Страниц знакомства шесть: 1.01 и пять объяснений 1.02-1.06. Точки внизу считаются от этого числа.
 * Шестая страница это «Минимум ручного ввода» (решение владельца 28.11, `B-88`).
 */
internal const val INTRO_PAGES = 6

/**
 * Подпись примера. Стоит на каждой странице, где есть цифры: человек не должен принять
 * выдуманные числа за свои деньги.
 */
internal const val INTRO_EXAMPLE = "Учебный пример."

/** Цвет плитки и строки рисунка. Цвет выбирает кит, экран только называет смысл. */
internal enum class IntroTint { PLAIN, GREEN, ACCENT, WARN, VIOLET }

/** Чип первой страницы: что попадает в один план. Четыре чипа стоят одной строкой. */
internal data class IntroChip(val title: String, val icon: KitIcon, val tint: IntroTint)

/** Четыре чипа страницы 1.01, как в макете `s1-p01`. */
internal val introChips: List<IntroChip> = listOf(
    IntroChip("На жизнь", KitIcon.CASH, IntroTint.GREEN),
    IntroChip("Кредиты", KitIcon.CARD, IntroTint.ACCENT),
    IntroChip("Цели", KitIcon.TARGET, IntroTint.WARN),
    IntroChip("Вложения", KitIcon.BARS, IntroTint.VIOLET),
)

/** Значение строки рисунка: деньги в копейках или слова (срок, дата). */
internal sealed interface IntroValue {
    /** Выдуманная сумма примера. Печатается китом, рубли целым числом. */
    data class Money(val kop: Kop) : IntroValue

    /** Слова вместо числа: «6 месяцев», «июнь 2027». */
    data class Words(val text: String) : IntroValue
}

/** Строка мини-карточки: подпись слева, значение справа. У строки дороги есть значок. */
internal data class IntroLine(
    val label: String,
    val value: IntroValue,
    val icon: KitIcon? = null,
    val tint: IntroTint = IntroTint.PLAIN,
    /** Крупная строка: итог листка, экономия, срок. */
    val strong: Boolean = false,
    /** Печатать знак рубля после числа: так видно, что это деньги. */
    val rub: Boolean = false,
    /** Черта над строкой: отделяет итог от слагаемых. */
    val rule: Boolean = false,
)

/** Что нарисовано на странице объяснения. */
internal enum class IntroArtKind {
    /** Листок зарплаты: строки расчёта и итог. */
    SHEET,

    /** Столбики дохода по месяцам и линия «на жизнь ровно». */
    BARS,

    /** Две полосы «без досрочки» и «с досрочкой» с числами под ними. */
    PREPAY,

    /** Дорога целей: что и когда. */
    ROAD,

    /**
     * Три утверждения со значком, без чисел: так нарисована страница «Минимум ручного ввода»
     * по макету `1.06` (`B-88`).
     */
    POINTS,
}

/** Утверждение страницы «Минимум ручного ввода»: слова и значок. Сумм здесь нет нарочно. */
internal data class IntroPoint(val text: String, val icon: KitIcon, val tint: IntroTint)

/** Рисунок страницы. Числа и слова лежат здесь, вид собирается в `IntroScreen`. */
internal data class IntroArt(
    val kind: IntroArtKind,
    val head: String = "",
    val badge: String? = null,
    val lines: List<IntroLine> = emptyList(),
    val bars: List<Float> = emptyList(),
    val barNames: List<String> = emptyList(),
    val barLabel: String? = null,
    val barLabelIndex: Int = 0,
    val note: String? = null,
    /** Оговорка предупреждающим цветом: так выделена разница с обычной зарплатой. */
    val noteWarn: Boolean = false,
    /** Подпись «Учебный пример» под рисунком. Выключать её нельзя там, где есть числа: они не деньги профиля. */
    val showExample: Boolean = true,
    /** Утверждения со значком: рисунок страницы «Минимум ручного ввода». */
    val points: List<IntroPoint> = emptyList(),
)

/** Листок зарплаты страницы 1.02: 37 500 + 23 700 − 7 956 − 26 622 = 26 622. */
private val introSalaryArt = IntroArt(
    kind = IntroArtKind.SHEET,
    head = "Зарплата за ноябрь · 10 декабря",
    badge = "до рубля",
    lines = listOf(
        IntroLine("Оклад: 15 из 20 дней", IntroValue.Money(Kop(3_750_000))),
        IntroLine("Премия, районный, северная", IntroValue.Money(Kop(2_370_000))),
        IntroLine("НДФЛ по двум базам", IntroValue.Money(Kop(-795_600))),
        IntroLine("Аванс уже выплачен", IntroValue.Money(Kop(-2_662_200))),
        IntroLine(
            "Придёт",
            IntroValue.Money(Kop(2_662_200)),
            tint = IntroTint.GREEN,
            strong = true,
            rub = true,
            rule = true,
        ),
    ),
    note = "Обычно " + rubRoundText(Kop(4_141_200)) + "\u00A0₽. Сейчас меньше: отпуск оплачен 20 ноября.",
    noteWarn = true,
)

/** График ровных месяцев страницы 1.03: двенадцать столбиков, узкий январь подписан. */
private val introEvenArt = IntroArt(
    kind = IntroArtKind.BARS,
    head = "Доход по месяцам",
    badge = "На жизнь ровно",
    bars = listOf(0.87f, 1f, 0.37f, 0.9f, 0.72f, 0.8f, 0.75f, 0.82f, 0.77f, 0.85f, 0.8f, 0.87f),
    barLabel = "январь",
    barLabelIndex = 2,
    note = "Январь узкий: доход ниже, а сумма на жизнь та же.",
)

/** Кредиты страницы 1.04: полосы и числа экономии. */
private val introPrepayArt = IntroArt(
    kind = IntroArtKind.PREPAY,
    lines = listOf(
        IntroLine("Раньше на", IntroValue.Words("6 месяцев"), strong = true),
        IntroLine(
            "Экономия процентов",
            IntroValue.Money(Kop(2_240_000)),
            tint = IntroTint.GREEN,
            strong = true,
            rub = true,
        ),
    ),
    bars = listOf(1f, 0.78f),
    barNames = listOf("Без досрочки", "С досрочкой"),
)

/** Дорога целей страницы 1.05: сроки выдуманы, оговорка внизу. */private val introRoadArt = IntroArt(
    kind = IntroArtKind.ROAD,
    lines = listOf(
        IntroLine(
            "Отпуск · " + rubRoundText(Kop(9_400_000)) + "\u00A0₽",
            IntroValue.Words("июнь 2027"),
            KitIcon.TARGET,
            IntroTint.WARN,
        ),
        IntroLine("Кредиты закрыты", IntroValue.Words("октябрь 2027"), KitIcon.BOLT, IntroTint.ACCENT),
        IntroLine("Подушка на 3 месяца", IntroValue.Words("май 2028"), KitIcon.CASH, IntroTint.VIOLET),
        IntroLine("Вложения", IntroValue.Words("по сценариям"), KitIcon.BARS, IntroTint.GREEN),
    ),
    note = "Даты зависят от вашего плана.",
)

/**
 * Страница 1.06 «Минимум ручного ввода»: три утверждения со значком, ни одной суммы.
 * Значок берётся из кита: стрелка покупки в ките не нарисована, карта называет то же самое.
 */
private val introManualArt = IntroArt(
    kind = IntroArtKind.POINTS,
    points = listOf(
        IntroPoint(
            "Зарплата рассчитывается по условиям работы, календарю и удержаниям",
            KitIcon.CASH,
            IntroTint.GREEN,
        ),
        IntroPoint(
            "Покупки записывайте, только если хотите видеть подробности",
            KitIcon.CARD,
            IntroTint.PLAIN,
        ),
        IntroPoint(
            "Сверяйте остатки на счетах. Приложение посчитает расходы на жизнь",
            KitIcon.CHECK,
            IntroTint.ACCENT,
        ),
    ),
    // Чисел на странице нет: подписывать «Учебный пример» нечего.
    showExample = false,
)

/** Рисунок страницы. У первой страницы рисунка нет: там знак приложения и четыре чипа. */
internal fun introArt(page: Int): IntroArt? = when (page) {
    1 -> introSalaryArt
    2 -> introEvenArt
    3 -> introPrepayArt
    4 -> introRoadArt
    5 -> introManualArt
    else -> null
}

/** Как печатается значение строки. Деньги целыми рублями, знак ₽ только там, где он нужен. */
internal fun introLineText(line: IntroLine): String = when (val value = line.value) {
    is IntroValue.Money -> rubRoundText(value.kop) + if (line.rub) "\u00A0₽" else ""
    is IntroValue.Words -> value.text
}

/** Куда ведёт кнопка: вид решает, что звать. */
internal enum class IntroGo { NEXT, HELP, DEMO, OWN, CONTINUE }

/**
 * Кнопка знакомства. [label] не длиннее двух слов, [talk] это полная формулировка для озвучивания:
 * глаз читает короткую подпись, диктор читает действие целиком (решение владельца 28.11, `B-85`).
 */
internal data class IntroAction(val label: String, val icon: KitIcon?, val talk: String, val go: IntroGo)

/** Низ страницы: полная формулировка над кнопкой, главная кнопка и не больше двух вторичных. */
internal data class IntroActions(val lead: String, val primary: IntroAction, val secondary: List<IntroAction>)

private fun demoAction() = IntroAction(
    "Учебный пример",
    KitIcon.LIGHT,
    "Учебный пример: открыть выдуманные данные и посмотреть приложение",
    IntroGo.DEMO,
)

private fun ownAction() = IntroAction(
    "К своим",
    KitIcon.PERSON,
    "К своим: перейти к вводу своих данных",
    IntroGo.OWN,
)

private fun continueAction() = IntroAction(
    "Продолжить",
    null,
    "Продолжить: вернуться к незаконченному шагу мастера",
    IntroGo.CONTINUE,
)

/**
 * Подпись под точками стартовой страницы: называет столько страниц, сколько точек (`B-90`).
 * Было «Четыре страницы» при пяти точках: человек считал точки и читал другое число.
 */
internal val introStartLead: String =
    "Шесть страниц: план, зарплата, ровные месяцы, кредиты, цели, минимум ввода."

/**
 * Кнопки страницы. [hasDraft] значит, что мастер уже начинали: тогда главная кнопка это
 * «Продолжить», и она возвращает на тот же шаг с теми же значениями.
 *
 * Вторичных не больше двух: третья кнопка в строке не влезает даже на шрифте 1,0.
 */
internal fun introActions(page: Int, hasDraft: Boolean): IntroActions = when {
    page <= 0 && hasDraft -> IntroActions(
        lead = "Мастер не закончен: «Продолжить» вернёт на тот же шаг.",
        primary = continueAction(),
        secondary = listOf(
            IntroAction(
                "Как работает",
                KitIcon.INFO,
                "Как работает: пять страниц объяснения",
                IntroGo.HELP,
            ),
            demoAction(),
        ),
    )
    page <= 0 -> IntroActions(
        lead = introStartLead,
        primary = IntroAction("Как работает", null, "Как работает: пять страниц объяснения", IntroGo.HELP),
        secondary = listOf(demoAction(), ownAction()),
    )
    page >= INTRO_PAGES - 1 -> IntroActions(
        lead = "Дальше мастер: доходы, платежи, долги, счета.",
        primary = if (hasDraft) {
            continueAction()
        } else {
            IntroAction("Начать", null, "Начать: перейти к вводу своих данных", IntroGo.OWN)
        },
        secondary = listOf(demoAction()),
    )
    else -> IntroActions(
        lead = "Дальше " + introPageSubject(page) + ". «Пропустить» закроет объяснение.",
        primary = IntroAction("Дальше", null, "Дальше: следующая страница объяснения", IntroGo.NEXT),
        secondary = listOf(
            demoAction(),
            IntroAction(
                "Пропустить",
                KitIcon.RIGHT,
                "Пропустить: закрыть объяснение и перейти к своим данным",
                IntroGo.OWN,
            ),
        ),
    )
}

/** О чём следующая страница: нужно для строки над кнопкой. */
internal fun introPageSubject(page: Int): String = when (page) {
    1 -> "расчётный листок"
    2 -> "ровные месяцы"
    3 -> "досрочка по кредитам"
    4 -> "минимум ручного ввода"
    else -> "объяснение"
}

/** Подпись страницы: надстрочная строка, заголовок, текст и тихое пояснение под ним. */
internal class IntroCopy(val kicker: String, val title: String, val text: String, val note: String? = null)

/**
 * Тексты страниц: 1.01 и пять объяснений 1.02-1.06. Надстрочные строки и заголовки взяты из макета
 * слово в слово. Лежат здесь, а не в экране: слова это содержание, и их держит тест.
 */
internal val introCopyList: List<IntroCopy> = listOf(
    IntroCopy(
        kicker = "ЛИЧНЫЙ ФИНАНСОВЫЙ СОВЕТНИК",
        title = "Знайте, сколько можно потратить сегодня",
        text = "Консильери соберёт доходы, кредиты, платежи и цели в один план. Покажет, сколько можно " +
            "тратить, чтобы хватило на всё, что впереди. Без учёта каждой покупки.",
    ),
    IntroCopy(
        kicker = "ЗАРПЛАТА ДО РУБЛЯ",
        title = "Знает, сколько придёт и когда",
        text = "Аванс, зарплата, отпускные, премии, надбавки, НДФЛ и удержания. У каждой работы свой " +
            "расчёт. Условия задаются один раз, а расчётный листок помогает проверить результат.",
        note = "Оклад, надбавки, премии, отпускные и больничные считаются по условиям работы.",
    ),
    IntroCopy(
        kicker = "РОВНЫЕ МЕСЯЦЫ",
        title = "Доход меняется. Жизнь по плану",
        text = "Премия, отпуск, январские праздники меняют доход. Консильери заранее распределит деньги " +
            "между месяцами. Платежи учтены, а на жизнь каждый месяц понятная сумма.",
        note = "Ровные месяцы дают резерв на узкие. Один слабый январь план не ломает.",
    ),
    IntroCopy(
        kicker = "КРЕДИТЫ БЫСТРЕЕ И ДЕШЕВЛЕ",
        title = "Свободные деньги в нужный кредит",
        text = "Сравнит стратегии и покажет, какой кредит гасить первым, сколько вносить досрочно без " +
            "ущерба бюджету на жизнь и что выгоднее: досрочное погашение или рефинансирование.",
    ),
    IntroCopy(
        kicker = "ЦЕЛИ И ВЛОЖЕНИЯ",
        title = "От желания к понятному плану",
        text = "Отпуск, подушка, ремонт. Консильери рассчитает взносы и срок накопления. Для вложений " +
            "покажет несколько сценариев доходности и риски. Прогноз можно пересчитать при изменении условий.",
    ),
    IntroCopy(
        kicker = "МИНИМУМ РУЧНОГО ВВОДА",
        title = "Настройте план. Дальше сверяйте остатки",
        text = "Укажите условия доходов, обязательные платежи и деньги на счетах. Консильери рассчитает " +
            "план, а сверка остатков поможет следить за бюджетом. Покупки можно не записывать.",
    ),
)

/** Подпись страницы по её номеру. */
internal fun introPageCopy(page: Int): IntroCopy = introCopyList[page]

/** Порог ширины одной прокрутки: уже 380 dp раскладка макета не встаёт. */
internal const val INTRO_ONE_SCROLL_WIDTH = 380

/**
 * Порог высоты одной прокрутки: альбом 900 на 411 при шрифте 1,0 тоже не встаёт раскладкой макета,
 * и знак в ней срезается (`B-185`).
 */
internal const val INTRO_ONE_SCROLL_HEIGHT = 560

/**
 * Одна прокрутка вместо раскладки макета.
 *
 * Раскладка макета требует свободного места: знак, четыре чипа, текст и кнопки должны встать
 * одновременно. На узком экране, на низком экране и при крупном шрифте места нет, и тогда заголовок,
 * обещание, смысл и действия идут одной прокруткой друг за другом: так ни знак, ни подпись
 * не теряются. Ширина 380 dp, высота 560 dp и шрифт 1,25 это границы, за которыми знак без прокрутки
 * уже не встаёт целиком.
 */
internal fun introOneScroll(widthDp: Int, heightDp: Int, fontScale: Float): Boolean =
    widthDp < INTRO_ONE_SCROLL_WIDTH ||
        heightDp < INTRO_ONE_SCROLL_HEIGHT ||
        fontStepOf(fontScale).isBig

/** Знак на обычном экране, как в макете `s1-p01`. */
internal const val INTRO_MARK_FULL_DP = 176

/** Знак на низком экране: меньше, чтобы первый кадр достался заголовку и обещанию. */
internal const val INTRO_MARK_COMPACT_DP = 96

/** Куски входа, которые на низком экране идут одной прокруткой друг за другом. */
internal enum class IntroBlock {
    /** Надстрочная строка, заголовок, обещание и тихое пояснение. */
    COPY,

    /** Две строки смысла: четыре чипа «На жизнь», «Кредиты», «Цели», «Вложения». */
    MEANING,

    /** Компактный знак приложения. */
    MARK,

    /** Рисунок страницы объяснения: листок, столбики, досрочка, дорога или утверждения. */
    PICTURE,

    /** Точки страниц, полная формулировка, кнопки и строка приватности. */
    ACTIONS,
}

/**
 * Порядок блоков на низком экране (`B-185`).
 *
 * Сначала заголовок и обещание: их человек читает в первом кадре. Потом две строки смысла (чипы),
 * потом компактный знак, в конце действия. На страницах с рисунком вместо чипов и знака идёт рисунок,
 * и он тоже после текста.
 */
internal fun introCompactOrder(page: Int): List<IntroBlock> =
    if (page == 0) {
        listOf(IntroBlock.COPY, IntroBlock.MEANING, IntroBlock.MARK, IntroBlock.ACTIONS)
    } else {
        listOf(IntroBlock.COPY, IntroBlock.PICTURE, IntroBlock.ACTIONS)
    }
