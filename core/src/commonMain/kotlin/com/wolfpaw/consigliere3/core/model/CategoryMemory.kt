package com.wolfpaw.consigliere3.core.model

/**
 * Память категорий: «название траты → категория последней такой траты».
 *
 * Владелец согласовал подстановку категории по ранее введённому названию с условием «только если
 * без тормозов: карта строится один раз, перебора записей на каждое нажатие клавиши нет, не больше
 * 16 мс на кадр» (ответ 28.11 по `B-56`). Поэтому карта собирается одним проходом при открытии
 * листа записи, а каждое нажатие клавиши делает одно обращение к ней и ни одного прохода по записям.
 *
 * Берутся только траты: у дохода и перевода категория не спрашивается, и учить ею нечего. Запись
 * без названия или без категории тоже ничего не подсказывает. Побеждает самая поздняя запись
 * по дате, затем по дню ввода, затем по идентификатору: человек видит своё последнее решение,
 * а не случайное из середины списка.
 *
 * Подстановка работает и по началу названия: «Пят» находит «Пятёрочку» (решение владельца 29.11
 * по `B-134`, прежний предел 16 мс на кадр). Ключи лежат по возрастанию, поэтому начало это
 * деление пополам и одна полоса ключей с этим началом, без перебора записей на нажатие.
 */
class CategoryMemory private constructor(
    private val byTitle: Map<String, String>,
    /** Ключи названий по возрастанию: по ним начало ищется делением пополам. */
    private val sortedKeys: List<String>,
    /** Названия категорий в том же порядке, что и ключи: готовы к выдаче без обращения к карте. */
    private val sortedCategory: List<String>,
    /** Номер записи, победившей по каждому ключу: по нему начало выбирает самую свежую. */
    private val sortedLatest: IntArray,
    /** Записи профиля нужны только для сравнения свежести двух найденных названий. */
    private val ops: List<Op>,
) {

    /** Сколько названий помнит карта. Нужно для отчёта и замера на большом профиле. */
    val size: Int get() = byTitle.size

    /**
     * Категория последней траты с таким названием. Пустая строка значит «такого названия не было»
     * или категорию не выбирали: подставлять нечего.
     */
    fun lastCategory(title: String): String = byTitle[noteKey(title)] ?: ""

    /**
     * Категория по началу названия. Точное название сильнее начала: у «Кофе» своя категория,
     * даже если есть «Кофе с собой». Если началу отвечают несколько названий, побеждает самая
     * свежая трата, как и в точном поиске. Пустая строка значит «подсказки нет».
     */
    fun categoryFor(typed: String): String {
        val key = noteKey(typed)
        if (key.isEmpty()) return ""
        val exact = byTitle[key]
        if (exact != null) return exact
        var best = -1
        var i = firstAtLeast(key)
        while (i < sortedKeys.size && sortedKeys[i].startsWith(key)) {
            if (best < 0 || newer(ops[sortedLatest[i]], ops[sortedLatest[best]])) best = i
            i++
        }
        return if (best < 0) "" else sortedCategory[best]
    }

    /** Первый ключ не меньше набранного: с него начинается полоса ключей с этим началом. */
    private fun firstAtLeast(key: String): Int {
        var lo = 0
        var hi = sortedKeys.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sortedKeys[mid] < key) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        /** Пустая память: новый профиль без записей. */
        val EMPTY: CategoryMemory = CategoryMemory(
            emptyMap(),
            emptyList(),
            emptyList(),
            IntArray(0),
            emptyList(),
        )

        /** Карта по записям профиля, одним проходом. Категории переименованных берутся нынешние. */
        fun of(profile: Profile): CategoryMemory {
            val ops = profile.ops
            if (ops.isEmpty()) return EMPTY
            val names: Map<String, String> = if (profile.categories.isEmpty()) {
                emptyMap()
            } else {
                profile.categories.associate { it.id to it.name }
            }
            // Номер записи, а не копия: так карта не держит второй список записей в памяти.
            val latest = HashMap<String, Int>(ops.size * 2)
            // Названия повторяются: ключ считается один раз на название, а не на каждую запись.
            val keys = HashMap<String, String>()
            for (i in ops.indices) {
                val op = ops[i]
                if (op.kind != OpKind.SPEND) continue
                if (op.note.isBlank()) continue
                val name = nameOf(op, names)
                if (name.isEmpty() || name == NO_CATEGORY_NAME) continue
                val key = keys[op.note] ?: noteKey(op.note).also { keys[op.note] = it }
                val prev = latest[key]
                if (prev == null || newer(op, ops[prev])) latest[key] = i
            }
            if (latest.isEmpty()) return EMPTY
            val byTitle = HashMap<String, String>(latest.size * 2)
            for ((key, index) in latest) byTitle[key] = nameOf(ops[index], names)
            val sortedKeys = byTitle.keys.toMutableList()
            sortedKeys.sort()
            val sortedCategory = sortedKeys.map { byTitle.getValue(it) }
            val sortedLatest = IntArray(sortedKeys.size) { latest.getValue(sortedKeys[it]) }
            return CategoryMemory(byTitle, sortedKeys, sortedCategory, sortedLatest, ops)
        }

        /**
         * Название категории записи с учётом переименования: переименованная подставляет новое имя,
         * удалённая оставляет то, что записано в записи. Пустое имя значит «без категории».
         */
        private fun nameOf(op: Op, names: Map<String, String>): String {
            val name = if (op.categoryId.isBlank()) op.category else names[op.categoryId] ?: op.category
            return name.trim()
        }

        /** Свежесть записи: дата, затем день ввода, затем идентификатор. */
        private fun newer(a: Op, b: Op): Boolean = when {
            a.date.epochDay != b.date.epochDay -> a.date.epochDay > b.date.epochDay
            a.recordedAt.epochDay != b.recordedAt.epochDay -> a.recordedAt.epochDay > b.recordedAt.epochDay
            else -> a.id.v > b.id.v
        }
    }
}

/**
 * Название категории, которую не выбирали. Так запись выглядит после плитки «Без категории»;
 * подставлять это название незачем, пустое поле значит то же самое.
 */
const val NO_CATEGORY_NAME: String = "Без категории"

/**
 * Ключ названия для сравнения: обрезанные пробелы, одиночные внутри, нижний регистр.
 * «Кофе», «кофе» и «  Кофе   с собой » это одно название, а не три.
 */
private fun noteKey(title: String): String {
    val text = title.trim()
    if (text.isEmpty()) return ""
    val out = StringBuilder(text.length)
    var gap = false
    for (ch in text) {
        if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\u00A0' || ch == '\u202F') {
            gap = true
            continue
        }
        if (gap && out.isNotEmpty()) out.append(' ')
        gap = false
        out.append(ch)
    }
    return out.toString().lowercase()
}
