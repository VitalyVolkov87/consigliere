package com.wolfpaw.consigliere3.core.ser

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.YearMonth
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Дата в файле - текстом «2026-11-01», месяц - «2026-11».
 * Причина: файл человек может открыть и прочитать, а порядок полей в объекте не влияет на смысл.
 * Разбор строгий: кривая дата даёт ошибку чтения, а не тихо превращается в другую.
 */
object DateTextSerializer : KSerializer<Date> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.wolfpaw.consigliere3.core.Date", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Date) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Date = Date.parse(decoder.decodeString())
}

/** Месяц текстом «2026-11»: так же читаемо, как дата. */
object YearMonthTextSerializer : KSerializer<YearMonth> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.wolfpaw.consigliere3.core.YearMonth", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: YearMonth) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): YearMonth {
        val s = decoder.decodeString()
        val p = s.split('-')
        require(p.size == 2) { "месяц не в формате гггг-мм: $s" }
        return YearMonth(p[0].toInt(), p[1].toInt())
    }
}
