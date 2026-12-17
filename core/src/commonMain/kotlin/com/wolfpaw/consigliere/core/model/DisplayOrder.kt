package com.wolfpaw.consigliere.core.model

/**
 * Порядок отображения списков в «Данных» (слова владельца 17.12, `B-585`).
 *
 * Человек тянет строку за ручку ≡ в списке счетов, кредитов и других таких же списков,
 * и порядок остаётся в профиле. Это только вид: ни один расчёт, план и прошлое от порядка
 * списка не зависят. Пустая карта или отсутствие ключа значит «как записано в профиле».
 * Схема файла 61.
 */
object DisplayList {
    const val ACCOUNTS = "accounts"
    const val LOANS = "loans"
    const val JOBS = "jobs"
    const val INCOMES = "incomes"
    const val PENSIONS = "pensions"
    const val SERIES = "series"
    const val WITHHOLDINGS = "withholdings"
    const val TOOLS = "tools"
    const val PORTFOLIOS = "portfolios"
}

/**
 * Список в порядке, заданном человеком. Запись, которой нет в порядке, остаётся после названных
 * в своём порядке; чужой номер из порядка пропускается. Сам список не меняется.
 */
fun <T> orderedForDisplay(items: List<T>, order: List<String>?, idOf: (T) -> String): List<T> {
    if (order.isNullOrEmpty()) return items
    val pos = HashMap<String, Int>(order.size)
    order.forEachIndexed { index, id -> if (id !in pos) pos[id] = index }
    if (pos.isEmpty()) return items
    return items.withIndex()
        .sortedWith(compareBy({ pos[idOf(it.value)] ?: Int.MAX_VALUE }, { it.index }))
        .map { it.value }
}

/**
 * Новый порядок после сдвига записи [index] на [delta] мест. За края списка запись не выходит,
 * нулевой сдвиг возвращает тот же список.
 */
fun reorderDisplay(ids: List<String>, index: Int, delta: Int): List<String> {
    if (ids.isEmpty()) return ids
    val from = index.coerceIn(0, ids.lastIndex)
    val to = (from + delta).coerceIn(0, ids.lastIndex)
    if (to == from) return ids
    val next = ids.toMutableList()
    val moved = next.removeAt(from)
    next.add(to, moved)
    return next
}

/**
 * Новый полный порядок после сдвига [index] внутри подмножества [subset]: записи вне подмножества
 * стоят на своих местах. Так карточки одного вида вроде кредитных карт тянутся среди всех счетов,
 * не сдвигая чужие строки.
 */
fun reorderDisplaySubset(full: List<String>, subset: List<String>, index: Int, delta: Int): List<String> {
    val nextSubset = reorderDisplay(subset, index, delta)
    if (nextSubset == subset) return full
    val rest = ArrayDeque(nextSubset)
    val inSubset = subset.toSet()
    return full.map { id -> if (id in inSubset && rest.isNotEmpty()) rest.removeFirst() else id }
}

/** Номера списка [key] в порядке отображения: сохранённый порядок плюс новые записи в конце. */
fun Profile.displayIds(key: String, ids: List<String>): List<String> {
    val known = ids.toSet()
    val saved = displayOrder[key].orEmpty().filter { it in known }.distinct()
    return saved + ids.filter { it !in saved }
}

/** Сохранить порядок отображения списка [key]: [ids] перечисляет все записи списка. */
fun Profile.withDisplayOrder(key: String, ids: List<String>): Profile =
    if (ids.isEmpty()) this else copy(displayOrder = displayOrder + (key to ids))

/** Счета в порядке отображения: один список для «Счетов», «На счетах» и выбора счёта в формах. */
fun Profile.accountsInDisplayOrder(): List<Account> =
    orderedForDisplay(accounts, displayOrder[DisplayList.ACCOUNTS]) { it.id.v }

/** Кредиты в порядке отображения. Досрочку этот порядок не меняет: она живёт в `prepayOrder`. */
fun Profile.loansInDisplayOrder(): List<Loan> =
    orderedForDisplay(loans, displayOrder[DisplayList.LOANS]) { it.id.v }

fun Profile.jobsInDisplayOrder(): List<Job> =
    orderedForDisplay(jobs, displayOrder[DisplayList.JOBS]) { it.id.v }

fun Profile.incomesInDisplayOrder(): List<IncomeSource> =
    orderedForDisplay(incomes, displayOrder[DisplayList.INCOMES]) { it.id.v }

fun Profile.pensionsInDisplayOrder(): List<Pension> =
    orderedForDisplay(pensions, displayOrder[DisplayList.PENSIONS]) { it.id.v }

fun Profile.withholdingsInDisplayOrder(): List<Withholding> =
    orderedForDisplay(withholdings, displayOrder[DisplayList.WITHHOLDINGS]) { it.id.v }

fun Profile.toolsInDisplayOrder(): List<InvestmentTool> =
    orderedForDisplay(tools, displayOrder[DisplayList.TOOLS]) { it.id.v }

fun Profile.portfoliosInDisplayOrder(): List<Portfolio> =
    orderedForDisplay(portfolios, displayOrder[DisplayList.PORTFOLIOS]) { it.id.v }
