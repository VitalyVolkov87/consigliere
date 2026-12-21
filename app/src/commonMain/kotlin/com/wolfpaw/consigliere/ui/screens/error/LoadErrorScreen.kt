package com.wolfpaw.consigliere.ui.screens.error

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.data.BackupInfo
import com.wolfpaw.consigliere.data.BackupPolicy
import com.wolfpaw.consigliere.data.NEWER_FILE_NAME
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.monthName
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Экран ошибки чтения: профиль не открылся, поэтому вкладок и мастера нет.
 *
 * Здесь видно три вещи: причина (словами хранилища, без пересказа), дата попытки и список копий с датами.
 * Кнопки стоят рядом с причиной: восстановить копию или начать заново (`B-89`).
 * Мастер при ошибке чтения не открывается: первое же сохранение затёрло бы файл, который ещё можно
 * восстановить (K11).
 *
 * Пустой файл это тоже отказ, а не первый запуск: хранилище называет его словами «Файл профиля пуст»,
 * и молча начинать новый профиль нельзя, файл может быть следом потерянной записи.
 *
 * «Начать профиль заново» это вопрос об опасном действии, а не раздел: он задаётся карточкой
 * [KitConfirm], как удаление записи и удаление платежа (решение владельца 28.11, `B-83`).
 * Поэтому экран обёрнут в `Box`: карточка лежит поверх прокрутки, а не внутри неё.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LoadErrorScreen(state: AppState) {
    val reason = state.loadError ?: return
    // Копии читаются один раз на причину: список файлов не дёргается на каждую перерисовку.
    // Свежая сверху: кнопка рядом с причиной восстанавливает ту же копию, что стоит первой (`B-89`).
    val backups = remember(reason) {
        val all = state.backups()
        BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { name -> all.firstOrNull { it.name == name } }
    }
    var confirmFresh by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var freshProblem by remember { mutableStateOf<String?>(null) }
    val actions = loadErrorActions(backups.isNotEmpty())
    // Файл более новой схемы сначала откладывается после подтверждения (`B-470`).
    fun restore(name: String) {
        if (state.loadNewerVersion != null) confirmRestore = name else problem = state.restoreBackup(name)
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            KitTitle("Профиль не открылся", Modifier.testTag("load-error-title"))
            KitCard {
                KitText(
                    "Файл профиля прочитать не удалось. Пока это так, приложение " +
                        "не показывает ни чисел, ни вкладок: считать нечего, а выдумывать нельзя.",
                    color = Kit.Soft,
                    size = KitType.Body,
                    lineHeight = 19f,
                )
                KitText(
                    reason,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("load-error-reason")
                        .semantics { contentDescription = "Причина: $reason" },
                    color = Kit.Warn,
                    size = KitType.Label,
                    lineHeight = KitType.NoteLine,
                )
                KitRow("дата", value = dateWords(state.asOf))
                KitLabel(
                    if (backups.isEmpty()) {
                        "Копий нет, восстанавливать нечего. «Начать заново» даст чистый профиль. " +
                            "Файл, который не читается, приложение не удаляет."
                    } else {
                        "Копия вернёт данные, «Начать заново» даст чистый профиль. " +
                            "Файл, который не читается, приложение не удаляет."
                    },
                )
                state.loadNewerVersion?.let { version ->
                    KitLabel(
                        "Файл сделан более новой версией приложения: схема " + version +
                            ". Чтобы начать заново или восстановить копию, приложение отложит его рядом " +
                            "под именем " + NEWER_FILE_NAME + ": файл не удаляется.",
                        Modifier.testTag("load-error-newer-note"),
                    )
                }
                // Две кнопки встают рядом, когда есть что восстанавливать; на узком экране
                // и при крупном шрифте вторая переходит строкой, а не теряет слово.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Kit.BlockGap),
                    verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
                ) {
                    actions.forEach { action ->
                        if (action.restore) {
                            KitButton(
                                action.label,
                                Modifier.testTag("load-error-restore-freshest"),
                                secondary = !action.primary,
                                description = "Восстановить самую свежую копию: " +
                                    backupWords(backups.first().savedAt),
                            ) { restore(backups.first().name) }
                        } else {
                            KitButton(
                                action.label,
                                Modifier.testTag("load-error-fresh"),
                                secondary = !action.primary,
                                description = "Начать профиль заново",
                            ) { confirmFresh = true }
                        }
                    }
                }
                freshProblem?.let { text ->
                    KitText(
                        "Не получилось: $text",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("load-error-fresh-problem"),
                        color = Kit.Danger,
                        size = KitType.Label,
                        lineHeight = KitType.NoteLine,
                    )
                }
            }

            KitCard {
                KitTitle("Копии")
                if (backups.isEmpty()) {
                    KitLabel(
                        "Копий нет. Приложение делает их при каждом сохранении, но у нового профиля их ещё " +
                            "не было, а старые могли не сохраниться.",
                    )
                } else {
                    KitLabel("Копия заменит профиль целиком. Возьмите ту, что ближе к нужному дню.")
                    backups.forEach { info ->
                        BackupRow(info) { restore(info.name) }
                    }
                }
                problem?.let { text ->
                    KitText(
                        "Не восстановилось: $text",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("load-error-restore-problem")
                            .semantics { contentDescription = "Не восстановилось: $text" },
                        color = Kit.Danger,
                        size = KitType.Label,
                        lineHeight = KitType.NoteLine,
                    )
                }
            }
        }

        if (confirmFresh) {
            val newer = state.loadNewerVersion
            KitConfirm(
                tag = "load-error-fresh-dialog",
                title = "Начать профиль заново?",
                sub = "Данные из файла не попадут в новый профиль. Старый файл приложение не удаляет." +
                    if (newer != null) " Файл новой схемы отложится рядом под именем " + NEWER_FILE_NAME + "." else "",
                // «Начать» одним словом: «Начать заново» в половину ширины не влезает,
                // а KitButton держит одну строку (B-85). Вопрос целиком стоит в заголовке.
                confirmText = "Начать",
                confirmTag = "load-error-fresh-confirm",
                cancelTag = "load-error-fresh-cancel",
                onCancel = { confirmFresh = false },
                onConfirm = {
                    freshProblem = state.startFresh()
                    confirmFresh = false
                },
            )
        }

        confirmRestore?.let { name ->
            KitConfirm(
                tag = "load-error-newer-restore-dialog",
                title = "Восстановить копию?",
                sub = "Файл более новой версии отложится рядом под именем " + NEWER_FILE_NAME +
                    " и не удалится.",
                confirmText = "Восстановить",
                confirmTag = "load-error-newer-restore-confirm",
                cancelTag = "load-error-newer-restore-cancel",
                onCancel = { confirmRestore = null },
                onConfirm = {
                    confirmRestore = null
                    problem = state.restoreBackup(name)
                },
            )
        }
    }
}

/** Кнопка рядом с причиной: восстанавливает копию или начинает профиль заново. */
internal data class LoadErrorAction(val label: String, val primary: Boolean, val restore: Boolean)

/**
 * Какие кнопки стоят рядом с причиной (`B-89`).
 *
 * Есть копия: две кнопки, «Восстановить» главная, потому что она сохраняет данные человека,
 * а «Начать заново» стирает. Копий нет: восстанавливать нечего, и остаётся одна кнопка,
 * и тогда главная именно она: другого пути дальше нет.
 */
internal fun loadErrorActions(hasCopies: Boolean): List<LoadErrorAction> =
    if (hasCopies) {
        listOf(
            LoadErrorAction("Восстановить", primary = true, restore = true),
            LoadErrorAction("Начать заново", primary = false, restore = false),
        )
    } else {
        listOf(LoadErrorAction("Начать заново", primary = true, restore = false))
    }

/** Одна копия: дата словами, вид копии и кнопка восстановления. */
@Composable
private fun BackupRow(info: BackupInfo, onRestore: () -> Unit) {
    val words = backupWords(info.savedAt)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            KitText(words, size = KitType.Emphasis, maxLines = 1)
            KitLabel(backupKindWords(info.name))
        }
        KitButton("Восстановить", Modifier.testTag("load-error-restore-" + info.savedAt), description = "Восстановить копию от $words") {
            onRestore()
        }
    }
}

/** Вид копии по имени файла: `replaced-*` это не копия дня (`B-729`). */
internal fun backupKindWords(name: String): String = when {
    BackupPolicy.isDaily(name) -> "копия дня"
    BackupPolicy.isMonthly(name) -> "копия месяца"
    else -> "копия заменённого профиля"
}

/** Дата словами: «22 ноября 2026». */
private fun dateWords(d: Date): String = "${d.d} ${monthName(d.m)} ${d.y}"

/**
 * Подпись копии по её имени: «2026-11-21» это 21 ноября 2026, «2026-11» это ноябрь 2026.
 * Непонятное имя показывается как есть: человеку виднее, чем приложению.
 */
fun backupWords(savedAt: String): String {
    val pieces = savedAt.split('-')
    val year = pieces.getOrNull(0)?.toIntOrNull()
    val month = pieces.getOrNull(1)?.toIntOrNull()
    if (year == null || month == null || month !in 1..12) return savedAt
    val day = pieces.getOrNull(2)?.toIntOrNull()
    return if (day == null) "${monthTitle(month)} $year" else "$day ${monthName(month)} $year"
}
