package com.wolfpaw.consigliere.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Цвета метки счёта (ответ владельца 06.12, `B-333`).
 *
 * В профиле хранится номер цвета, а сам цвет берётся отсюда: в тёмной и светлой теме
 * метка остаётся читаемой, а старые номера не поедут, пока порядок списка не меняется.
 * Номер 0 значит «метки нет».
 */
internal val AccountMarkColors: List<Color> = listOf(
    Color(0xFF2F6FED),
    Color(0xFF1E9E6A),
    Color(0xFFD9822B),
    Color(0xFF8E5BD9),
    Color(0xFFD9485F),
    Color(0xFF2AA3B8),
    Color(0xFFB8860B),
    Color(0xFF6B7280),
)

/** Цвет метки по номеру: ноль значит «нет метки», тогда возвращается null. */
internal fun accountMarkColor(index: Int): Color? = AccountMarkColors.getOrNull(index - 1)

/**
 * Цвет буквы метки: тёмная на светлом фоне, белая на тёмном (`B-491`).
 *
 * Белая буква на всех восьми цветах давала контраст 2,93…3,41 при пороге 4,5. Порог яркости 0,19
 * выбран по формуле контраста: ниже него читается белая, выше тёмная. Проверяет
 * `AccountMarkContrastTest`.
 */
internal fun accountMarkTextColor(bg: Color): Color =
    if (bg.luminance() >= 0.19f) Color(0xFF0E1114) else Color(0xFFFFFFFF)
