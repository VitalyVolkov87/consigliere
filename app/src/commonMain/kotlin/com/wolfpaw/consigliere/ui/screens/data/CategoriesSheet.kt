package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.ProfileCategory
import com.wolfpaw.consigliere.core.model.newCategoryId
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.categories.categoryLimitText
import com.wolfpaw.consigliere.ui.categories.categorySections
import com.wolfpaw.consigliere.ui.categories.categoriesSummary
import com.wolfpaw.consigliere.ui.categories.defaultCategories
import com.wolfpaw.consigliere.ui.categories.iconOf
import com.wolfpaw.consigliere.ui.categories.setCategoryLimit
import com.wolfpaw.consigliere.ui.kit.CategoryGlyph
import com.wolfpaw.consigliere.ui.kit.CategoryIcon
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Видна ли полоса лимита под категорией (решение владельца 01.12, `B-145`).
 *
 * Правило одно: лимит задан или его сейчас правят. Пустая полоса «Без лимита» у тридцати пяти
 * категорий это около 3 000 dp прокрутки, ради которой человек и не открывает лист.
 */
internal fun limitBandVisible(limit: com.wolfpaw.consigliere.core.Kop, editing: Boolean): Boolean =
    limit.v > 0L || editing

/**
 * Категории трат (4.21): значок, скрытие, свои названия.
 *
 * Встроенную категорию нельзя удалить, только скрыть: старые записи не должны потерять вид.
 * Своя категория удаляется целиком, но записи с ней остаются и показываются как «Без категории».
 * Скрытые категории не предлагаются при записи траты.
 */
@Composable
fun CategoriesSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val list = defaultCategories(profile)
    val sections = categorySections(profile)
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(CategoryGlyph.BASKET) }
    var error by remember { mutableStateOf<String?>(null) }
    // Переименование своей категории: старая запись помнит идентификатор, поэтому имя можно менять.
    var renaming by remember { mutableStateOf<ProfileCategory?>(null) }
    var renameText by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    // Лимит на месяц: лимит это сумма на месяц целиком, а не на день (решение владельца 28.11, B-43).
    var limitEditing by remember { mutableStateOf<ProfileCategory?>(null) }
    var limitText by remember { mutableStateOf("") }
    var limitError by remember { mutableStateOf<String?>(null) }
    // Выбор категории для нового лимита: без него лимит негде задать, если полоса спрятана.
    var picking by remember { mutableStateOf(false) }

    ExplainSheet(if (picking) "Куда лимит" else "Категории", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (picking) {
                KitCard {
                    KitTitle("Выберите категорию")
                    KitLabel("Лимит это сумма на месяц целиком, а не на день.")
                }
                sections.flatMap { s -> s.items }.forEach { c ->
                    KitCard {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                                .accessibleClick(
                                    onClick = {
                                        limitEditing = c
                                        limitText = if (c.limit.v > 0L) rubText(c.limit) else ""
                                        limitError = null
                                        picking = false
                                    },
                                    description = "Задать лимит категории «" + c.name + "»",
                                )
                                .testTag("category-limit-pick-" + c.name),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(c.name, color = Kit.Text, fontSize = KitType.Emphasis.sp)
                        }
                    }
                }
                KitButton("Отмена", Modifier.fillMaxWidth().testTag("category-limit-pick-cancel"), secondary = true, fullWidth = true) { picking = false }
                return@Column
            }
            KitCard {
                KitTitle("Все категории")
                KitLabel(categoriesSummary(profile))
                KitLabel(
                    "Лимит виден у тех категорий, где он задан.",
                    Modifier.testTag("categories-limit-hint"),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                        .accessibleClick({ picking = true }, "Задать лимит категории")
                        .testTag("categories-limit-add"),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text("Задать лимит", color = Kit.Accent, fontSize = KitType.Emphasis.sp)
                }
                // Разделы идут по девять групп каталога, свои и прежние в конце. Заголовок ставится
                // перед первой категорией своего раздела, поэтому цикл один и вложенность не растёт.
                var section = ""
                sections.flatMap { s -> s.items.map { c -> c to s.title } }.forEach { (c, title) ->
                    if (title != section) {
                        section = title
                        KitLabel(title.uppercase(), Modifier.padding(top = 8.dp))
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 3.dp).testTag("category-row-" + c.name),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CategoryIcon(iconOf(c), Kit.Text, 18.dp, label = c.name)
                            Text(
                                c.name + if (c.hidden) " · скрыта" else "",
                                Modifier.weight(1f),
                                color = if (c.hidden) Kit.Muted else Kit.Text,
                                fontSize = KitType.Emphasis.sp,
                            )
                            Text(
                                if (c.hidden) "показать" else "скрыть",
                                Modifier
                                    .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                                    .accessibleClick(
                                        onClick = { state.edit { p -> p.copy(categories = toggle(p, c)) } },
                                        description = if (c.hidden) "Показать категорию" else "Скрыть категорию",
                                    )
                                    .testTag("category-hide-" + c.name),
                                color = Kit.Accent,
                                fontSize = KitType.Small.sp,
                            )
                            if (c.custom) {
                                Text(
                                    "переименовать",
                                    Modifier
                                        .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                                        .accessibleClick(
                                            onClick = {
                                                renaming = c
                                                renameText = c.name
                                                renameError = null
                                            },
                                            description = "Переименовать категорию «" + c.name + "»",
                                        )
                                        .testTag("category-rename-" + c.name),
                                    color = Kit.Accent,
                                    fontSize = KitType.Small.sp,
                                )
                                Text(
                                    "удалить",
                                    Modifier
                                        .clickable {
                                            state.edit { p -> p.copy(categories = p.categories.filterNot { it.name == c.name } +
                                                ProfileCategory(c.name, "", hidden = true, custom = false, id = c.id.ifBlank { c.name })) }
                                        }
                                        .testTag("category-delete-" + c.name),
                                    color = Kit.Danger,
                                    fontSize = KitType.Small.sp,
                                )
                            }
                        }
                        // Лимит на месяц стоит под названием: в строке с тремя кнопками места на него нет.
                        // Полоса видна только там, где лимит задан, или пока его правят (решение владельца
                        // 01.12, `B-145`): 35 пустых полос это около 3 000 dp прокрутки зря.
                        if (!limitBandVisible(c.limit, limitEditing?.let { it.id.ifBlank { it.name } } == c.id.ifBlank { c.name })) {
                            return@Column
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                                .accessibleClick(
                                    onClick = {
                                        limitEditing = c
                                        limitText = if (c.limit.v > 0L) rubText(c.limit) else ""
                                        limitError = null
                                    },
                                    description = "Изменить лимит категории «" + c.name + "»",
                                )
                                .testTag("category-limit-" + c.name),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                categoryLimitText(c.limit),
                                color = if (c.limit.v > 0L) Kit.Accent else Kit.Muted,
                                fontSize = KitType.Small.sp,
                            )
                        }
                        // Правка лимита открывается под своей строкой, а не отдельной карточкой внизу
                        // списка из восемнадцати категорий: иначе человек нажимает и не видит, где вводить.
                        if (limitEditing?.let { it.id.ifBlank { it.name } } == c.id.ifBlank { c.name }) {
                            KitField(
                                "Лимит на месяц",
                                limitText,
                                { text -> limitText = text; limitError = null },
                                unit = "₽",
                                placeholder = "нет",
                                numeric = true,
                                tag = "category-limit-field",
                            )
                            Text(
                                "Лимит это сумма на месяц целиком, а не на день.",
                                Modifier.fillMaxWidth(),
                                color = Kit.Muted,
                                fontSize = KitType.Label.sp,
                            )
                            limitError?.let {
                                Text(
                                    it,
                                    Modifier.fillMaxWidth().testTag("category-limit-error"),
                                    color = Kit.Danger,
                                    fontSize = KitType.Label.sp,
                                )
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) {
                                    KitButton("Сохранить", Modifier.testTag("category-limit-save"), secondary = true, fullWidth = true) {
                                        val sum = parseRubText(limitText)
                                        if (sum == null || sum.v <= 0L) {
                                            limitError = "Нужна сумма, например 30 000"
                                        } else {
                                            val result = state.edit { p -> p.copy(categories = setCategoryLimit(p.categories, c, sum)) }
                                            if (result is SaveOutcome.Failed) limitError = result.message else limitEditing = null
                                        }
                                    }
                                }
                                val has = c.limit.v > 0L
                                Text(
                                    if (has) "Снять лимит" else "Отмена",
                                    Modifier
                                        .clickable {
                                            if (has) {
                                                val result = state.edit { p -> p.copy(categories = setCategoryLimit(p.categories, c, Kop(0))) }
                                                if (result is SaveOutcome.Failed) {
                                                    limitError = result.message
                                                    return@clickable
                                                }
                                            }
                                            limitEditing = null
                                        }
                                        .padding(vertical = 12.dp, horizontal = 8.dp)
                                        .testTag(if (has) "category-limit-clear" else "category-limit-cancel"),
                                    color = Kit.Muted,
                                    fontSize = KitType.Body.sp,
                                )
                            }
                        }
                    }
                }
            }

            renaming?.let { target ->
                KitCard {
                    KitTitle("Переименовать «" + target.name + "»")
                    KitTextInput(
                        value = renameText,
                        onValueChange = { text -> renameText = text; renameError = null },
                        modifier = Modifier
                            .fillMaxWidth()
                            .kitInputBox()
                            .testTag("category-rename-field")
                            .semantics { contentDescription = "Новое название категории" },
                    )
                    renameError?.let {
                        Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), color = Kit.Danger, fontSize = KitType.Label.sp)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitButton("Сохранить", Modifier.weight(1f).testTag("category-rename-save"), secondary = true) {
                            val title = renameText.trim()
                            if (title.isEmpty()) {
                                renameError = "Введите название"
                            } else if (list.any { it.name.equals(title, ignoreCase = true) && it.name != target.name }) {
                                renameError = "Такая категория уже есть"
                            } else {
                                val result = state.edit { p ->
                                    p.copy(
                                        categories = p.categories.map {
                                            if (it.id == target.id.ifBlank { target.name }) it.copy(name = title) else it
                                        },
                                        // Записи держатся за идентификатор: имя обновляем, чтобы старые
                                        // записи не показывали прежнее название.
                                        ops = p.ops.map { op ->
                                            if (op.categoryId == target.id.ifBlank { target.name } ||
                                                (op.categoryId.isBlank() && op.category == target.name)
                                            ) op.copy(category = title) else op
                                        },
                                    )
                                }
                                if (result is SaveOutcome.Failed) renameError = result.message else renaming = null
                            }
                        }
                        Text(
                            "Отмена",
                            Modifier
                                .clickable { renaming = null }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("category-rename-cancel"),
                            color = Kit.Muted,
                            fontSize = KitType.Body.sp,
                        )
                    }
                }
            }

            KitCard {
                KitTitle("Своя категория")
                KitTextInput(
                    value = name,
                    onValueChange = { name = it; error = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .kitInputBox()
                        .testTag("category-name")
                        .semantics { contentDescription = "Название своей категории" },
                )
                Text("Значок", color = Kit.Muted, fontSize = KitType.Small.sp, modifier = Modifier.padding(top = 6.dp))
                // Форм стало больше, чем влезало в один ряд: все 28 идут строками по семь,
                // иначе половина набора просто не была бы доступна.
                CategoryGlyph.entries.filter { it != CategoryGlyph.NONE }.chunked(7).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { g ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                                    .accessibleClick({ icon = g }, "Значок " + g.title)
                                    .testTag("category-icon-" + g.name),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) { CategoryIcon(g, if (icon == g) Kit.Accent else Kit.Muted, 20.dp) }
                        }
                        repeat(7 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
                error?.let { Text(it, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("category-error"), color = Kit.Danger, fontSize = KitType.Label.sp) }
                KitButton("Добавить категорию", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("category-add"), fullWidth = true) {
                    val title = name.trim()
                    if (title.isEmpty()) {
                        error = "Введите название"
                    } else if (list.any { it.name.equals(title, ignoreCase = true) }) {
                        error = "Такая категория уже есть"
                    } else {
                        val result = state.edit { p ->
                            p.copy(categories = p.categories.filterNot { it.name == title } +
                                ProfileCategory(title, icon.name, hidden = false, custom = true, id = newCategoryId(p)))
                        }
                        if (result is SaveOutcome.Failed) error = result.message else name = ""
                    }
                }
            }

            KitLabel("Скрытые категории не предлагаются при записи, но старые записи с ними остаются.")
        }
    }
}

/** Переключает видимость: храним только отличие от каталога по умолчанию. */
private fun toggle(profile: com.wolfpaw.consigliere.core.model.Profile, c: ProfileCategory): List<ProfileCategory> {
    val rest = profile.categories.filterNot { it.name == c.name }
    val updated = if (c.custom) {
        c.copy(hidden = !c.hidden)
    } else {
        ProfileCategory(c.name, c.icon, hidden = !c.hidden, custom = false, id = c.id.ifBlank { c.name })
    }
    return rest + updated
}
