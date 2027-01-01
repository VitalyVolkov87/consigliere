package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.runtime.*
import com.wolfpaw.consigliere.data.LocalHistory
import com.wolfpaw.consigliere.data.Revision
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.summaryKey
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import kotlinx.coroutines.*

@Composable
internal fun RevisionSheet(state: AppState, archive: LocalHistory, id: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Revision>?>(null) }
    var selected by remember { mutableStateOf<Revision?>(null) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val base = state.profile ?: return
    LaunchedEffect(id, base) {
        rows = withContext(Dispatchers.IO) { runCatching { archive.revisions(id) }.getOrNull() }
        if (rows == null) message = "Не удалось прочитать журнал."
    }
    ExplainSheet("Журнал изменений", close) {
        KitLabel("Последние 50 правок на этом устройстве. Отмена сохраняет независимые последующие изменения. Архив закрытых месяцев остаётся прежним.")
        state.archiveNotice?.let { KitLabel(it, color = Kit.Warn) }
        archive.warning?.let { KitLabel(it, color = Kit.Warn) }
        message?.let { KitLabel(it) }
        val row = selected
        when {
            working -> KitLabel("Проверяем план…")
            row != null -> KitCard {
                KitTitle(row.title)
                KitLabel(row.stamp)
                KitLabel("Отменить эту правку? В журнале появится обратная запись.")
                KitButton("Отменить правку", fullWidth = true) {
                    if (!working) {
                        working = true
                        scope.launch {
                            try {
                                val next = withContext(Dispatchers.IO) { archive.revert(id, row.key, base) }
                                message = when {
                                    state.summaryKey() != id || state.profile !== base -> "Профиль изменился. Откройте журнал заново."
                                    next == null -> "Те же данные менялись позже. Сначала отмените более позднюю правку."
                                    next == base -> "Изменение уже отменено."
                                    else -> {
                                        val outcome = state.editPrepared(base, next, undo = true)
                                        if (outcome is SaveOutcome.Failed) outcome.message else "Правка отменена."
                                    }
                                }
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                message = "Не удалось восстановить запись."
                            } finally {
                                selected = null
                                working = false
                            }
                        }
                    }
                }
                KitQuietButton("Назад") { selected = null }
            }
            rows == null && message == null -> KitLabel("Открываем журнал…")
            rows?.isEmpty() == true -> KitLabel("После установки этой версии правок ещё не было.")
            else -> rows.orEmpty().forEach { item ->
                KitCard {
                    KitLabel(item.stamp)
                    KitRow(item.title, onClick = { selected = item; message = null })
                }
            }
        }
    }
}
