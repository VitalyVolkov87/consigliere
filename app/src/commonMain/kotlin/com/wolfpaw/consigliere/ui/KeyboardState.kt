package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Видна ли системная клавиатура. На Android значение обновляет [AppShell] по WindowInsets;
 * на компьютере и в тестах значение по умолчанию false: мягкой клавиатуры там нет.
 */
val LocalKeyboardVisible = staticCompositionLocalOf { false }

/**
 * Тесный вид листа и скрытие нижних вкладок: только когда поле в фокусе и клавиатура реально видна.
 *
 * Если человек скрыл клавиатуру системной кнопкой «Назад», фокус в поле может остаться,
 * но вкладки и шапка обязаны вернуться. Скрытие по одному фокусу оставляло экран без вкладок
 * до повторного нажатия «Назад» или закрытия листа.
 */
internal fun editingWithKeyboard(focused: Boolean, keyboardVisible: Boolean): Boolean =
    focused && keyboardVisible
