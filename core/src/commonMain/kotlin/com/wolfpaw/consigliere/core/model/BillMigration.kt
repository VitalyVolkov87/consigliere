package com.wolfpaw.consigliere.core.model

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Перенос старых обязательных платежей в серии трат.
 *
 * Слова владельца 04.12: обязательным считается всё, у чего настроена периодичность, и задаётся
 * это Операцией. Старый `Bill` остаётся в файле и продолжает уменьшать деньги, но редактора у него
 * больше нет. Поэтому при чтении профиля каждый платёж становится серией траты с теми же суммой,
 * днём, периодичностью, счётом и сроком. План не меняется: те же даты и те же суммы.
 *
 * Записанные суммы (`Fact`) переезжают с `bill:<id>` на `series:<id>:<дата>`, иначе после переноса
 * факт перестал бы заменять плановую сумму. Прошлое не пересчитывается: дата факта остаётся
 * в своём месяце, меняется только ссылка.
 */
fun Profile.migrateBillsToSeries(): Profile {
    if (bills.isEmpty()) return this
    val base = withCashAccount()
    val cash = base.accounts.first { it.kind == Account.Kind.CASH }.id
    val start = base.startMonth
    val versions = ArrayList<SeriesVersion>()
    val facts = base.facts.toMutableList()

    bills.forEach { bill ->
        val series = SeriesId("moved-" + bill.id.v)
        val anchor = bill.from ?: YearMonth(2000, 1)
        val until = bill.until?.next()?.first
        val atStart = bill.terms.filter { it.from <= start.first }.maxByOrNull { it.from }?.amount ?: bill.amount
        val changes = buildList {
            add(start.first to atStart)
            bill.terms.filter { it.from > start.first }.sortedBy { it.from }
                .forEach { add(it.from to it.amount) }
        }.filter { until == null || it.first < until }.distinctBy { it.first }
        changes.forEachIndexed { i, (from, amount) ->
            // Нулевой платёж не создаёт серию: серия с нулём не имеет смысла, и такой месяц
            // в старом платеже просто не уменьшал деньги.
            if (amount.v <= 0L) return@forEachIndexed
            val valid = from
            val next = listOfNotNull(changes.getOrNull(i + 1)?.first, until).minOrNull()
            if (next != null && next <= valid) return@forEachIndexed
            versions += SeriesVersion(
                seriesId = series,
                validFrom = valid,
                untilExclusive = next,
                anchorMonth = anchor,
                day = bill.day,
                everyMonths = bill.every,
                kind = OpKind.SPEND,
                amount = amount,
                categoryName = bill.category,
                note = listOf(bill.name, bill.note).filter { it.isNotBlank() }.joinToString(" · "),
                accountId = bill.account ?: cash,
            )
        }
        val oldRef = "bill:" + bill.id.v
        facts.replaceAll { fact ->
            if (fact.ref != oldRef) {
                fact
            } else {
                // Исходная дата серии это день платежа в месяце факта, а не день, когда банк
                // фактически списал деньги: сетка серии стоит на дне договора.
                val original = fact.date.ym.day(bill.day)
                fact.copy(ref = "series:" + series.v + ":" + original, date = original)
            }
        }
    }

    return base.copy(
        bills = emptyList(),
        seriesVersions = base.seriesVersions + versions,
        facts = facts,
    )
}
