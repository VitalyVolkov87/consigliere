package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.data.SaveOutcome

/**
 * Прочитанная выписка для листа импорта. Ошибка кодировки приходит отдельно от текста:
 * человек должен увидеть предложение пересохранить файл, а не пустой экран.
 */
data class PickedStatement(val name: String, val text: String, val error: String)

/** Текст исхода импорта профиля: замечание после записи это не отказ (`B-710`). */
fun profileImportMessage(outcome: SaveOutcome): String = when (outcome) {
    is SaveOutcome.Saved -> "Профиль заменён из файла"
    is SaveOutcome.SavedWithWarning -> "Профиль заменён из файла. Замечание: " + outcome.message
    is SaveOutcome.Failed -> "Не получилось записать: " + outcome.message
}

/** Импорт записал основной файл: после замечания профиль тоже обязан перечитаться (`B-710`). */
fun profileImportReplaced(message: String): Boolean = message.startsWith("Профиль заменён")

/**
 * Мостик к выбору файла: общий код не знает про Android, поэтому кнопки в настройках зовут эти функции,
 * а платформа их подставляет при запуске. Если подстановки нет (например, на компьютере), кнопки честно
 * говорят, что экспорт недоступен.
 */
object FileTransfer {
    var export: (() -> Unit)? = null
    var import: (() -> Unit)? = null

    /** Выгрузка отчёта: текст и имя файла. null значит платформа не умеет выгружать. */
    var exportCsv: ((String, String) -> Unit)? = null

    /** Импорт выписки из файла Android. Прочитанное кладётся в [statementIncoming]. */
    var importStatement: (() -> Unit)? = null

    /** Выгрузка операций: готовые байты с BOM и имя файла. */
    var exportOps: ((ByteArray, String) -> Unit)? = null

    /** Годовой отчёт для печати: готовая HTML-страница и имя файла. */
    var exportHtml: ((String, String) -> Unit)? = null

    /** Что показать после последнего действия: null значит ничего не делали. */
    var message: String?
        get() = messageState.value
        set(value) { messageState.value = value }

    /**
     * Забрать сообщение: вернуть и очистить (`B-493`).
     *
     * Сообщение общее на приложение, и без очистки оно всплывало на чужом экране: «Выгрузка
     * недоступна» из отчёта появлялась в мастере первого запуска. Забирает тот экран, который
     * сообщение ставил, или тот, где человек его увидел первым.
     */
    fun takeMessage(): String? {
        val text = message
        message = null
        return text
    }

    private val messageState = androidx.compose.runtime.mutableStateOf<String?>(null)

    /** Прочитанная выписка. Лист импорта забирает её и очищает очередь. */
    var statementIncoming: PickedStatement?
        get() = statementState.value
        set(value) { statementState.value = value }

    private val statementState = androidx.compose.runtime.mutableStateOf<PickedStatement?>(null)

    /** Импорт профиля удался: приложению нужно перечитать профиль с диска и показать исход. */
    var onImported: ((String) -> Unit)? = null

    /**
     * Открыт выбор файла Android. Пока он открыт, приложение для системы уходит на паузу, но человек
     * не выходил из приложения: запирать по коду на возврате нельзя.
     */
    var busy: Boolean = false
}
