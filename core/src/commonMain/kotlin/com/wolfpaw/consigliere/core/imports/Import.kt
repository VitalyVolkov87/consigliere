package com.wolfpaw.consigliere.core.imports

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.ImportOrigin
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OpSource
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.categoryIdFor

/** Что делать со строкой выписки: записать, пропустить как повтор или спросить человека. */
enum class ImportStatus {
    /** Строки с таким происхождением ещё не было: она попадёт в дневник. */
    NEW,

    /** Тот же файл уже импортирован: строку не пишем второй раз. */
    REPEAT,

    /** Совпадение по дате, сумме и описанию без bankId: это может быть та же покупка из другой выписки. */
    DISPUTED,

    /** Строка не разобралась: причина и номер строки видны в предпросмотре. */
    ERROR,
}

/**
 * Строка предпросмотра. [line] это номер первой физической строки в исходном тексте.
 * [kept] значит «спорную строку человек решил оставить»: она попадёт в запись.
 */
data class ImportLine(
    val line: Int,
    val status: ImportStatus,
    val row: StatementRow? = null,
    val reason: String = "",
    val kept: Boolean = false,
)

/**
 * Предпросмотр импорта: что прочитано, что новое, что повтор, что спорно и что с ошибкой.
 * Суммы доходов и расходов считаются по разобранным строкам файла, а не по числу новых:
 * человек видит, что пришло в выписке, даже если всё это уже записано.
 */
data class ImportPreview(
    /** Выбранный источник записей: счёт или банк. */
    val source: String,
    /** Идентичность набора строк: имя файла или отпечаток вставки. */
    val batch: String,
    /** Подпись набора для человека: имя файла или «вставка». */
    val batchLabel: String,
    val separator: Char,
    val separatorAmbiguous: Boolean,
    val rejectedFileType: String?,
    val lines: List<ImportLine>,
    /** Номера строк, которые записываются переводом между своими счетами (волна 331, `B-574`). */
    val transfers: Set<Int> = emptySet(),
) {
    val rows: List<StatementRow> get() = lines.mapNotNull { it.row }
    val newCount: Int get() = lines.count { it.status == ImportStatus.NEW }
    val repeatCount: Int get() = lines.count { it.status == ImportStatus.REPEAT }
    val disputedCount: Int get() = lines.count { it.status == ImportStatus.DISPUTED }
    val errorCount: Int get() = lines.count { it.status == ImportStatus.ERROR }

    /** Строки, которые будут записаны: новые и спорные, которые человек оставил. */
    val rowsToWrite: List<StatementRow>
        get() = lines
            .filter { it.status == ImportStatus.NEW || (it.status == ImportStatus.DISPUTED && it.kept) }
            .mapNotNull { it.row }

    val writeCount: Int get() = rowsToWrite.size

    /** Доходы файла: переводы между своими счетами доходом не считаются. */
    val income: Kop get() = Kop(rows.sumOf { if (it.amount.v > 0 && it.line !in transfers) it.amount.v else 0L })

    /** Расходы файла со знаком минус: ноль значит «расходов нет». */
    val spend: Kop get() = Kop(rows.sumOf { if (it.amount.v < 0) it.amount.v else 0L })
}

/** Что стало после команды импорта. [written] ноль значит «профиль не менялся». */
data class ImportOutcome(
    val profile: Profile,
    val written: Int,
)

/**
 * Собрать предпросмотр на текущем профиле. Ничего не пишется: [keepDisputed] только помечает,
 * какие спорные строки человек уже решил оставить.
 *
 * Ключ повтора:
 * - у строки с bankId ключ это (выбранный источник, bankId), поэтому тот же платёж из другого файла
 *   того же счёта не задваивается;
 * - без bankId сравниваются нормализованные дата, валюта, точная сумма и описание, категория не входит;
 * - та же строка того же набора строк это повтор, а совпадение из другого набора или с ручной записью
 *   это спорная строка: две настоящие покупки по 180 рублей неотличимы от одной записи в двух выписках.
 */
fun importPreview(
    text: String,
    profile: Profile,
    options: StatementOptions = StatementOptions(),
    keepDisputed: Set<Int> = emptySet(),
    transfers: Set<Int> = emptySet(),
): ImportPreview {
    val parsed = parseStatement(text, options)
    if (parsed.rejectedFileType != null) {
        return ImportPreview(
            source = options.source,
            batch = "",
            batchLabel = options.batch.ifBlank { "вставка" },
            separator = parsed.separator,
            separatorAmbiguous = false,
            rejectedFileType = parsed.rejectedFileType,
            lines = emptyList(),
        )
    }
    val currencies = profile.accounts.associate { it.id to it.currency }
    val lines = mutableListOf<ImportLine>()
    parsed.rows.forEach { row ->
        val status = statusOf(row, parsed.batch, options.source, profile.ops, currencies)
        lines += ImportLine(
            line = row.line,
            status = status,
            row = row,
            kept = status == ImportStatus.DISPUTED && row.line in keepDisputed,
        )
    }
    parsed.errors.forEach { error ->
        lines += ImportLine(line = error.line, status = ImportStatus.ERROR, reason = error.reason)
    }
    return ImportPreview(
        source = options.source,
        batch = parsed.batch,
        batchLabel = options.batch.ifBlank { "вставка" },
        separator = parsed.separator,
        separatorAmbiguous = parsed.separatorAmbiguous,
        rejectedFileType = null,
        lines = lines.sortedBy { it.line },
        transfers = transfers,
    )
}

/**
 * Похожа ли положительная строка выписки на перевод между своими счетами (волна 331, `B-574`).
 *
 * Слова владельца 17.12: «Если перевод со своего счета на свой счет - это перевод, а не доход,
 * очевидно же». Признак нужен только как подсказка в предпросмотре: человек видит строку «Перевод»
 * и счёт-источник, а записывается перевод только если он подтверждён. Импорт без подтверждения
 * по-прежнему пишет положительную строку доходом.
 */
fun rowIsOwnTransfer(row: StatementRow): Boolean {
    if (row.amount.v <= 0L) return false
    val text = row.note + " " + row.category
    return TRANSFER_WORDS.any { text.contains(it, ignoreCase = true) }
}

private val TRANSFER_WORDS = listOf(
    "перевод", "transfer", "сбп", "p2p", "между своими счетами", "между счетами", "внутрибанковский",
)

/**
 * Команда импорта: заново собирает предпросмотр на переданном профиле и только потом пишет.
 * Проверка повтора живёт здесь, а не в экране: между показом предпросмотра и нажатием кнопки
 * профиль мог измениться, и проверять надо на актуальной ревизии.
 */
fun importStatement(
    profile: Profile,
    text: String,
    options: StatementOptions,
    account: AccountId,
    recordedAt: Date,
    keepDisputed: Set<Int> = emptySet(),
    transfers: Map<Int, AccountId> = emptyMap(),
): ImportOutcome {
    val preview = importPreview(text, profile, options, keepDisputed)
    val rows = preview.rowsToWrite
    if (rows.isEmpty()) return ImportOutcome(profile, 0)
    val used = profile.ops.map { it.id.v }.toMutableSet()
    var counter = profile.ops.size
    val added = rows.map { row ->
        var id: String
        do {
            counter += 1
            id = "op-$counter"
        } while (id in used)
        used += id
        val from = if (row.amount.v > 0L) {
            transfers[row.line]?.takeIf { it != account && profile.accounts.any { a -> a.id == it } }
        } else {
            null
        }
        if (from != null) {
            // Перевод между своими счетами: деньги ушли с исходного счёта и пришли на этот.
            // Доходом такая строка не становится, общая сумма денег не меняется (`B-574`).
            Op(
                id = OpId(id),
                date = row.date,
                amount = Kop(-row.amount.v),
                account = from,
                to = account,
                kind = OpKind.TRANSFER,
                recordedAt = recordedAt,
                source = OpSource.IMPORT,
                note = row.note,
                origin = ImportOrigin(
                    source = options.source,
                    batch = preview.batch,
                    bankId = row.bankId,
                    key = row.key,
                    match = row.match,
                ),
            )
        } else {
            Op(
                id = OpId(id),
                date = row.date,
                amount = row.amount,
                account = account,
                kind = if (row.amount.v < 0) OpKind.SPEND else OpKind.INCOME,
                recordedAt = recordedAt,
                source = OpSource.IMPORT,
                category = row.category,
                categoryId = categoryIdFor(profile, row.category),
                note = row.note,
                origin = ImportOrigin(
                    source = options.source,
                    batch = preview.batch,
                    bankId = row.bankId,
                    key = row.key,
                    match = row.match,
                ),
            )
        }
    }
    return ImportOutcome(profile.copy(ops = profile.ops + added), added.size)
}

private fun statusOf(
    row: StatementRow,
    batch: String,
    source: String,
    ops: List<Op>,
    currencies: Map<AccountId, String>,
): ImportStatus {
    if (row.bankId.isNotBlank()) {
        val repeat = ops.any { it.origin?.source == source && it.origin?.bankId == row.bankId }
        return if (repeat) ImportStatus.REPEAT else ImportStatus.NEW
    }
    val sameKey = ops.filter { keyOf(it, currencies) == row.key }
    val sameMatch = sameKey.firstOrNull { it.origin?.source == source && it.origin?.match == row.match }
    if (sameMatch != null) {
        return if (sameMatch.origin?.batch == batch) ImportStatus.REPEAT else ImportStatus.DISPUTED
    }
    if (sameKey.any { it.origin?.source == source }) return ImportStatus.NEW
    if (sameKey.isNotEmpty()) return ImportStatus.DISPUTED
    return ImportStatus.NEW
}

/** Ключ записи: у импортированной он сохранён, у ручной считается по её полям. */
private fun keyOf(op: Op, currencies: Map<AccountId, String>): String {
    val stored = op.origin?.key.orEmpty()
    if (stored.isNotBlank()) return stored
    return importKey(op.date, currencies[op.account] ?: "RUB", op.amount, op.note)
}
