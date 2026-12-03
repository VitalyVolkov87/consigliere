package com.wolfpaw.consigliere3.ui.categories

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.wolfpaw.consigliere3.core.model.CATEGORY_CATALOG
import com.wolfpaw.consigliere3.core.model.CategoryGroup
import com.wolfpaw.consigliere3.core.model.NO_CATEGORY_NAME
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.model.ProfileCategory
import com.wolfpaw.consigliere3.core.model.categoryGroupOf
import com.wolfpaw.consigliere3.core.model.categoryOf
import com.wolfpaw.consigliere3.ui.kit.CategoryGlyph
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.countWord

/*
 * Категории трат: каталог из ядра, значки, цвета и группы.
 *
 * Каталог (35 категорий в 9 группах, спецификация `data.md` 4.21, решение владельца 28.11 по `B-76`)
 * лежит в ядре, потому что это правило продукта, а не вид. Здесь только то, что нужно экрану:
 * какого цвета группа и какая форма у значка.
 *
 * Профиль хранит не каталог, а правки: скрытие, лимит на месяц, своё название. Поэтому смена каталога
 * не требует миграции файла и не переписывает прошлое: запись помнит название и идентификатор,
 * и старая трата с категорией, которой больше нет в каталоге, показывает своё название как раньше.
 */

/** Название категории, которая заменяет пустую и незнакомую строку. */
const val NO_CATEGORY: String = NO_CATEGORY_NAME

/** Категории трат по умолчанию: каталог ядра и «Без категории» в конце. */
val ALL_CATEGORIES: List<String> = CATEGORY_CATALOG.map { it.name } + NO_CATEGORY

/** Заголовок раздела своих категорий в листе «Категории». */
const val CUSTOM_GROUP: String = "Свои"

/** Заголовок раздела прежних названий: они остались в профиле после смены каталога. */
const val LEGACY_GROUP: String = "Прежние"

/** Раздел листа «Категории»: заголовок группы и её категории. */
data class CategorySection(val title: String, val items: List<ProfileCategory>)

/**
 * Группа категории. У «Без категории», у своих и у прежних названий группы каталога нет:
 * на экране они стоят в отдельных разделах.
 */
fun categoryGroup(name: String): CategoryGroup? = categoryGroupOf(name)

/**
 * Значок категории по названию.
 *
 * Каталог даёт форму имени из ядра. Прежние названия держат свою форму по старой таблице: если бы
 * они получили пустое кольцо, старые записи изменили бы вид, а прошлое не пересчитывается.
 * Незнакомое название и пустая строка показываются как «Без категории»: разметки нет, и значок
 * не должен делать вид, что она есть.
 */
fun categoryGlyph(name: String): CategoryGlyph {
    val trimmed = name.trim()
    categoryOf(trimmed)?.let { return glyphOf(it.icon) }
    LEGACY_GLYPH[trimmed]?.let { return it }
    return CategoryGlyph.NONE
}

/** Форма значка по имени из ядра. Незнакомое имя даёт «Без категории», а не падение. */
fun glyphOf(icon: String): CategoryGlyph =
    CategoryGlyph.entries.firstOrNull { it.name == icon } ?: CategoryGlyph.NONE

/**
 * Формы прежних названий: те же, что были до каталога. «Транспорт» остаётся автобусом,
 * «Дом» домом, «Питомцы» лапой.
 */
private val LEGACY_GLYPH: Map<String, CategoryGlyph> = mapOf(
    "Транспорт" to CategoryGlyph.BUS,
    "Дом" to CategoryGlyph.HOUSE,
    "Здоровье" to CategoryGlyph.HEART,
    "Спорт" to CategoryGlyph.DUMBBELL,
    "Одежда" to CategoryGlyph.TSHIRT,
    "Покупки" to CategoryGlyph.BAG,
    "Связь" to CategoryGlyph.SIGNAL,
    "Жильё" to CategoryGlyph.FLAT,
    "Питомцы" to CategoryGlyph.PAW,
    "Прочее" to CategoryGlyph.KEY,
)

/**
 * Цвет категории. Цвет несёт группа: у девяти групп девять цветов, поэтому плитка узнаётся
 * по цвету так же, как по значку. «Продукты» зелёные, как в макете: это исключение из цвета группы.
 * Прежние названия держат свои прежние цвета, незнакомое название красится как «Без категории».
 */
fun categoryColor(name: String): Color {
    val trimmed = name.trim()
    if (trimmed == "Продукты") return Kit.Green
    categoryGroup(trimmed)?.let { return groupColor(it) }
    LEGACY_COLOR[trimmed]?.let { return it }
    return Kit.Muted
}

/** Цвет группы. Оттенки берутся из палитры [Kit] и смешиваются с её же цветами, своих чисел нет. */
private fun groupColor(group: CategoryGroup): Color = when (group) {
    CategoryGroup.FOOD -> Kit.Warn
    CategoryGroup.HOME -> Kit.Violet
    CategoryGroup.CONNECT -> Kit.Accent
    CategoryGroup.TRANSPORT -> lighter(Kit.Accent, 0.35f)
    CategoryGroup.HEALTH -> Kit.Danger
    CategoryGroup.KIDS -> lighter(Kit.Warn, 0.4f)
    CategoryGroup.CLOTHES -> deeper(Kit.Violet, 0.35f)
    CategoryGroup.LEISURE -> deeper(Kit.Green, 0.3f)
    // Прочее не серое (решение владельца 01.12, `B-220`): серые значки в сетке читались как
    // невыбранные. Кобальт отличим и от синего связи (`Accent`), и от фиолетового дома.
    CategoryGroup.OTHER -> Kit.Cobalt
}

/** Прежние цвета прежних названий: старые записи выглядят как до смены каталога. */
private val LEGACY_COLOR: Map<String, Color> = mapOf(
    "Транспорт" to Kit.Accent,
    "Дом" to Kit.Violet,
    "Здоровье" to Kit.Danger,
    "Спорт" to Kit.Danger,
    "Одежда" to Kit.Cobalt,
    "Покупки" to deeper(Kit.Green, 0.3f),
    "Связь" to deeper(Kit.Accent, 0.25f),
    "Жильё" to lighter(Kit.Violet, 0.3f),
    "Питомцы" to Kit.Faint,
    "Прочее" to Kit.Faint,
)

/** Оттенок светлее: смешение с цветом текста. */
private fun lighter(color: Color, by: Float): Color = lerp(color, Kit.Text, by)

/** Оттенок темнее: смешение с цветом фона. */
private fun deeper(color: Color, by: Float): Color = lerp(color, Kit.Bg, by)

/**
 * Категории профиля: каталог, затем свои, затем прежние названия, которые остались в профиле.
 * Скрытые остаются в списке (старые записи не теряют вид), но при записи траты не показываются.
 */
fun defaultCategories(profile: Profile?): List<ProfileCategory> {
    val stored = profile?.categories.orEmpty().associateBy { it.name }
    val base = CATEGORY_CATALOG.map { c ->
        stored[c.name] ?: ProfileCategory(c.name, c.icon, hidden = false, custom = false, id = c.name)
    }
    val custom = stored.values.filter { it.custom && categoryOf(it.name) == null }.sortedBy { it.name }
    return base + custom + legacyCategories(profile)
}

/**
 * Прежние названия: встроенные категории профиля, которых нет в каталоге. Они остаются в профиле,
 * поэтому лимит и скрытие на «Транспорт» никуда не деваются, и старые записи не меняют вид.
 */
fun legacyCategories(profile: Profile?): List<ProfileCategory> =
    profile?.categories.orEmpty()
        .filter { !it.custom && categoryOf(it.name) == null }
        .sortedBy { it.name }

/** Категории для выбора при записи: скрытые не предлагаются, «Без категории» всегда последняя. */
fun visibleCategories(profile: Profile?): List<String> {
    val list = defaultCategories(profile).filter { !it.hidden || it.name == NO_CATEGORY }.map { it.name }
    return list.sortedBy { it == NO_CATEGORY }
}

/** Лист «Категории» по разделам: девять групп каталога, затем свои, затем прежние названия. */
fun categorySections(profile: Profile?): List<CategorySection> {
    val all = defaultCategories(profile)
    val sections = ArrayList<CategorySection>(CategoryGroup.entries.size + 2)
    CategoryGroup.entries.forEach { group ->
        val items = all.filter { categoryGroup(it.name) == group }
        if (items.isNotEmpty()) sections += CategorySection(group.title, items)
    }
    val custom = all.filter { it.custom }
    if (custom.isNotEmpty()) sections += CategorySection(CUSTOM_GROUP, custom)
    val legacy = all.filter { !it.custom && categoryGroup(it.name) == null }
    if (legacy.isNotEmpty()) sections += CategorySection(LEGACY_GROUP, legacy)
    return sections
}

/**
 * Подпись раздела «Категории» на «Данных»: «35 категорий в 9 группах» (4.21). Скрытые не считаются,
 * своя категория даёт свой раздел, прежнее название тоже.
 */
fun categoriesSummary(profile: Profile?): String {
    val visible = defaultCategories(profile).filter { !it.hidden }
    val groups = HashSet<String>()
    visible.forEach { c ->
        groups += categoryGroup(c.name)?.title ?: if (c.custom) CUSTOM_GROUP else LEGACY_GROUP
    }
    val count = visible.size
    val sections = groups.size
    val groupsWord = if (sections == 1) "группе" else "группах"
    return "$count ${countWord(count, "категория", "категории", "категорий")} в $sections $groupsWord"
}

/** Значок категории: свой выбор из профиля, а если его нет, значок по названию. */
fun iconOf(c: ProfileCategory): CategoryGlyph =
    CategoryGlyph.entries.firstOrNull { it.name == c.icon } ?: categoryGlyph(c.name)

/** Имя значка для хранения в профиле; «Без категории» и незнакомое название хранятся пустыми. */
fun defaultIconName(name: String): String {
    val glyph = categoryGlyph(name)
    return if (glyph == CategoryGlyph.NONE) "" else glyph.name
}
