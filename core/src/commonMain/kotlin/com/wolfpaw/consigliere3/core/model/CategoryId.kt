package com.wolfpaw.consigliere3.core.model

/**
 * Категория записи: идентификатор вместо названия.
 *
 * Встроенная категория живёт в каталоге приложения и не переименовывается, поэтому её идентификатор
 * совпадает с названием. Своя категория получает `c-1`, `c-2`, и переименование меняет только название.
 * Запись хранит и идентификатор, и название на момент записи: если категорию удалили, старое название
 * остаётся, а не превращается в пустую строку.
 */

/** Идентификатор категории по названию в профиле. Незнакомое название само становится идентификатором. */
fun categoryIdFor(profile: Profile, name: String): String {
    if (name.isBlank()) return ""
    return profile.categories.firstOrNull { it.name == name }?.id?.ifBlank { name } ?: name
}

/** Название категории записи: по идентификатору, а если категорию удалили, по сохранённому названию. */
fun categoryNameFor(profile: Profile, op: Op): String {
    if (op.categoryId.isBlank()) return op.category
    val stored = profile.categories.firstOrNull { it.id == op.categoryId }
    if (stored != null) return stored.name
    return op.category.ifBlank { if (op.categoryId.startsWith(CUSTOM_PREFIX)) "" else op.categoryId }
}

/** Название категории для новой записи: то, что человек выбрал на плитке. */
fun categoryNameFor(profile: Profile, name: String, id: String): String =
    if (id.isBlank()) name else profile.categories.firstOrNull { it.id == id }?.name ?: name

/** Начало идентификатора своей категории. Встроенные его не имеют и переименоваться не могут. */
const val CUSTOM_PREFIX: String = "c-"

/**
 * Новый идентификатор своей категории: следующий за всеми занятыми, а не первый свободный.
 * Удалённая категория освободила бы `c-1`, и новая получила бы старые записи: в профиле
 * и в записях идентификатор остаётся занятым навсегда.
 */
fun newCategoryId(profile: Profile): String {
    val used = (profile.categories.map { it.id } + profile.ops.map { it.categoryId })
        .filter { it.startsWith(CUSTOM_PREFIX) }
        .mapNotNull { it.removePrefix(CUSTOM_PREFIX).toIntOrNull() }
        .toSet()
    var n = 1
    while (n in used) n++
    return CUSTOM_PREFIX + n
}
