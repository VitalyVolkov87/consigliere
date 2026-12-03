package com.wolfpaw.consigliere3.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere3.data.LoadResult
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.Field

/**
 * Профили: переключение и новый профиль с нуля (решение владельца 01.12, `B-226`, `B-231`).
 *
 * Основной файл остаётся один: `profile.json`. Другие профили лежат рядом в папке `profiles`
 * полными файлами. Переключение это «сохранить текущий в его файл и открыть выбранный основным»,
 * поэтому формат файла и миграции не меняются, а прошлое не пересчитывается.
 *
 * Новый профиль открывает мастер: он собирает профиль заново, а прежний остаётся в папке профилей
 * и открывается оттуда одной кнопкой.
 */
@Composable
fun ProfilesSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var name by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    val others = remember(state.profile) { state.profiles() }

    ExplainSheet("Профили", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle("Сейчас открыт")
                KitLabel(
                    "Рабочая база «" + state.profileName + "»: записи, сценарии и проверки идут в неё.",
                    Modifier.testTag("profile-current-name"),
                )
                KitLabel(
                    "Точка отсчёта " + profile.startDate.toString() + ", деньги на начало " +
                        com.wolfpaw.consigliere3.ui.kit.rubText(profile.startMoney) + "\u00A0₽",
                )
            }

            KitCard {
                KitTitle("Другие профили")
                if (others.isEmpty()) {
                    KitLabel("Пока один профиль. Сохраните текущий под именем, чтобы завести второй.")
                }
                others.forEach { info ->
                    Row(
                        Modifier.fillMaxWidth().testTag("profile-" + info.savedAt),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        KitLabel(info.savedAt, Modifier.weight(1f))
                        KitButton(
                            "Открыть",
                            Modifier.testTag("profile-open-" + info.savedAt),
                            secondary = true,
                            small = true,
                            description = "Открыть профиль " + info.savedAt,
                        ) {
                            // Текущий сохраняется в свой файл, затем выбранный становится основным.
                            state.saveProfileAs(state.profileName)
                            when (state.openProfile(info.name)) {
                                null -> {
                                    onClose()
                                }
                                else -> hint = "Профиль не открылся"
                            }
                        }
                    }
                }
            }

            KitCard {
                KitTitle("Сохранить текущий как профиль")
                Field("Имя профиля", name, "profile-name", "Имя нового профиля") { name = it }
                KitButton(
                    "Сохранить",
                    Modifier.testTag("profile-save"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    val problem = state.saveProfileAs(name.trim())
                    hint = problem
                    if (problem == null) name = ""
                }
            }

            KitCard {
                KitTitle("Новый профиль с нуля")
                KitLabel("Текущий останется в списке. Мастер соберёт второй профиль заново.")
                KitButton(
                    "Создать новый",
                    Modifier.testTag("profile-new"),
                    danger = true,
                    fullWidth = true,
                ) {
                    state.saveProfileAs(state.profileName)
                    onClose()
                    // Новый профиль начинается с чистого черновика, а не продолжает прежний (`B-226`).
                    state.startFresh()
                }
            }

            hint?.let { KitLabel(it) }
        }
    }
}

/** Результат открытия профиля: null значит открыт, иначе причина отказа словами. */
internal fun openProfileProblem(result: LoadResult?): String? = when (result) {
    null -> null
    is LoadResult.Ok -> null
    else -> "профиль не открылся"
}
