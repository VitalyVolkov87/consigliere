package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.GoalBlock
import com.wolfpaw.consigliere.core.model.goalBlocksOn
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * Блоки ленты «Целей»: один лист на все галочки (слова владельца 04.12).
 *
 * Раньше галочка жила внутри настроек каждой карточки, а сами настройки были заглушкой:
 * из карточки можно было только выключить блок и уйти в другой раздел. Теперь включение
 * и выключение собрано в одном месте, а карточка на ленте ведёт туда, где заданы её числа.
 *
 * Порядок строк это порядок человека: сначала цели и долги с датами, потом подушка и накопления
 * без даты. Тот же порядок у карточек на ленте.
 */
internal val GOAL_BLOCK_ORDER: List<GoalBlock> = listOf(
    GoalBlock.GOALS,
    GoalBlock.DEBTS,
    GoalBlock.CUSHION,
    GoalBlock.SAVINGS,
)

/** Что блок показывает на ленте: одна строка без денег, чтобы галочка не выглядела расчётом. */
internal fun goalBlockHint(block: GoalBlock): String = when (block) {
    GoalBlock.GOALS -> "Ваши цели: сумма, накоплено, полоса и срок."
    GoalBlock.DEBTS -> "Кредиты и карты: остаток, месяц закрытия и досрочка."
    GoalBlock.CUSHION -> "Три месяца жизни: расчёт, свой минимум и место на ленте."
    GoalBlock.SAVINGS -> "Счета с галочкой «Накопления», вложения и портфели одним листом."
}

/** Включить или выключить блок в профиле: одна правка, одна запись. */
internal fun setGoalBlock(state: AppState, block: GoalBlock, on: Boolean) {
    state.edit { profile ->
        val blocks = profile.goalBlocksOn().toMutableList()
        if (on) {
            if (block !in blocks) blocks += block
        } else {
            blocks -= block
        }
        profile.copy(goalBlocks = blocks)
    }
}

/** Лист «Блоки на ленте»: название, объяснение и галочка на каждой строке. */
@Composable
internal fun GoalBlocksSheet(state: AppState, onClose: () -> Unit) {
    val on = state.profile?.goalBlocksOn().orEmpty()
    ExplainSheet("Блоки на ленте", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Отметьте, что показывать на ленте «Целей». Включённый блок стоит на ленте, выключенный не занимает место.")
            GOAL_BLOCK_ORDER.forEach { block ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = Kit.Touch)
                        .testTag("goal-block-row-" + block.name.lowercase()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        KitText(
                            block.title,
                            color = Kit.Text,
                            size = KitType.Body,
                            weight = FontWeight.Medium,
                        )
                        KitLabel(goalBlockHint(block))
                    }
                    val checked = block in on
                    KitCheck(
                        on = checked,
                        tag = "goal-block-" + block.name.lowercase(),
                        talk = "Блок «" + block.title + "» на ленте",
                    ) { setGoalBlock(state, block, !checked) }
                }
            }
        }
    }
}
