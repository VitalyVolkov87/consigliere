package com.wolfpaw.consigliere.core

/**
 * Категория, которую человек изменил или завёл сам. [base] — имя категории библиотеки, которую она заменяет
 * (переименована, перекрашена или скрыта); null — своя категория. [color] — цвет ARGB. Скрытая категория
 * не предлагается при записи траты, но в старых записях остаётся как была.
 */
data class CatDef(val name: String, val group: String, val icon: String, val color: Long, val hidden: Boolean = false, val base: String? = null)

/** Категория с учётом правок человека: то, что видно в списках. [custom] — своя, не из библиотеки. */
data class CatItem(val name: String, val group: String, val icon: String, val color: Long, val hidden: Boolean, val custom: Boolean)

/** Библиотека категорий (экран «Категории»): девять групп, значки и цвета по макету. */
object CatLibrary {
    private const val GREEN = 0xFF4CC38A
    private const val ORANGE = 0xFFF2913F
    private const val VIOLET = 0xFFB59BFF
    private const val BLUE = 0xFF8FA8FF
    private const val TEAL = 0xFF0EA5A5
    private const val RED = 0xFFFF6B70
    private const val AMBER = 0xFFFFC53D
    private const val GREY = 0xFF9AA3B2

    private fun g(name: String, color: Long, vararg items: Pair<String, String>) = Triple(name, color, items.toList())

    private val raw = listOf(
        g("Еда", ORANGE, "food" to "Продукты", "cafe" to "Кафе", "bag" to "Доставка еды", "coin" to "Обеды на работе"),
        g("Дом", VIOLET, "home" to "Коммуналка", "home" to "Аренда", "sofa" to "Мебель, техника", "wrench" to "Ремонт", "cart" to "Бытовое"),
        g("Связь и подписки", BLUE, "phone" to "Мобильная связь", "wifi" to "Интернет", "tv" to "Кино и музыка", "globe" to "Сервисы, облако"),
        g("Транспорт", TEAL, "bus" to "Проезд", "taxi" to "Такси", "fuel" to "Бензин", "car" to "Машина: сервис", "ticket" to "Парковка, штрафы"),
        g("Здоровье и спорт", RED, "pill" to "Аптека", "heart" to "Врачи", "gym" to "Спортзал", "scissors" to "Красота"),
        g("Дети", AMBER, "baby" to "Дети", "grad" to "Сад, школа, кружки", "gift" to "Игрушки"),
        g("Одежда", TEAL, "shirt" to "Одежда и обувь"),
        g("Отдых", GREEN, "ticket" to "Досуг", "plane" to "Отпуск", "book" to "Хобби, книги"),
        g("Другое", GREY, "paw" to "Животные", "grad" to "Учёба", "gift" to "Подарки", "bank" to "Налоги, сборы", "card" to "Комиссии банков", "more" to "Прочее"),
    )

    /** В макете «Продукты» зелёные, остальная еда оранжевая: исключение из цвета группы. */
    private val own = mapOf("Продукты" to GREEN)

    val items: List<CatItem> = raw.flatMap { (group, color, list) ->
        list.map { (icon, name) -> CatItem(name, group, icon, own[name] ?: color, hidden = false, custom = false) }
    }

    val groups: List<String> = raw.map { it.first }

    /** Прежние названия библиотеки: старые записи и платежи при чтении получают новое (в файле остаётся старое, пока его не сохранят заново). */
    val aliases: Map<String, String> = mapOf("Общественный" to "Проезд", "Развлечения" to "Досуг", "Путешествия" to "Отпуск", "Образование" to "Учёба")

    /** Старые названия категорий заменяются новыми во всём профиле; название записи меняется, только если было равно категории. */
    fun migrate(p: Profile): Profile {
        if (p.ops.none { o -> o.category in aliases || o.split.any { it.category in aliases } } && p.bills.none { it.category in aliases } && p.cats.none { d -> d.base != null && d.base in aliases }) return p
        return p.copy(
            ops = p.ops.map { o -> (aliases[o.category]?.let { n -> o.copy(category = n, note = if (o.note == o.category) n else o.note) } ?: o).let { r -> r.copy(split = r.split.map { l -> aliases[l.category]?.let { n -> l.copy(category = n) } ?: l }) } },
            bills = p.bills.map { b -> aliases[b.category]?.let { b.copy(category = it) } ?: b },
            cats = p.cats.map { d -> d.base?.let { b -> aliases[b]?.let { n -> d.copy(base = n, name = if (d.name == b) n else d.name) } } ?: d },
        )
    }

    /** Служебные и быстрые названия: их нельзя занять своей категорией, чтобы не путать с системными записями. */
    val reserved: Set<String> = setOf("Доход", "Перевод", "Сверка", "Без категории", "Техника", "Транспорт", "Дом", "Здоровье", "Дети", "Одежда")
}

/**
 * Правка категорий в «Моих данных». Категория называется по имени, как счёт: переименование одной командой меняет
 * имя во всех записях и платежах. Скрытие записей не трогает.
 */
object CategoryEdits {

    /** Все категории с правками: библиотека по порядку (на своих местах), затем свои в конце своей группы. */
    fun all(p: Profile): List<CatItem> = items(p.cats)

    fun items(cats: List<CatDef>): List<CatItem> {
        if (cats.isEmpty()) return CatLibrary.items
        val lib = CatLibrary.items.map { libItem(cats, it.name) }
        val own = cats.filter { it.base == null }.map { CatItem(it.name, it.group, it.icon, it.color, it.hidden, custom = true) }
        val order = CatLibrary.groups
        return (lib + own).sortedBy { order.indexOf(it.group).let { i -> if (i < 0) order.size else i } }
    }

    /** Категория библиотеки [libName] с правками человека (если есть). */
    fun libItem(cats: List<CatDef>, libName: String): CatItem {
        val l = CatLibrary.items.first { it.name == libName }
        return cats.firstOrNull { it.base == libName }?.let { CatItem(it.name, l.group, it.icon, it.color, it.hidden, custom = false) } ?: l
    }

    /** Набор по умолчанию для быстрых плиток, пока записей мало (названия библиотеки). */
    private val quickDefaults = listOf("Продукты", "Кафе", "Такси", "Аптека", "Проезд", "Одежда и обувь", "Коммуналка", "Досуг")

    /**
     * Быстрые плитки траты: до [QUICK_COUNT] самых частых категорий по записям трат за последние 90 дней;
     * если их меньше, добираются из набора по умолчанию. Скрытые не попадают. Категории вне библиотеки и своих
     * («Транспорт», «Дом» из старых записей) в плитки не идут, но в записях читаются как раньше.
     */
    fun quick(p: Profile, today: Date): List<CatItem> {
        val vis = visible(p).associateBy { it.name }
        val freq = p.ops.filter { it.amount < 0 && today.epochDay - it.date.epochDay in 0..90 }.flatMap { it.lines() }.filter { it.category in vis }
            .groupingBy { it.category }.eachCount()
        val order = visible(p).map { it.name }
        val top = freq.keys.sortedWith(compareBy({ -freq.getValue(it) }, { order.indexOf(it) })).take(QUICK_COUNT)
        val defaults = quickDefaults.map { libItem(p.cats, it) }.filterNot { it.hidden }.map { it.name }
        return (top + defaults.filter { it !in top }).take(QUICK_COUNT).map { vis.getValue(it) }
    }

    const val QUICK_COUNT = 8

    /** Без скрытых: то, что предлагается при записи траты. */
    fun visible(p: Profile): List<CatItem> = all(p).filterNot { it.hidden }

    fun find(p: Profile, name: String): CatItem? = all(p).firstOrNull { it.name == name }

    /** Имя свободно: нет такой категории (с учётом скрытых), служебного названия и категории в записях (чтобы не слить случайно). */
    fun nameFree(p: Profile, name: String, except: String? = null): Boolean {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return false
        val taken = all(p).map { it.name } + CatLibrary.reserved + p.ops.map { it.category } + p.bills.map { it.category }
        return taken.none { it != except && it.trim().lowercase() == n }
    }

    /** Новая своя категория. */
    fun add(p: Profile, name: String, group: String, icon: String, color: Long): Profile {
        val n = name.trim()
        require(nameFree(p, n)) { "Категория «$n» уже есть" }
        require(group in CatLibrary.groups) { "Нет группы «$group»" }
        return p.copy(cats = p.cats + CatDef(n, group, icon, color))
    }

    /**
     * Название, значок и цвет категории [old]. Если название изменилось, оно меняется и в записях, и в платежах
     * (как счета в [AccountEdits.rename]); название записи, равное прежнему названию категории, тоже.
     */
    fun edit(p: Profile, old: String, name: String, icon: String, color: Long): Profile {
        val cur = find(p, old) ?: return p
        val n = name.trim()
        if (n != old) require(nameFree(p, n, old)) { "Категория «$n» уже есть" }
        return withDef(p, old, CatDef(n, cur.group, icon, color, cur.hidden, baseOf(p, old))).let { renameIn(it, old, n) }
    }

    fun setHidden(p: Profile, name: String, hidden: Boolean): Profile {
        val cur = find(p, name) ?: return p
        if (cur.hidden == hidden) return p
        return withDef(p, name, CatDef(name, cur.group, cur.icon, cur.color, hidden, baseOf(p, name)))
    }

    /** Есть правка — берём её [CatDef.base] (у своей null); правки нет — это нетронутая категория библиотеки, её имя и есть база. */
    private fun baseOf(p: Profile, name: String): String? = p.cats.firstOrNull { it.name == name }.let { if (it != null) it.base else name }

    private fun withDef(p: Profile, old: String, d: CatDef): Profile =
        if (p.cats.any { it.name == old }) p.copy(cats = p.cats.map { if (it.name == old) d else it }) else p.copy(cats = p.cats + d)

    private fun renameIn(p: Profile, old: String, new: String): Profile {
        if (old == new) return p
        return p.copy(
            // Название записи меняется только у записей этой категории: чужая запись с таким же названием остаётся.
            ops = p.ops.map { o ->
                val r = if (o.category == old) o.copy(category = new, note = if (o.note == old) new else o.note) else o
                if (r.split.any { it.category == old }) r.copy(split = r.split.map { l -> if (l.category == old) l.copy(category = new) else l }) else r
            },
            bills = p.bills.map { if (it.category == old) it.copy(category = new) else it },
        )
    }
}
