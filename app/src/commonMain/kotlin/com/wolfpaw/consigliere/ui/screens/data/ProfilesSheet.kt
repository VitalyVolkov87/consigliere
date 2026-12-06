package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.data.BackupPolicy
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.FileTransfer
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTextButton
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.Field
import com.wolfpaw.consigliere.ui.screens.settings.backupSummary

/**
 * Профили: один список всех профилей с открытием, редактированием и удалением (слова владельца
 * 07.12), загрузка из файла, резервные копии и сведения о данных.
 *
 * Основной файл остаётся один: `profile.json`. Другие профили лежат рядом в папке `profiles`
 * полными файлами. Переключение это «сохранить текущий в его файл и открыть выбранный основным»,
 * поэтому формат файла и миграции не меняются, а прошлое не пересчитывается.
 */
@Composable
fun ProfilesSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val current = state.profileName
    var name by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    // Все профили кроме текущего: текущий показан первой строкой с пометкой «открыт».
    var others by remember { mutableStateOf(state.profiles().map { it.savedAt }.filter { it != current }) }
    // Редактирование имени: текущего профиля или копии из списка.
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    // Резервные копии и восстановление.
    var backups by remember {
        val all = state.backups()
        mutableStateOf(BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { n -> all.firstOrNull { it.name == n } })
    }
    var allBackups by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf<String?>(null) }

    fun reload() {
        others = state.profiles().map { it.savedAt }.filter { it != state.profileName }
        val all = state.backups()
        backups = BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { n -> all.firstOrNull { it.name == n } }
    }

    ExplainSheet("Профили", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle("Профили")
                KitLabel("Текущий профиль помечен «открыт». Остальные открываются, переименовываются и удаляются.")
                // Текущий профиль первой строкой.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    KitLabel(current, Modifier.weight(1f).testTag("profile-current-name"))
                    KitLabel("открыт", color = Kit.Muted)
                }
                KitTextButton(
                    "Редактировать",
                    Modifier.testTag("profile-current-rename-open"),
                ) {
                    editing = current
                    editText = current
                }
                if (editing == current) {
                    Field("Новое имя", editText, "profile-current-rename", "Новое имя текущего профиля") {
                        editText = it
                    }
                    KitButton(
                        "Сохранить имя",
                        Modifier.testTag("profile-current-rename-save"),
                        secondary = true,
                        fullWidth = true,
                    ) {
                        val problem = state.renameCurrentProfile(editText)
                        if (problem == null) {
                            editing = null
                            hint = "Имя профиля изменено"
                            reload()
                        } else {
                            hint = problem
                        }
                    }
                    KitTextButton("Отмена", Modifier.fillMaxWidth().testTag("profile-current-rename-cancel")) {
                        editing = null
                    }
                }

                others.forEach { nameOf ->
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).testTag("profile-" + nameOf),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        KitLabel(nameOf, Modifier.weight(1f))
                        KitButton(
                            "Открыть",
                            Modifier.testTag("profile-open-" + nameOf),
                            secondary = true,
                            small = true,
                            description = "Открыть профиль " + nameOf,
                        ) {
                            state.saveProfileAs(state.profileName)
                            when (state.openProfile(nameOf)) {
                                null -> onClose()
                                else -> hint = "Профиль не открылся"
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitTextButton("Редактировать", Modifier.testTag("profile-rename-" + nameOf)) {
                            editing = nameOf
                            editText = nameOf
                        }
                        KitTextButton(
                            "Удалить",
                            Modifier.testTag("profile-delete-" + nameOf),
                            color = Kit.Danger,
                        ) {
                            deleting = nameOf
                        }
                    }
                    if (editing == nameOf) {
                        Field("Новое имя", editText, "profile-rename-field-" + nameOf, "Новое имя профиля") {
                            editText = it
                        }
                        KitButton(
                            "Сохранить имя",
                            Modifier.testTag("profile-rename-save-" + nameOf),
                            secondary = true,
                            fullWidth = true,
                        ) {
                            val problem = state.renameProfile(nameOf, editText)
                            if (problem == null) {
                                hint = "Профиль «" + nameOf + "» переименован"
                                editing = null
                                reload()
                            } else {
                                hint = problem
                            }
                        }
                        KitTextButton("Отмена", Modifier.fillMaxWidth().testTag("profile-rename-cancel-" + nameOf)) {
                            editing = null
                        }
                    }
                }
                if (others.isEmpty()) {
                    KitLabel("Других профилей пока нет. Сохраните текущий под именем, чтобы завести второй.")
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
                        hint = "Профиль «" + saved + "» сохранён"
                        name = ""
                        reload()
                    } else {
                        hint = problem
                    }
                }
            }

            KitCard {
                KitTitle("Загрузить профиль из файла")
                KitLabel("Файл профиля заменит текущий. Перед заменой снимается резервная копия.")
                KitRow(
                    "Загрузить из файла",
                    Modifier.testTag("profile-import"),
                    value = "выбрать",
                    valueColor = Kit.Accent,
                    onClick = {
                        val run = FileTransfer.import
                        if (run == null) hint = "Загрузка недоступна на этом устройстве" else {
                            run()
                            hint = "Выберите файл профиля"
                        }
                    },
                )
                KitRow(
                    "Сохранить в файл",
                    Modifier.testTag("profile-export"),
                    value = "сохранить",
                    valueColor = Kit.Accent,
                    onClick = {
                        val run = FileTransfer.export
                        if (run == null) hint = "Сохранение недоступно на этом устройстве" else {
                            run()
                            hint = "Выберите место для файла"
                        }
                    },
                )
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

            KitCard {
                KitTitle("Резервные копии")
                if (backups.isEmpty()) {
                    KitLabel("Копий пока нет: они делаются при первом сохранении за день.")
                } else {
                    KitLabel("Копии делаются автоматически при сохранении. Восстановление заменяет профиль целиком.")
                    val shown = if (allBackups) backups else backups.take(4)
                    shown.forEach { b ->
                        KitRow(
                            b.name,
                            value = "восстановить",
                            valueColor = Kit.Accent,
                            onClick = { restoring = b.name },
                        )
                    }
                    if (backups.size > shown.size || allBackups) {
                        KitRow(
                            if (allBackups) "Свернуть список" else "Показать все копии (${backups.size})",
                            value = if (allBackups) "свернуть" else "открыть",
                            valueColor = Kit.Accent,
                            onClick = { allBackups = !allBackups },
                        )
                    }
                }
            }

            KitCard {
                KitTitle("Что с данными")
                KitLabel("Профиль хранится одним файлом на устройстве.")
                KitLabel("Работает без интернета: данные лежат на телефоне и никуда не уходят.")
                KitLabel("Главный экран: " + profile.startDate.toString() + ", деньги на начало " +
                    rubText(profile.startMoney) + "\u00A0₽.")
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
                    hint = "Профиль «" + victim + "» удалён"
                    reload()
                } else {
                    hint = problem
                }
                deleting = null
            },
        )
    }

    restoring?.let { nameOf ->
        ExplainSheet("Восстановить копию", { restoring = null }) {
            KitLabel("Профиль заменится целиком: записи, сверки и настройки станут как в копии $nameOf.")
            RestorePreview(state, nameOf)
            KitButton("Восстановить", Modifier.fillMaxWidth().testTag("profile-restore"), fullWidth = true) {
                val problem = state.restoreBackup(nameOf)
                restoring = null
                hint = if (problem == null) "Восстановлено из копии $nameOf" else "Не получилось: $problem"
                reload()
            }
        }
    }
}

/** Что лежит в копии, словами: старт, деньги на начало, счета, кредиты и записи. */
@Composable
private fun RestorePreview(state: AppState, name: String) {
    when (val preview = remember(name) { state.peekBackup(name) }) {
        is LoadResult.Ok -> KitLabel(backupSummary(preview.profile))
        is LoadResult.Failed -> KitLabel("Копия не читается: " + preview.reason, color = Kit.Danger)
        LoadResult.Empty -> KitLabel("Копия пуста: восстанавливать нечего.", color = Kit.Warn)
    }
}

/** Результат открытия профиля: null значит открыт, иначе причина отказа словами. */
internal fun openProfileProblem(result: LoadResult?): String? = when (result) {
    null -> null
    is LoadResult.Ok -> null
    else -> "профиль не открылся"
}
