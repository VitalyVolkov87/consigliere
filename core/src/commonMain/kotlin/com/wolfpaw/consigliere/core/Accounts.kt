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
            // Кредитка в списке кредитов связана со счётом по имени.
            loans = if (card) p.loans.map { if (it.name == old) it.copy(name = n) else it } else p.loans,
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
        return p.copy(accounts = p.accounts + acc.copy(balance = acc.balance - drift))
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
        )
    }

    /** Вернуть закрытый счёт с нулевым остатком на сегодня. */
    fun reopen(p: Profile, name: String, today: Date): Profile {
        val a = p.closedAccounts.firstOrNull { it.name == name } ?: return p
        return add(p.copy(closedAccounts = p.closedAccounts - a), a.copy(balance = 0), today)
    }

    /** Настройки карты не переписывают историю операций и не затрагивают другие счета. */
    fun setCardTerms(p: Profile, name: String, limit: Kop, graceDays: Int, statementDay: Int,
                     minPaymentBp: Int, postGraceRateBp: Int): Profile {
        require(limit >= 0)
        require(p.accounts.any { it.name == name && it.kind == Account.Kind.CARD })
        return p.copy(accounts = p.accounts.map {
            if (it.name == name && it.kind == Account.Kind.CARD) it.copy(
                limit = limit, graceDays = graceDays, statementDay = statementDay,
                minPaymentBp = minPaymentBp, postGraceRateBp = postGraceRateBp,
            ) else it
        })
    }

    /** Новый лимит кредитки. */
    fun setLimit(p: Profile, name: String, limit: Kop): Profile =
        p.copy(accounts = p.accounts.map { if (it.name == name && it.kind == Account.Kind.CARD) it.copy(limit = limit) else it })
}
