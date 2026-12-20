package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.cleanClosedParts
import com.wolfpaw.consigliere.core.model.legacyActiveGoalOrder
import com.wolfpaw.consigliere.core.model.salaryFromHire
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
     * Свободное имя профиля рядом с основным: «Основной», «Основной 2», «Основной 3» ...
     * [taken] это имена, занятые не файлами папки: имя открытого профиля (`B-518`).
     */
    fun freeProfileName(taken: Set<String> = emptySet()): String = spareProfileName(taken)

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
     * Смена вступает в силу только после успешной записи (`B-469`): при отказе прежние остаются.
     */
    fun adopt(profileId: String, profileName: String) = Unit

    /**
     * Отложить файл основной базы более новой схемы рядом под именем `profile.json.newer`
     * после подтверждения человека: только тогда запись копии или новый профиль снова возможны (`B-470`).
     */
    fun setAsideNewer(): String? = null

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
    /** Почему файл профиля не читается; null значит профиль в порядке и его можно открыть. */
    val problem: String? = null,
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
     * Схема 57 добавила виды дохода: сдельная, ИП, авторские (`B-523`). Файлы схемы 56 читаются
     * без потерь: новых значений в них нет, деньги не меняются. Номер поднят потому, что значение
     * перечисления пишется именем: файл с ИП старый APK иначе разобрал бы с ошибкой.
     * Схема 58 добавила правило льготы карты «месяц покупки первый» (`B-495`). Файлы схемы 57
     * читаются: у их карт правило прежнее, «дата плюс месяцы», деньги не меняются. Номер поднят
     * по той же причине: новое значение перечисления пишется именем.
     * Схема 59 сменила смысл `goalOrder`: это список активных целей в ленте, а не только порядок.
     * Файлы схем 51-58 читаются: при чтении в `goalOrder` остаются только настроенные цели
     * (решение владельца 16.12, ответы 1А и 2А). Номер поднят, потому что старый APK прочитал бы
     * новый файл по-старому и показал бы в ленте цели, которых там нет.
     * Схема 60 добавила дату открытия счёта (`Account.openedOn`), необязательную настройку
     * «Дата начала расчёта» (`Profile.calcFrom`) и вычисляемую точку начала расчёта (волна 327,
     * `B-579`). Файлы схем 51-59 читаются: дата открытия старых счетов, прежняя точка отсчёта,
     * оклад работы начинается с даты приёма, точка начала, самая ранняя дата сущностей; если она
     * раньше прежней, деньги на новую дату равны нулю (ответ владельца 17.12, `B-578`).
     * Схема 61 добавила порядок отображения списков в «Данных» (`Profile.displayOrder`, `B-585`).
     * Схема 62 добавила историю минимального остатка на жизнь (`Profile.minFreeTerms`, `B-614`).
     * Файлы схем 51-61 читаются без миграции: пустой порядок и пустая история значат «не задано»,
     * и числа не меняются.
     * Схема 63 убрала авто-точку начала (`Profile.calcFrom`): точка начала одна (`Profile.startDate`),
     * у существующих профилей она остаётся прежней (решение владельца 17.12, `B-593`). Файлы схем
     * 51-62 читаются: поле `calcFrom` отбрасывается, дата начала и деньги не меняются; у файлов
     * схем до 60 без даты открытия старый счёт получает её, а оклад работы с даты приёма остаётся.
     * Схема 64 добавила журнал изменений главного числа (`Profile.mainChanges`, `B-609`).
     * Файлы схем 51-63 читаются без миграции: пустой журнал значит «записей ещё нет».
     * Схема 65 добавила выбор «выравнивать деньги по месяцам или нет» (`Profile.alignMoney`, `B-677`).
     * Файлы схем 51-64 читаются без миграции: у них выбор не сделан (`null`), и расчёт остаётся прежним.
     * Схема 66 добавила факты расчётных листков (`Profile.payslipFacts`, `B-680`): строки документа,
     * НДФЛ и выплаты месяца. Файлы схем 51-65 читаются без миграции: список пуст, листки считаются
     * прежней формулой.
     */
    const val SCHEMA = 66

    /** Прошлая схема читается без потерь: новые поля имеют значения по умолчанию. */
    const val SCHEMA_BEFORE = 65

    /**
     * Самая старая схема, которую эта версия читает. Схемы 51-58 отличаются от текущей только
     * добавленными полями со значениями по умолчанию, удалённых или переименованных полей после
     * 51 нет, поэтому такой файл разбирается без миграций и числа не меняются.
     *
     * Граница держится в одном месте, а не двумя номерами: волна 226 подняла схему до 55,
     * и файл владельца со схемой 52 перестал открываться. Такого больше не будет.
     * Верхняя граница это [SCHEMA]; при её подъёме окно расширяется само, а этот текст
     * надо поправить руками (`B-489`): тестом он не держится.
     */
    const val SCHEMA_MIN = 51

    internal val json = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
    }
    fun encode(file: ProfileFile): String =
        json.encodeToString(ProfileFile.serializer(), cleanedForWrite(file))

    /**
     * Файл, приведённый к записи: старые снимки частей прошлых месяцев не пишутся, в прошлом месяце
     * периодов нет (решение владельца 17.12, `B-616`). Текущие и будущие снимки остаются как есть.
     * Отдельный шаг нужен читателю записи: сравнить прочитанное с тем, что реально записано,
     * а не с неочищенным профилем (`D2`).
     */
    fun cleanedForWrite(file: ProfileFile): ProfileFile {
        val today = file.savedAt.take(10).let { runCatching { Date.parse(it) }.getOrNull() }
        return if (today == null) file else file.copy(profile = file.profile.cleanClosedParts(today))
    }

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
        val clean = withoutCalcFrom(text)
        val file = json.decodeFromString(ProfileFile.serializer(), clean)
        if (version == null) return file
        var profile = file.profile
        // Схема 59: в goalOrder остаются только активные (настроенные) цели, прежний порядок
        // фильтруется по правилу миграции из модели профиля.
        if (version < 59) profile = profile.copy(goalOrder = profile.legacyActiveGoalOrder())
        // Схема 60: у старых счетов дата открытия, а оклад работы действует с даты приёма.
        // Точка начала не пересчитывается: решение владельца 17.12 (`B-593`) оставило её как в файле.
        if (version < 60) {
            val accounts = profile.accounts.map { if (it.openedOn == null) it.copy(openedOn = profile.startDate) else it }
            profile = profile.copy(jobs = profile.jobs.map { it.salaryFromHire() }, accounts = accounts)
        }
        return if (profile === file.profile) file else file.copy(profile = profile)
    }

    /**
     * Разбор файла для переноса между устройствами. Выгрузка самодостаточна: записи лежат внутри
     * профиля. Файл со ссылкой на внешний журнал это не выгрузка, а копия рабочего файла: читать
     * его как выгрузку нельзя, иначе записи молча обнулятся (`D5`).
     */
    fun decodeForTransfer(text: String): Profile {
        val file = decode(text)
        if (file.opsJournal.isNotBlank()) throw JournalNotPortableException(file.opsJournal)
        return file.profile
    }

    /** Поле `calcFrom` старой схемы больше не живёт в модели: выкидываем его из текста до разбора. */
    private fun withoutCalcFrom(text: String): String {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return text
        val profile = root["profile"]?.jsonObject ?: return text
        if ("calcFrom" !in profile) return text
        val cleaned = JsonObject(root.toMutableMap().apply { put("profile", JsonObject(profile - "calcFrom")) })
        return cleaned.toString()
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
 * Журнал записей принадлежит другому профилю: сбой между записью журнала и подменой основного
 * файла оставил старый основной с чужими записями (`D4`). Читать такую смесь нельзя.
 */
class JournalOwnerException(val profileId: String, val ownerId: String) :
    Exception("журнал записей принадлежит профилю «$ownerId», основной файл это профиль «$profileId»")

/**
 * Файл для переноса ссылается на внешний журнал, а не несёт записи внутри: это не выгрузка,
 * а копия рабочего файла (`D5`).
 */
class JournalNotPortableException(val name: String) :
    Exception("файл ссылается на журнал записей $name, а не содержит записи. Выгрузите профиль из приложения.")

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
