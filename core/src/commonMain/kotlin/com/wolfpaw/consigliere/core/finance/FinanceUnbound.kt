package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.OneOff
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Один вид сущностей без счёта: «Работа», «Платежи», «Кредиты» и число записей.
 *
 * Названия видов здесь, а не на экране: сводку читают и лист счетов, и отчёт волны, а два списка
 * названий разошлись бы по словам.
 */
data class FinanceUnboundKind(val title: String, val count: Int)

/**
 * Сводка «Без счёта»: что в профиле не привязано к счёту (решение владельца 29.11, `B-115`).
 *
 * Правило владельца: каждая сущность привязана к счёту, а непривязанное идёт в счёт «Без счёта».
 * Здесь считается вторая половина: сколько записей человек ещё не привязал и каких именно видов.
 * Денег сводка не считает и денег не двигает: это подсказка, что привязать.
 *
 * Почему только число, а не остаток: деньги это одна общая сумма, а не сумма по счетам
 * (решение владельца 21.11, FIN-MONEY-AGGREGATE). Оценки счетов уже разносят непривязанное
 * по счетам пропорционально, и второй остаток «Без счёта» рядом с ними показал бы одни и те же
 * деньги дважды. Свой остаток у счёта «Без счёта» появится тогда, когда владелец потребует счёт
 * у дохода (`B-136`): тогда старые записи переедут в него шагом миграции, а не по догадке экрана.
 *
 * Пустые виды в [parts] не попадают: человек видит только то, что действительно не привязано.
 */
data class FinanceUnbound(val parts: List<FinanceUnboundKind>) {
    /** Сколько всего записей без счёта. */
    val count: Int get() = parts.sumOf { it.count }

    /** Привязывать нечего: все записи уже знают свой счёт. */
    val empty: Boolean get() = count == 0
}

/**
 * Разовая операция знает свой счёт: трата и погашение карты берут деньги со счёта, разовый доход
 * приходит на счёт. У разовой досрочки свой счёт сильнее счёта кредита, а без него она идёт со счёта
 * кредита: этот же счёт видит расчёт. Пустое поле значит «из общей суммы».
 */
fun OneOff.linkedAccount(profile: Profile): AccountId? = when (kind) {
    OneOffKind.INCOME -> to
    OneOffKind.PREPAY -> account ?: loan?.let { id -> profile.loans.firstOrNull { it.id == id }?.account }
    OneOffKind.SPEND, OneOffKind.CARD_PAY -> account
}

/**
 * Привязать разовую запись к счёту по правилу её вида: доход меняет счёт получения, остальные
 * виды меняют счёт списания. Поле выбирается здесь, чтобы экран привязки не правил не тот счёт.
 */
fun OneOff.bindAccount(account: AccountId): OneOff = when (kind) {
    OneOffKind.INCOME -> copy(to = account)
    OneOffKind.SPEND, OneOffKind.PREPAY, OneOffKind.CARD_PAY -> copy(account = account)
}

/**
 * Разовые записи, у которых ещё не выбран счёт. Один список для сводки и экрана привязки.
 * Записи до начала плана в расчёт не входят ([FinanceOneOffsTest]): спрашивать для них счёт
 * нечего, иначе старые доходы 2025 года висят в «Без счёта» без единого влияния на числа.
 */
fun financeUnboundOneOffs(profile: Profile): List<OneOff> =
    profile.oneOffs.filter { it.date >= profile.startDate && it.linkedAccount(profile) == null }

/**
 * Доходы, у которых на месяц [ym] нет счёта: его мог задать не только базовый параметр, но и
 * история изменений. Смотрим тот же `accountOn`, что и расчёт: будущая запись не скрывает
 * отсутствие счёта сегодня, а уже начавшая действовать привязка не просит привязать снова.
 */
fun financeUnboundIncomes(profile: Profile, ym: YearMonth = profile.startDate.ym): List<IncomeSource> =
    profile.incomes.filter { it.accountOn(ym) == null }

/** Сводка «Без счёта» по профилю: работы, доходы, пенсии, платежи, кредиты, цели, разовые и вычет. */
fun financeUnboundOf(profile: Profile, ym: YearMonth = profile.startDate.ym): FinanceUnbound {
    val parts = listOf(
        FinanceUnboundKind("Работа", profile.jobs.count { it.account == null }),
        FinanceUnboundKind("Доходы", financeUnboundIncomes(profile, ym).size),
        FinanceUnboundKind("Пенсии", profile.pensions.count { it.account == null }),
        FinanceUnboundKind("Платежи", profile.bills.count { it.account == null }),
        FinanceUnboundKind("Кредиты", profile.loans.count { it.account == null }),
        FinanceUnboundKind("Цели", profile.goals.count { it.account == null }),
        FinanceUnboundKind("Разовые", financeUnboundOneOffs(profile).size),
        // Вычет считается, только когда он включён: выключенный ничего не приносит и привязывать нечего.
        FinanceUnboundKind("Вычет", if (profile.deduction.enabled && profile.deduction.account == null) 1 else 0),
    )
    return FinanceUnbound(parts.filter { it.count > 0 })
}
