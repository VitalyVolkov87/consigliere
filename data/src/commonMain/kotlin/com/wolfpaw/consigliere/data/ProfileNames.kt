package com.wolfpaw.consigliere.data

/**
 * Имя основного профиля. Остальные профили это рабочие базы со своими сценариями и проверками
 * (решение владельца 03.12, пункт 2Б, строка `B-271`).
 *
 * Гипотезы лежат в подпапке `hypotheses/<имя>`: у каждой базы свой набор. Основной профиль
 * читает прежние файлы `scenarios.json` и `whatif.json`, поэтому обновление не теряет сценарии.
 */
const val MAIN_PROFILE = "Основной"

/** Имя, под которым откладывается файл более новой схемы после подтверждения (`B-470`). */
const val NEWER_FILE_NAME = "profile.json.newer"

/**
 * Свободное имя профиля: основное, а если оно занято, то с номером.
 * «Основной», «Основной 2», «Основной 3» ... Правило одно на копию профиля и на профиль с нуля
 * (слова владельца 12.12: «Свободное имя само», `B-518`).
 */
fun spareProfileName(taken: Set<String>, base: String = MAIN_PROFILE): String {
    if (base !in taken) return base
    var n = 2
    while ((base + " " + n) in taken) n++
    return base + " " + n
}

/** Папка гипотез профиля: имя не выходит за пределы папки данных. */
fun hypothesesFolder(name: String): String =
    "hypotheses/" + name.replace('/', '_').replace('\\', '_').trim().ifEmpty { MAIN_PROFILE }
