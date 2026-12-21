package com.wolfpaw.consigliere.data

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
     * Копия месяца «2026-11» повторяет последнее сохранение своего месяца (`B-497`), поэтому внутри
     * месяца она свежее любой дневной и стоит выше них. По алфавиту было наоборот: точка в
     * «2026-11.json» больше дефиса в «2026-11-28.json», и список показывал сверху самую старую копию.
     *
     * Копии заменённого профиля `replaced-*` не имеют даты в имени (`B-729`). Они встают ниже
     * всех датированных копий, а не выше: иначе «самая свежая копия» оказывалась чужой и старой.
     */
    fun freshFirst(all: List<String>): List<String> {
        val (dated, other) = all.partition { isDaily(it) || isMonthly(it) }
        return dated.sortedByDescending(::dateKey) + other
    }

    /**
     * Ключ даты копии: «2026-11-28.json» как есть, «2026-11.json» тридцать вторым числом месяца.
     * Тридцать второго числа не бывает, поэтому копия месяца встаёт выше любого своего дня
     * и ниже первого дня следующего месяца.
     */
    private fun dateKey(name: String): String =
        if (isMonthly(name)) name.removeSuffix(".json") + "-32" else name

    /** Что удалить: всё, что не вошло в 14 последних дневных и 12 последних месячных. Чужие файлы не трогаем. */
    fun extra(all: List<String>): List<String> {
        val keep = HashSet<String>()
        keep += daily(all).takeLast(DAILY_KEPT)
        keep += monthly(all).takeLast(MONTHLY_KEPT)
        return all.filter { (isDaily(it) || isMonthly(it)) && it !in keep }
    }
}
