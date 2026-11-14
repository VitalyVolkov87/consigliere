package com.wolfpaw.consigliere.core

/**
 * Архив «Моих данных» (задача №20): работа и кредит закрываются датой и уходят в архив, из архива их можно вернуть.
 * Прошлое не меняется: закрытие и возврат действуют только вперёд, записи старых выплат и платежей остаются.
 */
object ArchiveEdits {

    /**
     * Работа закончилась: [last] — последний рабочий день включительно. Выплаты за дни после него не приходят, отпуска и больничные
     * после него отбрасываются, идущие обрезаются по него. [today] — день записи: аванс, который уже пришёл к этому дню, не пересчитывается.
     * [severanceSum] или [severanceDays] — выходное пособие (задача №16); компенсация неиспользованного отпуска считается всегда.
     */
    fun endJob(p: Profile, id: String, last: Date, today: Date, severanceSum: Kop = 0, severanceDays: Int = 0): Profile =
        p.copy(jobs = p.jobs.map {
            if (it.id == id && it.endedOn == null) it.copy(endedOn = last, endedEnteredOn = today, severanceSum = severanceSum, severanceDays = severanceDays) else it
        })

    /** Работа в архиве на день [today]: последний рабочий день уже прошёл. */
    fun jobArchived(j: Job, today: Date): Boolean = j.endedOn?.let { it < today } == true

    /**
     * Вернуть работу из архива с даты [from]: позже последнего рабочего дня и не раньше [today] (прошлое не переписывается).
     * Дни между ними не оплачиваются: они ставятся как отпуск без сохранения, поэтому выплаты прошлого и промежутка не меняются.
     */
    fun returnJob(p: Profile, id: String, from: Date, today: Date): Profile {
        val j = p.jobs.firstOrNull { it.id == id } ?: return p
        val end = j.endedOn ?: return p
        require(from > end) { "возврат должен быть позже последнего рабочего дня" }
        require(from >= today) { "возврат не раньше сегодняшнего дня: прошлое не меняется" }
        val gap = if (from > end.plusDays(1)) listOf(UnpaidLeave(end.plusDays(1), from.plusDays(-1))) else emptyList()
        return p.copy(jobs = p.jobs.map { if (it.id == id) it.copy(endedOn = null, endedEnteredOn = null, unpaid = it.unpaid + gap) else it })
    }

    /**
     * Закрыть кредит [i] датой: платежи по дату идут как обычно, а остаток долга на эту дату гасится целиком — строкой плана
     * «Погашение «кредит»» в день закрытия ([Engine.loanClosing]). После даты кредита нет. Кредитка и уже закрытый кредит не закрываются.
     */
    fun closeLoan(p: Profile, i: Int, date: Date): Profile {
        if (!canRefinance(p, i)) return p
        return p.copy(
            loans = p.loans.mapIndexed { k, l -> if (k == i) l.copy(closedOn = date, closedByUser = true) else l },
            prepayOnce = p.prepayOnce.filterNot { it.loan == i && it.date > date },
        )
    }

    /** Кредит закрыт самим человеком и ещё в архиве: его можно вернуть. */
    fun loanReturnable(p: Profile, i: Int): Boolean = p.loans.getOrNull(i)?.let { it.closedByUser && it.closedOn != null } == true

    /**
     * Вернуть кредит [i] из архива с даты [from]: открывается новый кредит с долгом [balance], ставкой и платежом старого
     * на эту дату (платёж строго после даты, как при рефинансировании). Старая запись остаётся закрытой, прошлое не меняется.
     */
    fun returnLoan(p: Profile, i: Int, from: Date, balance: Kop): Profile {
        if (!loanReturnable(p, i)) return p
        val old = p.loans[i]
        val closed = old.closedOn ?: return p
        require(from >= closed) { "возврат не раньше даты закрытия" }
        var name = "${old.name} · снова"; var n = 2
        while (p.loans.any { it.name == name }) name = "${old.name} · снова ${n++}"
        val fresh = Loan(name, balance, old.rateOn(closed), old.paymentOn(closed), old.day, startsOn = from, account = old.account)
        return p.copy(loans = p.loans + fresh)
    }

    /** Сколько нужно заплатить, чтобы закрыть кредит [i] датой [date]: долг на эту дату. null — кредит закрыть нельзя. */
    fun closingDebt(p: Profile, i: Int, date: Date): Kop? =
        closeLoan(p, i, date).takeIf { it !== p }?.let { Engine(it).loanClosing(i)?.total }
}
