package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.model.OneOff
import com.wolfpaw.consigliere3.core.model.OneOffKind
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Один вид сущностей без счёта: «Работа», «Платежи», «Кредиты» и число записей.
 *
 * Названия видов здесь, а не на экране: сводку читают и лист счетов, и отчёт волны, а два списка
 * названий разошлись бы по словам.
 */
data class UnboundKind(val title: String, val count: Int)

/**
 * Сводка «Без счёта»: что в профиле не привязано к счёту (решение владельца 29.11, `B-115`).
 *
 * Правило владельца: каждая сущность привязана к счёту, а непривязанное идёт в счёт «Без счёта».
 * Здесь считается вторая половина: сколько записей человек ещё не привязал и каких именно видов.
 * Денег сводка не считает и денег не двигает: это подсказка, что привязать.
 *
 * Почему только число, а не остаток: деньги это одна общая сумма, а не сумма по счетам
 * (решение владельца 21.11, FIN-MONEY-AGGREGATE). Оценки счетов уже разносят непривязанное
 * по счетам пропорционально ([accountEstimates]), и второй остаток «Без счёта» рядом с ними
 * показал бы одни и те же деньги дважды. Свой остаток у счёта «Без счёта» появится тогда,
 * когда владелец потребует счёт у дохода (`B-136`): тогда старые записи переедут в него шагом
 * миграции, а не по догадке экрана.
 *
 * Пустые виды в [parts] не попадают: человек видит только то, что действительно не привязано.
 */
data class Unbound(val parts: List<UnboundKind>) {
    /** Сколько всего записей без счёта. */
    val count: Int get() = parts.sumOf { it.count }

    /** Привязывать нечего: все записи уже знают свой счёт. */
    val empty: Boolean get() = count == 0
}

/**
 * Разовая операция знает свой счёт: трата, досрочка и погашение карты берут деньги со счёта,
 * разовый доход приходит на счёт. Пустое поле значит «из общей суммы».
 */
private fun OneOff.hasAccount(): Boolean = when (kind) {
    OneOffKind.INCOME -> to != null
    OneOffKind.SPEND, OneOffKind.PREPAY, OneOffKind.CARD_PAY -> account != null
}

/** Сводка «Без счёта» по профилю: работы, доходы, пенсии, платежи, кредиты, цели, разовые и вычет. */
fun unboundOf(profile: Profile): Unbound {
    val parts = listOf(
        UnboundKind("Работа", profile.jobs.count { it.account == null }),
        UnboundKind("Доходы", profile.incomes.count { it.account == null }),
        UnboundKind("Пенсии", profile.pensions.count { it.account == null }),
        UnboundKind("Платежи", profile.bills.count { it.account == null }),
        UnboundKind("Кредиты", profile.loans.count { it.account == null }),
        UnboundKind("Цели", profile.goals.count { it.account == null }),
        UnboundKind("Разовые", profile.oneOffs.count { !it.hasAccount() }),
        // Вычет считается, только когда он включён: выключенный ничего не приносит и привязывать нечего.
        UnboundKind("Вычет", if (profile.deduction.enabled && profile.deduction.account == null) 1 else 0),
    )
    return Unbound(parts.filter { it.count > 0 })
}
