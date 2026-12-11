package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Разрешение системы на уведомления. На Android 13 и выше без него напоминания молчат:
 * система не показывает их, и обойти это приложение не может (решение владельца 28.11, `B-46`).
 *
 * Ошибка была не в расчёте напоминаний, а здесь: приложение ставило будильник и звало `notify`,
 * но ни разу не спрашивало разрешение. `SecurityException` проглатывалась, и человек видел тишину
 * вместо «платёж завтра» или «сегодня поступление».
 *
 * Общий код не знает про Android, поэтому статус и запрос подставляет платформа, как у [FileTransfer].
 * На Android 12 и ниже разрешение не нужно: платформа сразу говорит «можно».
 */
object Notifications {
    /** Можно ли показывать уведомления. По умолчанию да: до Android 13 вопроса нет. */
    var allowed: Boolean by mutableStateOf(true)
        private set

    /** Платформа просит разрешение у системы. */
    var ask: (() -> Unit)? = null

    /** Был ли запрос: второй раз диалог может не появиться, и человеку нужна подсказка про настройки. */
    var asked: Boolean by mutableStateOf(false)
        private set

    /** Платформа сообщает ответ: при запуске, при возврате и после диалога. */
    fun set(value: Boolean) {
        allowed = value
    }

    /** Попросить разрешение и запомнить, что вопрос уже задавали. */
    fun request() {
        asked = true
        ask?.invoke()
    }
}
