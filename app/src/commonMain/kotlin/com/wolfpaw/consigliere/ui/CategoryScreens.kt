package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.CatItem
import com.wolfpaw.consigliere.core.CatLibrary
import com.wolfpaw.consigliere.core.CategoryEdits

/** Значки для своих категорий: только из набора [ICON_PATHS]. */
val CAT_ICONS = listOf(
    "food", "cafe", "bag", "cart", "home", "sofa", "wrench", "phone", "wifi", "tv", "globe", "bus", "taxi", "fuel", "car",
    "ticket", "pill", "heart", "gym", "scissors", "baby", "kid", "grad", "gift", "shirt", "plane", "book", "paw", "bank",
    "card", "coin", "cash", "bolt", "sun", "shield", "chart", "flag", "gear", "more",
)

/** Цвета для своих категорий: те же, что у библиотеки (зелёный, оранжевый, фиолетовый, синий, бирюзовый, красный, жёлтый, серый). */
val CAT_COLORS: List<Long> = listOf(0xFF4CC38A, 0xFFF2913F, 0xFFB59BFF, 0xFF8FA8FF, 0xFF0EA5A5, 0xFFFF6B70, 0xFFFFC53D, 0xFF9AA3B2)

@Composable
private fun CatTile(c: CatItem, modifier: Modifier, dim: Boolean = false, onClick: () -> Unit) {
    val col = if (dim) C.faint else Color(c.color)
    Column(modifier.height(64.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).clickable(onClick = onClick).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
        Ic(c.icon, col, 20); T(c.name, 11, color = if (dim) C.muted else C.text, align = TextAlign.Center, lines = 2)
    }
}

@Composable
private fun CatRows(items: List<CatItem>, dim: Boolean = false, onPick: (CatItem) -> Unit) {
    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { c -> CatTile(c, Modifier.weight(1f), dim) { onPick(c) } }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/**
 * «Категории» (экран 4.21): группы со значками, поиск, своя категория. Нажатие на категорию открывает правку:
 * название, значок, цвет, скрыть. Скрытые лежат внизу и из старых записей не пропадают.
 */
@Composable
fun CategoriesSheet(model: AppModel, onClose: () -> Unit, onEdit: (String) -> Unit, onNew: () -> Unit, query0: String = "") {
    val all = CategoryEdits.all(model.profile)
    var q by remember { mutableStateOf(query0) }
    val s = q.trim().lowercase()
    val shown = all.filter { s.isEmpty() || it.name.lowercase().contains(s) }
    val visible = shown.filterNot { it.hidden }
    val hidden = shown.filter { it.hidden }
    Sheet(onClose) {
        H1("Категории")
        val n = all.count { !it.hidden }
        Sub("$n ${plural(n, "категория", "категории", "категорий")} в ${CatLibrary.groups.size} группах. Нажмите на категорию: переименовать, сменить значок, скрыть. При записи траты категорию можно не выбирать.")
        TextIn(q, { q = it }, "Найти категорию")
        Row { Btn2("Своя категория", "plus", onClick = onNew) }
        visible.groupBy { it.group }.forEach { (g, items) ->
            Lbl(g.uppercase())
            CatRows(items) { onEdit(it.name) }
        }
        if (hidden.isNotEmpty()) {
            Lbl("СКРЫТЫЕ · ${hidden.size}")
            CatRows(hidden, dim = true) { onEdit(it.name) }
            Sub("Скрытые не предлагаются при записи траты. В старых записях они остаются.", size = 12)
        }
        if (shown.isEmpty()) Sub("Такой категории нет. Можно добавить свою.")
    }
}

/**
 * Категория (новая или существующая): название, значок и цвет из наборов [CAT_ICONS] и [CAT_COLORS].
 * Переименование меняет название и в записях, и в платежах. Для новой выбирается группа.
 * Параметры [name0], [icon0], [color0], [group0] задают начальные значения (для снимков).
 */
@Composable
fun CategoryEditSheet(model: AppModel, name: String?, onClose: () -> Unit, name0: String? = null, icon0: String? = null, color0: Long? = null, group0: String? = null) {
    val p = model.profile
    val cur = name?.let { CategoryEdits.find(p, it) }
    var title by remember { mutableStateOf(name0 ?: cur?.name ?: "") }
    var icon by remember { mutableStateOf(icon0 ?: cur?.icon ?: "more") }
    var color by remember { mutableStateOf(color0 ?: cur?.color ?: CAT_COLORS[3]) }
    var group by remember { mutableStateOf(group0 ?: cur?.group ?: "Другое") }
    var err by remember { mutableStateOf<String?>(null) }
    Sheet(onClose) {
        val col = Color(color)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(tint(col)), contentAlignment = Alignment.Center) { Ic(icon, col, 22) }
            Column(Modifier.weight(1f)) {
                H1(if (cur == null) "Новая категория" else cur.name)
                Sub(if (cur == null) "Своя категория" else cur.group + if (cur.custom) " · своя" else "")
            }
        }
        Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(title, { title = it; err = null }, "например, Рыбалка") }
        if (cur == null) Column {
            Lbl("Группа"); Spacer(Modifier.height(6.dp))
            CatLibrary.groups.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { g -> Chip(g, group == g, Modifier.weight(1f), pad = 8) { group = g } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Column {
            Lbl("Значок"); Spacer(Modifier.height(6.dp))
            CAT_ICONS.chunked(7).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { ic ->
                        val on = ic == icon
                        Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.selected else C.raised)
                            .then(if (on) Modifier.border(2.dp, C.accent, RoundedCornerShape(12.dp)) else Modifier).clickable { icon = ic }, contentAlignment = Alignment.Center) {
                            Ic(ic, if (on) col else C.muted, 22)
                        }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Column {
            Lbl("Цвет"); Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CAT_COLORS.forEach { c ->
                    val on = c == color
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).then(if (on) Modifier.border(3.dp, C.text, CircleShape) else Modifier).clickable { color = c },
                        contentAlignment = Alignment.Center) { if (on) Ic("check", C.bg, 18, 3f) }
                }
            }
        }
        if (cur != null && title.trim() != cur.name) {
            val used = p.ops.count { it.category == cur.name } + p.bills.count { it.category == cur.name }
            if (used > 0) Note("Записей и платежей с этой категорией: $used. Название поменяется и в них.", "info")
        }
        err?.let { Sub(it, color = C.red) }
        Spacer(Modifier.weight(1f))
        Btn(if (cur == null) "Добавить" else "Сохранить", title.isNotBlank()) {
            if (!CategoryEdits.nameFree(p, title, cur?.name)) { err = "Такая категория уже есть"; return@Btn }
            if (cur == null) model.addCategory(title.trim(), group, icon, color) else model.editCategory(cur.name, title.trim(), icon, color)
            onClose()
        }
        if (cur != null) {
            Row {
                Btn2(if (cur.hidden) "Вернуть в список" else "Скрыть", if (cur.hidden) "eye" else "eyeoff") { model.setCategoryHidden(cur.name, !cur.hidden); onClose() }
            }
            Sub(if (cur.hidden) "Сейчас категория скрыта: при записи траты её не видно, в старых записях она осталась." else "Скрытая категория не предлагается при записи траты. В старых записях остаётся.", size = 12)
        }
    }
}
