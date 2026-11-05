package com.wolfpaw.consigliere.claude.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.claude.app.screens.SetupDraft
import com.wolfpaw.consigliere.claude.core.Engine
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.store.Codec
import com.wolfpaw.consigliere.claude.core.store.Command
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Document
import com.wolfpaw.consigliere.claude.core.store.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Файл данных на устройстве. Запись атомарная: прежняя версия не теряется при сбое. */
interface Storage {
    fun read(): String?
    fun write(text: String)

    /** Сохранить нечитаемый файл рядом, чтобы не затереть данные человека. */
    fun keepCorrupt(text: String)
}

/** Сообщение внизу экрана. [serial] различает одинаковые тексты подряд. */
data class Notice(val text: String, val undoable: Boolean, val serial: Long)

/**
 * Состояние приложения: документ, расчёт, навигация и действия. Один экземпляр на процесс.
 * Расчёт идёт в фоне; экраны показывают последний готовый [overview].
 */
class AppModel(private val storage: Storage, private val clock: () -> Moment) {
    var loadProblem by mutableStateOf<String?>(null)
        private set
    private val repository = Repository(load(), storage::write)
    private val computing = Mutex()
    private var serial = 0L

    val nav = Nav()

    /** Черновик первой настройки: не теряется при повороте экрана и выходе назад. */
    var setupDraft: SetupDraft? = null

    var document by mutableStateOf(repository.document)
        private set
    var overview by mutableStateOf<Overview?>(null)
        private set
    var notice by mutableStateOf<Notice?>(null)
        private set

    fun now(): Moment = clock()

    /** Уникальный ID записи: время и случайная часть. */
    fun newId(prefix: String): String =
        "$prefix-${clock().absolute.toString(36)}-${(++idCounter).toString(36)}${Random.nextInt(0, 1_296).toString(36)}"
    private var idCounter = 0

    private fun load(): Document {
        val text = try {
            storage.read()
        } catch (e: Exception) {
            loadProblem = "Файл данных не открылся: ${e.message}"
            null
        } ?: return Document.EMPTY
        return try {
            Codec.decode(text)
        } catch (e: Exception) {
            runCatching { storage.keepCorrupt(text) }
            loadProblem = "Файл данных не прочитан (${e.message}). Он сохранён отдельно; можно начать заново или восстановить копию."
            Document.EMPTY
        }
    }

    fun say(text: String) {
        notice = Notice(text, undoable = false, serial = ++serial)
    }

    /** Выполнить действие человека. Ошибка проверки не ломает данные: показывается сообщением. */
    fun execute(command: Command, announce: Boolean = true): Boolean = try {
        document = repository.execute(command)
        if (announce) notice = Notice(command.label, undoable = true, serial = ++serial)
        true
    } catch (e: IllegalArgumentException) {
        say(e.message ?: "Не получилось")
        false
    } catch (e: Exception) {
        say("Не получилось сохранить: ${e.message ?: e::class.simpleName}")
        false
    }

    fun undo() {
        val undone = try {
            repository.undo() ?: return
        } catch (e: Exception) {
            say("Не получилось вернуть: ${e.message ?: e::class.simpleName}")
            return
        }
        document = repository.document
        say("Отменено: ${undone.label.replaceFirstChar { it.lowercase() }}")
    }

    /** Пересчитать в фоне. Начавшийся период закрепляется: его сумма на жизнь дальше не меняется. */
    suspend fun recompute() = computing.withLock {
        val budget = document.active ?: run { overview = null; return@withLock }
        val at = clock()
        val result = withContext(Dispatchers.Default) { Engine(budget).compute(at) }
        val lock = result.toLock
        if (lock != null && document.active?.id == budget.id && document.active?.locked?.get(lock.first) == null) {
            runCatching { repository.execute(Commands.LockPeriod(budget.id, lock.first, lock.second), undoable = false) }
                .onSuccess { document = it }
        }
        overview = result
    }

    /** Наступил новый день — пересчитать: сменился период или прошли плановые операции. */
    suspend fun refreshIfDayChanged() {
        val shown = overview ?: return
        if (shown.now.date != clock().date) recompute()
    }
}
