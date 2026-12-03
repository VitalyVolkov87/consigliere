package com.wolfpaw.consigliere3.ui.screens.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.SavedScenario
import com.wolfpaw.consigliere3.core.engine.ScenarioColumn
import com.wolfpaw.consigliere3.core.engine.scenarioColumns
import com.wolfpaw.consigliere3.core.engine.scenarioGain
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.Scenarios
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet

/**
 * Сравнение двух сценариев рядом (решение владельца 02.12, пункт 14, ответ «В: сравнить два»).
 *
 * `[СЛОВА]` «Сценарии - это полная хуйня... без смысла без цели». Цель, которую выбрал владелец:
 * два варианта рядом, таблица месяцев в две колонки.
 *
 * Слева и справа свои независимые выборы, «как есть» это план без сценария и доступен с любой
 * стороны (решение владельца 02.12, пункт 14, ответ «В: сравнить два», строка `B-263`). Числа даёт
 * [scenarioColumns] на копии профиля, тот же движок, что и в плане.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ScenarioCompareSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val items = Scenarios.items
    // Два независимых выбора (решение владельца 02.12, пункт 14, ответ «В: сравнить два»).
    // null это «как есть»: базовый профиль доступен с любой стороны.
    var leftId by remember { mutableStateOf<String?>(null) }
    var rightId by remember { mutableStateOf(items.firstOrNull()?.id) }
    val left = if (leftId == null) null else items.firstOrNull { it.id == leftId }
    val right = if (rightId == null) null else items.firstOrNull { it.id == rightId }

    ExplainSheet("Сравнить сценарии", onClose = onClose) {
        if (items.isEmpty()) {
            KitLabel("Сначала сохраните сценарий: сравнивать пока нечего.")
            KitButton(
                "Открыть сценарии",
                Modifier.fillMaxWidth().testTag("compare-to-scenarios"),
                fullWidth = true,
            ) { state.openScenarios() }
            return@ExplainSheet
        }
        KitLabel("Выберите два варианта: слева и справа. «Как есть» это план без сценария. Числа те же, что на «Плане».")
        val choices = listOf<SavedScenario?>(null) + items
        ComparePicker("Слева", choices, leftId, "compare-pick-left-") { leftId = it }
        ComparePicker("Справа", choices, rightId, "compare-pick-right-") { rightId = it }
        val columns = remember(state.asOf, left?.id, right?.id, profile) {
            scenarioColumns(profile, state.asOf, listOf(left, right))
        }
        val base = columns.firstOrNull()
        val other = columns.getOrNull(1)
        if (base == null || other == null || base.end.isEmpty() || other.end.isEmpty()) {
            KitLabel("Сценарий не применился к профилю: работы или условий больше нет.")
            return@ExplainSheet
        }
        val gain = scenarioGain(base, other)
        KitText(
            "К концу: " + base.title + " " + rubText(base.last) + " ₽, " + other.title + " " + rubText(other.last) + " ₽",
            color = Kit.Text,
            size = KitType.Body,
            weight = FontWeight.SemiBold,
        )
        if (gain != null) {
            val sign = if (gain.v < 0L) "−" else "+"
            KitText(
                "Разница: " + sign + rubText(Kop(kotlin.math.abs(gain.v))) + "\u00A0₽",
                Modifier.testTag("compare-gain"),
                color = if (gain.v < 0L) Kit.Danger else Kit.Green,
                size = KitType.Emphasis,
                weight = FontWeight.SemiBold,
            )
        }
        KitLabel(
            "Деньги кончаются: " + base.title + " " + monthOrNever(base) + ", " + other.title + " " + monthOrNever(other) + ".",
        )
        // Таблица месяцев: по строке на месяц, две колонки чисел. Длинный горизонт не показываем
        // целиком: сравнение нужно на ближайшие годы, а не на двадцать лет.
        val rows = base.months.indices.take(24)
        rows.forEach { i ->
            val month = base.months[i]
            Row(
                Modifier.fillMaxWidth().heightIn(min = 32.dp).testTag("compare-row-" + i),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitText(
                    monthTitleShort(month),
                    Modifier.weight(1f),
                    color = Kit.Muted,
                    size = KitType.Label,
                )
                KitText(
                    rubText(base.end.getOrValue(i)) + "\u00A0₽",
                    Modifier.weight(1f),
                    color = Kit.Text,
                    size = KitType.Label,
                )
                KitText(
                    rubText(other.end.getOrValue(i)) + "\u00A0₽",
                    Modifier.weight(1f),
                    color = if (other.end.getOrValue(i).v < 0L) Kit.Danger else Kit.Text,
                    size = KitType.Label,
                )
            }
        }
    }
}

/** Ряд выбора одной стороны: «Как есть» и все сохранённые сценарии. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ComparePicker(
    label: String,
    choices: List<SavedScenario?>,
    selectedId: String?,
    tagPrefix: String,
    onPick: (String?) -> Unit,
) {
    KitLabel(label)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEach { scenario ->
            val id = scenario?.id
            val title = scenario?.title ?: "Как есть"
            val on = id == selectedId
            KitText(
                title,
                Modifier
                    .heightIn(min = Kit.Touch)
                    .background(if (on) Kit.Selected else Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusChip))
                    .accessibleClick({ onPick(id) }, title + if (on) ", выбрано" else "")
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag(tagPrefix + (id ?: "base")),
                color = if (on) Kit.Accent else Kit.Text,
                size = KitType.Label,
            )
        }
    }
}

private fun List<Kop>.getOrValue(index: Int): Kop = getOrNull(index) ?: Kop(0)

/** Месяц словами коротко: «дек 2026». */
private fun monthTitleShort(ym: com.wolfpaw.consigliere3.core.YearMonth): String =
    com.wolfpaw.consigliere3.ui.screens.money.monthName(ym.m).take(3) + " " + ym.y

/** Месяц, когда деньги кончаются, или «не кончаются». */
private fun monthOrNever(column: ScenarioColumn): String =
    column.runsOut?.let { ym -> monthTitleShort(ym) } ?: "не кончаются"
