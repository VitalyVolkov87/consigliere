package com.wolfpaw.consigliere.core.store

/**
 * Минимальный JSON без зависимостей: значения, разбор и запись.
 * Числа хранятся как Long; денежные суммы и так целые (копейки), дробей в формате нет.
 */
sealed interface JsonValue

data class JsonString(val value: String) : JsonValue
data class JsonNumber(val value: Long) : JsonValue
data class JsonBool(val value: Boolean) : JsonValue
data object JsonNull : JsonValue
data class JsonArray(val items: List<JsonValue>) : JsonValue
data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue {
    operator fun get(key: String): JsonValue? = fields[key]
    fun string(key: String): String = (fields[key] as? JsonString)?.value ?: error("Нет строки «$key»")
    fun stringOrNull(key: String): String? = (fields[key] as? JsonString)?.value
    fun long(key: String): Long = (fields[key] as? JsonNumber)?.value ?: error("Нет числа «$key»")
    fun longOrNull(key: String): Long? = (fields[key] as? JsonNumber)?.value
    fun int(key: String): Int = long(key).toInt()
    fun bool(key: String, default: Boolean): Boolean = (fields[key] as? JsonBool)?.value ?: default
    fun boolOrNull(key: String): Boolean? = (fields[key] as? JsonBool)?.value
    fun array(key: String): List<JsonValue> = (fields[key] as? JsonArray)?.items ?: emptyList()
    fun obj(key: String): JsonObject = fields[key] as? JsonObject ?: error("Нет объекта «$key»")
    fun objOrNull(key: String): JsonObject? = fields[key] as? JsonObject
}

class JsonException(message: String) : IllegalArgumentException(message)

object Json {
    fun parse(text: String): JsonValue = Parser(text).run { val v = value(); skipWs(); if (i != s.length) fail("лишние символы"); v }

    fun write(v: JsonValue, pretty: Boolean = false): String = StringBuilder().also { write(v, it, pretty, 0) }.toString()

    private fun write(v: JsonValue, out: StringBuilder, pretty: Boolean, depth: Int) {
        fun nl(d: Int) { if (pretty) { out.append('\n'); repeat(d) { out.append("  ") } } }
        when (v) {
            is JsonString -> quote(v.value, out)
            is JsonNumber -> out.append(v.value)
            is JsonBool -> out.append(v.value)
            JsonNull -> out.append("null")
            is JsonArray -> {
                out.append('[')
                v.items.forEachIndexed { k, item -> if (k > 0) out.append(','); nl(depth + 1); write(item, out, pretty, depth + 1) }
                if (v.items.isNotEmpty()) nl(depth)
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                v.fields.entries.forEachIndexed { k, (key, item) ->
                    if (k > 0) out.append(',')
                    nl(depth + 1); quote(key, out); out.append(if (pretty) ": " else ":"); write(item, out, pretty, depth + 1)
                }
                if (v.fields.isNotEmpty()) nl(depth)
                out.append('}')
            }
        }
    }

    private fun quote(s: String, out: StringBuilder) {
        out.append('"')
        for (c in s) when (c) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            else -> if (c < ' ') out.append("\\u").append(c.code.toString(16).padStart(4, '0')) else out.append(c)
        }
        out.append('"')
    }

    private class Parser(val s: String) {
        var i = 0
        fun fail(msg: String): Nothing = throw JsonException("JSON, позиция $i: $msg")
        fun skipWs() { while (i < s.length && s[i] in " \t\r\n") i++ }

        fun value(): JsonValue {
            skipWs()
            if (i >= s.length) fail("конец текста")
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JsonString(str())
                't' -> lit("true", JsonBool(true))
                'f' -> lit("false", JsonBool(false))
                'n' -> lit("null", JsonNull)
                else -> num()
            }
        }

        fun lit(word: String, v: JsonValue): JsonValue {
            if (!s.startsWith(word, i)) fail("ожидалось $word")
            i += word.length
            return v
        }

        fun num(): JsonValue {
            val start = i
            if (i < s.length && s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            if (i < s.length && s[i] in ".eE") fail("дробные числа не поддерживаются")
            val t = s.substring(start, i)
            return JsonNumber(t.toLongOrNull() ?: fail("не число: $t"))
        }

        fun str(): String {
            i++ // открывающая кавычка
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) fail("незакрытая строка")
                val c = s[i++]
                when (c) {
                    '"' -> return b.toString()
                    '\\' -> {
                        if (i >= s.length) fail("обрыв экранирования")
                        when (val e = s[i++]) {
                            '"' -> b.append('"'); '\\' -> b.append('\\'); '/' -> b.append('/')
                            'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                            'b' -> b.append('\b'); 'f' -> b.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) fail("обрыв \\u")
                                b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4
                            }
                            else -> fail("неизвестное экранирование \\$e")
                        }
                    }
                    else -> b.append(c)
                }
            }
        }

        fun arr(): JsonValue {
            i++
            val items = mutableListOf<JsonValue>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return JsonArray(items) }
            while (true) {
                items += value()
                skipWs()
                when (s.getOrNull(i++)) { ',' -> continue; ']' -> return JsonArray(items); else -> fail("ожидалось , или ]") }
            }
        }

        fun obj(): JsonValue {
            i++
            val fields = LinkedHashMap<String, JsonValue>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return JsonObject(fields) }
            while (true) {
                skipWs()
                if (s.getOrNull(i) != '"') fail("ожидался ключ")
                val key = str()
                if (key in fields) fail("повтор ключа $key")
                skipWs()
                if (s.getOrNull(i++) != ':') fail("ожидалось :")
                fields[key] = value()
                skipWs()
                when (s.getOrNull(i++)) { ',' -> continue; '}' -> return JsonObject(fields); else -> fail("ожидалось , или }") }
            }
        }
    }
}

/** Сборка объекта: obj("a" to 1, "b" to "x"). null-поля пропускаются. */
fun obj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(LinkedHashMap<String, JsonValue>().apply {
    for ((k, v) in pairs) if (v != null) put(k, toJson(v))
})

fun toJson(v: Any?): JsonValue = when (v) {
    null -> JsonNull
    is JsonValue -> v
    is String -> JsonString(v)
    is Int -> JsonNumber(v.toLong())
    is Long -> JsonNumber(v)
    is Boolean -> JsonBool(v)
    is List<*> -> JsonArray(v.map { toJson(it) })
    is Set<*> -> JsonArray(v.map { toJson(it) })
    else -> error("Не JSON: $v")
}
