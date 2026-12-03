package com.wolfpaw.consigliere3.core.model

/**
 * Каталог категорий трат: девять групп и 35 категорий по спецификации `docs/spec/data.md` 4.21
 * (решение владельца 28.11, `B-76`).
 *
 * Каталог это код, а не данные человека. В профиле лежат только правки: скрытие, лимит на месяц,
 * своё название. Поэтому каталог можно менять, не трогая файл профиля и не переписывая прошлое:
 * запись помнит название категории и её идентификатор, и старые записи читаются как были.
 *
 * Название категории это и есть её идентификатор у встроенных (`ProfileCategory.id`). Кодов вида
 * `food.cafe` здесь нет намеренно: старые записи уже держат название в `Op.categoryId`, и смена
 * идентификатора оторвала бы их от категории, то есть переписала бы прошлое.
 */

/** Группа каталога: девять групп в порядке макета 4.21. Подпись показывается на экране «Категории». */
enum class CategoryGroup(val title: String) {
    FOOD("Еда"),
    HOME("Дом"),
    CONNECT("Связь"),
    TRANSPORT("Транспорт"),
    HEALTH("Здоровье"),
    KIDS("Дети"),
    CLOTHES("Одежда"),
    LEISURE("Отдых"),
    OTHER("Другое"),
}

/**
 * Категория каталога: название, группа и имя формы значка.
 *
 * [icon] это имя формы из набора приложения (`CategoryGlyph`). Ядро не знает про Compose, поэтому
 * хранит имя строкой; приложение разбирает его и рисует. Тест `CategoriesTest` держит их в согласии.
 */
data class CatalogCategory(val name: String, val group: CategoryGroup, val icon: String)

/**
 * 35 категорий в 9 группах, порядок макета: еда, дом, связь, транспорт, здоровье, дети, одежда,
 * отдых, другое. В каждой группе 4, 5, 4, 5, 4, 3, 1, 3 и 6 категорий.
 */
val CATEGORY_CATALOG: List<CatalogCategory> = listOf(
    CatalogCategory("Продукты", CategoryGroup.FOOD, "BASKET"),
    CatalogCategory("Кафе", CategoryGroup.FOOD, "CUP"),
    CatalogCategory("Доставка еды", CategoryGroup.FOOD, "BOX"),
    CatalogCategory("Обеды на работе", CategoryGroup.FOOD, "CUP"),

    CatalogCategory("Коммуналка", CategoryGroup.HOME, "HOUSE"),
    CatalogCategory("Аренда", CategoryGroup.HOME, "FLAT"),
    CatalogCategory("Мебель, техника", CategoryGroup.HOME, "HOUSE"),
    CatalogCategory("Ремонт", CategoryGroup.HOME, "WRENCH"),
    CatalogCategory("Бытовое", CategoryGroup.HOME, "BAG"),

    CatalogCategory("Мобильная связь", CategoryGroup.CONNECT, "SIGNAL"),
    CatalogCategory("Интернет", CategoryGroup.CONNECT, "WIFI"),
    CatalogCategory("Кино и музыка", CategoryGroup.CONNECT, "BULB"),
    CatalogCategory("Сервисы", CategoryGroup.CONNECT, "CLOUD"),

    CatalogCategory("Общественный", CategoryGroup.TRANSPORT, "BUS"),
    CatalogCategory("Такси", CategoryGroup.TRANSPORT, "CAR"),
    CatalogCategory("Бензин", CategoryGroup.TRANSPORT, "FUEL"),
    CatalogCategory("Сервис", CategoryGroup.TRANSPORT, "WRENCH"),
    CatalogCategory("Парковка", CategoryGroup.TRANSPORT, "PARKING"),

    CatalogCategory("Аптека", CategoryGroup.HEALTH, "PILL"),
    CatalogCategory("Врачи", CategoryGroup.HEALTH, "HEART"),
    CatalogCategory("Спортзал", CategoryGroup.HEALTH, "DUMBBELL"),
    CatalogCategory("Красота", CategoryGroup.HEALTH, "FLOWER"),

    CatalogCategory("Дети", CategoryGroup.KIDS, "STROLLER"),
    CatalogCategory("Сад и школа", CategoryGroup.KIDS, "BOOK"),
    CatalogCategory("Игрушки", CategoryGroup.KIDS, "GIFT"),

    CatalogCategory("Одежда и обувь", CategoryGroup.CLOTHES, "TSHIRT"),

    CatalogCategory("Развлечения", CategoryGroup.LEISURE, "BULB"),
    CatalogCategory("Путешествия", CategoryGroup.LEISURE, "PLANE"),
    CatalogCategory("Хобби", CategoryGroup.LEISURE, "BOOK"),

    CatalogCategory("Животные", CategoryGroup.OTHER, "PAW"),
    CatalogCategory("Образование", CategoryGroup.OTHER, "BOOK"),
    CatalogCategory("Подарки", CategoryGroup.OTHER, "GIFT"),
    CatalogCategory("Налоги", CategoryGroup.OTHER, "DOC"),
    CatalogCategory("Комиссии", CategoryGroup.OTHER, "PERCENT"),
    CatalogCategory("Благотворительность", CategoryGroup.OTHER, "HEART"),
)

/**
 * Категория каталога по названию: без учёта регистра и крайних пробелов. Незнакомое название
 * возвращает null, и это нормально: так выглядят прежние названия и удалённые свои категории.
 */
fun categoryOf(name: String): CatalogCategory? = CatalogIndex.byName[keyOf(name)]

/** Группа категории по названию; у незнакомого названия группы нет. */
fun categoryGroupOf(name: String): CategoryGroup? = categoryOf(name)?.group

/** Ключ сравнения названий: обрезанные пробелы и нижний регистр, «Продукты» равна «продукты». */
private fun keyOf(name: String): String = name.trim().lowercase()

/** Поиск по названию за одно обращение: каталог обходится один раз, а не на каждую плитку кадра. */
private object CatalogIndex {
    val byName: Map<String, CatalogCategory> = CATEGORY_CATALOG.associateBy { keyOf(it.name) }
}
