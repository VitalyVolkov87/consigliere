package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth

/**
 * Отложенное месяца: сколько месяц прибавил к запасу или забрал из него и из чего это вышло (`B-51`).
 *
 * Тождество одно и на все месяцы: Отложено = Доход − Нужно + Помимо.
 *
 * Ничего не считается заново, все числа уже есть в [MonthBudget]: [need] это [MonthBudget.outflow],
 * [setAside] это остаток месяца минус жизнь (то есть изменение запаса, как колонка «Отложено ±»
 * таблицы плана), [extra] разница между ними.
 *
 * Слагаемое [extra] нужно потому, что в месяце бывают деньги помимо дохода и нужды: перевод между
 * своими счетами, платёж по карте больше долга (переплата возвращается своими деньгами, `B-01`),
 * досрочка из остатка. Без него таблица не сходилась бы на копейку, а владелец сверяет до копейки.
 */
class SetAsideMonth(
    val ym: YearMonth,
    /** Что пришло в месяце: зарплата, аванс, отпускные, пенсия, разовые доходы. */
    val income: Kop,
    /** Что месяц потребовал: обязательства месяца и жизнь. */
    val need: Kop,
    /** Деньги помимо дохода и нужды: плюс пришло в запас, минус ушло из него. */
    val extra: Kop,
    /** Сколько месяц прибавил к запасу (плюс) или забрал из него (минус). */
    val setAside: Kop,
)

/** Отложенное месяца по числам движка: второго расчёта нет. */
fun MonthBudget.setAside(): SetAsideMonth {
    val reserve = Kop(remainder.v - level.v)
    val need = outflow
    return SetAsideMonth(
        ym = ym,
        income = incomeSum,
        need = need,
        extra = Kop(reserve.v + need.v - incomeSum.v),
        setAside = reserve,
    )
}
