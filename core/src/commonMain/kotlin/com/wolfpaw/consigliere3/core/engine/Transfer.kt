package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.rateFor
import com.wolfpaw.consigliere3.core.transferBreakdown
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.OpId
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.model.SeriesAmountMode
import com.wolfpaw.consigliere3.core.series.SeriesEntry

/**
 * Перевод между своими счетами и то, что он делает с деньгами.
 *
 * Раньше перевод жил только в дневнике: человек видел запись, а свободные деньги и накопления
 * не двигались. Теперь движение считается по самой записи перевода, а не по её тексту: у записи
 * есть идентификатор, счёт-источник, счёт-получатель и дата. Поэтому пересчёт профиля даёт то же
 * число, а две разные записи с одинаковой подписью это два разных перевода.
 *
 * Что меняется:
 * - с обычного счёта на счёт с галочкой накоплений: свободные деньги уменьшаются, накопления растут;
 * - обратно: накопления уменьшаются, свободные деньги растут;
 * - между двумя обычными счетами: свободные деньги не меняются;
 * - между двумя накоплениями: накопления не меняются;
 * - между разными валютами: списание и зачисление по курсу на дату перевода, разница остаётся
 *   строкой «разница курса», деньги из воздуха не появляются.
 *
 * Зачисленная сумма хранится и в валюте получателя ([creditedMinor]), и в рублях ([credited]);
 * списанное только в рублях ([debited]): сумма списания и так стоит в самой записи дневника.
 * В план и в суммы входят рублёвые.
 */
data class TransferMove(
    val id: OpId,
    val date: Date,
    val from: AccountId,
    val to: AccountId,
    /** Зачислено на счёт-получатель, в валюте этого счёта. */
    val creditedMinor: Kop,
    /** Рублёвый эквивалент списанного по курсу на день перевода. */
    val debited: Kop,
    /** Рублёвый эквивалент зачисленного по курсу на день перевода. */
    val credited: Kop,
    /** Изменение свободных денег: минус значит, что деньги ушли из свободных. */
    val free: Kop,
    /** Разница курса: столько рублей съело округление при переводе между валютами. */
    val difference: Kop,
    /** Валюты счетов разные: перевод шёл по курсу, и у него бывает разница курса. */
    val cross: Boolean = false,
    /** Получатель это кредитная карта: её остаток не растёт, платёж уменьшает долг в графике карты. */
    val toCard: Boolean = false,
) {
    /** Изменение остатка счёта от перевода: у источника минус, у получателя плюс, у карты ноль. */
    fun balanceMove(account: AccountId): Kop = when {
        account == from -> Kop(-debited.v)
        account == to && !toCard -> credited
        else -> Kop(0)
    }
}

/**
 * Все переводы профиля по возрастанию даты. Считается из записей дневника, поэтому повторный
 * расчёт не применяет эффект второй раз: у каждой записи свой идентификатор, и он даёт одну строку.
 *
 * Запись, которая не считается, пропускается молча и без выдуманных чисел: счёта нет в профиле,
 * получатель совпадает с источником, суммы нет, курса нет вовсе. Курс, который есть, но позже даты,
 * берётся самый ранний: так же считает показ перевода при записи.
 */
fun transferMoves(profile: Profile): List<TransferMove> {
    if (profile.ops.none { it.kind == OpKind.TRANSFER }) return emptyList()
    val byId = profile.accounts.associateBy { it.id }
    return profile.ops
        .filter { it.kind == OpKind.TRANSFER }
        .mapNotNull { op ->
            val target = op.to?.let { byId[it] } ?: return@mapNotNull null
            val source = byId[op.account] ?: return@mapNotNull null
            if (source.id == target.id) return@mapNotNull null
            val amount = Kop(kotlin.math.abs(op.amount.v))
            if (amount.v == 0L) return@mapNotNull null
            // Счёт в валюте без курса не входит в суммы (FIN-RATE), поэтому и перевод с ним не считается.
            if (rateFor(profile.rates, source.currency, op.date).missing) return@mapNotNull null
            if (rateFor(profile.rates, target.currency, op.date).missing) return@mapNotNull null
            val cut = transferBreakdown(source, target, amount, profile.rates, op.date) ?: return@mapNotNull null
            val fromSavings = source.savings
            val toSavings = target.savings
            val isCard = target.kind == com.wolfpaw.consigliere3.core.model.Account.Kind.CREDIT_CARD
            val free = when {
                // Из накоплений в свободные: вернулось зачисленное, ушло списанное.
                fromSavings && !toSavings -> cut.rubCredited
                // Из свободных в накопления: свободных стало меньше ровно на списанное.
                !fromSavings && toSavings -> Kop(-cut.rubDebited.v)
                // На кредитную карту: деньги ушли из свободных, долг карты уменьшился на зачисленное.
                isCard -> Kop(-cut.rubDebited.v)
                // Внутри одного котла: меняется только разница курса, её съело округление.
                else -> Kop(cut.rubCredited.v - cut.rubDebited.v)
            }
            TransferMove(
                id = op.id,
                date = op.date,
                from = source.id,
                to = target.id,
                creditedMinor = cut.credited,
                debited = cut.rubDebited,
                credited = cut.rubCredited,
                free = free,
                difference = cut.difference,
                cross = cut.cross,
                toCard = isCard,
            )
        }
        .sortedWith(compareBy({ it.date }, { it.id.v }))
}

/**
 * Переводы по расписанию (решение владельца 02.12, пункт 17).
 *
 * Серия перевода это такой же перевод между своими счетами, как записанный человеком: общая сумма
 * денег не меняется, у источника тает, у получателя растёт, а в накопления и из накоплений работает
 * то же правило. Второго расчёта нет: сборка движения одна на запись и на серию.
 *
 * Сумма [SeriesAmountMode.COVER_SHORTFALL] считается по остаткам и датам: самый низкий остаток
 * получателя внутри окна от дня перевода до конца месяца, не больше свободного остатка источника
 * в день перевода. Переводы этой же серии в остаток не входят, иначе сумма зависела бы от себя.
 * Считает её движок: здесь только сборка движения из готовой суммы.
 */
/**
 * Одно движение перевода из любых условий: записи, серии или расчёта «покрыть нехватку».
 *
 * null значит «считать нечего»: счёта нет, получатель совпал с источником, суммы нет, курса нет.
 * [amount] передаётся в мелких единицах счёта-источника: так хранит сумму запись дневника.
 * Сумма в рублях (серия и покрытие нехватки) идёт через [transferMoveOfRub], и пересчёт там один.
 * Второй сборки движения в приложении нет: этим путём идут и записанные переводы, и расписание.
 */
internal fun transferMoveOf(
    profile: Profile,
    id: OpId,
    date: Date,
    from: AccountId,
    to: AccountId,
    amount: Kop,
): TransferMove? {
    val byId = profile.accounts.associateBy { it.id }
    val target = byId[to] ?: return null
    val source = byId[from] ?: return null
    if (source.id == target.id) return null
    val sum = Kop(kotlin.math.abs(amount.v))
    if (sum.v == 0L) return null
    if (rateFor(profile.rates, source.currency, date).missing) return null
    if (rateFor(profile.rates, target.currency, date).missing) return null
    val cut = transferBreakdown(source, target, sum, profile.rates, date) ?: return null
    val fromSavings = source.savings
    val toSavings = target.savings
    val isCard = target.kind == com.wolfpaw.consigliere3.core.model.Account.Kind.CREDIT_CARD
    val free = when {
        fromSavings && !toSavings -> cut.rubCredited
        !fromSavings && toSavings -> Kop(-cut.rubDebited.v)
        isCard -> Kop(-cut.rubDebited.v)
        else -> Kop(cut.rubCredited.v - cut.rubDebited.v)
    }
    return TransferMove(
        id = id,
        date = date,
        from = source.id,
        to = target.id,
        creditedMinor = cut.credited,
        debited = cut.rubDebited,
        credited = cut.rubCredited,
        free = free,
        difference = cut.difference,
        cross = cut.cross,
        toCard = isCard,
    )
}

fun seriesTransferMoves(profile: Profile, entries: List<SeriesEntry>): List<TransferMove> =
    entries
        // Сумма «покрыть нехватку» считается в плане: она зависит от обязательств месяца,
        // а здесь их ещё нет. Сюда идут только переводы с фиксированной суммой.
        .filter { it.kind == OpKind.TRANSFER && it.to != null && it.mode == SeriesAmountMode.FIXED }
        .mapNotNull { e ->
            // Сумма серии хранится в рублях: так её вводит и показывает человек. Разбор перевода
            // работает в мелких единицах источника, поэтому пересчёт ровно один и вниз.
            transferMoveOfRub(profile, OpId(e.ref), e.date, e.account, e.to ?: return@mapNotNull null, e.amount)
        }
        .sortedWith(compareBy({ it.date }, { it.id.v }))

/**
 * Перевод из суммы в рублях: серия и покрытие нехватки хранят рубли, а разбор перевода работает
 * в мелких единицах счёта-источника. Пересчёт один и вниз: списание не больше названной суммы.
 * null значит, что курс не задан или сумма не помещается в Long.
 */
internal fun transferMoveOfRub(
    profile: Profile,
    id: OpId,
    date: Date,
    from: AccountId,
    to: AccountId,
    rub: Kop,
): TransferMove? {
    val source = profile.accounts.firstOrNull { it.id == from } ?: return null
    val fx = rateFor(profile.rates, source.currency, date)
    if (fx.missing) return null
    val minor = fx.minorFloor(rub)
    if (minor.v <= 0L) return null
    return transferMoveOf(profile, id, date, from, to, minor)
}
