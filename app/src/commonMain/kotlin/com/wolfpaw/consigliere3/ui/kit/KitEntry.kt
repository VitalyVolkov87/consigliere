package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Вход в проверку одной строкой (решение владельца 30.11, `B-197`): «Что будет, если» на «Деньгах»
 * и «Сценарий дохода» на «Плане».
 *
 * До волны 80 у каждого блока под кнопкой стояла подпись на две строки, и блок занимал три строки
 * там, где хватает одной. Владелец сказал: одной строкой. Объяснение не потерялось: у «проверки
 * покупки» оно читается диктором и стоит словами в листе, у сценария без работы остаётся подписью,
 * потому что кнопка там ведёт в другой раздел.
 *
 * Одна дверь на оба места: два блока с одним видом разошлись бы на следующей волне.
 */

/**
 * Ширина карточки, при которой название и кнопка ещё стоят в одной строке.
 *
 * На экране 360 dp под карточку остаётся 304 dp: названию и кнопке места хватает. На 320 dp
 * остаётся 264 dp, и «Сценарий дохода» резался до «Сценарий» (снимок `w99-03`). Порог стоит
 * между этими двумя числами.
 */
internal const val ENTRY_ROW_MIN_DP = 288

/**
 * Строкой или в столбик: ширина решает вместе с системным шрифтом.
 *
 * В строке кнопка забирает больше половины ширины карточки, поэтому название и кнопка живут рядом
 * только там, где названию остаётся не меньше [ENTRY_ROW_MIN_DP] точек. Крупный шрифт от 1,25
 * (`B-30`) переводит вход в столбик всегда: подпись кнопки растёт вместе с ним.
 */
internal fun entryStacked(fontScale: Float, contentDp: Int): Boolean =
    fontStepOf(fontScale).isBig || contentDp < ENTRY_ROW_MIN_DP

/**
 * Карточка входа: значок, название и кнопка одной строкой, подпись под ними только если она нужна.
 *
 * [talk] читает диктор вместо одного названия: там полное объяснение, когда на экране его нет.
 */
@Composable
fun KitEntryLine(
    icon: KitIcon,
    title: String,
    button: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Подпись под строкой: остаётся только там, где без неё кнопка непонятна. */
    note: String? = null,
    /**
     * Хвост строки перед кнопкой: счётчик ждущих предложений или число дел.
     * При крупном шрифте он встаёт под названием, а не выталкивает кнопку за край.
     */
    tail: String? = null,
    /**
     * Чек-бокс справа вместо кнопки: так «Что будет, если» включает и выключает заданные проверки
     * одной строкой (`B-206`). Нажатие по строке открывает лист, чек-бокс только переключает.
     */
    check: Boolean? = null,
    onCheck: (() -> Unit)? = null,
    checkTag: String = "entry-check",
    buttonTag: String = "entry-open",
    talk: String = title,
) {
    val scale = LocalDensity.current.fontScale
    Column(
        modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = Kit.Space12),
    ) {
        BoxWithConstraints {
            val stacked = entryStacked(scale, maxWidth.value.toInt())
            if (stacked) {
                Column(
                    Modifier.padding(vertical = Kit.Space8),
                    verticalArrangement = Arrangement.spacedBy(Kit.Space8),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EntryTitle(icon, title, talk, Modifier.weight(1f).accessibleClick(onClick, talk))
                        check?.let { KitCheckBox(it, checkTag, onCheck) }
                    }
                    tail?.let { EntryTail(it) }
                    if (button != null) {
                        KitButton(button, Modifier.testTag(buttonTag), fullWidth = true, onClick = onClick)
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Kit.Touch),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
                ) {
                    EntryTitle(icon, title, talk, Modifier.weight(1f).accessibleClick(onClick, talk))
                    tail?.let { EntryTail(it) }
                    if (check != null) {
                        KitCheckBox(check, checkTag, onCheck)
                    } else if (button != null) {
                        KitButton(button, Modifier.testTag(buttonTag), onClick = onClick)
                    }
                }
            }
        }
        note?.let { KitLabel(it, Modifier.padding(bottom = Kit.Space8)) }
    }
}

/**
 * Галочка с касанием 48 dp, квадратом 24 dp и галочкой кита.
 *
 * Публичная: ею включают сценарий и проверку в разделе правил (решение владельца 01.12, `B-223`),
 * а не только строку кита.
 */
@Composable
fun KitCheck(on: Boolean, tag: String, talk: String, onCheck: () -> Unit) {
    Box(
        Modifier
            .size(Kit.Touch)
            .accessibleClick(onCheck, talk)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .background(if (on) Kit.Accent else Kit.SurfaceHigh, RoundedCornerShape(6.dp))
                .border(2.dp, if (on) Kit.Accent else Kit.Line, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (on) KitIconView(KitIcon.CHECK, Kit.OnCobalt, 16.dp)
        }
    }
}

/** Чек-бокс строки: касание 48 dp, сам квадрат 24 dp, галочка кита. */
@Composable
private fun KitCheckBox(on: Boolean, tag: String, onCheck: (() -> Unit)?) {
    Box(
        Modifier
            .size(Kit.Touch)
            .then(if (onCheck != null) Modifier.accessibleClick(onCheck, if (on) "Выключить проверки" else "Включить проверки") else Modifier)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .background(if (on) Kit.Accent else Kit.SurfaceHigh, RoundedCornerShape(6.dp))
                .border(2.dp, if (on) Kit.Accent else Kit.Line, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (on) KitIconView(KitIcon.CHECK, Kit.OnCobalt, 16.dp)
        }
    }
}

/** Хвост строки: тихое число рядом с названием, не спорит с кнопкой. */
@Composable
private fun EntryTail(text: String) {
    KitText(text, color = Kit.Muted, size = KitType.Small, weight = FontWeight.Normal)
}

/** Название входа со значком: один вид в строке и в столбике. */
@Composable
private fun EntryTitle(icon: KitIcon, title: String, talk: String, modifier: Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = talk },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        KitIconView(icon, Kit.Accent, 16.dp)
        KitText(title, color = Kit.Text, size = KitType.Emphasis, weight = FontWeight.SemiBold)
    }
}

/**
 * Блок дел с числом справа (решение владельца 01.12, `B-213`).
 *
 * `[СЛОВА]` «весь блок должен быть кнопкой, а справа число уведомлений и предупреждений;
 * выдели эти блоки немного другим цветом». Поэтому здесь нет кнопки внутри: нажимается вся
 * строка, а число стоит справа и читается первым делом. Подложка своя, [Kit.SurfaceHigh],
 * чтобы эти два блока не сливались с обычными карточками.
 *
 * Число не показывается при нуле: «0 предупреждений» это не дело, а его отсутствие.
 */
@Composable
fun KitCountLine(
    icon: KitIcon,
    title: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Kit.Accent,
    tag: String = "count-line",
    talk: String = countLineTalk(title, count),
) {
    // При системном шрифте от 1,25 название мельче: «Предупреждения» одним словом иначе
    // рвётся по букве на 320 dp (`B-232`).
    val big = fontStepOf(LocalDensity.current.fontScale).isBig
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch + Kit.Space8)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.Radius))
            .testTag(tag)
            .accessibleClick(onClick, talk)
            .padding(horizontal = Kit.Space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        KitIconView(icon, tint, 18.dp)
        KitText(
            title,
            Modifier.weight(1f),
            color = Kit.Text,
            size = if (big) KitType.Label else KitType.Emphasis,
            weight = FontWeight.SemiBold,
        )
        // Число на шаг выше названия, а не заголовком экрана: 22 sp это кегль названия раздела,
        // и счётчик перетягивал внимание с дела (решение владельца 02.12, пункт 3, ответ «б»).
        // При нуле справа стоит серое «нет»: пустой край читался как незаполненный блок,
        // а озвучка уже говорила «нет», и слово на экране с ней совпадает.
        if (count > 0) {
            KitText(count.toString(), color = tint, size = KitType.Title, weight = FontWeight.Bold)
        } else {
            KitText("нет", color = Kit.Muted, size = KitType.Title, weight = FontWeight.Medium)
        }
    }
}

/** Что читает диктор у блока с числом: название и сколько дел, без слова «Открыть». */
internal fun countLineTalk(title: String, count: Int): String =
    title + ": " + if (count > 0) count.toString() else "нет"
