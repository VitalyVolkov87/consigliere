package com.wolfpaw.consigliere3.core.model

import kotlinx.serialization.Serializable

/**
 * Идентификаторы объектов. Имя счёта, работы или кредита - подпись для человека, а не ключ:
 * переименование не должно менять ни одну связь, а удаление или перестановка не должны ломать чужие ссылки.
 * Это прямая замена прежнему устройству, где счёт искали по названию, а кредит - по номеру в списке.
 */
@Serializable
@JvmInline value class AccountId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class JobId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class LoanId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class BillId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class GoalId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class OpId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class WithholdId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class IncomeId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class PensionId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class ObservationId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class SeriesId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class OneOffId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class ToolId(val v: String) { override fun toString() = v }
@Serializable
@JvmInline value class PortfolioId(val v: String) { override fun toString() = v }

/** Новый идентификатор. В приложении подставляется случайный, в тестах - заданный. */
fun interface IdSource { fun next(prefix: String): String }

/** Идентификаторы для тестов и снимков: последовательные, воспроизводимые. */
class SeqIds(private val prefix: String = "id") : IdSource {
    private var n = 0
    override fun next(prefix: String): String = "$prefix-${this.prefix}-${n++}"
}

/** Номер создания для новых сущностей без отдельного счётчика: время в миллисекундах и счётчик. */
object NewIds {
    private var n = 0L

    /** Уникальный идентификатор: префикс, число и порядковый номер в рамках запуска. */
    fun next(prefix: String): String {
        n += 1
        return prefix + "-" + n
    }
}
