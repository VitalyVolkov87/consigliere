package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Profile
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Файл профиля: конверт с версией схемы и сам профиль.
 *
 * Версия схемы нужна, чтобы старый APK не открыл новый файл и не потерял незнакомые поля молча.
 * [savedAt] приходит снаружи строкой: ни ядро, ни формат файла часов не читают.
 */
@Serializable
data class ProfileFile(
    val schemaVersion: Int = ProfileCodec.SCHEMA,
    val appVersion: String = "",
    val savedAt: String = "",
    /**
     * Постоянный номер профиля: переживает перезапуск, переименование и переключение.
     * Пустая строка значит файл схемы 50: номер рождается при первой записи.
     */
    val profileId: String = "",
    /**
     * Подпись профиля. Основной файл всегда называется `profile.json`, поэтому имя человека
     * хранится здесь, а не в имени файла. Пустая строка читается как «Основной».
     */
    val profileName: String = "",
    /**
     * Имя журнала записей рядом с профилем. Пусто значит «записи лежат внутри [profile]»: так выглядят
     * файлы прежних схем, дневные копии и выгрузка для переноса. Непустое имя это обещание, что рядом
     * лежит файл с записями: если его нет, чтение отказывает, а не показывает пустую историю.
     */
    val opsJournal: String = "",
    val profile: Profile,
)

/** Файл другой схемы: приложение читает только текущую, миграций нет. */
class SchemaMismatchException(val found: Int, val known: Int) :
    Exception(
        "Файл профиля схемы $found, приложение читает $known. " +
            (if (found > known) {
                "Более новый файл не открывается, чтобы не потерять незнакомые поля."
            } else {
                "Совместимости со старой схемой нет: начните профиль заново."
            }),
    )

/** Откуда взят профиль: из основного файла, из резервной копии или из восстановления. */
enum class ProfileSource { MAIN, BACKUP, MEMORY }

/** Чем кончилось чтение. Пустой профиль - это не ошибка, а первый запуск. */
sealed interface LoadResult {
    data class Ok(
        val profile: Profile,
        val source: ProfileSource,
        /**
         * Что человеку нужно сказать словами один раз: последняя запись журнала оборвалась при сбое.
         * null значит говорить нечего. Профиль при этом открыт и все остальные записи целы.
         */
        val notice: String? = null,
        /**
         * Имя файла, из которого профиль прочитан, когда это не основной файл (`B-158`, `B-199`).
         * Нужно, чтобы сказать человеку, от какого числа копия, и чтобы записи шли в неё, а не
         * в основной файл: подменять основной файл копией без согласия нельзя.
         */
        val backupName: String? = null,
        /** Постоянный номер профиля из файла; пустой у файлов схемы 50 до первой записи. */
        val profileId: String = "",
        /** Подпись профиля из файла; пустая у файлов схемы 50 до первой записи. */
        val profileName: String = "",
    ) : LoadResult
    object Empty : LoadResult
    /**
     * Отказ чтения.
     *
     * [empty] значит «файл есть, но данных в нём нет»: ноль байт или одни пробелы.
     * Это не порча и не первый запуск. Пустота называется человеку словами,
     * а не руганью разбора JSON (`B-89`).
     */
    data class Failed(val reason: String, val newerVersion: Int? = null, val empty: Boolean = false) : LoadResult
}

/**
 * Исход записи профиля: три состояния, а не одна строка. Предупреждение о дневной копии значит,
 * что профиль на диске, и отказом не является (`B-267`).
 */
sealed interface SaveOutcome {
    /** Записано, замечаний нет. */
    data object Saved : SaveOutcome

    /** Записано, но с замечанием: данные на диске, человек должен его увидеть. */
    data class SavedWithWarning(val message: String) : SaveOutcome

    /** Не записано: основной файл прежний, в памяти остаётся подтверждённый профиль. */
    data class Failed(val message: String) : SaveOutcome
}

/** Хранилище профиля. Ошибка записи - результат, а не исключение: интерфейс обязан её показать. */
interface ProfileStore {
    fun load(): LoadResult

    /** Сохраняет профиль. Возвращает описание ошибки или null при успехе. */
    fun save(profile: Profile, savedAt: String = ""): String?

    /**
     * Сохраняет профиль и различает три исхода. Хранилище без дневных копий предупреждений не даёт,
     * поэтому по умолчанию любое сообщение это отказ.
     */
    fun saveOutcome(profile: Profile, savedAt: String = ""): SaveOutcome =
        when (val problem = save(profile, savedAt)) {
            null -> SaveOutcome.Saved
            else -> SaveOutcome.Failed(problem)
        }

    /**
     * Писать в копию, из которой профиль прочитан, а не в основной файл (`B-158`).
     *
     * Так записи человека не теряются, а основной файл остаётся нетронутым до его решения.
     * Возвращает описание ошибки или null.
     */
    fun saveToBackup(name: String, profile: Profile, savedAt: String = ""): String? = save(profile, savedAt)

    /**
     * Сделать копию основным файлом: человек нажал «Сделать основным».
     * Возвращает описание ошибки или null.
     */
    fun promoteBackup(name: String, profile: Profile, savedAt: String = ""): String? = save(profile, savedAt)

    /**
     * То же, но с тремя исходами: замечание дневной копии не мешает копии стать основным файлом.
     */
    fun promoteBackupOutcome(name: String, profile: Profile, savedAt: String = ""): SaveOutcome =
        when (val problem = promoteBackup(name, profile, savedAt)) {
            null -> SaveOutcome.Saved
            else -> SaveOutcome.Failed(problem)
        }

    /** Резервные копии по убыванию даты: имя и время. */
    fun backups(): List<BackupInfo> = emptyList()

    fun restore(name: String): LoadResult = LoadResult.Failed("резервные копии не поддерживаются")

    /**
     * Прочитать копию, ничего не записывая: человек смотрит, что внутри, до восстановления.
     * По умолчанию хранилище этого не умеет; файловое умеет.
     */
    fun peek(name: String): LoadResult = LoadResult.Failed("резервные копии не поддерживаются")

    /**
     * Другие профили рядом с основным (решение владельца 01.12, `B-226`, `B-231`): имя и время.
     * По умолчанию их нет: в памяти хранилище держит один профиль.
     */
    fun profiles(): List<ProfileEntry> = emptyList()

    /**
     * Сохранить профиль отдельным файлом под именем [name].
     * [replace] значит «человек подтвердил замену уже существующего профиля»: без него
     * одноимённый файл не трогается и возвращается причина.
     */
    fun saveAs(name: String, profile: Profile, savedAt: String = "", replace: Boolean = false): String? =
        "другие профили не поддерживаются"

    /**
     * Присвоить номер и подпись открытому профилю: следующая запись ляжет в файл с ними.
     * Нужно при открытии другого профиля: его имя и номер едут вместе с его данными.
     */
    fun adopt(profileId: String, profileName: String) = Unit

    /** Номер открытого профиля после чтения или записи. Пустой значит ещё не рождён. */
    fun currentProfileId(): String = ""

    /** Прочитать профиль по имени, ничего не записывая. */
    fun peekProfile(name: String): LoadResult = LoadResult.Failed("другие профили не поддерживаются")

    /** Переименовать профиль. Основной файл не трогается: это отдельный файл в папке профилей. */
    fun renameProfile(from: String, to: String): String? = "другие профили не поддерживаются"

    /** Удалить профиль из папки профилей. Основной файл не трогается. */
    fun deleteProfile(name: String): String? = "другие профили не поддерживаются"
}

/** Резервная копия: имя файла и подпись для человека. */
data class BackupInfo(val name: String, val savedAt: String)

/** Профиль рядом с основным: постоянный номер, подпись, время записи и имя файла в папке профилей. */
data class ProfileEntry(
    val id: String,
    val name: String,
    val savedAt: String,
    val fileName: String,
)

/**
 * Разметка файла. Незнакомое поле - ошибка чтения, а не тишина: иначе опечатка в имени поля незаметно теряет данные.
 * Все поля пишутся, включая значения по умолчанию, поэтому roundtrip сохраняет профиль целиком.
 */
object ProfileCodec {
    /**
     * Версия формата. Файл другой версии не читается: миграций нет, приложение знает одну схему.
     * Номер остаётся 42, а не начинается с единицы: файл прежних версий с номером 1 иначе был бы
     * принят за свой и разобран неправильно. Схема 43 добавила у серии счёт-получатель
     * и режим суммы перевода (решение владельца 02.12, пункт 17). Схема 44 добавила поля
     * набора плана (`planFields`): какие столбцы и в каком порядке видит человек. Схема 45
     * добавила погашение карты по расписанию (`payCard`). Схема 46 добавила состояние блока
     * сумм на главном (`metricsOpen`): свернут он или развернут. Схема 47 добавила свой день
     * досрочки и свой минимум у кредита, а общий минимум убрала (ответ владельца 05.12).
     * Схема 48 добавила стратегию целей: порядок ступеней, очереди кредитов, месяц начала,
     * сумму на цели, сторону дележа, срок и свою сумму подушки, режим накоплений и схему
     * досрочки у кредита (дизайн v4, `B-358`). Схема 49 добавила банк и цвет метки счёта,
     * а также вид кредита: потребительский, ипотека, частный заём (`B-333`, `B-334`).
     * Схема 50 добавила прирост суммы на цели: нет, освободившиеся платежи, после закрытия
     * кредита (`B-335`).
     * Схема 51 добавила постоянный номер и подпись профиля: после перезапуска открыт тот же
     * профиль, а не безымянный «Основной». Файлы схемы 50 читаются: номер и подпись родятся
     * при первой записи, деньги и поля профиля не меняются.
     * Схема 52 добавила месяцы, где владелец сам урезал досрочку кнопкой «Взять из досрочки»
     * (`B-399`). Файлы схемы 51 читаются: список пуст, деньги не меняются.
     * Схема 53 добавила группе кредитов свои настройки: сумму в месяц и свою стратегию внутри
     * группы (`B-403`). Файлы схемы 52 читаются: сумма пуста, стратегия это порядок состава,
     * деньги не меняются.
     * Схема 54 добавила вложению счёт и сумму: вложение это часть денег счёта (`B-406`).
     * Файлы схемы 53 читаются: счёта нет, сумма пуста, деньги не меняются.
     * Схема 55 добавила позицию: количество, цену покупки, текущую цену и её дату (`B-417`).
     * Файлы схемы 54 читаются: позиции нет, стоимость берётся из суммы, деньги не меняются.
     * Схема 56 добавила факту день, когда деньги пришли на самом деле (`B-434`).
     * Файлы схемы 55 читаются: день пуст, факт относится к плановой дате, деньги не меняются.
     */
    const val SCHEMA = 56

    /** Прошлая схема читается без потерь: новые поля имеют значения по умолчанию. */
    const val SCHEMA_BEFORE = 55

    /**
     * Самая старая схема, которую эта версия читает. Схемы 51-54 отличаются от текущей только
     * добавленными полями со значениями по умолчанию, удалённых или переименованных полей после
     * 51 нет, поэтому такой файл разбирается без миграций и числа не меняются.
     *
     * Граница держится в одном месте, а не двумя номерами: волна 226 подняла схему до 55,
     * и файл владельца со схемой 52 перестал открываться. Такого больше не будет.
     */
    const val SCHEMA_MIN = 51

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
    }
    fun encode(file: ProfileFile): String = json.encodeToString(ProfileFile.serializer(), file)

    /**
     * Разбор текста. Сначала чинится разметка старых файлов: до шестой схемы старые значения вида счёта
     * (их в перечислении уже нет), до восьмой: уровень одной суммой вместо истории, до двенадцатой:
     * повтор одной записью вместо версий серии, до тридцать первой: вид главного экрана `BAND`
     * вместо карточки. Потом текст разбирается в модель и получает номер версии из файла.
     */
    fun decode(text: String): ProfileFile {
        val version = schemaVersionOf(text)
        if (version != null && version !in SCHEMA_MIN..SCHEMA) {
            throw SchemaMismatchException(version, SCHEMA)
        }
        return json.decodeFromString(ProfileFile.serializer(), text)
    }
}

/**
 * Что прочиталось из журнала: записи и признак, что последняя строка оборвалась при сбое записи.
 * Оборванный хвост в [ops] не входит: он не запись, а её половинка.
 */
class JournalReading(val ops: List<Op>, val brokenTail: Boolean)

/** Журнала записей нет на месте. Пустая история вместо пропавшей была бы молчаливой потерей. */
class JournalMissingException(val name: String) : Exception("журнал записей $name не найден")

/** Строка журнала не разбирается: номер строки называют и человеку, и разработчику. */
class JournalLineException(val name: String, val line: Int) :
    Exception("журнал записей $name не читается: строка $line")

/**
 * Журнал записей: одна запись в строке, без отступов и переводов строк внутри.
 *
 * Отдельный файл нужен ради одной вещи: запись траты дописывает строку, а профиль на пять мегабайт
 * не переписывается. Поэтому строка обязана быть неделимой: переводы строк внутри записи запрещены,
 * иначе разбор по строкам развалит файл. Экранирование это держит, а тест проверяет.
 */
object OpsJournal {
    private val json = Json {
        prettyPrint = false
        // Поля со значением по умолчанию не пишутся: журнал на тридцать тысяч записей от этого
        // вдвое короче, а читается быстрее. Разбор подставляет умолчания, запись не меняется.
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = false
    }

    /** Одна запись одной строкой, без перевода строки в конце: его ставит тот, кто пишет файл. */
    fun line(op: Op): String = json.encodeToString(Op.serializer(), op)

    /** Все записи журнала по порядку. Пустой текст это пустая история, а не ошибка. */
    fun read(text: String, name: String): JournalReading {
        if (text.isBlank()) return JournalReading(emptyList(), false)
        // Строки считаются по переводу строки. Последний кусок без перевода строки это либо целая
        // запись (сбой не дал записать только перевод строки), либо половинка записи.
        val complete = text.endsWith('\n')
        val lines = text.split('\n').let { if (complete) it.dropLast(1) else it }
        val out = ArrayList<Op>(lines.size)
        lines.forEachIndexed { index, raw ->
            if (raw.isBlank()) return@forEachIndexed
            val op = parse(raw)
            if (op == null) {
                // Неразобранная последняя строка без перевода строки: запись оборвал сбой, её не вернуть.
                // Всё, что было до неё, читается, а человеку говорится словами.
                if (index == lines.lastIndex && !complete) return JournalReading(out, true)
                // Дальше строка закончилась переводом строки: это порча файла, а не оборванная запись.
                // Молча терять середину истории нельзя, поэтому отказ с номером строки.
                throw JournalLineException(name, index + 1)
            }
            out += op
        }
        return JournalReading(out, false)
    }

    /** Разбор одной строки: null значит строка не запись. */
    private fun parse(raw: String): Op? = try {
        json.decodeFromString(Op.serializer(), raw)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}

/**
 * Слова для человека про запись, оборванную сбоем. Говорятся один раз: хвост убирается из файла
 * при чтении, поэтому на следующем открытии сказать уже нечего.
 */
fun journalTailNotice(kept: Int): String = if (kept == 0) {
    "Последняя запись оборвалась при сбое телефона, других записей не было."
} else {
    "Последняя запись оборвалась при сбое телефона, остальные целы. Прочитано записей: $kept."
}

/** Хранилище в памяти: для тестов и для экранов, пока файл не подключён. */
class MemoryProfileStore(private var profile: Profile? = null) : ProfileStore {
    override fun load(): LoadResult =
        profile?.let { LoadResult.Ok(it, ProfileSource.MEMORY) } ?: LoadResult.Empty

    override fun save(profile: Profile, savedAt: String): String? {
        this.profile = profile
        return null
    }
}

/**
 * Версия схемы до полного разбора файла, или null, если её в тексте нет.
 *
 * Нужна, чтобы файл другой версии получил понятный отказ, а не ошибку про незнакомое поле:
 * полный разбор падает раньше, чем доходит до номера версии. Поле версии идёт первым в разметке,
 * поэтому сначала смотрится начало текста: на файле в тысячи записей полный разбор ради одного
 * числа дороже всего остального чтения.
 */
fun schemaVersionOf(text: String): Int? = headSchemaVersion(text) ?: try {
    Json.parseToJsonElement(text).jsonObject["schemaVersion"]?.jsonPrimitive?.intOrNull
} catch (e: SerializationException) {
    null
} catch (e: IllegalArgumentException) {
    null
}

/** Сколько символов в начале файла хватает на поле версии: дальше идёт сам профиль. */
private const val SCHEMA_HEAD_CHARS = 512

private val schemaVersionInHead = Regex(""""schemaVersion"\s*:\s*(\d{1,6})""")

/** Версия из первых символов файла: дешёвое чтение без разбора. Понимает и сжатый файл, и файл с отступами. */
private fun headSchemaVersion(text: String): Int? {
    val head = if (text.length > SCHEMA_HEAD_CHARS) text.substring(0, SCHEMA_HEAD_CHARS) else text
    return schemaVersionInHead.find(head)?.groupValues?.get(1)?.toIntOrNull()
}
