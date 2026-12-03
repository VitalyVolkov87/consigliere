package com.wolfpaw.consigliere3.data

/**
 * Правила автокопий: раз в день, по одной на месяц, старые удаляются.
 *
 * Дневная копия называется «2026-11-21.json», месячная «2026-11.json» и повторяет последнее сохранение
 * своего месяца. Хранятся [DAILY_KEPT] последних дневных и [MONTHLY_KEPT] последних месячных: месяц
 * переживает две недели дневных, поэтому редкая поломка файла не уносит данные за весь месяц.
 *
 * Здесь только имена и отбор, что оставить. Файлы трогает платформенный слой: это общее правило,
 * его проверяет тест без диска.
 */
object BackupPolicy {
    /** Сколько последних дневных копий хранить. */
    const val DAILY_KEPT = 14

    /** Сколько последних месячных копий хранить. */
    const val MONTHLY_KEPT = 12

    private val dailyRe = Regex("""\d{4}-\d{2}-\d{2}\.json""")
    private val monthlyRe = Regex("""\d{4}-\d{2}\.json""")

    /** Имя дневной копии по дню сохранения «2026-11-21». */
    fun dailyName(day: String): String = "$day.json"

    /** Имя месячной копии по дню сохранения: «2026-11-21» даёт «2026-11.json». */
    fun monthlyName(day: String): String = "${day.take(7)}.json"

    fun isDaily(name: String): Boolean = dailyRe.matches(name)

    fun isMonthly(name: String): Boolean = monthlyRe.matches(name)

    /** Дневные имена по возрастанию даты: имена одной длины, поэтому порядок строк и есть порядок дат. */
    fun daily(all: List<String>): List<String> = all.filter(::isDaily).sorted()

    /** Месячные имена по возрастанию месяца. */
    fun monthly(all: List<String>): List<String> = all.filter(::isMonthly).sorted()

    /**
     * Копии свежими вперёд: так их читает человек, выбирая, что вернуть (`B-89`).
     *
     * Копия месяца «2026-11» считается первым числом месяца: она пишется при первом сохранении
     * месяца и потому старше любой дневной копии того же месяца. По алфавиту было наоборот:
     * точка в «2026-11.json» больше дефиса в «2026-11-28.json», и список показывал сверху
     * самую старую копию месяца.
     */
    fun freshFirst(all: List<String>): List<String> = all.sortedByDescending(::dateKey)

    /** Ключ даты копии: «2026-11-28.json» как есть, «2026-11.json» первым числом месяца. */
    private fun dateKey(name: String): String =
        if (isMonthly(name)) name.removeSuffix(".json") + "-01" else name

    /** Что удалить: всё, что не вошло в 14 последних дневных и 12 последних месячных. Чужие файлы не трогаем. */
    fun extra(all: List<String>): List<String> {
        val keep = HashSet<String>()
        keep += daily(all).takeLast(DAILY_KEPT)
        keep += monthly(all).takeLast(MONTHLY_KEPT)
        return all.filter { (isDaily(it) || isMonthly(it)) && it !in keep }
    }
}
