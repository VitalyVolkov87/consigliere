package ru.vitaly.budget.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** Курсы ЦБ РФ (зеркало cbr-xml-daily.ru). Возвращает рублей за 1 единицу валюты. */
object Rates {
    const val URL_CBR = "https://www.cbr-xml-daily.ru/daily_json.js"

    fun fetch(): Pair<String, Map<String, Double>>? = try {
        val c = URL(URL_CBR).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        val text = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val root = Json.parseToJsonElement(text).jsonObject
        val date = root["Date"]?.jsonPrimitive?.content?.take(10) ?: ""
        val v = root["Valute"]!!.jsonObject
        val out = HashMap<String, Double>()
        for ((code, el) in v) {
            val o = el.jsonObject
            val nominal = o["Nominal"]?.jsonPrimitive?.int ?: 1
            val value = o["Value"]?.jsonPrimitive?.double ?: continue
            out[code] = value / nominal
        }
        out["RUB"] = 1.0
        date to out
    } catch (e: Exception) { null }

    val names = linkedMapOf("USD" to "Доллар США", "EUR" to "Евро", "CNY" to "Юань", "KZT" to "Тенге", "BYN" to "Белорусский рубль",
        "TRY" to "Турецкая лира", "AED" to "Дирхам ОАЭ", "GEL" to "Лари", "AMD" to "Драм", "UZS" to "Сум", "KGS" to "Сом", "THB" to "Бат", "GBP" to "Фунт")
    val popular = listOf("RUB", "USD", "EUR", "CNY", "KZT", "TRY", "AED", "BYN")
    fun sign(cur: String) = when (cur) { "RUB" -> "₽"; "USD" -> "$"; "EUR" -> "€"; "CNY" -> "¥"; "KZT" -> "₸"; "TRY" -> "₺"; "BYN" -> "Br"; "GBP" -> "£"; "GEL" -> "₾"; "AMD" -> "֏"; "THB" -> "฿"; else -> cur }
}
