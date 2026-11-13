package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoryEditsTest {
    // В учебном примере «Кафе» записано трижды: 1 300 + 980 + 860 = 3 140 ₽ (d2, d10, d13); у d2 и d10 название записи тоже «Кафе».
    private val p = Demo.profile.copy(bills = Demo.profile.bills + Bill("b4", "Хозтовары", rub(500), 12, "Бытовое"))

    private fun spent(q: Profile, cat: String) = q.ops.filter { it.category == cat }.sumOf { -it.amount }

    @Test fun libraryHasNineGroupsAndThirtyFiveCategories() {
        assertEquals(9, CatLibrary.groups.size)
        assertEquals(35, CategoryEdits.all(p).size)
        assertEquals(35, CategoryEdits.visible(p).size)
    }

    @Test fun renameChangesOpsAndBillsAndKeepsSums() {
        val q = CategoryEdits.edit(p, "Кафе", "Рестораны", "cafe", 0xFFF2913F)
        assertEquals(rub(3_140), spent(q, "Рестораны"))
        assertEquals(0L, spent(q, "Кафе"))
        // Название записи, равное старой категории, переименовано; своё название («Обед») осталось.
        assertEquals(listOf("Рестораны", "Рестораны", "Обед"), q.ops.filter { it.category == "Рестораны" }.map { it.note })
        // Остальное не тронуто: остатки на счетах те же.
        assertEquals(Engine(p).balances(Demo.today), Engine(q).balances(Demo.today))
        assertEquals(p.ops.size, q.ops.size)
        // Платёж с этой категорией тоже.
        val r = CategoryEdits.edit(p, "Бытовое", "Хозтовары и быт", "cart", 0xFFB59BFF)
        assertEquals("Хозтовары и быт", r.bills.first { it.id == "b4" }.category)
        assertEquals("Хозтовары и быт", r.ops.first { it.id == "d11" }.category)
    }

    @Test fun renamedLibraryCategoryKeepsItsPlace() {
        val q = CategoryEdits.edit(p, "Кафе", "Рестораны", "cafe", 0xFFF2913F)
        val all = CategoryEdits.all(q)
        assertEquals(35, all.size)
        assertEquals(1, all.count { it.name == "Рестораны" })
        assertTrue(all.none { it.name == "Кафе" })
        assertEquals(all.map { it.name }, CategoryEdits.all(p).map { if (it.name == "Кафе") "Рестораны" else it.name })
        assertEquals("Еда", CategoryEdits.find(q, "Рестораны")?.group)
        // Второе переименование не плодит копий.
        val r = CategoryEdits.edit(q, "Рестораны", "Кафе и бары", "cafe", 0xFFF2913F)
        assertEquals(1, r.cats.size)
        assertEquals(rub(3_140), spent(r, "Кафе и бары"))
    }

    @Test fun renameDoesNotTouchOtherCategoryWithSameNote() {
        // Запись «Бензин» с названием «Кафе» не должна переименоваться вместе с категорией «Кафе».
        val odd = p.copy(ops = p.ops + Op("z1", Demo.today, -rub(2_000), "Карта", "Бензин", "Кафе"))
        val q = CategoryEdits.edit(odd, "Кафе", "Рестораны", "cafe", 0xFFF2913F)
        val z = q.ops.first { it.id == "z1" }
        assertEquals("Бензин", z.category)
        assertEquals("Кафе", z.note)
        assertEquals(rub(3_140), spent(q, "Рестораны"))
    }

    // Демо за 90 дней: Продукты 5, Кафе 3, Аптека 2, по одной: Бытовое, Такси (Транспорт и Одежда не из библиотеки).
    // Набор из пяти добирается по умолчанию до восьми: Проезд, Одежда и обувь, Коммуналка.
    @Test fun quickTilesByFrequencyThenDefaults() {
        val names = CategoryEdits.quick(p, Demo.today).map { it.name }
        assertEquals(listOf("Продукты", "Кафе", "Аптека", "Бытовое", "Такси", "Проезд", "Одежда и обувь", "Коммуналка"), names)
        // Запись старше 90 дней не считается: «Врачи» не попадает.
        val old = p.copy(ops = p.ops + Op("o1", Demo.today.plusDays(-91), -rub(5_000), "Карта", "Врачи"))
        assertEquals(names, CategoryEdits.quick(old, Demo.today).map { it.name })
        // Скрытая выпадает, место занимает следующая из набора; переименованная видна под новым именем.
        var q = CategoryEdits.setHidden(p, "Продукты", true)
        q = CategoryEdits.edit(q, "Кафе", "Рестораны", "cafe", 0xFFF2913F)
        val n2 = CategoryEdits.quick(q, Demo.today).map { it.name }
        assertEquals(listOf("Рестораны", "Аптека", "Бытовое", "Такси", "Проезд", "Одежда и обувь", "Коммуналка", "Досуг"), n2)
        // Без записей — только набор по умолчанию.
        assertEquals(8, CategoryEdits.quick(p.copy(ops = emptyList()), Demo.today).size)
        assertEquals("Продукты", CategoryEdits.quick(p.copy(ops = emptyList()), Demo.today).first().name)
    }

    // Библиотека переименовала «Общественный» в «Проезд»: старый файл читается с новым названием.
    @Test fun oldPublicTransportNameReadAsNew() {
        val old = Demo.profile.copy(demo = false, ops = Demo.profile.ops +
            Op("t1", Demo.today, -rub(60), "Карта", "Общественный", "Общественный") + Op("t2", Demo.today, -rub(80), "Карта", "Общественный", "Метро"),
            bills = Demo.profile.bills + Bill("b9", "Проездной", rub(1_000), 3, "Общественный"))
        val back = ProfileJson.read(ProfileJson.write(old))
        assertEquals(listOf("Проезд" to "Проезд", "Проезд" to "Метро"), back.ops.filter { it.id.startsWith("t") }.map { it.category to it.note })
        assertEquals("Проезд", back.bills.first { it.id == "b9" }.category)
        assertTrue(back.ops.none { it.category == "Общественный" })
        assertNotNull(CategoryEdits.find(back, "Проезд"))
        assertNull(CategoryEdits.find(back, "Общественный"))
        // Правка библиотеки, сохранённая под старым именем, тоже находит категорию.
        val hid = ProfileJson.read(ProfileJson.write(old.copy(cats = listOf(CatDef("Общественный", "Транспорт", "bus", 0xFF0EA5A5, hidden = true, base = "Общественный")))))
        assertEquals("Проезд", hid.cats.single().base)
        assertEquals("Проезд", hid.cats.single().name)
        assertTrue(CategoryEdits.find(hid, "Проезд")!!.hidden)
    }

    // Подписи плиток: ни одно слово названия не длиннее 10 букв, иначе при обычном шрифте оно переносится посреди слова.
    @Test fun libraryWordsFitTile() {
        CatLibrary.items.forEach { c -> c.name.split(' ', ',').forEach { w -> assertTrue(w.length <= 10, "${c.name}: «$w»") } }
        // Прежние названия читаются по псевдониму.
        val old = Demo.profile.copy(demo = false, ops = Demo.profile.ops + Op("e1", Demo.today, -rub(300), "Карта", "Развлечения", "Развлечения"))
        assertEquals("Досуг", ProfileJson.read(ProfileJson.write(old)).ops.first { it.id == "e1" }.category)
    }

    @Test fun styleChangeWithoutRenameKeepsRecords() {
        val q = CategoryEdits.edit(p, "Кафе", "Кафе", "gift", 0xFF4CC38A)
        assertEquals(p.ops, q.ops)
        assertEquals("gift", CategoryEdits.find(q, "Кафе")?.icon)
        assertEquals(0xFF4CC38A, CategoryEdits.find(q, "Кафе")?.color)
    }

    @Test fun hiddenCategoryStaysInOldRecords() {
        val q = CategoryEdits.setHidden(p, "Аптека", true)
        assertTrue(CategoryEdits.visible(q).none { it.name == "Аптека" })
        assertEquals(34, CategoryEdits.visible(q).size)
        // Для старых записей категория по-прежнему находится, вместе со значком.
        assertEquals(true, CategoryEdits.find(q, "Аптека")?.hidden)
        assertEquals("pill", CategoryEdits.find(q, "Аптека")?.icon)
        assertEquals(p.ops, q.ops)
        assertEquals(35, CategoryEdits.all(q).size)
        // Скрытую можно вернуть, правка при этом остаётся одна.
        val back = CategoryEdits.setHidden(q, "Аптека", false)
        assertEquals(35, CategoryEdits.visible(back).size)
        assertFalse(CategoryEdits.find(back, "Аптека")!!.hidden)
    }

    @Test fun customCategoryAddedToItsGroup() {
        val q = CategoryEdits.add(p, "  Рыбалка ", "Отдых", "paw", 0xFF0EA5A5)
        val all = CategoryEdits.all(q)
        assertEquals(36, all.size)
        val rest = all.filter { it.group == "Отдых" }.map { it.name }
        assertEquals(listOf("Досуг", "Отпуск", "Хобби, книги", "Рыбалка"), rest)
        assertTrue(CategoryEdits.find(q, "Рыбалка")!!.custom)
        // Переименование своей: меняется и запись в списке, и записи с ней.
        val withOp = q.copy(ops = q.ops + Op("n1", Demo.today, -rub(700), "Карта", "Рыбалка", "Рыбалка"))
        val r = CategoryEdits.edit(withOp, "Рыбалка", "Рыбалка и охота", "paw", 0xFF0EA5A5)
        assertEquals(1, r.cats.size)
        assertEquals(rub(700), spent(r, "Рыбалка и охота"))
        assertEquals("Рыбалка и охота", r.ops.last().note)
        assertNull(r.cats.first().base)
    }

    @Test fun duplicateAndReservedNamesRejected() {
        assertFalse(CategoryEdits.nameFree(p, " кафе "))
        assertFalse(CategoryEdits.nameFree(p, "Доход"))
        assertFalse(CategoryEdits.nameFree(p, "   "))
        assertTrue(CategoryEdits.nameFree(p, "Кафе", except = "Кафе"))
        assertFailsWith<IllegalArgumentException> { CategoryEdits.add(p, "Такси", "Транспорт", "taxi", 0xFF0EA5A5) }
        assertFailsWith<IllegalArgumentException> { CategoryEdits.edit(p, "Кафе", "Продукты", "cafe", 0xFFF2913F) }
        // Скрытая категория имя не освобождает.
        assertFalse(CategoryEdits.nameFree(CategoryEdits.setHidden(p, "Аптека", true), "Аптека"))
        // Название из старых записей занять нельзя: записи слились бы.
        val old = p.copy(ops = p.ops + Op("z", Demo.today, -rub(10), "Карта", "Старая категория"))
        assertFalse(CategoryEdits.nameFree(old, "Старая категория"))
        assertTrue(CategoryEdits.nameFree(p, "Старая категория"))
        assertFalse(CategoryEdits.nameFree(p, "Транспорт"))
    }

    @Test fun categoriesSurviveSaveAndLoad() {
        var q = CategoryEdits.add(p.copy(demo = false), "Рыбалка", "Отдых", "paw", 0xFF0EA5A5)
        q = CategoryEdits.edit(q, "Кафе", "Рестораны", "cafe", 0xFFFF6B70)
        q = CategoryEdits.setHidden(q, "Аптека", true)
        q = CategoryEdits.setHidden(q, "Рыбалка", true)
        val text = ProfileJson.write(q)
        val back = ProfileJson.read(text)
        assertEquals(q, back)
        assertEquals(q.cats, back.cats)
        assertEquals(CategoryEdits.all(q), CategoryEdits.all(back))
    }

    @Test fun oldFileWithoutCategoriesReads() {
        // Файл до этой задачи: поля «cats» нет — библиотека как есть.
        val text = ProfileJson.write(Demo.profile.copy(demo = false))
        assertFalse(text.contains("\"cats\""))
        val old = ProfileJson.read(text)
        assertEquals(emptyList(), old.cats)
        assertEquals(35, CategoryEdits.visible(old).size)
        assertEquals(Demo.profile.copy(demo = false), old)
        // Чужие значения по умолчанию: у записи без значка и цвета берутся «Прочее» и серый.
        val partial = text.replaceFirst("\"setup\"", "\"cats\": [{\"name\": \"Рыбалка\", \"group\": \"Отдых\"}], \"setup\"")
        val one = ProfileJson.read(partial).cats.single()
        assertEquals(CatDef("Рыбалка", "Отдых", "more", 0xFF9AA3B2), one)
        assertNotNull(CategoryEdits.find(ProfileJson.read(partial), "Рыбалка"))
    }
}
