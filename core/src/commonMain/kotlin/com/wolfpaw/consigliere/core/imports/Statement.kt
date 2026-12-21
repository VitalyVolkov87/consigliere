package com.wolfpaw.consigliere.core.imports

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

/**
 * Разбор выписки банка: дата;сумма;описание;категория, необязательные именованные колонки currency и bankId.
 *
 * Разбор строгий, но без угадывания:
 * - пустая физическая строка пропускается, а строка с нулевой суммой, нечисловой суммой, третьей дробной
 *   цифрой, суммой вне диапазона [Kop] или с чужой валютой попадает в ошибки с номером строки;
 * - сумма принимает точку и запятую в копейках, обычный и типографский минус, скобки, пробелы в группах
 *   тысяч, необязательные `₽`, `RUB` и `руб.`;
 * - дата `ГГГГ-ММ-ДД` и `ДД.ММ.ГГГГ`, а в режиме совместимости ещё `ДД.ММ.ГГ`, где две цифры года
 *   означают 2000-2099; несуществующая дата это ошибка;
 * - кавычки защищают разделитель и перевод строки: файл не режется по строкам до разбора кавычек,
 *   а удвоенная кавычка внутри поля даёт одну;
 * - пробелы по краям описания и категории это часть значения: поле пишется как есть, а не чистится
 *   вместе с датой и суммой (`B-746`);
 * - разделитель `;` по умолчанию, табуляция и запятая распознаются по совместимой шапке или по числу
 *   разобранных строк; неоднозначный выбор виден предпросмотру ([StatementParse.separatorAmbiguous]);
 * - годовой отчёт отвергается как тип файла, а не разбирается в мусорные ошибки.
 *
 * Разбор ничего не пишет: это чистая функция, решение принимает экран импорта.
 */
data class StatementOptions(
    /** Разделитель, выбранный человеком. null значит «решить по шапке и числу полей». */
    val separator: Char? = null,
    /** Принимать `ДД.ММ.ГГ` как годы 2000-2099: так присылают выписки некоторые банки. */
    val shortYear: Boolean = false,
    /** Выбранный источник записей (счёт или банк). Попадает в происхождение записи. */
    val source: String = "выписка",
    /** Идентичность набора строк: имя файла или отпечаток вставки. Пусто значит «посчитать по строкам». */
    val batch: String = "",
)

/**
 * Разобранная строка выписки. [line] это номер первой физической строки, с которой началось поле:
 * у описания с переводом строки номер остаётся первым, а не последним.
 * [key] и [match] это нормализованный ключ совпадения и номер совпадения внутри ключа с единицы.
 */
data class StatementRow(
    val date: Date,
    /** Сумма со знаком: расход отрицательный, доход положительный. Ноль не принимается. */
    val amount: Kop,
    val note: String,
    val category: String,
    val line: Int,
    val key: String,
    val match: Int,
    val currency: String = "RUB",
    val bankId: String = "",
)

/** Строка, которую разобрать не удалось: номер исходной строки и причина. */
data class StatementError(val line: Int, val reason: String) {
    override fun toString(): String = "Строка $line: $reason"
}

/** Что получилось из текста выписки. */
data class StatementParse(
    val rows: List<StatementRow>,
    val errors: List<StatementError>,
    val separator: Char = ';',
    /** Разделитель выбран неоднозначно: предпросмотр обязан дать выбор. */
    val separatorAmbiguous: Boolean = false,
    /** Тип файла, который импорт не берёт: сейчас это годовой отчёт. */
    val rejectedFileType: String? = null,
    /** Идентичность набора строк. При пустой настройке считается по ключам и номерам совпадений. */
    val batch: String = "",
)

/** Прочитанный файл выписки или причина, по которой его нельзя читать. */
sealed interface StatementFile {
    data class Text(val text: String) : StatementFile
    data class WrongEncoding(val message: String) : StatementFile
}

/**
 * Прочитать файл выписки. Не UTF-8 это ошибка кодировки с предложением пересохранить,
 * а не мусор в описаниях: иначе человек увидит испорченные строки и не поймёт причину.
 */
fun readStatementFile(bytes: ByteArray): StatementFile = try {
    StatementFile.Text(bytes.decodeToString(throwOnInvalidSequence = true))
} catch (e: Exception) {
    StatementFile.WrongEncoding("Файл не в UTF-8: пересохраните его в UTF-8 и попробуйте снова")
}

/** Разобрать текст выписки. Шапка, пустые строки и повторы разделителя ошибкой не считаются. */
fun parseStatement(text: String, options: StatementOptions = StatementOptions()): StatementParse {
    val clean = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val records = splitRecords(clean).filter { it.text.isNotBlank() }
    rejectionOf(records.firstOrNull()?.text)?.let { reason ->
        return StatementParse(
            rows = emptyList(),
            errors = emptyList(),
            separator = options.separator ?: ';',
            rejectedFileType = reason,
        )
    }
    val choice = chooseSeparator(records, options.separator)
    val drafts = mutableListOf<RowDraft>()
    val errors = mutableListOf<StatementError>()
    var columns: Map<String, Int> = emptyMap()
    var dataStarted = false

    records.forEach { record ->
        // Дату, сумму, валюту и bankId чистят их читатели, а описание и категорию не трогаем (`B-746`).
        val parts = splitLine(record.text, choice.separator)
        if (!dataStarted && isHeaderRecord(parts)) {
            if (columns.isEmpty()) columns = headerColumns(parts)
            return@forEach
        }
        dataStarted = true
        if (parts.size < 2) {
            errors += StatementError(record.line, "нужны дата и сумма")
            return@forEach
        }
        when (val date = readDate(parts[0], options.shortYear)) {
            is DateRead.Bad -> {
                errors += StatementError(record.line, date.reason)
                return@forEach
            }
            is DateRead.Ok -> {
                val currency = readCurrency(columns["currency"]?.let { parts.getOrNull(it).orEmpty() }.orEmpty())
                if (currency is CurrencyRead.Bad) {
                    errors += StatementError(record.line, currency.reason)
                    return@forEach
                }
                when (val amount = readAmount(parts[1])) {
                    is AmountRead.Bad -> errors += StatementError(record.line, amount.reason)
                    is AmountRead.Ok -> {
                        val note = unprotectText(parts.getOrNull(2).orEmpty())
                        val category = unprotectText(parts.getOrNull(3).orEmpty())
                        val bankId = columns["bankid"]?.let { parts.getOrNull(it).orEmpty().trim() }.orEmpty()
                        drafts += RowDraft(
                            date = date.date,
                            amount = amount.amount,
                            note = note,
                            category = category,
                            currency = (currency as CurrencyRead.Ok).code,
                            bankId = bankId,
                            line = record.line,
                        )
                    }
                }
            }
        }
    }

    val matches = mutableMapOf<String, Int>()
    val rows = drafts.map { draft ->
        val key = importKey(draft.date, draft.currency, draft.amount, draft.note)
        val match = (matches[key] ?: 0) + 1
        matches[key] = match
        StatementRow(
            date = draft.date,
            amount = draft.amount,
            note = draft.note,
            category = draft.category,
            line = draft.line,
            key = key,
            match = match,
            currency = draft.currency,
            bankId = draft.bankId,
        )
    }
    return StatementParse(
        rows = rows,
        errors = errors,
        separator = choice.separator,
        separatorAmbiguous = choice.ambiguous,
        batch = options.batch.ifBlank { statementBatch(rows) },
    )
}

/**
 * Нормализованный ключ совпадения: дата, валюта, точная сумма в копейках и описание.
 * Категория в ключ не входит: один и тот же платёж банк и человек называют по-разному.
 */
fun importKey(date: Date, currency: String, amount: Kop, note: String): String =
    date.toString() + "|" + currency.uppercase() + "|" + amount.v + "|" + normalizeNote(note)

/** Отпечаток набора строк: полный повтор файла отличается от пересечения двух разных выписок. */
fun statementBatch(rows: List<StatementRow>): String {
    if (rows.isEmpty()) return "пусто"
    val text = rows.joinToString("\n") { it.key + "#" + it.match + "#" + it.bankId }
    var h = 0x811C9DC5L
    for (c in text) {
        h = ((h xor c.code.toLong()) * 16777619L) and 0xFFFFFFFFL
    }
    return h.toString(16).padStart(8, '0')
}

private fun normalizeNote(note: String): String = note.trim().replace(WHITESPACE, " ").lowercase()

private val WHITESPACE = Regex("\\s+")

private data class RowDraft(
    val date: Date,
    val amount: Kop,
    val note: String,
    val category: String,
    val currency: String,
    val bankId: String,
    val line: Int,
)

/** Логическая строка файла: начинается с физической строки [line] и может занимать несколько строк. */
private data class Record(val line: Int, val text: String)

/**
 * Порезать текст на логические строки, не разрывая поле в кавычках. Перевод строки внутри кавычек
 * остаётся в значении, а не рвёт запись: иначе многострочное описание терялось бы, а его хвост
 * становился бы отдельной ошибкой.
 */
private fun splitRecords(text: String): List<Record> {
    val out = mutableListOf<Record>()
    val current = StringBuilder()
    var line = 1
    var start = 1
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '"' -> {
                current.append(c)
                if (quoted && i + 1 < text.length && text[i + 1] == '"') {
                    current.append('"')
                    i++
                } else {
                    quoted = !quoted
                }
            }
            c == '\n' && quoted -> {
                current.append('\n')
                line += 1
            }
            c == '\n' -> {
                out += Record(start, current.toString())
                current.clear()
                line += 1
                start = line
            }
            else -> current.append(c)
        }
        i++
    }
    out += Record(start, current.toString())
    return out
}

/** Разбить строку по разделителю, не трогая то, что стоит в кавычках. Кавычки снимаются. */
internal fun splitLine(line: String, separator: Char): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var quoted = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '"' -> {
                if (quoted && i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i++
                } else {
                    quoted = !quoted
                }
            }
            c == separator && !quoted -> {
                parts += current.toString()
                current.clear()
            }
            else -> current.append(c)
        }
        i++
    }
    parts += current.toString()
    return parts
}

private data class SeparatorChoice(val separator: Char, val ambiguous: Boolean)

/** Порядок важен: при равном счёте точка с запятой это базовый разделитель. */
private val SEPARATORS = listOf(';', '\t', ',')

/**
 * Разделитель один на файл. Сначала решает совместимая шапка: считаем, сколько известных названий колонок
 * даёт каждый разделитель. Без шапки считаем, сколько строк разбираются как «дата и сумма».
 * Равный счёт двух разделителей это неоднозначность, и её видит предпросмотр.
 */
private fun chooseSeparator(records: List<Record>, forced: Char?): SeparatorChoice {
    if (forced != null) return SeparatorChoice(forced, false)
    val header = records.firstOrNull()?.text
    if (header != null) {
        val byHeader = SEPARATORS.map { s ->
            s to splitLine(header, s).mapNotNull { headerWord(it) }.distinct().size
        }
        val best = byHeader.maxOf { it.second }
        if (best >= 2) {
            val winners = byHeader.filter { it.second == best }
            return SeparatorChoice(winners.first().first, winners.size > 1)
        }
    }
    val byRows = SEPARATORS.map { s ->
        s to records.take(20).count { record ->
            val fields = splitLine(record.text, s)
            fields.size >= 2 &&
                readDate(fields[0], shortYear = true) is DateRead.Ok &&
                readAmount(fields[1]) is AmountRead.Ok
        }
    }
    val best = byRows.maxOf { it.second }
    if (best <= 0) return SeparatorChoice(';', false)
    val winners = byRows.filter { it.second == best }
    val chosen = winners.first().first
    // Запятая в копейках тоже делит строку на правдоподобные поля: без шапки человек должен
    // подтвердить разделитель, даже когда базовый вариант разобрался лучше.
    val rivalWithFields = SEPARATORS.any { s ->
        s != chosen && records.take(20).any { splitLine(it.text, s).size >= 2 }
    }
    return SeparatorChoice(chosen, winners.size > 1 || rivalWithFields)
}

private fun isHeaderRecord(fields: List<String>): Boolean {
    if (fields.size < 2) return false
    if (readDate(fields[0], shortYear = true) is DateRead.Ok) return false
    return fields.mapNotNull { headerWord(it) }.distinct().size >= 2
}

private fun headerColumns(fields: List<String>): Map<String, Int> {
    val out = mutableMapOf<String, Int>()
    fields.forEachIndexed { index, cell ->
        val word = headerWord(cell) ?: return@forEachIndexed
        out.getOrPut(word) { index }
    }
    return out
}

/** Название колонки в шапке. Незнакомое слово не угадывается: такая колонка просто не читается. */
private fun headerWord(cell: String): String? {
    val word = cell.trim().lowercase().replace("ё", "е").replace(" ", "").replace("_", "")
    return when (word) {
        "дата", "date" -> "date"
        "сумма", "amount" -> "amount"
        "описание", "назначение", "description", "note" -> "note"
        "категория", "category" -> "category"
        "валюта", "currency" -> "currency"
        "bankid", "идоперации", "номероперации" -> "bankid"
        else -> null
    }
}

/**
 * Годовой отчёт это другой тип файла, а не выписка: его шапка начинается словами «Отчёт за»
 * или состоит из месяцев, доходов и обязательств. Разбирать его в ошибки строк нельзя.
 */
private fun rejectionOf(firstLine: String?): String? {
    val line = firstLine?.trim()?.lowercase() ?: return null
    if (line.startsWith("отчёт за") || line.startsWith("отчет за")) {
        return "Это годовой отчёт, а не выписка операций. Импорт принимает строки дата;сумма;описание;категория."
    }
    if ("месяц" in line && "доход" in line && "остаток" in line) {
        return "Это годовой отчёт, а не выписка операций. Импорт принимает строки дата;сумма;описание;категория."
    }
    return null
}

internal sealed interface DateRead {
    data class Ok(val date: Date) : DateRead
    data class Bad(val reason: String) : DateRead
}

/**
 * Дата выписки: `2026-11-15` или `15.11.2026`. В режиме совместимости `15.11.26` это 2026 год,
 * то есть годы 2000-2099. Несуществующая дата и год вне диапазона это ошибка, а не догадка.
 */
internal fun readDate(text: String, shortYear: Boolean): DateRead {
    val t = text.trim().trim('"')
    if (t.isEmpty()) return DateRead.Bad("дата не указана")
    val iso = t.split('-')
    if (iso.size == 3 && iso[0].length == 4) {
        val y = iso[0].toIntOrNull()
        val m = iso[1].toIntOrNull()
        val d = iso[2].toIntOrNull()
        return dateOrProblem(y, m, d, t)
    }
    val dots = t.split('.')
    if (dots.size == 3) {
        val d = dots[0].toIntOrNull()
        val m = dots[1].toIntOrNull()
        val yearPart = dots[2]
        val y = when {
            yearPart.length == 4 -> yearPart.toIntOrNull()
            yearPart.length == 2 && shortYear -> yearPart.toIntOrNull()?.let { 2000 + it }
            yearPart.length == 2 -> return DateRead.Bad("год из двух цифр «$yearPart»: включите режим совместимости")
            else -> null
        }
        return dateOrProblem(y, m, d, t)
    }
    return DateRead.Bad("не понял дату «$t»")
}

/** Короткая форма для проверок и тестов: null значит «дата не годится». */
internal fun parseDate(text: String, shortYear: Boolean = false): Date? =
    (readDate(text, shortYear) as? DateRead.Ok)?.date

private fun dateOrProblem(y: Int?, m: Int?, d: Int?, text: String): DateRead {
    if (y == null || m == null || d == null) return DateRead.Bad("не понял дату «$text»")
    if (y !in 1900..2200) return DateRead.Bad("год $y вне допустимого диапазона")
    if (m !in 1..12) return DateRead.Bad("месяц $m вне диапазона")
    if (d !in 1..Date.daysIn(y, m)) return DateRead.Bad("такой даты нет: $text")
    return DateRead.Ok(Date(y, m, d))
}

internal sealed interface CurrencyRead {
    data class Ok(val code: String) : CurrencyRead
    data class Bad(val reason: String) : CurrencyRead
}

/** Валюта строки: пусто и рублёвые записи это RUB, всё остальное ошибка: приложение считает в рублях. */
private fun readCurrency(cell: String): CurrencyRead {
    val text = cell.trim()
    if (text.isEmpty()) return CurrencyRead.Ok("RUB")
    val upper = text.uppercase().replace(" ", "").replace(".", "")
    if (upper == "RUB" || upper == "RUR" || upper == "РУБ" || upper == "₽" || upper == "643") {
        return CurrencyRead.Ok("RUB")
    }
    return CurrencyRead.Bad("чужая валюта " + (foreignCurrency(upper) ?: text.trim()))
}

internal sealed interface AmountRead {
    data class Ok(val amount: Kop) : AmountRead
    data class Bad(val reason: String) : AmountRead
}

/**
 * Сумма: запятая или точка в копейках, обычный и типографский минус, скобки, пробелы в группах тысяч,
 * необязательные `₽`, `RUB`, `RUR` и `руб.`. Ноль, три дробные цифры, чужая валюта и выход за диапазон
 * [Kop] это ошибка: выписка должна сходиться до копейки, а не округляться молча.
 */
internal fun readAmount(text: String): AmountRead {
    val raw = text.trim().trim('"')
    if (raw.isEmpty()) return AmountRead.Bad("сумма не указана")
    val upper = raw.uppercase()
    foreignCurrency(upper)?.let { code -> return AmountRead.Bad("чужая валюта $code") }
    var t = upper
        .replace("RUB", "").replace("RUR", "")
        .replace("РУБ.", "").replace("РУБ", "")
        .replace("₽", "")
        .replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace("\u2009", "")
    if (t.isEmpty()) return AmountRead.Bad("сумма не указана")

    val parentheses = t.startsWith("(") && t.endsWith(")")
    if (parentheses) t = t.substring(1, t.length - 1)
    var negative = parentheses
    if (t.startsWith('-') || t.startsWith('\u2212')) {
        negative = true
        t = t.substring(1)
    } else if (t.startsWith('+')) {
        t = t.substring(1)
    }
    if (t.isEmpty()) return AmountRead.Bad("сумма не указана")

    t = t.replace(',', '.')
    if (t.count { it == '.' } > 1) return AmountRead.Bad("не понял сумму «$raw»")
    val whole = t.substringBefore('.')
    val fraction = t.substringAfter('.', "")
    if (fraction.length > 2) return AmountRead.Bad("три знака после запятой")
    if (whole.any { !it.isDigit() } || fraction.any { !it.isDigit() }) {
        return AmountRead.Bad("не понял сумму «$raw»")
    }
    val rubles = (if (whole.isEmpty()) "0" else whole).toLongOrNull()
        ?: return AmountRead.Bad("сумма вне диапазона копеек")
    if (rubles > Long.MAX_VALUE / 100) return AmountRead.Bad("сумма вне диапазона копеек")
    val cents = fraction.padEnd(2, '0').toLong()
    val base = rubles * 100
    if (base > Long.MAX_VALUE - cents) return AmountRead.Bad("сумма вне диапазона копеек")
    val kop = base + cents
    if (kop == 0L) return AmountRead.Bad("нулевая сумма")
    return AmountRead.Ok(Kop(if (negative) -kop else kop))
}

/** Коды и знаки чужих валют. Рубль сюда не входит: он единственная валюта, которую считает приложение. */
private val FOREIGN_CODES = listOf(
    "USD", "EUR", "GBP", "CNY", "JPY", "CHF", "KZT", "BYN", "UAH", "TRY",
    "GEL", "AMD", "AZN", "UZS", "KGS", "TJS", "MDL", "RSD", "BGN", "PLN",
    "CZK", "HUF", "RON", "INR", "AED", "THB", "VND", "KRW", "SGD", "HKD",
    "CAD", "AUD", "NZD", "SEK", "NOK", "DKK", "ILS", "BRL", "ZAR", "MXN",
)

private fun foreignCurrency(upper: String): String? {
    if ('$' in upper) return "USD"
    if ('€' in upper) return "EUR"
    if ('£' in upper) return "GBP"
    if ('¥' in upper) return "JPY"
    if ('₸' in upper) return "KZT"
    if ('₴' in upper) return "UAH"
    if ('₾' in upper) return "GEL"
    return FOREIGN_CODES.firstOrNull { it in upper }
}

/**
 * Снять один защитный апостроф, который ставит наша выгрузка операций. Он нужен перед начальным
 * апострофом или формульным префиксом, чтобы табличный редактор не исполнил текст как формулу.
 * Чужой апостроф перед обычной буквой не трогаем: это часть описания.
 */
internal fun unprotectText(value: String): String {
    if (value.length < 2 || value[0] != '\'') return value
    val next = value[1]
    val guarded = next == '\'' || next == '=' || next == '+' || next == '-' || next == '@' ||
        next == '\t' || next == '\r'
    return if (guarded) value.substring(1) else value
}
