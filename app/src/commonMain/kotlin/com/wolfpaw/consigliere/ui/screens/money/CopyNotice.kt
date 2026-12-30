package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.ui.kit.Kit
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle

/**
 * «Профиль прочитан из копии от 29.11.26» (решение владельца 30.11, `B-158` и `B-199`).
 *
 * До волны 87 приложение молча подменяло основной файл дневной копией: человек видел старые числа
 * и не знал, что работает не со своим файлом, а с копией за прошлое число. Теперь сказано словами,
 * от какого числа копия, и основной файл не трогается, пока человек не нажмёт «Сделать основным».
 *
 * Записи при этом не теряются: они идут в ту же копию, из которой профиль прочитан.
 */
@Composable
internal fun CopyNotice(name: String, onPromote: () -> String?) {
    var problem by remember(name) { mutableStateOf<String?>(null) }
    KitCard(Modifier.testTag("money-copy-notice")) {
        KitTitle("Профиль прочитан из копии")
        KitLabel(copyNoticeText(name))
        KitButton(
            "Сделать основным",
            Modifier.testTag("money-copy-promote"),
            description = "Сделать копию основным файлом профиля",
        ) { problem = onPromote() }
        problem?.let { KitLabel(it, color = Kit.Danger) }
    }
}

/**
 * Слова о копии: от какого числа она и что с записями.
 *
 * Имя дневной копии это дата (`2026-11-29.json`), у `.bak` даты в имени нет: там честно сказано
 * «предыдущая версия», а не выдуманное число.
 */
internal fun copyNoticeText(name: String): String {
    val day = backupStamp(name)
    val head = if (day != null) {
        "Основной файл не читается, показана копия от " + day + "."
    } else {
        "Основной файл не читается, показана предыдущая версия профиля."
    }
    return head + " Записи сохраняются в неё, ваш основной файл не тронут."
}

/** Дата копии из её имени: 2026-11-29.json даёт «29.11.26», у остальных даты нет. */
internal fun backupStamp(name: String): String? {
    val base = name.removeSuffix(".json")
    val parts = base.split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    fun two(v: Int): String = v.toString().padStart(2, '0')
    return two(d) + "." + two(m) + "." + two(y % 100)
}
