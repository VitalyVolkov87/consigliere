package com.wolfpaw.consigliere3.ui

/**
 * Альбом только для полной таблицы плана (решение владельца 02.12, пункт 11, ответ «А»).
 *
 * Приложение всегда в портрете: `android:screenOrientation` в манифесте. Альбом просит только
 * открытая полная таблица, потому что тридцать полей в портрет не влезают. Возврат в портрет
 * делает закрытие таблицы, а не поворот телефона.
 *
 * Подстановка приходит с платформы, как у настроек и виджета: общего кода про `requestedOrientation`
 * в `commonMain` нет и быть не может.
 */
object Orientation {
    /** Подстановка: true просит альбом, false возвращает портрет. */
    var onLandscape: ((Boolean) -> Unit)? = null

    fun landscape() {
        onLandscape?.invoke(true)
    }

    fun portrait() {
        onLandscape?.invoke(false)
    }
}
