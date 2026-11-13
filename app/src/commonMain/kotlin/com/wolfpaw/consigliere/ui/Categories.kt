package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.wolfpaw.consigliere.core.CatDef
import com.wolfpaw.consigliere.core.CatItem
import com.wolfpaw.consigliere.core.CatLibrary
import com.wolfpaw.consigliere.core.CategoryEdits
import com.wolfpaw.consigliere.core.Flow

/** Категория траты: значок и цвет (по макету «Категории»). */
data class Cat(val icon: String, val color: Color, val name: String)

private fun c(icon: String, hex: Long, name: String) = Cat(icon, Color(hex), name)

private fun CatItem.cat() = Cat(icon, Color(color), name)

/** Библиотека по группам (девять групп макета «Категории»); данные лежат в ядре. */
val CAT_GROUPS: List<Pair<String, List<Cat>>> = CatLibrary.groups.map { g -> g to CatLibrary.items.filter { it.group == g }.map { it.cat() } }

/** Свои категории и правки библиотеки из профиля: нужны, чтобы найти значок и цвет и показать группы для выбора. */
val LocalCats = staticCompositionLocalOf<List<CatDef>> { emptyList() }

/** Группы для выбора категории траты: правки и свои категории учтены, скрытые не показываются. */
fun catGroups(defs: List<CatDef>): List<Pair<String, List<Cat>>> =
    CategoryEdits.items(defs).filterNot { it.hidden }.groupBy { it.group }.map { (g, l) -> g to l.map { it.cat() } }

/** Быстрые плитки в листе «Трата». */
val QUICK_CATS = listOf(c("food", 0xFF4CC38A, "Продукты"), c("cafe", 0xFFF2913F, "Кафе"), c("bus", 0xFF8FA8FF, "Транспорт"), c("home", 0xFFB59BFF, "Дом"),
    c("heart", 0xFFFF6B70, "Здоровье"), c("kid", 0xFFFFC53D, "Дети"), c("shirt", 0xFF0EA5A5, "Одежда"))

/** Быстрые плитки с правками: переименованные показываются под новым именем, скрытые убираются. */
fun quickCats(defs: List<CatDef>): List<Cat> = QUICK_CATS.mapNotNull { q ->
    if (CatLibrary.items.none { it.name == q.name }) q else CategoryEdits.libItem(defs, q.name).let { if (it.hidden) null else it.cat() }
}

private val extra = listOf(c("bus", 0xFF8FA8FF, "Транспорт"), c("home", 0xFFB59BFF, "Дом"), c("heart", 0xFFFF6B70, "Здоровье"), c("kid", 0xFFFFC53D, "Дети"),
    c("shirt", 0xFF0EA5A5, "Одежда"), c("tv", 0xFF8FA8FF, "Техника"), c("more", 0xFF9AA3B2, "Без категории"), c("up", 0xFF4CC38A, "Доход"), c("up", 0xFF4CC38A, "Доход при сверке"),
    c("check", 0xFF9AA3B2, "Сверка"), c("swap", 0xFF8FA8FF, "Перевод"), c("cafe", 0xFFF2913F, "Кафе"), c("food", 0xFF4CC38A, "Продукты"))

/** Значок и цвет категории по имени; скрытые и переименованные находятся тоже, чтобы старые записи не теряли значок. */
fun catOf(name: String, defs: List<CatDef> = emptyList()): Cat =
    CategoryEdits.items(defs).firstOrNull { it.name == name }?.cat() ?: extra.firstOrNull { it.name == name } ?: c("more", 0xFF9AA3B2, name)

/** Фон кружка значка: цвет значка, приглушённый к фону. */
fun tint(color: Color): Color = lerp(C.bg, color, 0.17f)

/** Значок и цвет плановой строки. */
fun flowCat(f: Flow): Cat = when (f.kind) {
    Flow.Kind.INCOME -> when {
        f.title.startsWith("Отпускные") -> c("sun", 0xFF4CC38A, "")
        f.title.startsWith("Зарплата") || f.title.startsWith("Аванс") -> c("bag", 0xFF4CC38A, "")
        else -> c("up", 0xFF4CC38A, "")
    }
    Flow.Kind.PREPAY -> c("bolt", 0xFF8AA2FF, "")
    Flow.Kind.LOAN -> c("bank", 0xFF8AA2FF, "")
    Flow.Kind.GOAL -> c("flag", 0xFFB59BFF, "")
    Flow.Kind.PAYMENT -> when {
        f.title.contains("Интернет", true) -> c("wifi", 0xFF9AA3B2, "")
        f.title.contains("Связь", true) || f.title.contains("телефон", true) -> c("phone", 0xFF9AA3B2, "")
        f.title.startsWith("Налог") -> c("bank", 0xFF9AA3B2, "")
        else -> c("home", 0xFFB59BFF, "")
    }
    Flow.Kind.SPEND -> catOf(f.title)
}
