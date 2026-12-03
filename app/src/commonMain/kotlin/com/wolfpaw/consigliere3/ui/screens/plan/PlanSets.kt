package com.wolfpaw.consigliere3.ui.screens.plan

import com.wolfpaw.consigliere3.ui.kit.fontStepOf

/**
 * Колонка таблицы плана: имя для человека и устойчивый ключ для файла и testTag.
 *
 * Колонка это данные, а не место на экране: набор задаёт список колонок, а ширина и порядок
 * считаются по настоящим числам (пп. 3 и 4 `docs/spec/plan-goals.md`).
 */
internal enum class PlanColumn(val id: String, val title: String) {
    MONTH("month", "Месяц"),
    INCOME("income", "Доход"),
    LOANS("loans", "Кредиты"),
    BILLS("bills", "Платежи"),
    PREPAY("prepay", "Досроч."),
    GOALS("goals", "Цели"),
    LIFE("life", "Жизнь"),
    /**
     * Обязательные платежи месяца: кредиты и платежи по счетам. Досрочка и цели сюда не входят:
     * это решения человека, а не обязательства (решение владельца 29.11, `B-121`).
     */
    SETASIDE("setaside", "Обязат."),
    /**
     * Все обязательства месяца одной суммой: кредиты, платежи, досрочка и цели.
     * Называется «Всего», потому что «Платежи» занято платежами по счетам (`B-121`).
     */
    PAY("pay", "Всего"),
    /** Изменение кубышки за месяц: сколько отложили или забрали. */
    DELTA("delta", "Отложено ±"),
    /** Кубышка на конец месяца: сюда складываются деньги жирных месяцев. */
    RESERVE("reserve", "Резерв"),
    DEBT("debt", "Долг"),
    CAPITAL("capital", "Капитал"),
    SAVINGS("savings", "Накопления");

    /** Метка заголовка колонки: по ней проверяют шапку. */
    val tag: String get() = "plan-head-" + id
}

/** Набор колонок: кнопка в верхней полоске, список колонок и ключ для профиля. */
internal class PlanSet(val id: String, val name: String, val columns: List<PlanColumn>)

/** Шесть наборов по п. 3 спеки. Порядок колонок от доходов к капиталу (3.04). */
internal val PlanSets: List<PlanSet> = listOf(
    PlanSet(
        "all", "Все",
        // «Обязат.» стоит сразу после «Кредитов» и «Платежей»: только их оно и складывает (`B-121`).
        listOf(
            PlanColumn.MONTH, PlanColumn.INCOME, PlanColumn.LOANS, PlanColumn.BILLS, PlanColumn.SETASIDE,
            PlanColumn.PREPAY, PlanColumn.GOALS, PlanColumn.LIFE, PlanColumn.DELTA, PlanColumn.RESERVE,
            PlanColumn.DEBT, PlanColumn.CAPITAL,
        ),
    ),
    PlanSet(
        "life", "На жизнь",
        listOf(PlanColumn.MONTH, PlanColumn.INCOME, PlanColumn.SETASIDE, PlanColumn.LIFE, PlanColumn.DELTA),
    ),
    PlanSet(
        "loans", "Кредиты",
        listOf(PlanColumn.MONTH, PlanColumn.LOANS, PlanColumn.PREPAY, PlanColumn.DEBT),
    ),
    PlanSet(
        "capital", "Капитал",
        listOf(PlanColumn.MONTH, PlanColumn.SAVINGS, PlanColumn.DEBT, PlanColumn.CAPITAL),
    ),
    PlanSet(
        "income", "Доходы",
        listOf(PlanColumn.MONTH, PlanColumn.INCOME, PlanColumn.PAY, PlanColumn.DELTA, PlanColumn.RESERVE),
    ),
)

/** Порядок наборов из профиля: известные ключи как сохранены, остальные в обычном порядке. */
internal fun planOrder(saved: List<String>): List<PlanSet> {
    val known = saved.mapNotNull { id -> PlanSets.firstOrNull { it.id == id } }.distinctBy { it.id }
    return known + PlanSets.filter { s -> known.none { it.id == s.id } }
}

/** Колонки набора без скрытых. Месяц не скрывается: без него строку не узнать. */
internal fun shownColumns(set: PlanSet, hidden: List<String>): List<PlanColumn> =
    set.columns.filter { it == PlanColumn.MONTH || it.id !in hidden }

/**
 * Поля набора: какие столбцы и в каком порядке видит человек (решение владельца 02.12, пункт 9).
 *
 * [saved] это профиль: ключ набора, значение это ключи столбцов по порядку. Пусто значит «как
 * задумано»: весь набор в своём порядке без глобально скрытых. Столбец «Месяц» стоит первым всегда:
 * без него строку не узнать, и спрятать его нельзя.
 */
internal fun fieldsFor(
    set: PlanSet,
    saved: Map<String, List<String>>,
    hidden: List<String>,
): List<PlanColumn> {
    val own = saved[set.id]
    if (own.isNullOrEmpty()) return shownColumns(set, hidden)
    val order = own.mapNotNull { id -> set.columns.firstOrNull { it.id == id } }.distinct()
    return listOf(PlanColumn.MONTH) + order.filter { it != PlanColumn.MONTH }
}

/** Переставить элемент списка с места [from] на место [to]. */
internal fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val out = list.toMutableList()
    val item = out.removeAt(from)
    out.add(to, item)
    return out
}

/**
 * Порядок после команды «Выше» или «Ниже»: набор меняется местами с соседом.
 * `null` значит двигать некуда: у первого нет команды «Выше», у последнего «Ниже».
 */
internal fun planOrderMoved(ids: List<String>, id: String, up: Boolean): List<String>? {
    val at = ids.indexOf(id)
    if (at < 0) return null
    val to = if (up) at - 1 else at + 1
    if (to !in ids.indices) return null
    return moved(ids, at, to)
}

/**
 * Сколько вкладок набора стоит в одном ряду (решение владельца 03.12, `B-285`).
 *
 * Пять наборов делят ширину поровну: пятой вкладке некуда уезжать за край. При системном
 * шрифте 2,0 подпись удваивается, и пять ячеек в ряд дают по два слова в строку: тогда
 * вкладки встают в две колонки, как в выбранном макете на 320 dp.
 */
internal fun planSetColumns(fontScale: Float): Int =
    if (fontStepOf(fontScale).isBig) 2 else 5

/** Ряды вкладок: по [columns] штук, последний ряд не добивается пустыми ячейками. */
internal fun <T> planSetRows(items: List<T>, columns: Int): List<List<T>> {
    if (items.isEmpty()) return emptyList()
    return items.chunked(columns.coerceAtLeast(1))
}

/**
 * Какие поля набора остаются включёнными после нажатия на [id].
 *
 * `null` значит «нажимать нельзя»: такого поля нет в наборе или это последнее включённое поле.
 * Порядок включённых сохраняется тот, что видит человек: перестановка живёт в том же списке.
 */
internal fun planFieldToggled(
    columns: List<PlanColumn>,
    shown: Set<String>,
    id: String,
): List<String>? {
    if (columns.none { it.id == id }) return null
    val on = id in shown
    if (on && shown.size <= 1) return null
    val next = if (on) shown - id else shown + id
    return columns.map { it.id }.filter { it in next }
}
