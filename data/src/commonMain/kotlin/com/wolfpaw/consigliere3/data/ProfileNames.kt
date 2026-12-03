package com.wolfpaw.consigliere3.data

/**
 * Имя основного профиля. Остальные профили это рабочие базы со своими сценариями и проверками
 * (решение владельца 03.12, пункт 2Б, строка `B-271`).
 *
 * Гипотезы лежат в подпапке `hypotheses/<имя>`: у каждой базы свой набор. Основной профиль
 * читает прежние файлы `scenarios.json` и `whatif.json`, поэтому обновление не теряет сценарии.
 */
const val MAIN_PROFILE = "Основной"

/** Папка гипотез профиля: имя не выходит за пределы папки данных. */
fun hypothesesFolder(name: String): String =
    "hypotheses/" + name.replace('/', '_').replace('\\', '_').trim().ifEmpty { MAIN_PROFILE }
