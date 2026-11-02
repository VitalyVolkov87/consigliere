package ru.vitaly.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Операция, распознанная в уведомлении банка; ждёт подтверждения пользователем. */
@Serializable
data class BankTx(
    val id: String,
    /** yyyy-MM-dd */
    val date: String,
    val amount: Long,
    val merchant: String,
    val text: String,
    val pkg: String,
    val app: String = "",
)

/** Очередь операций из уведомлений. Отдельный файл — пишет сервис-слушатель, читает интерфейс. */
object BankQueue {
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow<List<BankTx>>(emptyList())
    val items: StateFlow<List<BankTx>> = _items
    private var loaded = false
    private fun file(ctx: Context) = File(ctx.filesDir, "bank_queue.json")

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        _items.value = runCatching { json.decodeFromString<List<BankTx>>(file(ctx).readText()) }.getOrDefault(emptyList())
    }

    @Synchronized private fun save(ctx: Context, l: List<BankTx>) {
        _items.value = l
        runCatching { file(ctx).writeText(json.encodeToString(l)) }
    }

    fun add(ctx: Context, t: BankTx) {
        load(ctx)
        val l = _items.value
        // одно и то же уведомление банк может обновлять несколько раз
        if (l.any { it.text == t.text && it.date == t.date }) return
        save(ctx, (l + t).takeLast(100))
    }

    fun remove(ctx: Context, id: String) { load(ctx); save(ctx, _items.value.filter { it.id != id }) }
}

/** Разбор текста уведомления о трате. */
object BankParser {
    val banks = mapOf(
        "ru.sberbankmobile" to "Сбер", "ru.vtb24.mobilebanking.android" to "ВТБ", "com.idamob.tinkoff.android" to "Т-Банк",
        "ru.alfabank.mobile.android" to "Альфа", "ru.raiffeisennews" to "Райффайзен", "ru.rosbank.android" to "Росбанк",
        "ru.gazprombank.android.mobilebank.app" to "Газпромбанк", "ru.psbank.mobile" to "ПСБ", "ru.mts.money" to "МТС Банк",
        "com.yandex.bank" to "Яндекс Банк", "ru.ozon.app.android" to "Ozon", "ru.pochtabank.pochtaapp" to "Почта Банк",
        "ru.sovcombank.halvacard" to "Совкомбанк", "ru.uralsib.mb" to "Уралсиб", "ru.open.mobile" to "Открытие",
        "ru.bank_hlynov.xbank" to "Хлынов", "ru.akbars.mobile" to "Ак Барс", "ru.rshb.dbo" to "РСХБ",
    )
    /** SMS-приложения: смс от банков (900, VTB и т.п.) */
    val sms = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging", "com.miui.sms")

    private val spend = Regex("(покупк|оплат|списан|платеж|платёж|снятие|выдача|перевод|оплачен|потрачен|debit|purchase)", RegexOption.IGNORE_CASE)
    private val income = Regex("(зачислен|пополнен|поступлен|перевод от|возврат|кэшб|cashback|зарплат|получен|отмена|отклонен|отказ|недостаточно|код|парол)", RegexOption.IGNORE_CASE)
    private val money = Regex("(\\d{1,3}(?:[   ]\\d{3})+|\\d+)(?:[.,](\\d{1,2}))?\\s?(₽|р\\.?|руб\\.?|RUB|RUR)(?![а-яА-Яa-zA-Z])", RegexOption.IGNORE_CASE)
    private val balanceWord = Regex("(баланс|доступно|остаток|ост\\.|лимит)\\s*:?\\s*$", RegexOption.IGNORE_CASE)

    fun relevant(pkg: String) = pkg in banks || pkg in sms

    /** сумма и продавец; null — не трата */
    fun parse(text: String): Pair<Long, String>? {
        val t = text.replace('\n', ' ')
        if (!spend.containsMatchIn(t) || income.containsMatchIn(t)) return null
        val m = money.findAll(t).firstOrNull { mm -> !balanceWord.containsMatchIn(t.substring(0, mm.range.first).takeLast(20)) } ?: return null
        val rub = m.groupValues[1].replace(Regex("\\D"), "").toLongOrNull() ?: return null
        val kop = m.groupValues[2].padEnd(2, '0').toIntOrNull() ?: 0
        val amount = rub + if (kop >= 50) 1 else 0
        if (amount <= 0) return null
        // продавец: текст после суммы до «Баланс/Доступно» или точки; иначе перед суммой
        var after = t.substring(m.range.last + 1).trim().trimStart('.', ',', ' ')
        after = after.split(Regex("(баланс|доступно|остаток|ост\\.|\\. )", RegexOption.IGNORE_CASE))[0].trim().trimEnd('.', ',')
        val merchant = after.take(40).ifBlank { "" }
        return amount to merchant
    }
}
