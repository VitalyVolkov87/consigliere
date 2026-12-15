package com.wolfpaw.consigliere.data.draft

import kotlinx.serialization.Serializable
import com.wolfpaw.consigliere.core.model.Account
import kotlinx.serialization.json.Json

/**
 * Файл черновика мастера: версия схемы, место в мастере, время последней правки и сам черновик.
 *
 * Черновик лежит отдельным файлом рядом с профилем и никогда не попадает внутрь него: ошибка записи
 * черновика не должна портить финансовые данные (требование 61). Версия схемы своя: черновик живёт
 * быстрее профиля и его формат меняется вместе с мастером.
 */
@Serializable
data class WizardDraftFile(
    val schemaVersion: Int = WizardDraftCodec.SCHEMA,
    /**
     * Раздел мастера, в котором человек остановился. Имя раздела, а не его номер: перестановка разделов
     * не уводит человека в чужой.
     */
    val section: String = "",
    /** Шаг внутри раздела, с нуля. */
    val stepInSection: Int = 0,
    /**
     * Плоский номер шага. Так писали черновики до волны 5 (схема 1), где разделов ещё не было.
     * Новым черновиком поле не пишется: раздел и шаг внутри него заменяют его. Читается только ради
     * старых файлов, иначе человек потерял бы место в мастере.
     */
    val step: Int? = null,
    /** Время последней правки. Приходит снаружи строкой: общий код часов не читает. */
    val editedAt: String = "",
    val draft: WizardDraft = WizardDraft(),
) {
    /**
     * Место для мастера. Пустой раздел значит одно из двух: черновик прежней схемы (там известен только
     * плоский шаг) или итог, у которого раздела нет. Различает их поле [step]: первая схема его писала,
     * вторая нет, зато пишет [stepInSection].
     */
    fun place(): DraftPlace = when {
        section.isNotBlank() -> DraftPlace(section, stepInSection)
        step != null -> DraftPlace(section = "", step = step)
        else -> DraftPlace(section = "", step = stepInSection)
    }
}

/**
 * Место в мастере: раздел и шаг внутри него.
 *
 * Хранится парой, а не одним числом: если в разделе появится новый шаг, человек вернётся в свой раздел
 * на тот же шаг внутри него, а не на соседний по общему списку (решение владельца 28.11, `B-75`).
 * Пустой раздел значит «место неизвестно»: так выглядят черновики схемы 1, где писалась только пара.
 */
data class DraftPlace(val section: String = "", val step: Int = 0)

/** Черновик из более новой версии приложения: читать его вслепую нельзя, поля потеряются. */
class NewerDraftException(val found: Int, val known: Int) :
    Exception("Черновик схемы $found, приложение знает $known")

/** Номер схемы ниже первого: такого черновика мастер не писал (`B-489`). */
class DraftSchemaBelowException(val found: Int) :
    Exception("Черновик схемы $found: мастер пишет с первой схемы")

/**
 * Куда пишется черновик: свой профиль и учебный пример хранятся отдельно, чтобы учебные числа
 * не подменяли ввод человека (задача волны про два черновика).
 */
enum class DraftSlot(val fileName: String) {
    OWN("wizard-draft.json"),
    DEMO("wizard-draft-demo.json"),
    ;

    /** Имя файла копии: рядом с основным, с тем же суффиксом, что у профиля. */
    val bakFileName: String get() = fileName + ".bak"

    /** Временный файл: пишем в него, потом заменяем основной одним действием. */
    val tmpFileName: String get() = fileName + ".tmp"

    /** Прежний черновик, который не разобрался: сохраняется отдельно, чтобы ввод не исчезал молча. */
    val brokenFileName: String get() = fileName + ".broken"
}

/** Чем кончилось чтение черновика. Пустого черновика нет: [Empty] значит «мастер начинается сначала». */
sealed interface DraftLoad {
    data class Ok(val place: DraftPlace, val draft: WizardDraft) : DraftLoad
    object Empty : DraftLoad
    data class Failed(val reason: String) : DraftLoad
}

/**
 * Хранилище черновика. Ошибка записи это результат, а не исключение: мастер обязан её показать
 * и дать человеку продолжить ввод (строка «Не сохранено»).
 */
interface DraftStore {
    fun load(slot: DraftSlot = DraftSlot.OWN): DraftLoad

    /** Сохраняет черновик вместе с местом в мастере. Возвращает причину ошибки или null при успехе. */
    fun save(slot: DraftSlot = DraftSlot.OWN, place: DraftPlace, draft: WizardDraft, editedAt: String = ""): String?

    /** После «Открыть» черновик стирается целиком: следующий проход начинается с первого шага. */
    fun clear(slot: DraftSlot = DraftSlot.OWN): String?
}

/** Разметка черновика: те же правила, что у профиля. Незнакомое поле это ошибка чтения, а не тишина. */
object WizardDraftCodec {
    /**
     * Версия формата черновика. Растёт при изменении модели, которое старый APK прочитает неверно.
     * Вторая версия: место в мастере это раздел и шаг внутри него, а не номер шага в общем списке.
     * Третья версия: у черновика есть тема оформления из вопроса мастера (`B-142`); черновик второй
     * версии читается тёмной темой, потому что поле с умолчанием.
     * Четвёртая версия: у подработки есть диапазон, оценка и своя сумма (`B-99`). Черновик третьей
     * версии читается одной суммой: прежний мастер верхней границы не знал и план не менялся.
     * Пятая версия: у счёта есть ставка процентов на остаток (`B-92`). Черновик четвёртой версии
     * читается нулевой ставкой, то есть прежним поведением: проценты не начислялись и раньше.
     * Шестая версия: у работы есть дата начала оклада и вид премии (месячная, квартальная, годовая).
     * Черновик пятой версии читается с датой точки отсчёта и месячной премией: прежнее поведение.
     * Седьмая версия: у кредита есть режим (по платежу или по сроку), вид платежа и дата выдачи.
     * Черновик шестой версии читается режимом «по платежу» и аннуитетом: прежнее поведение.
     * Восьмая версия: личный календарь мастера (отпуск, больничный, за свой счёт, работа
     * в выходной). Черновик седьмой версии читается без отметок: прежнее поведение (`B-318`).
     * Девятая версия: сверхурочные часы и правки производственного календаря (`B-320`).
     * Черновик восьмой версии читается без них: прежнее поведение.
     * Десятая версия: остатки на 1-е число прошедших месяцев при точке отсчёта в прошлом (`B-507`).
     * Черновик девятой версии читается без них: прежнее поведение.
     * Одиннадцатая версия: у работы есть режим оплаты и поля фриланса (`B-512`). Черновик десятой
     * версии читается окладом, то есть прежним поведением: у фриланса поля со значениями по умолчанию.
     * Двенадцатая версия: общей суммы «Деньги на начало» больше нет, деньги на начало это сумма
     * остатков на счетах (слова владельца 13.12, `B-524`). Общая сумма черновика одиннадцатой версии
     * ложится остатком на «Наличные»: ни одна сумма не теряется.
     * Тринадцатая версия: у работы есть тип из перечня владельца (десять типов вместо двух режимов
     * оплаты, слова владельца 12.12, `B-523`). Черновик двенадцатой версии читается: `SALARY`
     * становится трудовым договором, `FREELANCE` сделью, ни один ввод не теряется.
     * Четырнадцатая версия: у карточки источника есть счёт для дохода и пенсии, а место в мастере
     * может быть внутри ветки работы (волна 252, `B-516`). Черновик тринадцатой версии читается
     * списком источников без ветки, счёт не выбран: доход идёт на «Наличные», как раньше.
     */
    const val SCHEMA = 14

    /** Первая схема черновика: ниже неё номеров нет, файл с нулём это порча (`B-489`). */
    const val SCHEMA_MIN = 1

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
    }

    fun encode(file: WizardDraftFile): String = json.encodeToString(WizardDraftFile.serializer(), file)

    fun decode(text: String): WizardDraftFile {
        val version = headSchemaVersion(text)
        if (version != null && version < SCHEMA_MIN) throw DraftSchemaBelowException(version)
        if (version != null && version > SCHEMA) throw NewerDraftException(version, SCHEMA)
        // До тринадцатой схемы тип работы хранился двумя значениями поля `pay`. Незнакомое поле
        // уронило бы разбор, поэтому черновик переименовывает его до чтения модели.
        val moved = if (version != null && version < 13) text.renamedPayKind() else text
        val file = json.decodeFromString(WizardDraftFile.serializer(), moved)
        return if (file.schemaVersion < 12) file.totalMoneyOnCash() else file
    }
}

/** Сколько символов в начале черновика хватает на поле версии: дальше идёт сам черновик. */
private const val SCHEMA_HEAD_CHARS = 512

private val schemaVersionInHead = Regex(""""schemaVersion"\s*:\s*(\d{1,6})""")

/** Версия схемы из начала файла: дешёвое чтение без разбора. */
private fun headSchemaVersion(text: String): Int? {
    val head = if (text.length > SCHEMA_HEAD_CHARS) text.substring(0, SCHEMA_HEAD_CHARS) else text
    return schemaVersionInHead.find(head)?.groupValues?.get(1)?.toIntOrNull()
}

private val oldPayField = Regex(""""pay"(\s*):(\s*)"(SALARY|FREELANCE)"""")

/**
 * Поле `pay` старого черновика становится полем `kind` нового.
 *
 * Оклад остаётся трудовым договором, фриланс и сдельная становятся сделью: в профиле они и раньше
 * были одним доходом самозанятости, а подпись менялась только на экране. Остальной ввод не трогается.
 */
private fun String.renamedPayKind(): String = replace(oldPayField) { m ->
    val kind = if (m.groupValues[3] == "FREELANCE") "PIECEWORK" else "EMPLOYMENT"
    "\"kind\"" + m.groupValues[1] + ":" + m.groupValues[2] + "\"" + kind + "\""
}

/**
 * Перенос общей суммы черновика схемы 11 и старше на счёт «Наличные» (слова владельца 13.12, `B-524`).
 *
 * Прежний мастер спрашивал одну сумму на все счета, а остатки по счетам мог не спрашивать вовсе.
 * Такой черновик без переноса открылся бы с нулём на счетах: человек увидел бы «Свои деньги 0 ₽»
 * и «Отложить в минусе», хотя деньги он ввёл (снимок `w246-04`). Если остатки по свободным счетам
 * уже введены, общая сумма была их зеркалом (`B-397`) и второй раз не прибавляется.
 */
private fun WizardDraftFile.totalMoneyOnCash(): WizardDraftFile {
    val total = draft.money
    val balancesEntered = draft.accounts.any { !it.savings && hasMoney(it.balance) }
    val moved = if (hasMoney(total) && !balancesEntered) {
        val cash = draft.accounts.indexOfFirst { it.kind == Account.Kind.CASH }
        val accounts = if (cash >= 0) {
            draft.accounts.mapIndexed { i, a -> if (i == cash) a.copy(balance = total) else a }
        } else {
            draft.accounts + DraftAccount(name = "Наличные", kind = Account.Kind.CASH, balance = total)
        }
        draft.copy(accounts = accounts)
    } else {
        draft
    }
    return copy(schemaVersion = WizardDraftCodec.SCHEMA, draft = moved.copy(money = ""))
}

/** Есть ли в поле суммы деньги: ноль и пустое поле денег не дают, разбор до копейки здесь не нужен. */
private fun hasMoney(text: String): Boolean = text.any { it in '1'..'9' }

/** Хранилище в памяти: для тестов и для экранов, пока файл не подключён. */
class MemoryDraftStore : DraftStore {
    private val slots = mutableMapOf<DraftSlot, WizardDraftFile>()

    override fun load(slot: DraftSlot): DraftLoad {
        val file = slots[slot] ?: return DraftLoad.Empty
        return DraftLoad.Ok(file.place(), file.draft)
    }

    override fun save(slot: DraftSlot, place: DraftPlace, draft: WizardDraft, editedAt: String): String? {
        slots[slot] = WizardDraftFile(
            section = place.section,
            stepInSection = place.step,
            editedAt = editedAt,
            draft = draft,
        )
        return null
    }

    override fun clear(slot: DraftSlot): String? {
        slots.remove(slot)
        return null
    }
}
