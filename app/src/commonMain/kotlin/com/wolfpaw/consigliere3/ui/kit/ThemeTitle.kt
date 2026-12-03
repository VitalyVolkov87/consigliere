package com.wolfpaw.consigliere3.ui.kit

import com.wolfpaw.consigliere3.core.model.ThemeKind

/**
 * Подпись темы одна на всё приложение: в настройках и в вопросе мастера одни и те же слова.
 *
 * Двух мест с подписями быть не должно: человек ищет выбор светлой темы по слову «Светлая»,
 * а не по имени поля в файле. Те же три слова предлагает мастер (`B-142`).
 */
fun themeTitle(kind: ThemeKind): String = when (kind) {
    ThemeKind.SYSTEM -> "Как в системе"
    ThemeKind.LIGHT -> "Светлая"
    ThemeKind.DARK -> "Тёмная"
}
