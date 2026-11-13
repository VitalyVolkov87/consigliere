package com.wolfpaw.consigliere.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.wolfpaw.consigliere.core.Flow

/** Категория траты: значок и цвет (по макету «Категории»). */
data class Cat(val icon: String, val color: Color, val name: String)

private fun c(icon: String, hex: Long, name: String) = Cat(icon, Color(hex), name)

val CAT_GROUPS: List<Pair<String, List<Cat>>> = listOf(
    "Еда" to listOf(c("food", 0xFF4CC38A, "Продукты"), c("cafe", 0xFFF2913F, "Кафе"), c("bag", 0xFFF2913F, "Доставка еды"), c("coin", 0xFFF2913F, "Обеды на работе")),
    "Дом" to listOf(c("home", 0xFFB59BFF, "Коммуналка"), c("home", 0xFFB59BFF, "Аренда"), c("sofa", 0xFFB59BFF, "Мебель, техника"), c("wrench", 0xFFB59BFF, "Ремонт"), c("cart", 0xFFB59BFF, "Бытовое")),
    "Связь и подписки" to listOf(c("phone", 0xFF8FA8FF, "Мобильная связь"), c("wifi", 0xFF8FA8FF, "Интернет"), c("tv", 0xFF8FA8FF, "Кино и музыка"), c("globe", 0xFF8FA8FF, "Сервисы, облако")),
    "Транспорт" to listOf(c("bus", 0xFF0EA5A5, "Общественный"), c("taxi", 0xFF0EA5A5, "Такси"), c("fuel", 0xFF0EA5A5, "Бензин"), c("car", 0xFF0EA5A5, "Машина: сервис"), c("ticket", 0xFF0EA5A5, "Парковка, штрафы")),
    "Здоровье и спорт" to listOf(c("pill", 0xFFFF6B70, "Аптека"), c("heart", 0xFFFF6B70, "Врачи"), c("gym", 0xFFFF6B70, "Спортзал"), c("scissors", 0xFFFF6B70, "Красота")),
    "Дети" to listOf(c("baby", 0xFFFFC53D, "Дети"), c("grad", 0xFFFFC53D, "Сад, школа, кружки"), c("gift", 0xFFFFC53D, "Игрушки")),
    "Одежда" to listOf(c("shirt", 0xFF0EA5A5, "Одежда и обувь")),
    "Отдых" to listOf(c("ticket", 0xFF4CC38A, "Развлечения"), c("plane", 0xFF4CC38A, "Путешествия"), c("book", 0xFF4CC38A, "Хобби, книги")),
    "Другое" to listOf(c("paw", 0xFF9AA3B2, "Животные"), c("grad", 0xFF9AA3B2, "Образование"), c("gift", 0xFF9AA3B2, "Подарки"), c("bank", 0xFF9AA3B2, "Налоги, сборы"), c("card", 0xFF9AA3B2, "Комиссии банков"), c("more", 0xFF9AA3B2, "Прочее")),
)

/** Быстрые плитки в листе «Трата». */
val QUICK_CATS = listOf(c("food", 0xFF4CC38A, "Продукты"), c("cafe", 0xFFF2913F, "Кафе"), c("bus", 0xFF8FA8FF, "Транспорт"), c("home", 0xFFB59BFF, "Дом"),
    c("heart", 0xFFFF6B70, "Здоровье"), c("kid", 0xFFFFC53D, "Дети"), c("shirt", 0xFF0EA5A5, "Одежда"))

private val extra = listOf(c("bus", 0xFF8FA8FF, "Транспорт"), c("home", 0xFFB59BFF, "Дом"), c("heart", 0xFFFF6B70, "Здоровье"), c("kid", 0xFFFFC53D, "Дети"),
    c("shirt", 0xFF0EA5A5, "Одежда"), c("tv", 0xFF8FA8FF, "Техника"), c("more", 0xFF9AA3B2, "Без категории"), c("up", 0xFF4CC38A, "Доход"), c("up", 0xFF4CC38A, "Доход при сверке"),
    c("check", 0xFF9AA3B2, "Сверка"), c("swap", 0xFF8FA8FF, "Перевод"), c("cafe", 0xFFF2913F, "Кафе"), c("food", 0xFF4CC38A, "Продукты"))

fun catOf(name: String): Cat = CAT_GROUPS.flatMap { it.second }.firstOrNull { it.name == name } ?: extra.firstOrNull { it.name == name } ?: c("more", 0xFF9AA3B2, name)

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
