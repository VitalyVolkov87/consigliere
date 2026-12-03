package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Сравнение двух сценариев рядом (решение владельца 02.12, пункт 14, ответ «В: сравнить два»).
 *
 * `[СЛОВА]` «Сценарии - это полная хуйня. Полностью перерабатывай... без смысла без цели».
 * Цель, которую выбрал владелец: два варианта рядом, таблица месяцев в две колонки.
 *
 * Считается тем же [Engine] на копии профиля, что и включённый сценарий: второго расчёта нет.
 * [pick] null значит «как есть»: базовый вариант без сценария. Это и есть второй столбец
 * по умолчанию, чтобы человек видел, что меняет сценарий.
 */
data class ScenarioColumn(
    /** Название столбца: имя сценария или «Как есть». */
    val title: String,
    /** Деньги на конец каждого месяца горизонта, в порядке плана. */
    val end: List<Kop>,
    /** Месяцы плана: по ним подписывается таблица. */
    val months: List<YearMonth>,
) {
    /** Первый месяц, в котором денег на конец не осталось; null значит «хватает до конца». */
    val runsOut: YearMonth? get() = months.zip(end).firstOrNull { (_, k) -> k.v < 0L }?.first

    /** Деньги на конец последнего месяца горизонта. */
    val last: Kop get() = end.lastOrNull() ?: Kop(0)
}

/**
 * Столбцы сравнения: по одному на вариант. Первым идёт базовый, если он выбран.
 *
 * Сценарий, который к профилю не применился (работа исчезла, дата вне условий), даёт пустой
 * столбец, а не выдуманные числа: сравнение с пустотой честнее подставленного нуля.
 */
fun scenarioColumns(
    profile: Profile,
    asOf: Date,
    picks: List<SavedScenario?>,
): List<ScenarioColumn> = picks.map { pick ->
    val title = pick?.title ?: "Как есть"
    val applied = if (pick == null) profile else scenarioProfileOf(profile, pick)
    if (applied == null) {
        ScenarioColumn(title, emptyList(), emptyList())
    } else {
        val engine = Engine(applied, asOf = asOf)
        val months = engine.months
        ScenarioColumn(title, engine.plan.map { it.moneyEnd }, months)
    }
}

/**
 * Разница двух столбцов одним числом: сколько даёт или отнимает второй вариант к концу горизонта.
 *
 * null значит «сравнивать нечего»: один из столбцов пуст.
 */
fun scenarioGain(first: ScenarioColumn, second: ScenarioColumn): Kop? =
    if (first.end.isEmpty() || second.end.isEmpty()) null else Kop(second.last.v - first.last.v)
