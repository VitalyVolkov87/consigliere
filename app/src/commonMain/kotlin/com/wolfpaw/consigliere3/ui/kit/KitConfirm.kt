package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Вопрос об опасном действии: маленькая карточка по центру, два ответа, одно касание.
 *
 * Решение владельца 28.11 (`B-83`): подтверждения остаются окном, а не экраном. Раздел это экран
 * с кнопкой «Назад», а вопрос это вопрос: он не занимает экран и не уводит с того места, где человек
 * нажал. Затемнение живёт только под вопросом и только пока вопрос на экране.
 *
 * Ответы стоят одной строкой: «Отмена» слева, опасное действие справа. Оба не меньше 48 dp,
 * нажатие мимо карточки это «Отмена»: промах не должен удалять данные.
 *
 * Карточка уже экрана на телефоне (24 dp по бокам) и не растягивается на планшете больше [ConfirmWidth].
 */
@Composable
fun KitConfirm(
    tag: String,
    title: String,
    sub: String,
    confirmTag: String,
    cancelTag: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirmText: String = "Удалить",
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Kit.Scrim)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        // Нажатие мимо карточки это «Отмена». Ловушка лежит отдельным слоем без детей: если навесить
        // нажатие на весь Box, семантика схлопывает вопрос в одну кнопку «Отмена»: диктор читает
        // «Отмена» вместо вопроса, а до двух ответов не добирается (`B-86`).
        Box(Modifier.fillMaxSize().accessibleClick(onCancel, "Отмена"))
        Box(
            Modifier
                .padding(horizontal = Kit.Space24)
                .widthIn(max = ConfirmWidth)
                .fillMaxWidth()
                .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusBig))
                // Касание по карточке не считается ответом на вопрос.
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                KitText(title, size = KitType.Title, weight = FontWeight.Bold)
                KitText(sub, size = KitType.Label, color = Kit.Muted)
                KitActionPair(
                    first = { button ->
                        KitButton(
                            text = "Отмена",
                            modifier = button.testTag(cancelTag),
                            secondary = true,
                            fullWidth = true,
                            onClick = onCancel,
                        )
                    },
                    second = { button ->
                        KitButton(
                            text = confirmText,
                            modifier = button.testTag(confirmTag),
                            danger = true,
                            fullWidth = true,
                            onClick = onConfirm,
                        )
                    },
                )
            }
        }
    }
}

/** Ширина карточки вопроса: на телефоне она уже экрана, на планшете не растягивается. */
private val ConfirmWidth = 320.dp
