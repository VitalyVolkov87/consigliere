package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.model.CategoryMemory

/**
 * Поле категории в листе записи: название и признак «подставлено памятью, а не выбрано человеком».
 *
 * Признак нужен, чтобы подстановка уступала человеку. Выбрал «Дом» руками: дальше название можно
 * дописывать, выбор не переедет. Подставленное название уходит вместе с названием траты, поэтому
 * в записи не остаётся категории, которой человек не выбирал.
 */
internal data class CategoryFill(val name: String = "", val auto: Boolean = false)

/**
 * Что делать с категорией после очередного нажатия клавиши в названии траты.
 *
 * Здесь одно обращение к готовой карте и одна проверка по видимым плиткам: прохода по записям нет,
 * поэтому кадр не тормозит (решения владельца 28.11 по `B-56` и 29.11 по `B-134`, не больше
 * 16 мс на кадр). Название засчитывается и по началу: «Пят» находит «Пятёрочку».
 * Плитки передаются списком, потому что память может помнить категорию, которую удалили:
 * подставлять её нельзя, такой плитки на экране нет.
 */
internal fun categoryAfterTyping(
    title: String,
    current: CategoryFill,
    memory: CategoryMemory,
    tiles: List<String>,
): CategoryFill {
    // Человек уже выбрал категорию: память молчит до конца листа.
    if (current.name.isNotEmpty() && !current.auto) return current
    val guess = memory.categoryFor(title)
    return if (guess.isNotEmpty() && guess in tiles) CategoryFill(guess, auto = true) else CategoryFill()
}
