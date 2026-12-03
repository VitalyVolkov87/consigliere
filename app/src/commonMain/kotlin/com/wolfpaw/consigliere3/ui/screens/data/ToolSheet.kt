package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.model.InvestmentKind
import com.wolfpaw.consigliere3.core.model.InvestmentTool
import com.wolfpaw.consigliere3.core.model.NewIds
import com.wolfpaw.consigliere3.core.model.ToolId
import com.wolfpaw.consigliere3.core.model.YieldBp
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.KitConfirm
import com.wolfpaw.consigliere3.ui.screens.money.EditButton
import com.wolfpaw.consigliere3.ui.screens.money.EditHint
import com.wolfpaw.consigliere3.ui.screens.money.EditNote
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet

/**
 * Лист инструмента (макет 3.25): что это, какая доходность и какой риск.
 *
 * Числа доходности вводит человек: приложение не подставляет типичные значения и не считает их обещанием.
 * Обычную доходность можно оставить пустой, и тогда обычный исход портфеля не считается: выдумывать
 * её нельзя, а ноль это тоже доходность, только другая.
 *
 * [id] null значит новый инструмент.
 */
@Composable
fun ToolSheet(state: AppState, id: String?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val existing = id?.let { toolId -> profile.tools.firstOrNull { it.id.v == toolId } }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var kind by remember { mutableStateOf(existing?.kind ?: InvestmentKind.BANK) }
    var currency by remember { mutableStateOf(existing?.currency ?: "RUB") }
    var normal by remember { mutableStateOf(existing?.normalBp?.let { yieldText(it) }.orEmpty()) }
    var worst by remember { mutableStateOf(yieldText(existing?.worstBp ?: YieldBp(0))) }
    var best by remember { mutableStateOf(yieldText(existing?.bestBp ?: YieldBp(0))) }
    var loss by remember { mutableStateOf(percentText(existing?.lossChanceBp?.v ?: 0)) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    // Портфели, в которых инструмент уже стоит: удалять из-под них нельзя, состав станет неполным.
    val usedBy = profile.portfolios.filter { pf -> existing != null && pf.shares.any { it.tool == existing.id } }

    ExplainSheet(if (existing == null) "Новый инструмент" else existing.name, onClose) {
        KitLabel(
            "Доходность это ваша оценка, а не обещание приложения. Обычную можно не задавать: " +
                "тогда обычный год портфеля не считается.",
        )

        KitCard {
            KitTitle("Что это")
            Field("Название", name, "tool-name", "Название инструмента") { name = it }
            KitLabel("Вид")
            KindChips(kind) { picked -> kind = picked; error = null }
            Field("Валюта", currency, "tool-currency", "Валюта инструмента, три буквы") {
                currency = it.filter { ch -> ch.isLetter() }.uppercase().take(3)
            }
            if (kind.canLoseAll) {
                EditNote("Этот вид может потерять всё: такие деньги не подушка и не резерв.")
            }
        }

        KitCard {
            KitTitle("Доходность за год")
            Field("Обычная доходность, %", normal, "tool-normal", "Обычная доходность за год в процентах, можно пусто") {
                normal = percentInputText(it, minus = false)
            }
            Field("Худший год, %", worst, "tool-worst", "Худший год в процентах, можно с минусом") {
                worst = percentInputText(it, minus = true)
            }
            Field("Лучший год, %", best, "tool-best", "Лучший год в процентах") {
                best = percentInputText(it, minus = false)
            }
            EditNote("Худший и лучший год это границы: в плохой год все инструменты падают сразу.")
        }

        KitCard {
            KitTitle("Риск")
            Field("Шанс почти полной потери, %", loss, "tool-loss", "Оценка шанса почти полной потери") {
                loss = percentInputText(it, minus = false)
            }
            EditNote("Это ваша оценка, а не гарантия. Ноль значит, что потерять всё вы не допускаете.")
        }

        KitCard {
            KitTitle("Заметка")
            Field("Для себя", note, "tool-note", "Заметка об инструменте") { note = it }
            EditNote("Например: снять по сроку, сделка на три месяца.")
        }

        error?.let { EditHint(it) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditButton(if (existing == null) "Добавить" else "Сохранить", "tool-save", Modifier.weight(1f)) {
                val problem = saveTool(state, existing, name, kind, currency, normal, worst, best, loss, note, onClose)
                error = problem
            }
            EditButton("Отмена", "tool-cancel", Modifier.weight(1f), plain = true) { onClose() }
        }

        if (existing != null) {
            if (usedBy.isEmpty()) {
                EditButton("Удалить инструмент", "tool-delete", Modifier.fillMaxWidth(), danger = true) { askDelete = true }
            } else {
                EditHint("Инструмент входит в портфель «" + usedBy.first().name + "»: сначала уберите его из состава.")
            }
        }
    }

    if (askDelete && existing != null) {
        KitConfirm(
            tag = "tool-delete-dialog",
            title = "Удалить «" + existing.name + "»?",
            sub = "Инструмент исчезнет из каталога. В портфелях его нет, поэтому числа там не изменятся.",
            confirmTag = "tool-delete-confirm",
            cancelTag = "tool-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                state.edit { p -> p.copy(tools = p.tools.filterNot { it.id == existing.id }) }
                askDelete = false
                onClose()
            },
        )
    }
}

/**
 * Проверка формы и запись инструмента. Возвращает причину отказа или null после сохранения.
 *
 * Проверки повторяют правила модели, но говорят словами: модель бросила бы исключение, а человеку нужен
 * ответ в листе. Сохранение идёт через [AppState.edit], то есть тем же путём, что и остальные данные.
 */
private fun saveTool(
    state: AppState,
    existing: InvestmentTool?,
    name: String,
    kind: InvestmentKind,
    currency: String,
    normal: String,
    worst: String,
    best: String,
    loss: String,
    note: String,
    onClose: () -> Unit,
): String? {
    if (name.isBlank()) return "Введите название: без него инструмент не найти в списке."
    if (currency.isBlank()) return "Введите валюту: RUB, USD, EUR."
    val normalBp = if (normal.isBlank()) null else parseYieldBp(normal)
    val worstBp = parseYieldBp(worst)
    val bestBp = parseYieldBp(best)
    val lossBp = parseShareBp(loss)
    if (normal.isNotBlank() && normalBp == null) return "Обычная доходность не распознана: нужно число процентов."
    if (worstBp == null) return "Худший год не распознан: число процентов, можно с минусом."
    if (bestBp == null) return "Лучший год не распознан: число процентов."
    if (lossBp == null) return "Шанс потери не распознан: от 0 до 100 процентов."
    if (worstBp.v > bestBp.v) return "Худший год не может быть лучше лучшего."

    val tool = InvestmentTool(
        id = existing?.id ?: ToolId(NewIds.next("tool")),
        name = name.trim(),
        kind = kind,
        currency = currency.uppercase(),
        normalBp = normalBp,
        worstBp = worstBp,
        bestBp = bestBp,
        lossChanceBp = lossBp,
        note = note.trim(),
    )
    state.edit { p ->
        p.copy(tools = if (existing == null) p.tools + tool else p.tools.map { if (it.id == tool.id) tool else it })
    }
    onClose()
    return null
}

/** Поле ввода с подписью. Суммы и проценты проверяются при сохранении, а не на каждой букве. */
@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Kit.Text, fontSize = 16.sp),
            cursorBrush = SolidColor(Kit.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}

/** Вид инструмента чипами: переносятся строками, поэтому крупный шрифт не режет подписи. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindChips(selected: InvestmentKind, onPick: (InvestmentKind) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InvestmentKind.values().forEach { kind ->
            val on = kind == selected
            Box(
                Modifier
                    .heightIn(min = 38.dp)
                    .background(if (on) Kit.Cobalt else Kit.SurfaceHigh, RoundedCornerShape(19.dp))
                    .accessibleClick({ onPick(kind) }, "Вид " + kind.label),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    kind.label,
                    color = if (on) Kit.OnCobalt else Kit.Text,
                    fontSize = KitType.Body.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** В поле процента остаются цифры, минус и разделитель дробной части: остальное человек не набирал. */
private fun percentInputText(text: String, minus: Boolean): String =
    text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || (minus && (ch == '-' || ch == '−')) }.take(9)
