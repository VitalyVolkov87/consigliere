package com.wolfpaw.consigliere.core

/**
 * Правка счетов в «Моих данных». Счёт называется по имени, поэтому переименование одной командой
 * меняет имя везде, где на счёт ссылаются: записи, цели, подушка, разовые досрочки, кредит той же кредитки.
 */
object AccountEdits {

    /** Имя свободно: среди открытых и закрытых счетов нет такого же (без учёта регистра и пробелов по краям). */
    fun nameFree(p: Profile, name: String, except: String? = null): Boolean {
        val n = name.trim().lowercase()
        return n.isNotEmpty() && (p.accounts + p.closedAccounts).none { it.name != except && it.name.trim().lowercase() == n }
    }

    fun rename(p: Profile, old: String, new: String): Profile {
        val n = new.trim()
        if (n == old) return p
        require(nameFree(p, n, old)) { "Счёт «$n» уже есть" }
        val card = p.accounts.firstOrNull { it.name == old }?.kind == Account.Kind.CARD
        fun r(s: String?) = if (s == old) n else s
        return p.copy(
            accounts = p.accounts.map { if (it.name == old) it.copy(name = n) else it },
            closedAccounts = p.closedAccounts.map { if (it.name == old) it.copy(name = n) else it },
            ops = p.ops.map { if (it.account == old) it.copy(account = n) else it },
            goals = p.goals.map { it.copy(account = r(it.account)) },
            cushionAccount = r(p.cushionAccount),
            prepayOnce = p.prepayOnce.map { it.copy(account = r(it.account)) },
            bills = p.bills.map { it.copy(account = r(it.account)) },
            recurring = p.recurring.map { it.copy(account = r(it.account), to = r(it.to)) },
            reconciledOn = p.reconciledOn.mapKeys { if (it.key == old) n else it.key },
            incomeAccount = p.incomeAccount.mapValues { r(it.value) ?: it.value },
            // Кредитка в списке кредитов связана со счётом по имени.
            loans = p.loans.map { l -> l.copy(name = if (card && l.name == old) n else l.name, account = r(l.account)) },
        )
    }

    /**
     * Новый счёт с остатком [balance] на сегодня. Остатки хранятся на дату последней сверки, поэтому
     * хранимое число подбирается так, чтобы на [today] расчёт показал ровно введённое.
     */
    fun add(p: Profile, a: Account, today: Date): Profile {
        require(nameFree(p, a.name)) { "Счёт «${a.name}» уже есть" }
        val acc = a.copy(name = a.name.trim())
        val probe = p.copy(accounts = p.accounts + acc.copy(balance = 0))
        val drift = Engine(probe).balances(today).first { it.name == acc.name }.balance
        val stored = acc.balance - drift
        // Учёт ещё не прошёл ни одной части (задача №31): свои деньги нового счёта — часть резерва на начало, а не доход.
        val reserve = if (acc.kind == Account.Kind.OWN && StartPoint.initial(Engine(p), today)) stored else 0L
        return p.copy(accounts = p.accounts + acc.copy(balance = stored), reserveStart = p.reserveStart + reserve)
    }

    /** Закрыть счёт: он уходит в архив, записи остаются. Цели и подушка, которые на нём лежали, остаются без счёта. */
    fun close(p: Profile, name: String): Profile {
        val a = p.accounts.firstOrNull { it.name == name } ?: return p
        return p.copy(
            accounts = p.accounts - a,
            closedAccounts = p.closedAccounts + a,
            goals = p.goals.map { if (it.account == name) it.copy(account = null) else it },
            cushionAccount = p.cushionAccount.takeIf { it != name },
            bills = p.bills.map { if (it.account == name) it.copy(account = null) else it },
            loans = p.loans.map { if (it.account == name) it.copy(account = null) else it },
            recurring = p.recurring.map { it.copy(account = it.account.takeIf { a -> a != name }, to = it.to.takeIf { a -> a != name }) },
            reconciledOn = p.reconciledOn - name,
            incomeAccount = p.incomeAccount.filterValues { it != name },
        )
    }

    /** Вернуть закрытый счёт с нулевым остатком на сегодня. */
    fun reopen(p: Profile, name: String, today: Date): Profile {
        val a = p.closedAccounts.firstOrNull { it.name == name } ?: return p
        return add(p.copy(closedAccounts = p.closedAccounts - a), a.copy(balance = 0), today)
    }

    /** Новый лимит кредитки. */
    fun setLimit(p: Profile, name: String, limit: Kop): Profile =
        p.copy(accounts = p.accounts.map { if (it.name == name && it.kind == Account.Kind.CARD) it.copy(limit = limit) else it })

    /**
     * Условия льготы карты [name]; null — убрать расчёт льготы. Карта, которая была ещё и кредитом с тем же именем,
     * перестаёт вести обычный график: кредит удаляется, номера кредитов в разовых досрочках и в отметках «выполнено»
     * (`done:loan:N@…`, `done:prepay:N@…`) сдвигаются вместе с ним, отметки удалённого кредита убираются.
     */
    fun setCardTerms(p: Profile, name: String, terms: CardTerms?): Profile {
        require(p.accounts.any { it.name == name && it.kind == Account.Kind.CARD }) { "«$name» не кредитка" }
        val accounts = p.accounts.map { if (it.name == name) it.copy(card = terms) else it }
        val i = if (terms == null) -1 else p.loans.indexOfFirst { it.name == name }
        if (i < 0) return p.copy(accounts = accounts)
        return p.copy(accounts = accounts, loans = p.loans.filterIndexed { k, _ -> k != i },
            prepayOnce = p.prepayOnce.filter { it.loan != i }.map { if (it.loan > i) it.copy(loan = it.loan - 1) else it },
            overrides = shiftLoanKeys(p.overrides, i))
    }

    /**
     * Новые условия карты [name] с даты [from] (задача №14, как «изменить с даты» у кредита): ставка после льготы, минимальный платёж,
     * ставка снятия. Старая запись заканчивается, новая начинается с даты; прошлые проценты не меняются:
     * дата не раньше сегодняшнего дня [today] (как в форме), иначе ошибка.
     */
    fun changeCardFrom(p: Profile, name: String, from: Date, today: Date, rateBp: Int? = null, minPctBp: Int? = null, minFixed: Kop? = null, cashRateBp: Int? = null): Profile {
        require(from >= today) { "условия карты «$name»: дата $from раньше сегодняшнего дня $today, прошлое не меняется" }
        val t = p.accounts.firstOrNull { it.name == name && it.kind == Account.Kind.CARD }?.card ?: return p
        return setCardTerms(p, name, t.changedFrom(from, rateBp, minPctBp, minFixed, cashRateBp))
    }

    /** Убрать запись условий карты с даты [from] (будущую смену, которая не подтвердилась); запись не позже [today] уже действует, её не убрать. */
    fun removeCardChange(p: Profile, name: String, from: Date, today: Date): Profile {
        require(from > today) { "условия карты «$name»: запись с $from уже действует, прошлое не меняется" }
        val t = p.accounts.firstOrNull { it.name == name && it.kind == Account.Kind.CARD }?.card ?: return p
        return setCardTerms(p, name, t.withoutChangeFrom(from))
    }

    /** Ключи правок с номером кредита: отметки удалённого кредита [i] убрать, у следующих номер уменьшить на один. */
    private fun shiftLoanKeys(o: Map<String, Kop>, i: Int): Map<String, Kop> {
        val out = LinkedHashMap<String, Kop>()
        for ((k, v) in o) {
            val m = Regex("^(done:(?:loan|prepay)):(\\d+)@(.*)$").find(k)
            if (m == null) { out[k] = v; continue }
            val n = m.groupValues[2].toInt()
            when {
                n == i -> Unit
                n > i -> out["${m.groupValues[1]}:${n - 1}@${m.groupValues[3]}"] = v
                else -> out[k] = v
            }
        }
        return out
    }
}
