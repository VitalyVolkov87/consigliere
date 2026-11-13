package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Снимки задачи №8 «Категории»: список, своя категория (значок и цвет), скрытые. Формат — как в [ShotsTest]. */
class CategoryShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)

    /** Высокий снимок: виден весь список, включая скрытые внизу. */
    private fun tall(name: String, content: @Composable () -> Unit) = render(name, 3600, content)

    private fun render(name: String, h: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(780, h, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private val own = Demo.profile.copy(demo = false)
    private fun model(p: Profile = own) = AppModel(null, { Demo.today }, p)

    @Test fun shots() {
        tall("Categories") { App(model(), UiState(screen = "data", sheet = SheetReq("cats"))) }
        shot("CategoriesSearch", direct { CategoriesSheet(model(), {}, {}, {}, query0 = "о") })
        shot("DataCategories") { App(model(), UiState(screen = "data")) }

        // Своя категория и переименованная из библиотеки.
        var mine = CategoryEdits.add(own, "Рыбалка", "Отдых", "paw", 0xFF0EA5A5)
        mine = CategoryEdits.edit(mine, "Кафе", "Рестораны", "cafe", 0xFFFF6B70)
        shot("CategoriesCustom") { App(model(mine), UiState(screen = "data", sheet = SheetReq("cats"))) }
        shot("CategoryNew") { App(model(), UiState(screen = "data", sheet = SheetReq("cat"))) }
        shot("CategoryNewFilled", direct { CategoryEditSheet(model(), null, {}, name0 = "Рыбалка", icon0 = "paw", color0 = 0xFF0EA5A5, group0 = "Отдых") })
        shot("CategoryEdit") { App(model(), UiState(screen = "data", sheet = SheetReq("cat", id = "Кафе"))) }
        shot("CategoryEditRename", direct { CategoryEditSheet(model(), "Кафе", {}, name0 = "Рестораны") })
        shot("CategoryEditCustom") { App(model(mine), UiState(screen = "data", sheet = SheetReq("cat", id = "Рыбалка"))) }

        // Скрытые: «Аптека» и «Такси» уходят из выбора, но остаются в списке скрытых и в старых записях.
        val hid = CategoryEdits.setHidden(CategoryEdits.setHidden(own, "Аптека", true), "Такси", true)
        tall("CategoriesHidden") { App(model(hid), UiState(screen = "data", sheet = SheetReq("cats"))) }
        shot("CategoryEditHidden") { App(model(hid), UiState(screen = "data", sheet = SheetReq("cat", id = "Аптека"))) }
        // Полный выбор категории при записи траты («Все»): «Аптеки» и «Такси» в нём нет.
        tall("CategoryPickHidden") { CompositionLocalProvider(LocalCats provides hid.cats, LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { Sheet({}) { CatPicker("", {}, {}) } } } }
        shot("AddSpendQuick") { App(model(hid), UiState(sheet = SheetReq("add:spend"))) }
        shot("SearchHiddenOps") { App(model(hid), UiState(screen = "data", sheet = SheetReq("search"))) }
    }

    /** Модель: каждое действие сохраняется и переименовывает записи. */
    @Test fun modelActions() {
        val m = model()
        m.addCategory("Рыбалка", "Отдых", "paw", 0xFF0EA5A5)
        m.editCategory("Кафе", "Рестораны", "cafe", 0xFFF2913F)
        m.setCategoryHidden("Аптека", true)
        assertEquals(rub(3_140), m.profile.ops.filter { it.category == "Рестораны" }.sumOf { -it.amount })
        assertTrue(CategoryEdits.find(m.profile, "Аптека")!!.hidden)
        assertEquals(36, CategoryEdits.all(m.profile).size)
    }

    /** Полный выбор категории (catGroups) не содержит скрытых, но содержит свои и переименованные. */
    @Test fun pickerGroupsWithoutHidden() {
        var p = CategoryEdits.setHidden(CategoryEdits.setHidden(own, "Аптека", true), "Такси", true)
        p = CategoryEdits.add(p, "Рыбалка", "Отдых", "paw", 0xFF0EA5A5)
        val names = catGroups(p.cats).flatMap { g -> g.second.map { it.name } }
        assertTrue("Аптека" !in names && "Такси" !in names)
        assertTrue("Рыбалка" in names)
        assertEquals(34, names.size)
        assertEquals(35, catGroups(own.cats).sumOf { it.second.size })
        // Скрытая по-прежнему находится для старых записей.
        assertEquals("pill", catOf("Аптека", p.cats).icon)
    }
}
