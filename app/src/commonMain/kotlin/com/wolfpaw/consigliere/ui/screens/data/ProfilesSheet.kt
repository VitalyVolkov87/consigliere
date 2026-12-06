package com.wolfpaw.consigliere.ui.screens.data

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
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTextButton
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.Field

/**
 * Профили: переключение, переименование, удаление и новый профиль с нуля
 * (решение владельца 01.12, `B-226`, `B-231`; правки 07.12).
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
    // Список обновляется после каждого действия: remember(state.profile) не менялся, и новый
    // профиль появлялся только при повторном входе в лист (находка владельца 07.12).
    var others by remember { mutableStateOf(state.profiles().filter { it.savedAt != state.profileName }) }
    // Переименование текущей базы и копий из списка.
    var renamingCurrent by remember { mutableStateOf(false) }
    var currentName by remember { mutableStateOf(state.profileName) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var renameTo by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }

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
                        com.wolfpaw.consigliere.ui.kit.rubText(profile.startMoney) + "\u00A0₽",
                )
                if (renamingCurrent) {
                    Field("Новое имя", currentName, "profile-current-rename", "Новое имя текущего профиля") {
                        currentName = it
                    }
                    KitButton(
                        "Сохранить имя",
                        Modifier.testTag("profile-current-rename-save"),
                        secondary = true,
                        fullWidth = true,
                    ) {
                        val problem = state.renameCurrentProfile(currentName)
                        if (problem == null) {
                            renamingCurrent = false
                            hint = "Имя профиля изменено"
                        } else {
                            hint = problem
                        }
                    }
                    KitTextButton("Отмена", Modifier.fillMaxWidth().testTag("profile-current-rename-cancel")) {
                        renamingCurrent = false
                        currentName = state.profileName
                    }
                } else {
                    KitTextButton(
                        "Переименовать",
                        Modifier.fillMaxWidth().testTag("profile-current-rename-open"),
                    ) {
                        currentName = state.profileName
                        renamingCurrent = true
                    }
                }
            }

            KitCard {
                KitTitle("Другие профили")
                if (others.isEmpty()) {
                    KitLabel("Пока один профиль. Сохраните текущий под именем, чтобы завести второй.")
                }
                others.forEach { info ->
                    val old = info.savedAt
                    Row(
                        Modifier.fillMaxWidth().testTag("profile-" + old),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        KitLabel(old, Modifier.weight(1f))
                        KitButton(
                            "Открыть",
                            Modifier.testTag("profile-open-" + old),
                            secondary = true,
                            small = true,
                            description = "Открыть профиль " + old,
                        ) {
                            // Текущий сохраняется в свой файл, затем выбранный становится основным.
                            state.saveProfileAs(state.profileName)
                            when (state.openProfile(old)) {
                                null -> onClose()
                                else -> hint = "Профиль не открылся"
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KitTextButton("Переименовать", Modifier.testTag("profile-rename-" + old)) {
                            renaming = old
                            renameTo = old
                        }
                        KitTextButton(
                            "Удалить",
                            Modifier.testTag("profile-delete-" + old),
                            color = Kit.Danger,
                        ) {
                            deleting = old
                        }
                    }
                    if (renaming == old) {
                        Field("Новое имя", renameTo, "profile-rename-field-" + old, "Новое имя профиля") {
                            renameTo = it
                        }
                        KitButton(
                            "Переименовать",
                            Modifier.testTag("profile-rename-save-" + old),
                            secondary = true,
                            fullWidth = true,
                        ) {
                            val problem = state.renameProfile(old, renameTo)
                            if (problem == null) {
                                others = state.profiles().filter { it.savedAt != state.profileName }
                                hint = "Профиль «" + old + "» переименован"
                                renaming = null
                            } else {
                                hint = problem
                            }
                        }
                        KitTextButton("Отмена", Modifier.fillMaxWidth().testTag("profile-rename-cancel-" + old)) {
                            renaming = null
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
                    if (problem == null) {
                        val saved = name.trim()
                        others = state.profiles().filter { it.savedAt != state.profileName }
                        hint = "Профиль «" + saved + "» сохранён"
                        name = ""
                    } else {
                        hint = problem
                    }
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

            hint?.let { KitLabel(it, Modifier.testTag("profile-hint")) }
        }
    }

    deleting?.let { victim ->
        KitConfirm(
            tag = "profile-delete-dialog",
            title = "Удалить профиль «" + victim + "»?",
            sub = "Файл профиля удалится. Основной профиль и его записи не тронутся.",
            confirmTag = "profile-delete-confirm",
            cancelTag = "profile-delete-cancel",
            onCancel = { deleting = null },
            onConfirm = {
                val problem = state.deleteProfile(victim)
                if (problem == null) {
                    others = state.profiles().filter { it.savedAt != state.profileName }
                    hint = "Профиль «" + victim + "» удалён"
                } else {
                    hint = problem
                }
                deleting = null
            },
        )
    }
}

/** Результат открытия профиля: null значит открыт, иначе причина отказа словами. */
internal fun openProfileProblem(result: LoadResult?): String? = when (result) {
    null -> null
    is LoadResult.Ok -> null
    else -> "профиль не открылся"
}
