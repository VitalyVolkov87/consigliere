package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.wolfpaw.consigliere.core.model.GoalBlock
import com.wolfpaw.consigliere.core.model.goalBlocksOn
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * Включение блока «Целей». Решение владельца 04.12: галочка живёт внутри настроек карточки,
 * а не на самой ленте и не в отдельном списке внизу. Выключенный блок остаётся строкой
 * «Неактивные блоки», но и там нажатие открывает настройки, а не переключает галочку.
 */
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

/** Строка настроек: название блока и галочка «показывать на ленте». */
@Composable
internal fun GoalBlockSwitch(state: AppState, block: GoalBlock) {
    val on = state.profile?.goalBlocksOn()?.contains(block) == true
    Row(
        Modifier.fillMaxWidth().testTag("goal-block-settings-" + block.name.lowercase()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        KitText(
            "Показывать блок «" + block.title + "» на ленте",
            Modifier.weight(1f),
            color = Kit.Text,
            size = KitType.Body,
            weight = FontWeight.Medium,
        )
        KitCheck(
            on = on,
            tag = "goal-block-" + block.name.lowercase(),
            talk = "Блок «" + block.title + "» на ленте",
        ) { setGoalBlock(state, block, !on) }
    }
}

/**
 * Настройки блока без своего листа: подушка и накопления. Здесь только включение блока и один
 * путь туда, где задаются его числа. Карточка на ленте целиком открывает этот лист.
 */
@Composable
internal fun GoalBlockSettingsSheet(
    state: AppState,
    block: GoalBlock,
    onOpenGoals: () -> Unit,
    onClose: () -> Unit,
) {
    ExplainSheet("Настройки блока «" + block.title + "»", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            GoalBlockSwitch(state, block)
            when (block) {
                GoalBlock.CUSHION -> {
                    KitLabel("Подушка это цель на три месяца жизни. Взнос и срок задаются в листе целей.")
                    KitButton("Открыть цели", Modifier.testTag("goal-settings-open-goals"), secondary = true) {
                        onClose()
                        onOpenGoals()
                    }
                }
                GoalBlock.SAVINGS -> {
                    KitLabel("Накопления это счета с галочкой «Накопления». Они задаются в «Данных».")
                    KitButton("Открыть Данные", Modifier.testTag("goal-settings-open-data"), secondary = true) {
                        onClose()
                        state.tab = com.wolfpaw.consigliere.ui.Tab.DATA
                    }
                }
                else -> Unit
            }
        }
    }
}
