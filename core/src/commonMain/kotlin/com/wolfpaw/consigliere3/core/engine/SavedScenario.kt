package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.JobId
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Сохранённый сценарий дохода: те же поля, что у [IncomeScenario], плюс имя для списка.
 *
 * Живёт отдельным файлом рядом с профилем, как заданные проверки: при переносе телефона список
 * теряется, схема профиля не меняется (ответ владельца 3.3 по `B-206`, решение 01.12 по `B-210`).
 */
data class SavedScenario(
    val id: String,
    val title: String,
    val kind: IncomeScenarioKind,
    val jobId: JobId,
    val from: Date,
    val months: Int,
    val salary: Kop,
    /** Ставка нового кредита в сотых долях процента: 10,5 процента это 1050. */
    val rateBp: Int = 0,
) {
    /**
     * Сценарий для расчёта: то же, что человек ввёл в листе.
     *
     * Только для видов, которые меняют доход: у покупки и траты работы нет, и работа над ними
     * не ставится. Вызывающий обязан спросить [IncomeScenarioKind.isIncome].
     */
    fun toScenario(): IncomeScenario = IncomeScenario(
        kind = kind,
        jobId = jobId,
        from = from,
        months = if (kind == IncomeScenarioKind.TEMP_DROP) months else 0,
        salary = salary,
    )
}

/** Имя сценария в списке: вид и дата словами коротко. */
fun scenarioTitle(kind: IncomeScenarioKind, from: Date): String =
    kind.label + " с " + from.d.toString().padStart(2, '0') + "." +
        from.m.toString().padStart(2, '0') + "." + (from.y % 100).toString().padStart(2, '0')

/**
 * Профиль со сценарием любого вида: доход, покупка или новая трата
 * (решение владельца 02.12, пункт 14: «изменения всё из записей»).
 *
 * Покупка становится разовой операцией плана, трата постоянным платежом. Новых сущностей
 * не придумывается: обе уже есть в профиле, поэтому числа считает тот же движок.
 * null значит «накладывать некуда»: например, дата покупки раньше точки отсчёта.
 */
fun scenarioProfileOf(profile: Profile, scenario: SavedScenario): Profile? = when {
    scenario.kind.isIncome -> scenarioProfile(profile, scenario.toScenario())
    scenario.kind == IncomeScenarioKind.PURCHASE -> {
        if (scenario.from < profile.startDate || scenario.salary.v <= 0L) {
            null
        } else {
            profile.copy(
                oneOffs = profile.oneOffs + com.wolfpaw.consigliere3.core.model.OneOff(
                    id = com.wolfpaw.consigliere3.core.model.OneOffId("scenario:" + scenario.id),
                    date = scenario.from,
                    amount = scenario.salary,
                    kind = com.wolfpaw.consigliere3.core.model.OneOffKind.SPEND,
                    title = scenario.title.ifBlank { "Покупка" },
                ),
            )
        }
    }
    scenario.kind == IncomeScenarioKind.SPEND -> {
        if (scenario.from < profile.startDate || scenario.salary.v <= 0L) {
            null
        } else {
            profile.copy(
                bills = profile.bills + com.wolfpaw.consigliere3.core.model.Bill(
                    id = com.wolfpaw.consigliere3.core.model.BillId("scenario:" + scenario.id),
                    name = scenario.title.ifBlank { "Новая трата" },
                    amount = scenario.salary,
                    day = scenario.from.d,
                    from = scenario.from.ym,
                ),
            )
        }
    }
    scenario.kind == IncomeScenarioKind.CREDIT -> {
        val term = scenario.months.takeIf { it in 1..600 } ?: 12
        val rate = com.wolfpaw.consigliere3.core.model.Bp(scenario.rateBp)
        if (scenario.from < profile.startDate || scenario.salary.v <= 0L) {
            null
        } else {
            val loan = com.wolfpaw.consigliere3.core.model.Loan(
                id = com.wolfpaw.consigliere3.core.model.LoanId("scenario:" + scenario.id),
                name = scenario.title.ifBlank { "Кредит" },
                balance = scenario.salary,
                rateBp = rate,
                payment = com.wolfpaw.consigliere3.core.debt.annuityPayment(scenario.salary, rate, term),
                day = scenario.from.d,
                issuedOn = scenario.from,
                amount = scenario.salary,
                startsOn = scenario.from,
                termMonths = term,
            )
            profile.copy(
                loans = profile.loans + loan,
                // Деньги кредита приходят на дату выдачи: без прихода сценарий показывал бы
                // только платежи и врал бы в минус.
                oneOffs = profile.oneOffs + com.wolfpaw.consigliere3.core.model.OneOff(
                    id = com.wolfpaw.consigliere3.core.model.OneOffId("scenario:" + scenario.id),
                    date = scenario.from,
                    amount = scenario.salary,
                    kind = com.wolfpaw.consigliere3.core.model.OneOffKind.INCOME,
                    title = scenario.title.ifBlank { "Кредит" },
                ),
            )
        }
    }
    else -> null
}
