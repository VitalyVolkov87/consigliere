package com.wolfpaw.consigliere3.core.imports

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.model.categoryNameFor

/**
 * Выгрузка операций в тот же формат, который понимает импорт: дата;сумма;описание;категория.
 *
 * Выгружаются только траты и доходы в рублях: у перевода два счёта, у сверки нет суммы покупки,
 * а у снятия наличных есть комиссия, и в четырёх колонках это не выразить без потери смысла.
 * Выгрузка и импорт обратимы: те же даты, суммы, описания и категории возвращаются без изменений.
 *
 * Текстовая ячейка защищена от исполнения как формула: перед начальным апострофом или формульным
 * префиксом ставится защитный апостроф. При чтении своего формата [unprotectText] снимает ровно один
 * такой символ, поэтому описание `=1+1` возвращается как `=1+1`, а не как результат формулы.
 * Числовые суммы остаются числами: минус у расхода это знак числа, а не формула.
 */
object OpsCsv {
    const val HEADER = "дата;сумма;описание;категория"

    /** Записи, которые формат понимает без потерь: траты и доходы в рублях, по дате и номеру. */
    fun rows(profile: Profile): List<Op> = profile.ops
        .filter {
            (it.kind == OpKind.SPEND || it.kind == OpKind.INCOME) &&
                it.amount.v != 0L && isRuble(profile, it)
        }
        .sortedWith(compareBy({ it.date }, { it.id.v }))

    fun count(profile: Profile): Int = rows(profile).size

    /** Текст файла без BOM: BOM добавляется в [bytes], чтобы не удвоить его при записи. */
    fun text(profile: Profile): String {
        val out = StringBuilder(HEADER).append('\n')
        rows(profile).forEach { op ->
            out.append(op.date.toString()).append(';')
                .append(money(op.amount)).append(';')
                .append(textCell(op.note)).append(';')
                .append(textCell(categoryNameFor(profile, op))).append('\n')
        }
        return out.toString()
    }

    /** Файл выгрузки: UTF-8 с BOM, чтобы русская таблица открыла его без настроек. */
    fun bytes(profile: Profile): ByteArray =
        byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text(profile).encodeToByteArray()

    /** Копейки с двумя знаками и знаком минуса у расхода: `-1234,50`, `800,00`. */
    fun money(k: Kop): String {
        val negative = k.v < 0
        val abs = if (negative) -k.v else k.v
        return (if (negative) "-" else "") + (abs / 100) + "," + (abs % 100).toString().padStart(2, '0')
    }

    private fun isRuble(profile: Profile, op: Op): Boolean {
        if (op.ratePpm != 0L) return false
        val account = profile.accounts.firstOrNull { it.id == op.account } ?: return true
        return account.currency == "RUB"
    }

    private fun textCell(value: String): String = quoteCsv(protectText(value))

    private fun protectText(value: String): String {
        if (value.isEmpty()) return value
        val first = value[0]
        val formula = first == '\'' || first == '=' || first == '+' || first == '-' || first == '@' ||
            first == '\t' || first == '\r'
        return if (formula) "'" + value else value
    }

    private fun quoteCsv(value: String): String {
        val needsQuotes = value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
