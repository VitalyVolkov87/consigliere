package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import com.wolfpaw.consigliere3.ui.kit.rubText
import kotlin.math.abs

/**
 * Поиск по записям человека.
 *
 * Записей становится много, и найти старую покупку можно было только листая месяцы. Ищем по названию,
 * категории и сумме: «кофе», «продукты», «450». Пустой запрос показывает последние записи,
 * чтобы лист не открывался пустым. Порядок всегда от свежих к старым, импорт и сверка тоже находятся.
 */
internal fun searchOps(ops: List<Op>, query: String, limit: Int = 50): List<Op> =
    searchIn(opsNewestFirst(ops), query, limit)

/**
 * Записи от свежих к старым. Порядок один на поиск и на выдачу, поэтому считается отдельно:
 * на файле в тысячи записей сортировка на каждую букву запроса дороже самого поиска.
 */
internal fun opsNewestFirst(ops: List<Op>): List<Op> = ops.sortedWith(
    compareByDescending<Op> { it.date.epochDay }.thenByDescending { it.recordedAt.epochDay },
)

/** Поиск по уже отсортированным записям: порядок готов, остаётся сравнение с запросом. */
internal fun searchIn(newestFirst: List<Op>, query: String, limit: Int = 50): List<Op> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return newestFirst.take(limit)
    val digits = q.filter { it.isDigit() }
    return newestFirst.filter { op ->
        val inText = op.note.lowercase().contains(q) || op.category.lowercase().contains(q)
        val inAmount = digits.isNotEmpty() && rubText(Kop(abs(op.amount.v))).filter { it.isDigit() }.contains(digits)
        inText || inAmount
    }.take(limit)
}

/** Строка результата: «26 ноября · Кофе · 450 ₽». Знак суммы сохраняется как в записи. */
internal fun searchRowText(op: Op): String {
    val name = op.note.ifBlank { op.category.ifBlank { "Запись" } }
    val sign = if (op.amount.v < 0L) "−" else "+"
    return sign + rubText(Kop(abs(op.amount.v))) + "\u00A0₽"
}

/**
 * Лист поиска по записям: поле, подсказка и найденные строки.
 *
 * Нажатие на строку открывает ту же правку записи, что и лента: второй правки в приложении нет.
 * Пустой запрос показывает последние записи, поэтому лист не выглядит пустым при открытии.
 */
@Composable
internal fun OpSearchSheet(state: AppState, onPick: (Op) -> Unit, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var query by remember { mutableStateOf("") }
    // Сортировка одна на весь список записей, а не на каждую букву запроса.
    val newest = remember(profile.ops) { opsNewestFirst(profile.ops) }
    val found = remember(newest, query) { searchIn(newest, query) }

    ExplainSheet("Поиск по записям", onClose) {
        Text("Что искать", color = Kit.Muted, fontSize = KitType.Label.sp, modifier = Modifier.padding(top = 4.dp))
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(color = Kit.Text, fontSize = 16.sp),
            cursorBrush = SolidColor(Kit.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .background(Kit.Bg, androidx.compose.foundation.shape.RoundedCornerShape(Kit.RadiusSmall))
                .border(1.dp, Kit.Line, androidx.compose.foundation.shape.RoundedCornerShape(Kit.RadiusSmall))
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("op-search-field")
                .semantics { contentDescription = "Что искать: название, категория или сумма" },
        )
        Text(
            "Ищем по названию, категории и сумме. Пустое поле показывает последние записи.",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
        if (profile.ops.isEmpty()) {
            // Пустой профиль и неудачный запрос это разные состояния: не стоит винить поиск в пустоте.
            Text(
                "Записей пока нет. Они появляются, когда вы записываете трату или доход.",
                color = Kit.Muted,
                fontSize = KitType.Label.sp,
            )
            return@ExplainSheet
        }
        if (found.isEmpty()) {
            Text("Ничего не нашлось. Попробуйте другое слово или сумму.", color = Kit.Muted, fontSize = KitType.Label.sp)
            return@ExplainSheet
        }
        found.forEach { op ->
            val name = op.note.ifBlank { op.category.ifBlank { "Запись" } }
            val account = profile.accounts.firstOrNull { it.id == op.account }?.name ?: "Карта"
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Kit.Touch)
                    .accessibleClick({ onPick(op) }, name + ", " + dayMonth(op.date) + ", " + searchRowText(op))
                    .padding(vertical = 6.dp)
                    .testTag("op-search-row-" + op.id.v),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, color = Kit.Text, fontSize = KitType.Emphasis.sp, maxLines = 1)
                    Text(
                        dayMonth(op.date) + " · " + account + " · " + op.category.ifBlank { "без категории" },
                        color = Kit.Muted,
                        fontSize = KitType.Small.sp,
                        maxLines = 1,
                    )
                }
                Text(
                    searchRowText(op),
                    color = if (op.amount.v < 0L) Kit.Text else Kit.Green,
                    fontSize = KitType.Emphasis.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
