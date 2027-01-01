package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Profile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date as JDate
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.encodeToStream

/**
 * Профиль в файле на диске. Правила записи:
 *
 * 1. Записи человека лежат отдельным журналом `ops.jsonl`, по одной в строке, а профиль хранит всё
 *    остальное: счета, условия, план. Трата дописывает строку в конец журнала, а не переписывает
 *    профиль на пять мегабайт (B-20). Правка и удаление записи журнал переписывают целиком: это редкое
 *    действие, и порядок записей в нём важнее скорости.
 * 2. Сначала журнал, потом профиль. Запись это факт, профиль это условия: если профиль не записался,
 *    журнал возвращается к прежнему содержимому, чтобы запись не осталась без остальных своих полей.
 * 3. Пишем во временный файл рядом с основным, сбрасываем его на диск и проверяем чтением.
 *    Оборванная запись не должна оставить человека без данных, поэтому основной файл до проверки не трогается.
 * 4. Прежний основной уходит в `.bak`, но только если он сам читается: битый файл не затирает годную копию.
 * 5. Замена основного делается `ATOMIC_MOVE`: человек видит либо старый файл, либо новый, но не половину.
 * 6. Копия дня делается раз в день, копия месяца переписывается каждым сохранением: в ней последнее
 *    сохранение месяца. Хранятся 14 последних дневных и 12 последних месячных. Копия самодостаточна:
 *    записи лежат в ней внутри профиля, поэтому копию можно посмотреть и вернуть, не трогая журнал.
 * 7. Битый основной файл не превращается в пустой профиль: читаем `.bak`, затем копии, и только потом
 *    сообщаем об ошибке. Пропавший или битый журнал это тоже отказ с причиной, а не пустая история.
 * 8. Файл из более новой версии не читается и не перезаписывается: иначе старый APK потеряет незнакомые поля.
 * 9. Ошибка записи возвращается строкой, а не бросается: интерфейс обязан её показать.
 * 10. Оборванная последняя строка журнала (телефон выключился в момент дописывания) это не запись,
 *    а её половинка: она отбрасывается, всё до неё читается, а хвост убирается с диска сразу после
 *    чтения. Иначе одна недописанная строка стоила бы человеку всех записей. Неразобранная строка,
 *    законченная переводом строки, остаётся отказом с номером строки: это порча, а не сбой записи.
 */
class FileProfileStore(
    private val dir: File,
    private val appVersion: String = "0.1.0",
) : ProfileStore, FinanceMigrationStore {

    /** Фоновый читатель не должен исправлять журнал во время записи или выдавать копию за текущие данные. */
    fun loadForDisplay(): LoadResult {
        if (!dir.exists()) return LoadResult.Empty
        if (!main.exists() && dir.isDirectory && !bak.exists() && !backupsDir.exists()) return LoadResult.Empty
        val result = read(main, remember = false, repairTail = false)
        return if (result is LoadResult.Ok && result.notice != null) LoadResult.Failed(result.notice) else result
    }

    private val main: File get() = File(dir, MAIN_NAME)
    private val bak: File get() = File(dir, BAK_NAME)
    private val tmp: File get() = File(dir, TMP_NAME)
    private val bakTmp: File get() = File(dir, BAK_TMP_NAME)
    private val journal: File get() = File(dir, OPS_NAME)
    private val ownerFile: File get() = File(dir, OPS_OWNER_NAME)
    private val backupsDir: File get() = File(dir, BACKUPS_DIR)

    /**
     * Записи, которые сейчас лежат в журнале, в том порядке, в каком он их хранит.
     * null значит журнала ещё нет: первое сохранение пишет его целиком.
     */
    private var journalOps: List<Op>? = null

    /**
     * Журнал надо переписать целиком, потому что его хвост оборвался, а убрать хвост при чтении
     * не удалось. Иначе дописывание строки после половинки спрячет порчу в середину файла.
     */
    private var journalNeedsRewrite: Boolean = false

    /**
     * Знает ли хранилище, что `.bak` уже самодостаточен. null значит «ещё не смотрели».
     * Читать шестимегабайтную копию на каждой трате нельзя: это вернуло бы стоимость перезаписи журнала.
     */
    private var bakSelfContained: Boolean? = null

    /**
     * Копию надо обновить в этой сессии: профиль прочитан, а `.bak` мог отстать на прошлые записи.
     * Обновление одно на сессию: иначе каждая трата стоила бы полного журнала.
     */
    private var bakNeedsRefresh: Boolean = false

    /**
     * Номер и подпись открытого профиля. Едут в каждом файле вместе с данными, поэтому
     * после перезапуска открыт тот же профиль, а не безымянный «Основной».
     */
    private var identityId: String = ""
    private var identityName: String = MAIN_PROFILE

    /** Отложенная смена номера и подписи: вступает в силу после успешной записи (`B-469`). */
    private var pendingId: String? = null
    private var pendingName: String? = null

    override fun adopt(profileId: String, profileName: String) {
        pendingId = profileId
        if (profileName.isNotBlank()) pendingName = profileName
    }

    override fun currentProfileId(): String = identityId

    /**
     * Файл более новой схемы откладывается рядом под именем `profile.json.newer`, журнал под
     * именем `ops.jsonl.newer` (`B-470`). Старый файл не удаляется: его можно вернуть новой версией.
     */
    override fun setAsideNewer(): String? {
        val mainNewer = newerVersionOf(main) != null
        val bakNewer = newerVersionOf(bak) != null
        if (!mainNewer && !bakNewer && olderVersionOf(main) == null) return null
        if (mainNewer) {
            moveAtomically(main, freeNewerTarget(main.name))?.let { return "файл новой версии не отложен: $it" }
            if (journal.isFile) {
                moveAtomically(journal, freeNewerTarget(OPS_NAME))?.let { return "журнал новой версии не отложен: $it" }
            }
            journalOps = null
            journalNeedsRewrite = false
        }
        if (bakNewer) {
            moveAtomically(bak, freeNewerTarget(bak.name))?.let { return "копия новой версии не отложена: $it" }
        }
        // Файл старой схемы тоже откладывается, а не перезаписывается молча: «Начать заново»
        // обещает, что нечитаемый файл не удаляется (`B-547`).
        if (olderVersionOf(main) != null) {
            moveAtomically(main, freeOlderTarget(main.name))?.let { return "старый файл не отложен: $it" }
            if (journal.isFile) {
                moveAtomically(journal, freeOlderTarget(OPS_NAME))?.let { return "старый журнал не отложен: $it" }
            }
            journalOps = null
            journalNeedsRewrite = false
        }
        bakSelfContained = null
        bakNeedsRefresh = false
        ownerFile.delete()
        identityId = ""
        identityName = MAIN_PROFILE
        pendingId = null
        pendingName = null
        return null
    }

    /** Свободное имя рядом с файлом: `profile.json.newer`, затем `profile.json.newer.2` и дальше. */
    private fun freeNewerTarget(name: String): File {
        var file = File(dir, name + ".newer")
        var n = 2
        while (file.exists()) {
            file = File(dir, name + ".newer." + n)
            n++
        }
        return file
    }

    /** Свободное имя рядом с файлом: `profile.json.old`, затем `profile.json.old.2` и дальше. */
    private fun freeOlderTarget(name: String): File {
        var file = File(dir, name + ".old")
        var n = 2
        while (file.exists()) {
            file = File(dir, name + ".old." + n)
            n++
        }
        return file
    }

    override fun load(): LoadResult {
        if (!dir.exists()) return LoadResult.Empty
        if (!dir.isDirectory) return LoadResult.Failed("папка данных не папка: ${dir.path}")

        // Что уже пробовали и почему не вышло: причина нужна человеку, а не только разработчику.
        val tried = mutableListOf<String>()
        // Сколько из них оказались пустыми файлами: если все, то причина одна и словами (`B-89`).
        var empties = 0
        if (main.isFile) {
            when (val r = read(main, remember = true)) {
                is LoadResult.Ok -> {
                    // Копия прошлой сессии могла отстать: первая запись этой сессии её обновит.
                    bakNeedsRefresh = true
                    bakSelfContained = null
                    identityId = r.profileId.ifBlank { newId() }
                    identityName = r.profileName.ifBlank { MAIN_PROFILE }
                    pendingId = null
                    pendingName = null
                    return r
                }
                is LoadResult.Failed -> {
                    // Файл из будущего не подменяем старым: иначе новая версия потеряет незнакомые поля.
                    if (r.newerVersion != null) return r
                    tried += r.reason
                    if (r.empty) empties++
                }
                LoadResult.Empty -> Unit
            }
        }
        if (bak.isFile) {
            when (val r = read(bak, remember = true)) {
                is LoadResult.Ok -> {
                    identityId = r.profileId.ifBlank { identityId.ifBlank { newId() } }
                    if (r.profileName.isNotBlank()) identityName = r.profileName
                    return r.copy(source = ProfileSource.BACKUP, backupName = BAK_NAME)
                }
                is LoadResult.Failed -> {
                    if (r.newerVersion != null) return r
                    tried += r.reason
                    if (r.empty) empties++
                }
                LoadResult.Empty -> Unit
            }
        }
        // Свежая копия это та, что записана позже, а не та, чьё имя больше по алфавиту:
        // копия месяца «2026-11.json» по имени больше дневной «2026-12-01.json», но записана раньше.
        for (name in backupNames().sortedByDescending { File(backupsDir, it).lastModified() }) {
            when (val r = read(File(backupsDir, name), remember = false)) {
                is LoadResult.Ok -> {
                    // Копия самодостаточна и записи в ней внутри профиля: журнала для неё нет.
                    journalOps = null
                    journalNeedsRewrite = false
                    identityId = r.profileId.ifBlank { identityId.ifBlank { newId() } }
                    if (r.profileName.isNotBlank()) identityName = r.profileName
                    return r.copy(source = ProfileSource.BACKUP, backupName = name)
                }
                is LoadResult.Failed -> {
                    tried += r.reason
                    if (r.empty) empties++
                }
                LoadResult.Empty -> Unit
            }
        }
        // Ни одного файла не было: это первый запуск, а не ошибка чтения.
        if (tried.isEmpty()) return LoadResult.Empty
        // Все файлы пусты: одна причина словами вместо трёх склеенных руганей разбора (`B-89`).
        // Это не первый запуск: пустой файл может быть следом потерянной записи, и молча
        // начинать новый профиль нельзя.
        if (empties == tried.size) {
            val words = if (tried.size == 1) {
                tried.single()
            } else {
                "Файл профиля пуст: данных нет ни в одном из ${tried.size} файлов"
            }
            return LoadResult.Failed(words, empty = true)
        }
        return LoadResult.Failed("профиль не читается. ${tried.joinToString("; ")}")
    }

    override fun save(profile: Profile, savedAt: String): String? =
        when (val outcome = saveOutcome(profile, savedAt)) {
            is SaveOutcome.Saved -> null
            is SaveOutcome.SavedWithWarning -> outcome.message
            is SaveOutcome.Failed -> outcome.message
        }

    /**
     * Запись с тремя исходами: отказ до подмены файла или предупреждение после неё (дневная копия).
     * Старый `save` остаётся строкой для импорта и тестов: он возвращает текст и отказа, и замечания.
     */
    override fun saveOutcome(profile: Profile, savedAt: String): SaveOutcome =
        saveOutcomeWithFault(profile, savedAt, fault = null)

    /**
     * Та же запись, что [saveOutcome], но с точками управляемого сбоя для явной миграции 0.9.
     * Обычное сохранение передаёт null и работает как прежде. Точки [FinanceMigrationDirectory.Stage]
     * стоят внутри записи: после проверки временного файла, перед заменой основного и сразу после неё.
     */
    private fun saveOutcomeWithFault(
        profile: Profile,
        savedAt: String,
        fault: ((FinanceMigrationDirectory.Stage, File) -> Unit)?,
    ): SaveOutcome {
        val stamp = savedAt.ifBlank { now() }
        // Имя и номер, отложенные через adopt, применяются этой записью и только при успехе (B-469).
        val idForWrite = (pendingId ?: identityId).ifBlank { newId() }
        val nameForWrite = pendingName ?: identityName
        pendingId = null
        pendingName = null
        newerVersionOnDisk()?.let { return SaveOutcome.Failed(it) }
        if (!dir.isDirectory && !dir.mkdirs()) return SaveOutcome.Failed("не удалось создать папку данных: ${dir.path}")

        // Привязка журнала к профилю пишется до журнала: сбой после неё и до подмены основного
        // оставляет заметное несовпадение, а не тихую смесь старого основного с чужим журналом (`D4`).
        // На обычном сохранении номер тот же: не делаем лишний fsync крошечного файла на каждой
        // трате. Пишем привязку только когда она новая или сменился профиль.
        if (ownerOf(journal) != idForWrite) {
            writeOwner(idForWrite)?.let { return SaveOutcome.Failed(it) }
        }

        // Сначала журнал: запись это факт, который человек уже ввёл. Если профиль не запишется,
        // журнал вернётся к прежнему содержимому, и половинчатого сохранения не будет.
        // Хранилище не читало журнал (перезапуск без загрузки, импорт): старые записи нужны и для
        // решения «дописать или переписать», и для самодостаточной копии .bak.
        val disk = if (journalOps == null) journalOpsOnDisk() else null
        val before = journalOps ?: disk?.ops
        // Хвост журнала оборвался, а профиль в этом запуске не читали: сохранение перепишет журнал
        // целиком. Дописать строку после половинки значило бы спрятать порчу в середину файла (`B-466`).
        if (disk?.brokenTail == true) journalNeedsRewrite = true
        writeJournal(profile.ops, before)?.let { return SaveOutcome.Failed(it) }

        val text = try {
            ProfileCodec.encode(
                ProfileFile(
                    profile = profile.copy(ops = emptyList()),
                    appVersion = appVersion,
                    savedAt = stamp,
                    profileId = idForWrite,
                    profileName = nameForWrite,
                    opsJournal = OPS_NAME,
                ),
            )
        } catch (e: Exception) {
            rollbackJournal(before)
            return SaveOutcome.Failed("профиль не удалось превратить в текст: ${e.message ?: "ошибка кодирования"}")
        }
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        writeSynced(tmp, bytes)?.let {
            rollbackJournal(before)
            return SaveOutcome.Failed(it)
        }
        // Проверка того, что действительно легло на диск, а не только в буфер.
        val onDisk = try {
            tmp.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            tmp.delete()
            rollbackJournal(before)
            return SaveOutcome.Failed("временный файл не читается: ${e.message ?: "ошибка чтения"}")
        }
        verification(onDisk)?.let {
            tmp.delete()
            rollbackJournal(before)
            return SaveOutcome.Failed("временный файл не читается: $it")
        }
        fault?.invoke(FinanceMigrationDirectory.Stage.AFTER_TEMP_WRITE, tmp)
        savePreviousAsBak(before, profile)?.let {
            tmp.delete()
            rollbackJournal(before)
            return SaveOutcome.Failed(it)
        }
        fault?.invoke(FinanceMigrationDirectory.Stage.BEFORE_REPLACE, tmp)
        moveAtomically(tmp, main)?.let {
            rollbackJournal(before)
            return SaveOutcome.Failed(it)
        }
        fault?.invoke(FinanceMigrationDirectory.Stage.AFTER_REPLACE, main)
        // Профиль заменён: только теперь журнал и имя с номером считаются записанными.
        journalOps = profile.ops
        identityId = idForWrite
        identityName = nameForWrite
        // Копия дня: ошибка копии не отменяет сохранение, но и не молчит. Это замечание, а не отказ.
        val warning = writeDailyCopy(profile, stamp)
        return if (warning == null) SaveOutcome.Saved else SaveOutcome.SavedWithWarning(warning)
    }

    /**
     * План явной миграции 0.9 для этого боевого каталога (`profile.json` + `ops.jsonl`).
     * Только чтение: ни байты файлов, ни хвост журнала не меняются. Из [load] не вызывается.
     */
    override fun financeMigrationPlan(): FinanceMigration.Plan = FinanceMigrationFiles.planDirectory(dir)

    /** Явный запуск без стендового сбоя: то же, что `migrateFinance(fault)` с пустой точкой сбоя. */
    override fun migrateFinance(): FinanceMigration.Outcome = migrateFinance { _, _ -> }

    /**
     * Явно перенести боевой каталог на текущую схему (B-757). Из [load] не вызывается:
     * старые схемы по-прежнему читаются без записи и получают номер профиля только при сохранении.
     *
     * До записи снимаются сырые байты `profile.json`, `ops.jsonl`, `ops.jsonl.owner` и прежнего
     * `.bak` в отдельную папку [FinanceMigrationDirectory.SNAPSHOT_ROOT] (не в дневные/месячные копии).
     * Затем профиль читается штатным [load], а пишется штатным [saveOutcome] на ту же схему.
     * Ошибка до замены основного файла откатывает снимок, сбой после замены возвращает все файлы
     * из снимка байт в байт и сбрасывает кеши хранилища. [fault] нужен тестам для стенда сбоя;
     * [Error] не перехватывается, как при убийстве процесса. Повтор после успеха ничего не пишет.
     *
     * Счётчики сверяются с планом ДО записи: метка сохранения остаётся прежней, потому что от неё
     * зависит штатная чистка снимков частей.
     */
    fun migrateFinance(
        fault: (FinanceMigrationDirectory.Stage, File) -> Unit,
    ): FinanceMigration.Outcome {
        val plan = financeMigrationPlan()
        plan.problem?.let { return FinanceMigration.Outcome(plan, error = it) }
        if (plan.duplicates.isNotEmpty()) {
            return FinanceMigration.Outcome(plan, error = "есть дубли: " + plan.duplicates.joinToString("; "))
        }
        if (!plan.needsWrite) return FinanceMigration.Outcome(plan)
        if (!plan.canWrite && !plan.requiresStoreWrite) {
            return FinanceMigration.Outcome(plan, error = "план не разрешает запись")
        }
        if (!plan.requiresStoreWrite && plan.migratedText == null) {
            return FinanceMigration.Outcome(plan, error = "в плане нет текста для записи")
        }
        val oldFile = try {
            ProfileCodec.decode(main.readText(StandardCharsets.UTF_8))
        } catch (e: Exception) {
            return FinanceMigration.Outcome(plan, error = "profile.json не читается перед миграцией: ${e.message ?: "ошибка разбора"}")
        }
        val stamp = oldFile.savedAt
        if (stamp.isBlank()) {
            return FinanceMigration.Outcome(
                plan,
                error = "в profile.json нет времени сохранения: миграция остановлена, чтобы не разойтись со счётчиками плана",
            )
        }
        val snapshot = try {
            FinanceMigrationDirectory.snapshot(dir)
        } catch (e: Exception) {
            return FinanceMigration.Outcome(plan, error = "резервная копия не сделана: ${e.message ?: "ошибка"}")
        }
        val backup = snapshot.directory.path
        var writing = false
        try {
            fault(FinanceMigrationDirectory.Stage.AFTER_SNAPSHOT, snapshot.directory)
            val loaded = load()
            if (loaded !is LoadResult.Ok) {
                val why = if (loaded is LoadResult.Failed) loaded.reason else "профиль не найден"
                return FinanceMigration.Outcome(plan, backup = backup, error = "профиль не прочитан перед миграцией: $why")
            }
            fault(FinanceMigrationDirectory.Stage.AFTER_LOAD, main)
            writing = true
            val saved = saveOutcomeWithFault(loaded.profile, stamp, fault)
            val warning: String? = when (saved) {
                is SaveOutcome.Failed -> throw IOException("миграция не записана: ${saved.message}")
                is SaveOutcome.Saved -> null
                is SaveOutcome.SavedWithWarning -> saved.message
            }
            fault(FinanceMigrationDirectory.Stage.AFTER_SAVE, main)
            val check = FileProfileStore(dir, appVersion)
            val reopened = check.load()
            if (reopened !is LoadResult.Ok) {
                val why = if (reopened is LoadResult.Failed) reopened.reason else "профиль не найден"
                throw IOException("после записи профиль не открывается: $why")
            }
            val finalPlan = financeMigrationPlan()
            finalPlan.problem?.let { throw IOException("после записи план не чист: $it") }
            if (finalPlan.sourceSchema != FinanceMigration.TARGET_SCHEMA) {
                throw IOException("после записи схема ${finalPlan.sourceSchema}, ожидалась ${FinanceMigration.TARGET_SCHEMA}")
            }
            if (finalPlan.needsWrite) throw IOException("после записи план всё ещё требует миграции")
            if (finalPlan.source == null || finalPlan.source != finalPlan.target) {
                throw IOException("после записи счётчики профиля до и после не совпали")
            }
            if (plan.target != null && finalPlan.source != plan.target) {
                throw IOException("после записи счётчики профиля не совпали с планом")
            }
            return FinanceMigration.Outcome(
                plan,
                written = true,
                backup = backup,
                warning = warning,
                finalPlan = finalPlan,
            )
        } catch (e: Exception) {
            val cause = e.message ?: "ошибка"
            if (!writing) {
                return FinanceMigration.Outcome(plan, backup = backup, error = "миграция не записана: $cause")
            }
            val restoreError = FinanceMigrationDirectory.restore(dir, snapshot)
            if (restoreError != null) {
                resetInMemoryState()
                return FinanceMigration.Outcome(
                    plan,
                    backup = backup,
                    error = "миграция не записана: $cause; откат не удался: $restoreError",
                )
            }
            deleteMigrationTemps()
            resetInMemoryState()
            val reloaded = load()
            val note = if (reloaded is LoadResult.Ok) {
                "; откат: файлы возвращены из снимка"
            } else {
                val why = if (reloaded is LoadResult.Failed) reloaded.reason else "профиль не найден"
                "; откат: файлы возвращены из снимка, но профиль не читается: $why"
            }
            return FinanceMigration.Outcome(
                plan,
                backup = backup,
                restored = true,
                error = "миграция не записана: $cause$note",
                finalPlan = financeMigrationPlan(),
            )
        }
    }

    /** Сброс всего, что хранилище помнит о диске: после отката память не должна расходиться с файлами. */
    private fun resetInMemoryState() {
        journalOps = null
        journalNeedsRewrite = false
        bakSelfContained = null
        bakNeedsRefresh = false
        identityId = ""
        identityName = MAIN_PROFILE
        pendingId = null
        pendingName = null
    }

    /** Временные файлы, которые мог оставить сбой внутри штатного сохранения. */
    private fun deleteMigrationTemps() {
        val names = listOf(
            TMP_NAME,
            TMP_NAME + TMP_SUFFIX,
            BAK_TMP_NAME,
            BAK_TMP_NAME + TMP_SUFFIX,
            OPS_NAME + TMP_SUFFIX,
            OPS_NAME + TMP_SUFFIX + TMP_SUFFIX,
            OPS_OWNER_NAME + TMP_SUFFIX,
            OPS_OWNER_NAME + TMP_SUFFIX + TMP_SUFFIX,
        )
        for (name in names) {
            val file = File(dir, name)
            if (file.isFile) file.delete()
        }
    }

    /**
     * Запись в копию, из которой профиль прочитан (`B-158`, `B-199`).
     *
     * Основной файл не трогается: пока человек не решил сделать копию основным файлом, подменять
     * его нельзя. Копия пишется самодостаточной: записи лежат внутри профиля, журнал ей не нужен.
     */
    override fun saveToBackup(name: String, profile: Profile, savedAt: String): String? {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            return "недопустимое имя копии: $name"
        }
        val file = if (name == BAK_NAME) bak else File(backupsDir, name)
        if (name != BAK_NAME && name !in backupNames()) return "копия $name не найдена"
        newerVersionOf(file)?.let { return it }
        val stamp = savedAt.ifBlank { now() }
        val text = try {
            ProfileCodec.encode(
                ProfileFile(
                    profile = profile,
                    appVersion = appVersion,
                    savedAt = stamp,
                    profileId = identityId,
                    profileName = identityName,
                ),
            )
        } catch (e: Exception) {
            return "профиль не удалось превратить в текст: ${e.message ?: "ошибка кодирования"}"
        }
        writeSynced(file, text.toByteArray(StandardCharsets.UTF_8))?.let { return it }
        val back = try {
            file.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return "копия не читается после записи: ${e.message ?: "ошибка чтения"}"
        }
        return verification(back)?.let { "копия не читается после записи: $it" }
    }

    /** Человек нажал «Сделать основным»: копия становится основным файлом. */
    override fun promoteBackup(name: String, profile: Profile, savedAt: String): String? =
        save(profile, savedAt)

    override fun promoteBackupOutcome(name: String, profile: Profile, savedAt: String): SaveOutcome =
        saveOutcome(profile, savedAt)

    override fun backups(): List<BackupInfo> = backupNames()
        .sortedDescending()
        .map { BackupInfo(it, it.removeSuffix(".json")) }

    /** Просмотр копии без записи: только чтение и миграции, профиль на диске не меняется. */
    override fun peek(name: String): LoadResult {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            return LoadResult.Failed("недопустимое имя копии: $name")
        }
        if (name !in backupNames()) return LoadResult.Failed("копия $name не найдена")
        return read(File(backupsDir, name), remember = false)
    }

    /** Папка других профилей: полные файлы профиля, по одному на профиль. */
    private val profilesDir: File get() = File(dir, PROFILES_DIR)

    /**
     * Свободное имя профиля: занято всё, под чем лежит файл папки профилей, даже нечитаемый,
     * и имя открытого профиля из [taken]. Запись под тем же именем затёрла бы чужой файл,
     * а копия с именем текущего профиля была бы неотличима от него в списке (`B-518`).
     */
    override fun freeProfileName(taken: Set<String>): String {
        val files = profilesDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.map { it.nameWithoutExtension }
            .orEmpty()
        return spareProfileName(taken + files + profiles().flatMap { listOf(it.name, it.fileName) })
    }

    override fun profiles(): List<ProfileEntry> {
        val folder = profilesDir
        if (!folder.isDirectory) return emptyList()
        return folder.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.map { f -> entryOf(f) }
            ?.sortedBy { it.name }
            ?: emptyList()
    }

    /**
     * Строка профиля из файла папки. Номер и подпись живут в файле, имя файла остаётся ключом.
     * Нечитаемый файл не исчезает из списка, а приходит строкой с причиной (`D9`): человек должен
     * видеть проблему, а не «других профилей нет».
     */
    private fun entryOf(f: File): ProfileEntry {
        val name = f.nameWithoutExtension
        val text = try {
            f.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return ProfileEntry(
                id = "",
                name = name,
                savedAt = "",
                fileName = name,
                problem = "не читается: ${e.message ?: "ошибка чтения"}",
            )
        }
        return try {
            val file = ProfileCodec.decode(text)
            ProfileEntry(
                id = file.profileId,
                name = file.profileName.ifBlank { name },
                savedAt = file.savedAt,
                fileName = name,
            )
        } catch (e: Exception) {
            ProfileEntry(
                id = "",
                name = name,
                savedAt = "",
                fileName = name,
                problem = "не читается: ${e.message ?: "ошибка разбора"}",
            )
        }
    }

    override fun saveAs(name: String, profile: Profile, savedAt: String, replace: Boolean): String? {
        // Имя приходит из интерфейса: выход за папку профилей запрещён.
        val safe = safeName(name) ?: return "недопустимое имя профиля: $name"
        val folder = profilesDir
        if (!folder.isDirectory && !folder.mkdirs()) return "нет папки профилей: ${folder.path}"
        val file = File(folder, "$safe.json")
        // Чужой профиль не затирается молча: одноимённое имя это выбор другого имени
        // или явное подтверждение замены.
        if (file.exists() && !replace) {
            return "профиль «$safe» уже есть: выберите другое имя или подтвердите замену"
        }
        // Файл более новой схемы не перезаписывается даже с подтверждением: старый APK потерял бы поля.
        newerVersionOf(file)?.let { return it }
        // Обновление собственного снимка сохраняет номер. Независимая копия получает новый.
        val updatingSelf = replace && identityId.isNotBlank() && file.isFile && entryOf(file).id == identityId
        val text = try {
            ProfileCodec.encode(
                ProfileFile(
                    profile = profile,
                    appVersion = appVersion,
                    savedAt = savedAt.ifBlank { now() },
                    profileId = if (updatingSelf) identityId else newId(),
                    profileName = safe,
                ),
            )
        } catch (e: Exception) {
            return "профиль $safe не превращается в текст: ${e.message ?: "ошибка кодирования"}"
        }
        val temp = File(folder, file.name + ".tmp")
        writeSynced(temp, text.toByteArray(StandardCharsets.UTF_8))?.let {
            return "профиль $safe не записан: $it"
        }
        // Проверка чтением: на диск должно лечь то же, что мы собрали, а не половина.
        val landed = try {
            temp.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            temp.delete()
            return "профиль $safe не читается после записи: ${e.message ?: "ошибка чтения"}"
        }
        verification(landed)?.let {
            temp.delete()
            return "профиль $safe не читается после записи: $it"
        }
        // Замена подтверждена: прежний файл не уничтожается безвозвратно, а уходит в резервные
        // копии под свободным именем (`D3`). Отказ копии останавливает замену: обещание диалога
        // «старый файл останется в резервных копиях» иначе не выполнится.
        if (file.exists()) {
            if (!backupsDir.isDirectory && !backupsDir.mkdirs()) {
                temp.delete()
                return "профиль $safe не записан: нет папки $BACKUPS_DIR"
            }
            copyToBackup(file, File(backupsDir, freeReplacementCopyName(safe)))?.let {
                temp.delete()
                return "профиль $safe не записан: прежний файл не сохранён в копии: $it"
            }
        }
        // Атомарная замена: до неё старый файл цел, после неё цел новый.
        moveAtomically(temp, file)?.let { return "профиль $safe не записан: $it" }
        return null
    }

    override fun peekProfile(name: String): LoadResult {
        val safe = safeName(name) ?: return LoadResult.Failed("недопустимое имя профиля: $name")
        val file = File(profilesDir, "$safe.json")
        if (!file.isFile) return LoadResult.Failed("профиль $safe не найден")
        return read(file, remember = false)
    }

    override fun renameProfile(from: String, to: String): String? {
        val a = safeName(from) ?: return "недопустимое имя профиля: $from"
        val b = safeName(to) ?: return "недопустимое имя профиля: $to"
        if (a == b) return null
        val src = File(profilesDir, "$a.json")
        val dst = File(profilesDir, "$b.json")
        if (!src.isFile) return "профиль $a не найден"
        if (dst.exists()) return "профиль $b уже есть"
        // Файл более новой схемы не переименовываем: подпись внутри него переписывать нельзя.
        newerVersionOf(src)?.let { return it }
        if (!src.renameTo(dst)) return "профиль $a не переименован"
        // Подпись хранится в самом файле: без перезаписи список показал бы старое имя.
        val renamed = try {
            val decoded = ProfileCodec.decode(dst.readText(StandardCharsets.UTF_8))
            val text = ProfileCodec.encode(decoded.copy(profileName = b))
            val temp = File(profilesDir, dst.name + ".tmp")
            writeSynced(temp, text.toByteArray(StandardCharsets.UTF_8))?.let { return "профиль переименован, но подпись не записана: $it" }
            moveAtomically(temp, dst)?.let { return "профиль переименован, но подпись не записана: $it" }
            null
        } catch (e: Exception) {
            "профиль переименован, но подпись не записана: ${e.message ?: "ошибка разбора"}"
        }
        renamed?.let { return it }
        // Сценарии и проверки живут в папке профиля: переименование без переноса теряло бы их.
        val oldFolder = File(dir, hypothesesFolder(a))
        val newFolder = File(dir, hypothesesFolder(b))
        if (oldFolder.isDirectory && !newFolder.exists() && !oldFolder.renameTo(newFolder)) {
            return "профиль $a переименован, но сценарии не перенесены"
        }
        return null
    }

    override fun deleteProfile(name: String): String? {
        val safe = safeName(name) ?: return "недопустимое имя профиля: $name"
        val file = File(profilesDir, "$safe.json")
        if (!file.isFile) return "профиль $safe не найден"
        return if (file.delete()) null else "профиль $safe не удалён"
    }

    /** Свободное имя копии заменённого профиля: `replaced-<имя>.json`, дальше с номером. */
    private fun freeReplacementCopyName(safe: String): String {
        val base = "replaced-$safe"
        var name = "$base.json"
        var n = 2
        while (File(backupsDir, name).exists()) {
            name = "$base-$n.json"
            n++
        }
        return name
    }

    /** Копирование прежнего файла профиля в резервную копию без изменения исходника (`D3`). */
    private fun copyToBackup(source: File, target: File): String? = try {
        Files.copy(source.toPath(), target.toPath())
        null
    } catch (e: IOException) {
        target.delete()
        "не удалось скопировать ${source.name}: ${e.message ?: "ошибка ввода вывода"}"
    }

    /** Имя профиля без пути: буквы, цифры, пробел, дефис и подчёркивание. */
    private fun safeName(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { !(it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') }) return null
        return trimmed
    }

    override fun restore(name: String): LoadResult {
        // Имя приходит из интерфейса: выход за папку копий запрещён, иначе восстанавливать можно что угодно.
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            return LoadResult.Failed("недопустимое имя копии: $name")
        }
        if (name !in backupNames()) return LoadResult.Failed("копия $name не найдена")
        return when (val r = read(File(backupsDir, name), remember = false)) {
            is LoadResult.Ok -> {
                // Личность копии едет в основной файл вместе с данными (`B-729`): иначе снимок
                // другого профиля ложится под текущим именем и номером и становится двойником.
                val id = r.profileId.ifBlank { identityId }
                val title = r.profileName.ifBlank { identityName }
                adopt(id, title)
                restoredFromCopy(r.profile, saveOutcome(r.profile, now()), name, id, title)
            }
            else -> r
        }
    }

    /**
     * Чем кончается восстановление копии (`B-467`): запись с замечанием это не отказ.
     *
     * Если дневная копия не сделалась, профиль уже записан на место основного. Раньше это называлось
     * отказом, память оставалась со старым профилем, и следующая правка затирала восстановление.
     */
    internal fun restoredFromCopy(
        profile: Profile,
        outcome: SaveOutcome,
        copyName: String,
        profileId: String = "",
        profileName: String = "",
    ): LoadResult =
        when (outcome) {
            is SaveOutcome.Saved ->
                LoadResult.Ok(profile, ProfileSource.BACKUP, profileId = profileId, profileName = profileName)
            is SaveOutcome.SavedWithWarning ->
                LoadResult.Ok(
                    profile, ProfileSource.BACKUP, notice = outcome.message,
                    profileId = profileId, profileName = profileName,
                )
            is SaveOutcome.Failed ->
                LoadResult.Failed("копия $copyName прочитана, но не записана: ${outcome.message}")
        }

    /**
     * Чтение одного файла: миграции применяются здесь, поэтому дальше профиль всегда текущей схемы.
     * [remember] значит «это живая пара с журналом»: только тогда хранилище запоминает, что в журнале,
     * чтобы следующая запись знала, дописывать строку или переписать файл.
     */
    private fun read(file: File, remember: Boolean, repairTail: Boolean = true): LoadResult {
        val text = try {
            file.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return LoadResult.Failed("файл ${file.name} не читается: ${e.message ?: "ошибка чтения"}")
        }
        // Пустой файл это не порча разметки, а её отсутствие: человеку это называется словами,
        // а не руганью разбора JSON (`B-89`).
        if (text.isBlank()) {
            return LoadResult.Failed("Файл профиля пуст: в файле ${file.name} нет данных", empty = true)
        }
        return try {
            val upgraded = ProfileCodec.decode(text)
            val journal = withJournal(file, upgraded, repairTail)
            if (remember) {
                journalOps = if (upgraded.opsJournal.isBlank()) null else journal.profile.ops
                journalNeedsRewrite = journal.needsRewrite
            }
            LoadResult.Ok(
                profile = journal.profile,
                source = ProfileSource.MAIN,
                notice = journal.notice,
                profileId = upgraded.profileId,
                profileName = upgraded.profileName.ifBlank {
                    // Старый файл имени не хранил: основной так и зовётся, копия тоже
                    // принадлежит основному профилю, а не дате своей копии.
                    MAIN_PROFILE
                },
            )
        } catch (e: SchemaMismatchException) {
            // Старая схема это не «файл из будущего»: на неё можно откатывать копии и начинать заново.
            if (e.found > ProfileCodec.SCHEMA) {
                LoadResult.Failed(e.message ?: "файл другой схемы", e.found)
            } else {
                LoadResult.Failed(e.message ?: "файл другой схемы")
            }
        } catch (e: JournalMissingException) {
            LoadResult.Failed(e.message ?: "журнал записей не найден")
        } catch (e: JournalLineException) {
            LoadResult.Failed(e.message ?: "журнал записей не читается")
        } catch (e: JournalOwnerException) {
            LoadResult.Failed(e.message ?: "журнал записей принадлежит другому профилю")
        } catch (e: Exception) {
            LoadResult.Failed("файл ${file.name} не разбирается: ${e.message ?: "ошибка разбора"}")
        }
    }

    /**
     * Профиль вместе с журналом и тем, что с журналом случилось при чтении.
     */
    private class JournalLoad(
        val profile: Profile,
        /** Слова для человека про оборванную запись; null значит говорить нечего. */
        val notice: String? = null,
        /** Хвост оборвался, а убрать его с диска сразу не удалось: первое сохранение перепишет журнал. */
        val needsRewrite: Boolean = false,
    )

    /** Журнал с диска: записи и признак оборванного хвоста (`B-466`). */
    private class DiskJournal(val ops: List<Op>, val brokenTail: Boolean)

    /**
     * Профиль вместе с его журналом. Файл без имени журнала записи уже содержит: так выглядят файлы
     * прежних схем, дневные копии и выгрузка для переноса.
     *
     * Оборванный хвост журнала убирается здесь же: половинка записи не должна остаться на диске,
     * иначе любой читатель этого журнала откажется открыть профиль целиком.
     */
    private fun withJournal(file: File, upgraded: ProfileFile, repairTail: Boolean): JournalLoad {
        val name = upgraded.opsJournal
        if (name.isBlank()) return JournalLoad(upgraded.profile)
        val journalFile = File(file.parentFile ?: dir, name)
        if (!journalFile.isFile) throw JournalMissingException(name)
        // Привязка журнала к профилю (`D4`): основной файл знает свой номер, а журнал привязан
        // к номеру профиля, под который записывался. Несовпадение значит сбой между записью журнала
        // и подменой основного файла: старый основной с чужим журналом читать нельзя.
        val boundTo = ownerOf(journalFile)
        if (boundTo != null && upgraded.profileId.isNotBlank() && boundTo != upgraded.profileId) {
            throw JournalOwnerException(upgraded.profileId, boundTo)
        }
        val text = try {
            journalFile.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            throw JournalMissingException(name)
        }
        val reading = OpsJournal.read(text, name)
        val profile = upgraded.profile.copy(ops = reading.ops)
        if (!reading.brokenTail) return JournalLoad(profile)
        // Оборванную сбоем половинку записи убираем с диска сразу: иначе любой читатель журнала,
        // в том числе прежний APK, откажется открыть профиль целиком из-за одной недописанной строки.
        // Убрать не удалось, значит хвост снимет первое же сохранение: `needsRewrite` не даст
        // дописать строку после половинки.
        val failed = !repairTail || rewriteJournal(reading.ops, journalFile) != null
        return JournalLoad(
            profile = profile,
            notice = journalTailNotice(reading.ops.size),
            needsRewrite = failed,
        )
    }

    /** Записи журнала с диска: нужны, если хранилище ещё не читало профиль в этом запуске. */
    private fun journalOpsOnDisk(): DiskJournal? {
        if (!journal.isFile) return null
        return try {
            val reading = OpsJournal.read(journal.readText(StandardCharsets.UTF_8), OPS_NAME)
            DiskJournal(reading.ops, reading.brokenTail)
        } catch (e: Exception) {
            null
        }
    }

    /** Запись журнала: не тронуть, дописать хвост или переписать целиком. null значит записано. */
    private fun writeJournal(ops: List<Op>, before: List<Op>?): String? {
        // Хвост журнала оборвался при сбое, а убрать его при чтении не удалось: первое же сохранение
        // переписывает журнал целиком. Дописать строку после половинки значило бы спрятать порчу
        // в середину файла, а там она стоит человеку всех записей.
        if (journalNeedsRewrite) {
            rewriteJournal(ops)?.let { return it }
            journalNeedsRewrite = false
            return null
        }
        if (before != null && ops == before) return null
        // Журнал пропал или его ещё нет: дописывать некуда, пишем весь журнал целиком.
        if (before != null && journal.isFile && ops.size > before.size && ops.subList(0, before.size) == before) {
            return appendJournal(ops.subList(before.size, ops.size))
        }
        return rewriteJournal(ops)
    }

    /** Дописывает строки в конец журнала. Прежнее содержимое не трогается: в этом и смысл журнала. */
    private fun appendJournal(tail: List<Op>): String? {
        if (tail.isEmpty()) return null
        if (!dir.isDirectory && !dir.mkdirs()) return "не удалось создать папку данных: ${dir.path}"
        val prefix = if (journal.length() > 0 && lastByteIsNotNewline()) "\n" else ""
        val text = buildString {
            append(prefix)
            for (op in tail) append(OpsJournal.line(op)).append('\n')
        }
        val was = journal.length()
        return try {
            FileOutputStream(journal, true).use { out ->
                out.write(text.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            // Проверка того, что легло на диск: читаем назад только тот кусок, который дописали.
            val landed = RandomAccessFile(journal, "r").use { file ->
                file.seek(was)
                ByteArray((journal.length() - was).toInt()).also { file.readFully(it) }.toString(StandardCharsets.UTF_8)
            }
            if (landed != text) "журнал записей дописан, но не читается обратно" else null
        } catch (e: IOException) {
            "не удалось дописать журнал записей: ${e.message ?: "ошибка ввода вывода"}"
        }
    }

    /** Последний байт журнала не перевод строки. Нужен до дописывания, чтобы не склеить две записи. */
    private fun lastByteIsNotNewline(): Boolean = try {
        RandomAccessFile(journal, "r").use { file ->
            file.seek(file.length() - 1)
            file.read() != '\n'.code
        }
    } catch (e: IOException) {
        false
    }

    /** Переписывает журнал целиком через временный файл: половина журнала хуже старого журнала. */
    private fun rewriteJournal(ops: List<Op>, target: File = journal): String? {
        if (!dir.isDirectory && !dir.mkdirs()) return "не удалось создать папку данных: ${dir.path}"
        val text = buildString { for (op in ops) append(OpsJournal.line(op)).append('\n') }
        val temp = File(target.parentFile ?: dir, target.name + ".tmp")
        writeSynced(temp, text.toByteArray(StandardCharsets.UTF_8))?.let {
            return "не удалось записать журнал записей: $it"
        }
        // Проверка того, что легло на диск: журнал, который не читается обратно, хуже прежнего.
        val landed = try {
            temp.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            temp.delete()
            return "журнал записей не читается обратно: ${e.message ?: "ошибка чтения"}"
        }
        if (landed != text) {
            temp.delete()
            return "журнал записей записан не целиком"
        }
        moveAtomically(temp, target)?.let { return "не удалось заменить журнал записей: $it" }
        return null
    }

    /** Возврат журнала к прежнему содержимому, когда профиль записать не удалось. */
    private fun rollbackJournal(before: List<Op>?) {
        if (before == null) {
            // Журнала до этой записи не было: оставлять его с одной записью нельзя, профиль её не знает.
            journal.delete()
            ownerFile.delete()
            return
        }
        rewriteJournal(before)
        // Привязка возвращается к основному файлу, который ещё не подменён (`D4`).
        if (identityId.isBlank()) ownerFile.delete() else writeOwner(identityId)
    }

    /** Записать привязку журнала к номеру профиля. null значит записано. */
    private fun writeOwner(id: String): String? =
        writeSynced(ownerFile, id.toByteArray(StandardCharsets.UTF_8))

    /** Номер профиля, которому журнал [journalFile] принадлежит; null значит привязки нет. */
    private fun ownerOf(journalFile: File): String? {
        val owner = File(journalFile.parentFile ?: dir, OPS_OWNER_NAME)
        if (!owner.isFile) return null
        return try {
            owner.readText(StandardCharsets.UTF_8).trim().ifBlank { null }
        } catch (e: IOException) {
            null
        }
    }

    /** Читается ли текст обратно. null означает, что всё в порядке. */
    private fun verification(text: String): String? {
        return try {
            ProfileCodec.decode(text)
            null
        } catch (e: SchemaMismatchException) {
            e.message
        } catch (e: Exception) {
            e.message ?: "текст профиля не разбирается"
        }
    }

    private fun newerText(found: Int): String =
        "данные из более новой версии: схема $found, приложение знает ${ProfileCodec.SCHEMA}"

    private fun olderText(found: Int): String =
        "файл старой схемы $found: приложение читает схемы ${ProfileCodec.SCHEMA_MIN}..${ProfileCodec.SCHEMA}"

    /**
     * Версия файла на диске выше известной. Писать в такой файл нельзя, иначе старый APK потеряет
     * незнакомые поля. Если файл не читается, его версию узнать неоткуда: тогда решает проверка ниже.
     */
    private fun newerVersionOnDisk(): String? {
        for (file in listOf(main, bak)) {
            newerVersionOf(file)?.let { return it }
        }
        return null
    }

    /** Номер схемы файла: из головы, а при чужой разметке из полного чтения. null значит не разобрать. */
    private fun versionOf(file: File): Int? {
        if (!file.isFile) return null
        // Версия стоит первым полем: читать шестимегабайтную копию целиком ради одного числа нельзя.
        val head = headOf(file) ?: return null
        // Голова не разобралась (чужая разметка): тогда читаем целиком, чтобы не пропустить схему.
        return schemaVersionOf(head) ?: schemaVersionOf(file.readText(StandardCharsets.UTF_8))
    }

    /** Версия конкретного файла выше известной: его нельзя перезаписывать. null значит можно. */
    private fun newerVersionOf(file: File): String? {
        val version = versionOf(file) ?: return null
        return if (version > ProfileCodec.SCHEMA) newerText(version) else null
    }

    /** Версия конкретного файла ниже нижней границы: такой файл нельзя молча перезаписывать. */
    private fun olderVersionOf(file: File): String? {
        val version = versionOf(file) ?: return null
        return if (version < ProfileCodec.SCHEMA_MIN) olderText(version) else null
    }

    /** Постоянный номер профиля: случайный, без повторов и без привязки к имени файла. */
    private fun newId(): String = java.util.UUID.randomUUID().toString()

    /** Начало файла без полного чтения: для версии схемы и признака ссылки на журнал. */
    private fun headOf(file: File, bytes: Int = 2_048): String? = try {
        val buffer = ByteArray(bytes)
        val read = file.inputStream().use { it.read(buffer) }
        String(buffer, 0, if (read < 0) 0 else read, StandardCharsets.UTF_8)
    } catch (e: IOException) {
        null
    }

    /**
     * Прежний основной уходит в `.bak` самодостаточным: профиль и его записи в одном файле (`B-266`).
     *
     * Ссылку на общий журнал сюда класть нельзя: журнал к этому времени уже содержит новые записи,
     * и старая копия смешала бы старые настройки с новыми тратами. Записи берутся из памяти до записи
     * журнала ([beforeOps]).
     *
     * Копия пишется не на каждой трате: если настройки не менялись и копия уже есть, писать её заново
     * значило бы переписывать весь журнал на каждую запись. Свежесть на день держит дневная копия.
     * Ошибка копии отменяет сохранение: без годной прежней копии подмена основного файла рискованна.
     */
    private fun savePreviousAsBak(beforeOps: List<Op>?, next: Profile): String? {
        if (!main.isFile) return null
        val text = try {
            main.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return "не удалось прочитать прежний профиль: ${e.message ?: "ошибка чтения"}"
        }
        val oldFile = try {
            ProfileCodec.decode(text)
        } catch (e: Exception) {
            // Битый прежний основной не переносим в копию: одна ошибка не должна уничтожать обе копии.
            return null
        }
        // Настройки те же: копия уже хранит их со своими записями, переписывать её на каждую трату незачем.
        // Старая копия со ссылкой на журнал самодостаточной не считается: её надо заменить при первой возможности.
        if (!bakNeedsRefresh && oldFile.profile.copy(ops = emptyList()) == next.copy(ops = emptyList()) && bakIsSelfContained()) return null
        // Старых записей нет в памяти (хранилище не читало журнал): честную копию собрать нечем.
        val old = beforeOps ?: return null
        val selfContained = ProfileFile(
            profile = oldFile.profile.copy(ops = old),
            appVersion = oldFile.appVersion.ifBlank { appVersion },
            savedAt = oldFile.savedAt,
            // `.bak` это копия того же профиля, а не безымянный «Основной» с новым номером (`B-745`).
            profileId = oldFile.profileId.ifBlank { identityId },
            profileName = oldFile.profileName.ifBlank { identityName },
        )
        val bakText = try {
            ProfileCodec.encode(selfContained)
        } catch (e: Exception) {
            return "прежний профиль не удалось превратить в текст: ${e.message ?: "ошибка кодирования"}"
        }
        writeSynced(bakTmp, bakText.toByteArray(StandardCharsets.UTF_8))?.let {
            return "не удалось обновить копию .bak: $it"
        }
        val back = try {
            bakTmp.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            bakTmp.delete()
            return "копия .bak не читается: ${e.message ?: "ошибка чтения"}"
        }
        val check = try {
            ProfileCodec.decode(back)
        } catch (e: Exception) {
            bakTmp.delete()
            return "копия .bak не читается: ${e.message ?: "ошибка разбора"}"
        }
        // Кодек при записи чистит старые снимки частей (`B-616`), поэтому читается обратно уже
        // очищенный профиль. Сравниваем с очищенной копией, а не с неочищенной (`D2`).
        if (check.profile != ProfileCodec.cleanedForWrite(selfContained).profile) {
            bakTmp.delete()
            return "копия .bak не совпала с прежним профилем"
        }
        val moved = moveAtomically(bakTmp, bak)
        if (moved == null) {
            bakSelfContained = true
            bakNeedsRefresh = false
        }
        return moved
    }

    /**
     * Самодостаточна ли копия: в её голове `opsJournal` пуст. Читается только начало файла,
     * а не все записи: иначе проверка стоила бы столько же, сколько перезапись журнала.
     * Поле стоит в начале разметки (схема, версия, время), восьми килобайт хватает с запасом.
     */
    private fun bakIsSelfContained(): Boolean {
        bakSelfContained?.let { return it }
        if (!bak.isFile) {
            bakSelfContained = false
            return false
        }
        val head = headOf(bak, 8_192) ?: run {
            bakSelfContained = false
            return false
        }
        val key = head.indexOf("\"opsJournal\"")
        // Поля нет в голове: запись внутри профиля, ссылки на журнал нет.
        if (key < 0) {
            bakSelfContained = true
            return true
        }
        val colon = head.indexOf(':', key)
        val open = if (colon < 0) -1 else head.indexOf('"', colon + 1)
        val close = if (open < 0) -1 else head.indexOf('"', open + 1)
        val value = close == open + 1
        bakSelfContained = value
        return value
    }

    /**
     * Пишет файл целиком и сбрасывает данные на диск до переименования: иначе после сбоя питания
     * на месте файла может оказаться ноль байт.
     */
    /**
     * Запись через временный файл (`B-489`): сбой посреди записи не оставляет битую копию.
     *
     * Байты идут в `имя.tmp`, файл синхронизируется, и только потом заменяет цель одним
     * переименованием. Прежняя копия остаётся целой до последнего мгновения.
     */
    private fun writeSynced(file: File, bytes: ByteArray): String? {
        val tmp = File(file.parentFile, file.name + TMP_SUFFIX)
        return try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            moveAtomically(tmp, file)
        } catch (e: IOException) {
            tmp.delete()
            "не удалось записать ${file.name}: ${e.message ?: "ошибка ввода вывода"}"
        }
    }

    private fun moveAtomically(from: File, to: File): String? = try {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            // Файловая система без атомарной замены: переименование в той же папке всё равно одно действие.
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        null
    } catch (e: IOException) {
        from.delete()
        "не удалось заменить ${to.name}: ${e.message ?: "ошибка переименования"}"
    }

    /**
     * Копия дня и копия месяца. Копия дня пишется один раз за день, копия месяца переписывается
     * каждым сохранением: в ней лежит последнее сохранение месяца (слова владельца 12.12, `B-497`).
     * Снимок пишется потоком в временный файл рядом: без строки на 5,8 МБ и без второго массива
     * байт (`B-525`), затем синхронизируется и заменяет цель одним переименованием.
     */
    private fun writeDailyCopy(profile: Profile, stamp: String): String? {
        val day = dayOf(stamp)
            ?: return "профиль сохранён, но копия дня не сделана: время «$stamp» не в формате гггг-мм-дд"
        if (!backupsDir.isDirectory && !backupsDir.mkdirs()) {
            return "профиль сохранён, но копия дня не сделана: нет папки $BACKUPS_DIR"
        }
        val daily = File(backupsDir, BackupPolicy.dailyName(day))
        val monthly = File(backupsDir, BackupPolicy.monthlyName(day))
        var problem: String? = null
        if (!daily.isFile) {
            writeSnapshot(daily, profile, stamp)?.let { problem = "профиль сохранён, но копия дня не сделана: $it" }
        }
        // Копия месяца из более новой версии не перезаписывается: в ней незнакомые поля (`B-546`).
        val monthlyNewer = newerVersionOf(monthly)
        if (monthlyNewer != null) {
            problem = problem ?: "профиль сохранён, но копия месяца не перезаписана: $monthlyNewer"
        } else {
            writeSnapshot(monthly, profile, stamp)
                ?.let { problem = problem ?: "профиль сохранён, но копия месяца не сделана: $it" }
        }
        for (name in BackupPolicy.extra(backupsDir.list()?.toList().orEmpty())) {
            val old = File(backupsDir, name)
            if (!old.delete() && old.exists()) {
                return problem ?: "профиль сохранён, но старую копию $name удалить не удалось"
            }
        }
        return problem
    }

    /**
     * Снимок профиля потоком в `имя.tmp` (`B-525`): шапка и хвост профиля из кодировщика, записи
     * журнала идут по строке из `ops.jsonl` без сборки строки на весь профиль и без второго массива
     * байт. Журнал к этому мгновению уже записан из тех же записей. Если журнала нет или строк
     * в нём не столько, сколько записей в памяти, снимок пишется потоковым кодировщиком целиком.
     */
    private fun writeSnapshot(file: File, profile: Profile, stamp: String): String? {
        val snapshot = ProfileFile(
            profile = profile,
            appVersion = appVersion,
            savedAt = stamp,
            profileId = identityId,
            profileName = identityName,
        )
        val tmp = File(file.parentFile, file.name + TMP_SUFFIX)
        val fromJournal = profile.ops.isNotEmpty() && journal.isFile && writeSnapshotFromJournal(tmp, snapshot)
        if (!fromJournal) {
            writeSnapshotStreaming(tmp, snapshot)?.let { return it }
        }
        val moved = moveAtomically(tmp, file)
        if (moved != null) {
            tmp.delete()
            return "не удалось записать ${file.name}: $moved"
        }
        return null
    }

    /** Шапка и хвост маленькие; тело это строки журнала, по одной записи в строке. */
    private fun writeSnapshotFromJournal(tmp: File, file: ProfileFile): Boolean {
        val text = try {
            ProfileCodec.encode(file.copy(profile = file.profile.copy(ops = emptyList())))
        } catch (e: Exception) {
            return false
        }
        val marker = """
        "ops": []"""
        val at = text.indexOf(marker)
        if (at < 0 || text.lastIndexOf(marker) != at) return false
        val opener = """
        "ops": ["""
        val before = (text.substring(0, at) + opener).toByteArray(StandardCharsets.UTF_8)
        val after = ("]" + text.substring(at + marker.length)).toByteArray(StandardCharsets.UTF_8)
        val separator = """
            """.toByteArray(StandardCharsets.UTF_8)
        return try {
            val raw = FileOutputStream(tmp)
            try {
                val out = BufferedOutputStream(raw, 64 * 1024)
                val chunk = ByteArray(64 * 1024)
                var chunkLen = 0
                fun flushChunk() {
                    if (chunkLen > 0) {
                        out.write(chunk, 0, chunkLen)
                        chunkLen = 0
                    }
                }
                fun put(bytes: ByteArray) {
                    for (b in bytes) {
                        if (chunkLen == chunk.size) flushChunk()
                        chunk[chunkLen++] = b
                    }
                }
                put(before)
                var count = 0
                var lineHasBytes = false
                var needFirstByte = true
                val buffer = ByteArray(64 * 1024)
                BufferedInputStream(FileInputStream(journal), 64 * 1024).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        var i = 0
                        while (i < read) {
                            val b = buffer[i++]
                            if (b.toInt() == 10) {
                                if (lineHasBytes) {
                                    count++
                                    lineHasBytes = false
                                    needFirstByte = true
                                }
                                continue
                            }
                            if (b.toInt() == 13 && (i == read || buffer[i].toInt() == 10)) continue
                            if (needFirstByte) {
                                if (count > 0) {
                                    if (chunkLen == chunk.size) flushChunk()
                                    chunk[chunkLen++] = 44
                                }
                                put(separator)
                                needFirstByte = false
                            }
                            if (chunkLen == chunk.size) flushChunk()
                            chunk[chunkLen++] = b
                            lineHasBytes = true
                        }
                    }
                }
                if (lineHasBytes) count++
                if (count != file.profile.ops.size) {
                    out.close()
                    tmp.delete()
                    return false
                }
                put(after)
                flushChunk()
                out.flush()
                raw.fd.sync()
            } finally {
                raw.close()
            }
            true
        } catch (e: IOException) {
            tmp.delete()
            false
        }
    }

    /** Запасной путь: тот же снимок, но кодировщик сам пишет поток в буфер файла. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun writeSnapshotStreaming(tmp: File, snapshot: ProfileFile): String? {
        return try {
            val raw = FileOutputStream(tmp)
            try {
                val out = BufferedOutputStream(raw, 64 * 1024)
                ProfileCodec.json.encodeToStream(ProfileFile.serializer(), snapshot, out)
                out.flush()
                raw.fd.sync()
            } finally {
                raw.close()
            }
            null
        } catch (e: IOException) {
            tmp.delete()
            "не удалось записать ${tmp.name.removeSuffix(TMP_SUFFIX)}: ${e.message ?: "ошибка ввода вывода"}"
        }
    }

    /** Имена копий: дневные и месячные. Чужие файлы в папке копий не наши и в список не попадают. */
    private fun backupNames(): List<String> = backupsDir.list()
        ?.filter { BackupPolicy.isDaily(it) || BackupPolicy.isMonthly(it) || isReplacementCopy(it) }
        .orEmpty()

    /** Копия заменённого профиля: `replaced-<имя>.json`. Чужие файлы папки копий не трогаем. */
    private fun isReplacementCopy(name: String): Boolean =
        name.startsWith("replaced-") && name.endsWith(".json")

    /** День сохранения из строки времени: «гггг-мм-ддTчч:мм:сс» или просто «гггг-мм-дд». */
    private fun dayOf(stamp: String): String? {
        if (stamp.length < 10) return null
        val day = stamp.substring(0, 10)
        return try {
            Date.parse(day)
            day
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Часы читаются только здесь: в общем коде времени нет, «сегодня» приходит снаружи. */
    private fun now(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).format(JDate())

    companion object {
        const val MAIN_NAME = "profile.json"

        /** Папка других профилей рядом с основным (`B-231`). */
        const val PROFILES_DIR = "profiles"
        const val BAK_NAME = "profile.json.bak"
        const val TMP_NAME = "profile.json.tmp"

        /** Хвост временного файла копии: пишем рядом и заменяем одним переименованием (`B-489`). */
        const val TMP_SUFFIX = ".tmp"

        /** Временный файл копии `.bak`: не может совпадать с основным, он уже несёт новый профиль. */
        const val BAK_TMP_NAME = "profile.json.bak.tmp"

        /** Журнал записей: одна запись в строке. Имя входит в формат файла профиля. */
        const val OPS_NAME = "ops.jsonl"

        /** Привязка журнала к профилю: номер профиля, которому журнал принадлежит (`D4`). */
        const val OPS_OWNER_NAME = "ops.jsonl.owner"

        const val BACKUPS_DIR = "backups"
    }
}
