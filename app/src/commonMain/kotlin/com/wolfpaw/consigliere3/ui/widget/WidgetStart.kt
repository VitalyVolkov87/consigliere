package com.wolfpaw.consigliere3.ui.widget

/**
 * Что просит открыть виджет на рабочем столе (`B-48`).
 *
 * Значение одно: запись траты. Нажатие на сам виджет открывает приложение как обычно,
 * поэтому «ничего» тоже законный ответ.
 */
enum class StartAction {
    NONE,
    RECORD_SPEND,
}

/**
 * Дополнение к Intent, которым виджет зовёт приложение.
 *
 * Ключ и значение держатся в общем коде, а не в разметке: виджет пишет их, активность читает,
 * и разойтись они не могут. Разбор идёт по точному совпадению: чужой регистр или лишний пробел
 * лист не открывают, иначе любое будущее слово открывало бы запись.
 */
object WidgetStart {
    /** Ключ дополнения в Intent виджета. */
    const val EXTRA_OPEN = "open"

    /** Значение: открыть лист записи траты. */
    const val RECORD_SPEND = "record_spend"
}

/** Разбор дополнения виджета: лист открывает ровно одно значение. */
fun startActionOf(extra: String?): StartAction =
    if (extra == WidgetStart.RECORD_SPEND) StartAction.RECORD_SPEND else StartAction.NONE
