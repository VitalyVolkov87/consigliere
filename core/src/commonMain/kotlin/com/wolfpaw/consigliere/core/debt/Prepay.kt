package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.PrepayEffect

/**
 * Куда может уйти досрочка: кредит по идентификатору или долг карты по идентификатору счёта.
 * Ссылка по идентификатору, а не по номеру в списке: перестановка и удаление кредитов не меняют адресата денег.
 */
sealed interface DebtRef {
    data class OfLoan(val id: LoanId) : DebtRef
    data class OfCard(val id: AccountId) : DebtRef
}

/**
 * Порядок досрочки (FIN-PAYOFF-STRATEGY). Он же решает, кому достанутся платежи уже закрытых кредитов:
 * деньги освободившегося платежа идут по тому же порядку, что и досрочка (снежный ком).
 */
enum class PrepayStrategy {
    /** Сначала дорогие: у кого ставка выше. */
    RATE,

    /** Сначала маленькие: у кого остаток меньше - закрыть как можно больше долгов. */
    SMALL,

    /** Быстрее освободить платёж: у кого остаток меньше всего раз больше платежа. */
    FREE,

    /** Свой порядок: как человек перетащил кредиты в списке. */
    CUSTOM,
    ;

    companion object {
        /** Стратегия из настроек профиля ([com.wolfpaw.consigliere.core.model.Profile.strategy]). */
        fun parse(s: String): PrepayStrategy = when (s) {
            "rate" -> RATE
            "small" -> SMALL
            "free" -> FREE
            else -> CUSTOM
        }

        /** Значение для хранения в профиле. */
        fun key(s: PrepayStrategy): String = when (s) {
            RATE -> "rate"
            SMALL -> "small"
            FREE -> "free"
            CUSTOM -> "custom"
        }
    }
}

/**
 * Разовая досрочка по дате: сумма или полное погашение.
 * [full] - «погасить полностью»: сумма не хранится числом, а каждый раз считается остатком на эту дату.
 * Поэтому смена ставки или платежа не оставляет устаревшую сумму, а «полностью погасить к дате» пересчитывается
 * вместе с условиями (требование владельца, пункт 27).
 * [effect]: что уменьшает досрочка, срок ([PrepayEffect.TERM], платёж прежний) или платёж
 * ([PrepayEffect.PAYMENT], срок прежний).
 * [account]: счёт, с которого уходит эта досрочка; null значит счёт кредита.
 */
data class OncePrepay(
    val id: String,
    val date: Date,
    val loan: LoanId,
    val amount: Kop = Kop(0),
    val full: Boolean = false,
    val effect: PrepayEffect = PrepayEffect.TERM,
    val account: AccountId? = null,
) {
    init { require(full || amount.v > 0) { "разовая досрочка без суммы и без полного погашения: $id" } }
}

/**
 * Правила досрочки целиком: ежемесячная сумма, с какого месяца она идёт, месяцы без досрочки,
 * разовые погашения по датам и порядок долгов.
 */
data class PrepayPlan(
    val monthly: Kop = Kop(0),
    /** С этого месяца досрочка идёт; null - с начала плана. */
    val from: YearMonth? = null,
    /** Месяцы без досрочки: в них не идут ни сумма, ни платежи закрытых кредитов (разовые идут). */
    val skip: Set<YearMonth> = emptySet(),
    /**
     * Потолок досрочки по месяцам: политика «резать досрочку» оставляет часть, на которую хватает денег,
     * вместо полного пропуска месяца. Пусто значит без ограничения.
     */
    val cap: Map<YearMonth, Kop> = emptyMap(),
    val once: List<OncePrepay> = emptyList(),
    val strategy: PrepayStrategy = PrepayStrategy.CUSTOM,
    /** Свой порядок; кого не назвали - идут следом в порядке списка. */
    val custom: List<DebtRef> = emptyList(),
    /**
     * Остаток месяца по политике `PREPAY` (FIN-REMAINDER): своя сумма на каждый месяц сверх
     * [monthly]. Раскладывается по тому же порядку долгов и не больше остатка долга.
     */
    val remainder: Map<YearMonth, Kop> = emptyMap(),
    /**
     * Сумма стратегии «Цели» по конкретным кредитам: месяц и адресат. Состав очереди важнее
     * общего порядка стратегии: деньги идут названному кредиту, остаток не утекает постороннему.
     * Банковский минимум и день досрочки те же, что у остальных досрочек.
     */
    val assigned: Map<YearMonth, Map<LoanId, Kop>> = emptyMap(),
    /**
     * Снежный ком (ответ владельца 05.12): платёж закрытого кредита идёт в досрочку следующего.
     * По умолчанию включён: так считалась книга владельца.
     */
    val snowball: Boolean = true,
    /**
     * Куда идёт освободившийся платёж при выключенном снежном коме: в накопления (true)
     * или остаётся свободным на счёте (false). Действует только при `snowball = false`.
     */
    val freedToSavings: Boolean = true,
    /**
     * День месяца, в который идёт регулярная досрочка (решение владельца 28.11, `B-42`).
     * В коротком месяце берётся последний день, как у дня платежа. Прошлое не пересчитывается:
     * день меняет будущие движения денег, а не уже случившиеся. Свой день кредита
     * (`Loan.prepayDay`) сильнее этого значения.
     */
    val day: Int = 20,
    /**
     * Наименьшая частичная досрочка, которую принимает банк (решение владельца 28.11, `B-42`).
     * Меньшая сумма в этот месяц не платится и остаётся на счёте; полное закрытие долга
     * разрешено всегда, даже если остаток меньше минимума. Ноль значит «минимума нет».
     */
    val minimum: Kop = Kop(0),
    /**
     * Что уменьшает регулярная досрочка (решение владельца 28.11, `B-44`): срок ([PrepayEffect.TERM],
     * платёж прежний) или платёж ([PrepayEffect.PAYMENT], срок прежний). То же правило, что у разовой.
     */
    val effect: PrepayEffect = PrepayEffect.TERM,
) {
    init {
        require(monthly.v >= 0) { "ежемесячная досрочка не может быть отрицательной" }
        require(once.map { it.id }.toSet().size == once.size) { "разовые досрочки с одинаковым идентификатором" }
        require(remainder.values.all { it.v >= 0L }) { "остаток месяца не бывает отрицательным" }
        require(day in 1..31) { "день досрочки - от 1 до 31, а не $day" }
    }

    /** День регулярной досрочки в месяце [ym] у кредита: свой день сильнее общего. */
    fun dayIn(loan: Loan, ym: YearMonth): Date {
        val own = loan.prepayDayOn(ym.first)
        return ym.day(if (own in 1..31) own else day)
    }

    /** Общий день досрочки месяца: по нему идут месяцы без своего дня и проверка прошлого. */
    fun commonDayIn(ym: YearMonth): Date = ym.day(day)

    /** В этом месяце ежемесячной досрочки нет: раньше [from] или месяц в списке пропусков. */
    fun noPrepay(ym: YearMonth): Boolean = (from != null && ym < from) || ym in skip
}

/**
 * Долг вне списка кредитов, который встаёт в очередь досрочки наравне с ними: снятие с карты без льготы
 * (FIN-CARD-CASH). Своего платежа у него нет, поэтому в порядке «быстрее освободить платёж» он последний.
 */
interface QueueDebt {
    val ref: DebtRef

    /** Годовая ставка для порядка «сначала дорогие». */
    val rateBp: Bp

    /** Размер долга для порядка «сначала маленькие». */
    val size: Kop

    /** Сколько можно погасить в месяце [ym] (в день досрочки). Ноль - гасить нечего. */
    fun room(ym: YearMonth): Kop

    /** Досрочка [x] месяца [ym] отдана этому долгу: возвращает внесённое, остаток бюджета идёт следующему. */
    fun repay(ym: YearMonth, x: Kop): Kop
}

/**
 * Порядок кредитов внутри группы (решение владельца 09.12, `B-403`).
 *
 * null и незнакомое значение значат порядок состава: кредиты гасятся так, как записаны в группу.
 * Своя стратегия меняет только порядок внутри группы; за её состав деньги не уходят ни при какой
 * стратегии. Кредит, которого нет в профиле, из порядка выпадает: группа не обещает чужих денег.
 */
fun queueOrder(queue: LoanQueue, loans: List<Loan>): List<LoanId> {
    val own = loans.filter { it.id in queue.loans }
    val strategy = when (queue.strategy) {
        "rate" -> PrepayStrategy.RATE
        "small" -> PrepayStrategy.SMALL
        "free" -> PrepayStrategy.FREE
        // Порядок состава и всё незнакомое: как записано, так и гасится.
        else -> return queue.loans.filter { id -> own.any { it.id == id } }
    }
    return prepayOrder(own, PrepayPlan(strategy = strategy))
        .mapNotNull { (it as? DebtRef.OfLoan)?.id }
        .filter { it in queue.loans }
}

/**
 * Порядок досрочки (FIN-PAYOFF-STRATEGY) по идентификаторам. [anchor] - месяц, на который считается ставка
 * для «сначала дорогие»: ставка берётся по условиям на день платежа этого месяца, а не по изначальной.
 */
fun prepayOrder(
    loans: List<Loan>,
    plan: PrepayPlan,
    debts: List<QueueDebt> = emptyList(),
    anchor: YearMonth? = null,
): List<DebtRef> {
    val refs = loans.map { DebtRef.OfLoan(it.id) } + debts.map { it.ref }
    val rate = HashMap<DebtRef, Int>()
    val size = HashMap<DebtRef, Long>()
    val pay = HashMap<DebtRef, Long>()
    loans.forEach { l ->
        val r = DebtRef.OfLoan(l.id)
        rate[r] = (anchor?.let { m -> l.rateAt(m.day(l.day)) } ?: l.rateBp).v
        size[r] = l.balance.v
        pay[r] = l.payment.v
    }
    debts.forEach { d ->
        rate[d.ref] = d.rateBp.v
        size[d.ref] = d.size.v
    }
    return when (plan.strategy) {
        PrepayStrategy.RATE -> refs.sortedByDescending { rate[it] ?: 0 }
        PrepayStrategy.SMALL -> refs.sortedBy { size[it] ?: Long.MAX_VALUE }
        // Месяцев платежа до закрытия, умноженных на 1000: целые числа, чтобы сравнение не зависело от округления.
        PrepayStrategy.FREE -> refs.sortedBy { r ->
            val p = pay[r] ?: 0L
            if (p > 0L) (size[r] ?: 0L) * 1000L / p else Long.MAX_VALUE
        }
        PrepayStrategy.CUSTOM -> {
            val named = plan.custom.filter { it in refs }.distinct()
            named + refs.filter { it !in named }
        }
    }
}
