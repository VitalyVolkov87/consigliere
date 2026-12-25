package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.goalOrderOn

/**
 * Взносы целей старого профиля, у которого нет суммы на цели (`goalsBudget == null`).
 *
 * В схеме 59 сумма на цели одна и делится по порядку ленты. У файла до неё (и у учебного
 * примера) сумма на цели не задана, а у каждой активной цели есть свой месячный взнос
 * `Goal.monthly`: она получает его в свой день до срока `until`, пока не набрана сумма `target`
 * (`min(monthly, остаток)`, без суммы - весь `monthly`). Это правило старого
 * `goalObligationsOld`/`goalLeft`; оно не конфликтует с очередями и общей досрочкой: их
 * по-прежнему можно задать полями `goalsBudget` и `goalsFrom`.
 *
 * [account] цели может быть не задан: тогда взнос остаётся общей суммой месяца (FIN-MONEY-AGGREGATE)
 * и только уменьшает свободные деньги, не двигая ни один счёт. Заданный счёт обязан быть обычным
 * счётом профиля: взнос с кредитной карты в срез не входит.
 */
internal data class FinanceLegacyGoalMove(
    val ym: YearMonth,
    val goalId: String,
    val key: String,
    val title: String,
    val amount: Kop,
    val day: Int,
    val account: String?,
) {
    /** Ссылка строки календаря: та же схема `goal:<id>:<месяц>`, что у взносов дороги. */
    val ref: String get() = "goal:$goalId:$ym"
}

/** Взносы старых целей и причины, по которым такой профиль в срез не входит. */
internal data class FinanceLegacyGoalPlan(
    val moves: List<FinanceLegacyGoalMove> = emptyList(),
    val gaps: List<FinanceGap> = emptyList(),
)

/**
 * Старый порядок целей без суммы на цели. Возвращает false, если заданы поля новой стратегии
 * (`loanQueues`, `goalsFrom`, `growth`, `goalCuts`): тогда без `goalsBudget` профиль не в срезе,
 * как и раньше. Активная цель ищется по ключу `goal:<id>` в `goalOrder`; несуществующие ключи
 * старый порядок пропускал.
 */
internal fun financeLegacyGoalsOnly(profile: Profile): Boolean {
    if (profile.goalsBudget != null) return false
    if (profile.loanQueues.isNotEmpty() || profile.goalsFrom != null ||
        profile.growth != GoalGrowth.NONE || profile.goalCuts.isNotEmpty()
    ) {
        return false
    }
    return profile.goalOrder.any { key -> profile.goals.any { "goal:" + it.id.v == key } }
}

/**
 * Взносы старых целей с месяца начала плана до конца расчётного горизонта [calcLast].
 * Сумма каждого взноса совпадает со старым `goalObligationsOld`: остаток цели на месяц
 * считается от `target - savedTotal()` с вычетом взносов прошлых активных месяцев.
 */
internal fun financeLegacyGoalPlan(profile: Profile, calcLast: YearMonth): FinanceLegacyGoalPlan {
    val gaps = ArrayList<FinanceGap>()
    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, blocking = true, detail = detail)
    }
    val active = profile.goalOrderOn().toSet()
    val goals = profile.goals.filter { "goal:" + it.id.v in active }
    for (g in goals) {
        if (g.day !in 1..31) gap("цель ${g.id.v}: день взноса ${g.day}")
        if (g.target.v < 0L) gap("цель ${g.id.v}: сумма ${g.target.v} отрицательная")
        if (g.monthly.v < 0L) gap("цель ${g.id.v}: взнос ${g.monthly.v} отрицательный")
        val account = g.account ?: continue
        val acc = profile.accounts.firstOrNull { it.id == account }
        when {
            acc == null -> gap("цель ${g.id.v}: счёт ${account.v} не входит в профиль")
            acc.kind == Account.Kind.CREDIT_CARD ->
                gap("цель ${g.id.v}: взнос с кредитной карты не входит в срез")
        }
    }
    if (gaps.isNotEmpty()) return FinanceLegacyGoalPlan(gaps = gaps.toList())
    val moves = ArrayList<FinanceLegacyGoalMove>()
    for (g in goals) {
        if (g.monthly.v <= 0L) continue
        val fromMonth = if (g.from != null && g.from.ym > profile.startMonth) g.from.ym else profile.startMonth
        var left = (g.target.v - g.savedTotal().v).coerceAtLeast(0L)
        var m = fromMonth
        while (m <= calcLast) {
            val inTerm = m <= g.until && (g.from == null || m >= g.from.ym)
            if (inTerm) {
                val amount = if (g.target.v <= 0L) g.monthly.v else minOf(g.monthly.v, left)
                if (amount > 0L) {
                    moves += FinanceLegacyGoalMove(
                        ym = m,
                        goalId = g.id.v,
                        key = "goal:" + g.id.v,
                        title = g.name,
                        amount = Kop(amount),
                        day = g.day,
                        account = g.account?.v,
                    )
                    left = (left - amount).coerceAtLeast(0L)
                }
            }
            m = m.next()
        }
    }
    return FinanceLegacyGoalPlan(moves = moves)
}
