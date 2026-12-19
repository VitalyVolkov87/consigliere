package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.model.Profile
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Чтение файла для переноса профиля (`D5`, `D6`).
 *
 * Выгрузка из приложения это один самодостаточный файл: записи лежат внутри профиля, кодировка
 * всегда UTF-8. Чужая кодировка, битые байты и ссылка на внешний журнал здесь отказ, а не
 * молчаливая замена на U+FFFD или обнуление записей.
 */

/** Байты в UTF-8 строго: чужая кодировка и битые байты это отказ, а не U+FFFD. */
fun decodeUtf8Strict(bytes: ByteArray): String = try {
    StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (e: CharacterCodingException) {
    throw IllegalArgumentException("файл не в кодировке UTF-8", e)
}

/**
 * Файл переноса целиком: строгая кодировка, отказ от внешнего журнала и сохранённые имя с номером.
 * Имя и номер нужны, чтобы импорт назывался так же, как экспортированный профиль (`B-658`).
 */
fun decodeFileForTransfer(bytes: ByteArray): ProfileFile {
    val file = ProfileCodec.decode(decodeUtf8Strict(bytes))
    if (file.opsJournal.isNotBlank()) throw JournalNotPortableException(file.opsJournal)
    return file
}

/** Профиль из файла переноса: строгая кодировка и отказ от ссылки на внешний журнал. */
fun decodeProfileForTransfer(bytes: ByteArray): Profile = decodeFileForTransfer(bytes).profile
