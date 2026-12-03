package com.wolfpaw.consigliere3.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Напоминание о сверке остатков: включено или выключено.
 *
 * Общий код не знает про Android, поэтому будильник ставит и снимает платформа через [onChange].
 * Состояние живёт здесь: экран настроек и вход в приложение смотрят на одно значение, и выключенное
 * напоминание не возвращается после перезапуска. По умолчанию включено: так приложение ведёт себя
 * с первого запуска, и человек ничего не настраивает, чтобы получать напоминание.
 */
object ReminderSettings {
    var enabled: Boolean by mutableStateOf(true)
        private set

    /** Порог: через сколько дней без сверки напоминать. По умолчанию семь, как в спецификации. */
    var days: Int by mutableStateOf(DEFAULT_DAYS)
        private set

    /** Время напоминания: минуты от полуночи. По умолчанию 10:00, как было до выбора времени. */
    var minuteOfDay: Int by mutableStateOf(DEFAULT_TIME)
        private set

    /**
     * Показывать суммы в напоминаниях (решение владельца 29.11, `B-129`).
     *
     * По умолчанию да: так приложение вело себя до настройки, и человек ничего не включает.
     * Выключенная, настройка убирает деньги из текста уведомления, но оставляет вид и название:
     * сумму на экране блокировки видит любой, кто взял телефон.
     */
    var showAmounts: Boolean by mutableStateOf(true)
        private set

    private var onChange: ((Boolean) -> Unit)? = null
    private var onChangeDays: ((Int) -> Unit)? = null
    private var onChangeTime: ((Int) -> Unit)? = null
    private var onChangeAmounts: ((Boolean) -> Unit)? = null

    /** Подстановка с платформы: сохранённое значение и обработчик переключения. */
    fun bind(current: Boolean, onChange: (Boolean) -> Unit) {
        enabled = current
        this.onChange = onChange
    }

    /** Подстановка порога: сохранённые дни и обработчик выбора. */
    fun bindDays(currentDays: Int, onChangeDays: (Int) -> Unit) {
        days = currentDays.coerceIn(MIN_DAYS, MAX_DAYS)
        this.onChangeDays = onChangeDays
    }

    /** Выбрать порог. Значение вне разумных границ подтягивается к ближней. */
    fun chooseDays(value: Int) {
        val next = value.coerceIn(MIN_DAYS, MAX_DAYS)
        if (next == days) return
        days = next
        onChangeDays?.invoke(next)
    }

    const val DEFAULT_DAYS = 7
    const val MIN_DAYS = 1
    const val MAX_DAYS = 90

    /**
     * Подстановка времени: сохранённые минуты и обработчик выбора. Время одно на все напоминания:
     * человек выбирает, когда ему удобно смотреть на телефон, а не отдельно для каждого вида.
     */
    fun bindTime(current: Int, onChangeTime: (Int) -> Unit) {
        minuteOfDay = current.coerceIn(0, LAST_MINUTE)
        this.onChangeTime = onChangeTime
    }

    /** Выбрать время. Значение вне суток подтягивается к ближней границе. */
    fun chooseTime(minute: Int) {
        val next = minute.coerceIn(0, LAST_MINUTE)
        if (next == minuteOfDay) return
        minuteOfDay = next
        onChangeTime?.invoke(next)
    }

    /** Десять утра: время по умолчанию, с него напоминания шли до появления выбора. */
    const val DEFAULT_TIME = 10 * 60

    /** Последняя минута суток: 23:59. */
    const val LAST_MINUTE = 23 * 60 + 59

    /** Что предлагается чипами выбора: утро, день, вечер. */
    val TIMES: List<Int> = listOf(8 * 60, 10 * 60, 12 * 60, 19 * 60, 21 * 60)

    /** Переключить. Повтор того же значения ничего не делает и не дёргает платформу зря. */
    fun set(value: Boolean) {
        if (value == enabled) return
        enabled = value
        onChange?.invoke(value)
    }

    /** Подстановка показа сумм: сохранённый выбор и обработчик переключения. */
    fun bindAmounts(current: Boolean, onChangeAmounts: (Boolean) -> Unit) {
        showAmounts = current
        this.onChangeAmounts = onChangeAmounts
    }

    /** Включить или выключить суммы. Повтор того же выбора платформу не дёргает. */
    fun setAmounts(value: Boolean) {
        if (value == showAmounts) return
        showAmounts = value
        onChangeAmounts?.invoke(value)
    }
}

/** Подпись времени: 08:00, 10:00, 21:05. */
internal fun reminderTimeWord(minute: Int): String =
    (minute / 60).toString().padStart(2, '0') + ":" + (minute % 60).toString().padStart(2, '0')

/** Подпись порога: 3 дня, 7 дней, 14 дней, 30 дней. */
internal fun reminderDaysWord(days: Int): String {
    val tail = days % 100
    val word = when {
        tail in 11..14 -> "дней"
        days % 10 == 1 -> "день"
        days % 10 in 2..4 -> "дня"
        else -> "дней"
    }
    return "$days $word"
}

/**
 * Срок после «больше»: больше 3 дней, больше 21 дня. После «больше» стоит родительный падеж,
 * и для 2-4 он не «дня», а «дней»: «больше трёх дней», а не «больше трёх дня».
 */
internal fun daysSinceWord(days: Int): String {
    val tail = days % 100
    val word = if (days % 10 == 1 && tail != 11) "дня" else "дней"
    return "$days $word"
}
