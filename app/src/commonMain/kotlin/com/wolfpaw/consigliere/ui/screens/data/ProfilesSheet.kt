package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.wolfpaw.consigliere.ui.summaryKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.data.BackupPolicy
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.data.ProfileEntry
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.FileTransfer
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.RevealSection
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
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
    val key = state.summaryKey()
    val archive = state.localHistory
    var journal by remember(key) { mutableStateOf(false) }
    if (journal && archive != null && key != null) {
        RevisionSheet(state, archive, key) { journal = false }
        return
    }
    val current = state.profileName
    var name by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    // Исход загрузки из файла приходит через общее сообщение обмена: показываем его прямо в листе.
    val transferNote = FileTransfer.message
    DisposableEffect(Unit) { onDispose { FileTransfer.message = null } }
    // Все профили папки. Скрытия по имени нет: копия с именем текущего профиля это другой профиль,
    // и терять её из списка нельзя (`B-518`). Открытый профиль показан первой строкой.
    var others by remember { mutableStateOf(state.otherProfiles()) }
    // Редактирование имени: текущего профиля или копии из списка.
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    // Имя профиля, который уже есть: замена только после явного подтверждения.
    var replacing by remember { mutableStateOf<String?>(null) }
    // Резервные копии и восстановление.
    var backups by remember {
        val all = state.backups()
        mutableStateOf(BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { n -> all.firstOrNull { it.name == n } })
    }
    var allBackups by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf<String?>(null) }

    fun reload() {
        others = state.otherProfiles()
        val all = state.backups()
        backups = BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { n -> all.firstOrNull { it.name == n } }
    }

    ExplainSheet("Профили", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle("Текущий профиль")
                if (archive != null && key != null) {
                    KitQuietButton("Журнал изменений", Modifier.testTag("revisions")) { journal = true }
                }
                // Текущий профиль первой строкой.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    KitLabel(current, Modifier.weight(1f).testTag("profile-current-name"))
                    KitLabel("открыт", color = Kit.Muted)
                }
                KitQuietButton(
                    "Редактировать",
                    Modifier.testTag("profile-current-rename-open"),
                ) {
                    editing = "active"
                    editText = current
                }
                if (editing == "active") {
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
                    KitQuietButton("Отмена", Modifier.fillMaxWidth().testTag("profile-current-rename-cancel")) {
                        editing = null
                    }
                }

                others.forEach { entry ->
                    val nameOf = entry.fileName
                    val problemOf = entry.problem
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).testTag("profile-" + nameOf),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            KitLabel(entry.name)
                            if (entry.name != nameOf) KitLabel("Файл «" + nameOf + "»")
                            if (problemOf != null) {
                                // Нечитаемый файл не прячем: человек видит причину и может удалить его.
                                KitLabel(problemOf, Modifier.testTag("profile-problem-" + nameOf), color = Kit.Danger)
                            } else {
                                // Дата записи словами: по ней видно, какая база свежее.
                                KitLabel("записан " + entry.savedAt.take(10), color = Kit.Muted)
                            }
                        }
                        if (problemOf == null) {
                            KitButton(
                                "Открыть",
                                Modifier.testTag("profile-open-" + nameOf),
                                secondary = true,
                                small = true,
                                description = "Открыть профиль " + nameOf,
                            ) {
                                when (val problem = state.openProfile(nameOf)) {
                                    null -> onClose()
                                    else -> { hint = problem; reload() }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitQuietButton("Редактировать", Modifier.testTag("profile-rename-" + nameOf)) {
                            editing = "file:" + nameOf
                            editText = nameOf
                        }
                        KitQuietButton(
                            "Удалить",
                            Modifier.testTag("profile-delete-" + nameOf),
                            color = Kit.Danger,
                        ) {
                            deleting = nameOf
                        }
                    }
                    if (editing == "file:" + nameOf) {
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
                        KitQuietButton("Отмена", Modifier.fillMaxWidth().testTag("profile-rename-cancel-" + nameOf)) {
                            editing = null
                        }
                    }
                }
            }

            KitCard {
                KitTitle("Обмен файлами")
                KitLabel("Файл профиля заменит текущий. Перед заменой снимается резервная копия.")
                KitRow(
                    "Загрузить из файла",
                    Modifier.testTag("profile-import"),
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
                    onClick = {
                        val run = FileTransfer.export
                        if (run == null) hint = "Сохранение недоступно на этом устройстве" else {
                            run()
                            hint = "Выберите место для файла"
                        }
                    },
                )
            }

            (transferNote ?: hint)?.let { KitLabel(it, Modifier.testTag("profile-hint")) }
            KitCard {
                KitTitle("Резервные копии")
                if (backups.isEmpty()) {
                    KitLabel("Копий пока нет: они делаются при сохранении.")
                } else {
                    KitLabel("Копии делаются автоматически при сохранении. Восстановление заменяет профиль целиком.")
                    val shown = if (allBackups) backups else backups.take(4)
                    shown.forEach { b ->
                        KitRow(
                            b.name,
                            onClick = { restoring = b.name },
                        )
                    }
                    if (backups.size > shown.size || allBackups) {
                        KitRow(
                            if (allBackups) "Свернуть список" else "Показать все копии (${backups.size})",
                            expanded = allBackups,
                            onClick = { allBackups = !allBackups },
                        )
                    }
                }
            }

            RevealSection("Создать копию профиля", "profile-copy-expand") {
                Field("Имя профиля", name, "profile-name", "Имя нового профиля") { name = it }
                KitButton(
                    "Сохранить",
                    Modifier.testTag("profile-save"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    val target = name.trim()
                    val problem = state.saveProfileAs(target)
                    if (problem == null) {
                        hint = "Профиль «" + target + "» сохранён"
                        name = ""
                        reload()
                    } else if (problem.contains("уже есть")) {
                        // Одноимённый профиль не затирается: человек выбирает другое имя или подтверждает замену.
                        replacing = target
                    } else {
                        hint = problem
                    }
                }
            }

            RevealSection("Начать с нуля", "profile-create-expand") {
                KitLabel("Приложение сохранит копию текущего профиля и откроет настройку нового.")
                KitButton(
                    "Создать новый",
                    Modifier.testTag("profile-new"),
                    danger = true,
                    fullWidth = true,
                ) {
                    // Текущий остаётся копией под свободным именем («Основной 2», если «Основной» занят):
                    // замены здесь нет, поэтому и подтверждения нет. Отказ записи останавливает создание:
                    // иначе мастер затёр бы несохранённую базу.
                    val problem = state.saveProfileCopy()
                    if (problem != null) {
                        hint = problem
                    } else {
                        val failure = state.startFresh()
                        if (failure == null) onClose() else { hint = failure; reload() }
                    }
                }
            }

            RevealSection("Где хранятся данные", "profile-storage-expand") {
                KitLabel("Профиль хранится одним файлом на устройстве.")
                KitLabel("Работает без интернета: данные лежат на телефоне и никуда не уходят.")
                KitLabel("Начало плана " + profile.startDate.toString() + ", деньги на начало " +
                    rubText(profile.startMoney) + "\u00A0₽.")
            }

        }
    }

    replacing?.let { target ->
        KitConfirm(
            tag = "profile-replace-dialog",
            title = "Заменить профиль «" + target + "»?",
            sub = "Профиль с этим именем уже есть. Новое содержимое заменит его целиком. Старый файл останется в резервных копиях.",
            confirmTag = "profile-replace-confirm",
            cancelTag = "profile-replace-cancel",
            confirmText = "Заменить",
            onCancel = { replacing = null },
            onConfirm = {
                val problem = state.saveProfileAs(target, replace = true)
                replacing = null
                if (problem == null) {
                    hint = "Профиль «" + target + "» заменён"
                    name = ""
                    reload()
                } else {
                    hint = problem
                }
            },
        )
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
