package com.wolfpaw.consigliere.data

/**
 * Чтение номера схемы из начала файла: общее для профиля и черновика мастера.
 * Поле версии идёт первым в разметке, поэтому на файле в тысячи записей полный разбор
 * ради одного числа дороже всего остального чтения.
 */

/** Сколько символов в начале файла хватает на поле версии: дальше идёт сам профиль или черновик. */
internal const val SCHEMA_HEAD_CHARS = 512

internal val schemaVersionInHead = Regex(""""schemaVersion"\s*:\s*(\d{1,6})""")

/** Версия из первых символов файла: дешёвое чтение без разбора. Понимает и сжатый файл, и файл с отступами. */
internal fun headSchemaVersion(text: String): Int? {
    val head = if (text.length > SCHEMA_HEAD_CHARS) text.substring(0, SCHEMA_HEAD_CHARS) else text
    return schemaVersionInHead.find(head)?.groupValues?.get(1)?.toIntOrNull()
}
