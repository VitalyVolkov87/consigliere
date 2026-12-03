package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.debt.plusMonths
import com.wolfpaw.consigliere3.core.divRound

/**
 * Прогноз капитала и путь к свободе (п. 11.3 спеки, строка бэклога `B-34`, решение владельца 28.11).
 *
 * Своего расчёта здесь нет: прогноз берёт готовую серию капитала [CapitalMonth] из [Engine.capital],
 * а путь считает по ней же. Второго движка не появляется, прошлое не пересчитывается.
 */

/** Горизонты прогноза: 5, 10 и 20 лет. Других чисел владелец не просил. */
val FORECAST_YEARS: List<Int> = listOf(5, 10, 20)

/** Первый миллион: 1 000 000 ₽ в копейках. */
const val MILLION_KOP: Long = 100_000_000L

/**
 * Капитал через [years] лет после месяца [ym].
 *
 * [planEnded] значит «горизонт плана кончился раньше срока»: число взято у последнего месяца плана,
 * и экран обязан назвать этот месяц, а не обещать дату, которой в плане нет.
 */
data class ForecastPoint(
    val years: Int,
    val ym: YearMonth,
    val capital: Kop,
    val savings: Kop,
    val debt: Kop,
    val planEnded: Boolean,
)

/** Четыре шага пути к свободе из первой версии продукта: долги, подушка, миллион, проценты. */
enum class RoadStep { DEBTS, CUSHION, MILLION, INTEREST }

/**
 * Шаг пути: когда наступит по плану и чем подтверждён.
 *
 * [at] пусто значит «по плану не наступает». [need] пусто значит «шаг не посчитать»: например,
 * у процентов нет ставки, потому что ни у одного накопительного счёта её нет.
 */
data class RoadPoint(
    val step: RoadStep,
    val at: YearMonth?,
    val need: Kop?,
    val have: Kop,
    val done: Boolean,
)

object Forecast {

    /**
     * Точки прогноза на [years] лет от месяца [from].
     *
     * Точка это последний месяц плана не позже срока. Срок за концом плана не выдумывается:
     * берётся последний месяц плана и ставится [ForecastPoint.planEnded].
     */
    fun points(
        capital: List<CapitalMonth>,
        from: YearMonth,
        years: List<Int> = FORECAST_YEARS,
    ): List<ForecastPoint> {
        if (capital.isEmpty()) return emptyList()
        val last = capital.last()
        val firstYm = capital.first().ym
        return years.map { n ->
            val target = from.plusMonths(n * 12)
            val point = capital.lastOrNull { it.ym <= target } ?: capital.first()
            ForecastPoint(
                years = n,
                ym = point.ym,
                capital = point.capital,
                savings = point.savings,
                debt = point.debt,
                planEnded = target > last.ym && firstYm <= target,
            )
        }
    }

    /**
     * Четыре шага пути по серии капитала на месяц [from].
     *
     * [cushionNeed] это подушка из плана месяца (платежи и жизнь за три месяца), [monthlyOutflow]
     * это те же платежи и жизнь за один месяц: оба числа уже стоят на экране, других не выдумывается.
     * [rateBp] это ставка накопительного счёта в базисных пунктах; без неё шаг процентов не считается,
     * потому что процент доходности это правило денег, а не вид.
     */
    fun road(
        capital: List<CapitalMonth>,
        from: YearMonth,
        cushionNeed: Kop,
        monthlyOutflow: Kop,
        rateBp: Int?,
    ): List<RoadPoint> {
        if (capital.isEmpty()) return emptyList()
        val start = capital.indexOfLast { it.ym <= from }.coerceAtLeast(0)
        val now = capital[start]
        val ahead = capital.subList(start, capital.size)

        // Долги закрыты: первый месяц, с которого долг ноль до конца плана.
        val debtLast = ahead.indexOfLast { it.debt.v > 0L }
        val debtsAt = when {
            now.debt.v == 0L -> now.ym
            debtLast < 0 -> null
            else -> capital.getOrNull(start + debtLast + 1)?.ym
        }
        val debts = RoadPoint(
            step = RoadStep.DEBTS,
            at = debtsAt,
            need = now.debt,
            have = Kop(0),
            done = now.debt.v == 0L,
        )

        // Подушка: первый месяц, когда накоплений хватает на всю сумму.
        val cushionAt = if (cushionNeed.v <= 0L) null else ahead.firstOrNull { it.savings.v >= cushionNeed.v }?.ym
        val cushion = RoadPoint(
            step = RoadStep.CUSHION,
            at = cushionAt,
            need = if (cushionNeed.v > 0L) cushionNeed else null,
            have = now.savings,
            done = cushionNeed.v > 0L && now.savings.v >= cushionNeed.v,
        )

        // Первый миллион: капитал это уже все деньги минус долги, второй раз долг не вычитается.
        val millionAt = ahead.firstOrNull { it.capital.v >= MILLION_KOP }?.ym
        val million = RoadPoint(
            step = RoadStep.MILLION,
            at = millionAt,
            need = Kop(MILLION_KOP),
            have = now.capital,
            done = now.capital.v >= MILLION_KOP,
        )

        // Жить на проценты: капитал, который при этой ставке даёт расход месяца.
        val need = if (rateBp != null && rateBp > 0 && monthlyOutflow.v > 0L) {
            Kop(divRound(monthlyOutflow.v * 12L * 10_000L, rateBp.toLong()))
        } else {
            null
        }
        val interestAt = need?.let { n -> ahead.firstOrNull { it.capital.v >= n.v }?.ym }
        val interest = RoadPoint(
            step = RoadStep.INTEREST,
            at = interestAt,
            need = need,
            have = now.capital,
            done = need != null && now.capital.v >= need.v,
        )
        return listOf(debts, cushion, million, interest)
    }
}
