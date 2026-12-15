package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.SetAsideMonth
import com.wolfpaw.consigliere.core.engine.setAside
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Слова карточки «Доход, нужно, отложено» (`B-51`).
 *
 * Числа приходят из ядра ([SetAsideMonth]), здесь только слова: суммы с копейками, месяцы
 * в нужном падеже, причина отложенного. Держится отдельно от вида, чтобы строки проверялись
 * тестом: владелец читает их на экране и сверяет с книгой.
 */

/** Сумма со знаком: «+92 562,46 ₽», «−104 419,44 ₽», «0 ₽». Знак говорит, куда идут деньги. */
internal fun setAsideSigned(k: Kop): String = if (k.v > 0L) "+" + rubText(k) + "\u00A0₽" else rubText(k) + "\u00A0₽"

/**
 * Подпись строки отложенного.
 *
 * Тонкий месяц называет, откуда деньги: `[СЛОВА]` владельца 13.12 (`B-527`, вариант Б)
 * «месяц берёт из запаса 2 553,77 ₽». Сберегающий месяц оставляет прежние слова.
 */
internal fun setAsideRowLabel(m: SetAsideMonth): String =
    if (m.setAside.v < 0L) "Месяц берёт из запаса" else "Отложено и почему"

/** Значение строки: в тонком месяце сумма без знака, направление уже сказано словами. */
internal fun setAsideRowValue(m: SetAsideMonth): String =
    if (m.setAside.v < 0L) rubAmount(Kop(-m.setAside.v)) else setAsideSigned(m.setAside)

/** Имя месяца в строке таблицы: «декабрь 2026». Год нужен: план идёт на годы вперёд. */
internal fun setAsideMonthName(ym: YearMonth): String = monthTitle(ym.m) + " " + ym.y

/**
 * Заголовок карточки отвечает на вопрос «почему в этом месяце откладываем N».
 *
 * В тонком месяце честнее сказать «берём из запаса»: откладывать там нечего.
 */
internal fun setAsideTitle(m: SetAsideMonth): String = when {
    m.setAside.v > 0L ->
        "Почему в " + monthTitlePrepositional(m.ym.m) + " откладываем " + rubAmount(m.setAside)
    m.setAside.v < 0L ->
        "Почему в " + monthTitlePrepositional(m.ym.m) + " берём из запаса " + rubAmount(Kop(-m.setAside.v))
    else ->
        "В " + monthTitlePrepositional(m.ym.m) + " запас не меняется"
}

/**
 * Причина: почему именно столько.
 *
 * У отложенного впереди всегда есть месяц, где дохода не хватает: запас для него и собирается.
 * Поэтому причина отложенного это ближайший такой месяц с его числами, а не общие слова. Если
 * таких месяцев в плане больше нет, причина это разница дохода и нужды.
 */
internal fun setAsideReason(m: SetAsideMonth, next: SetAsideMonth?): String = when {
    m.setAside.v > 0L && next != null && next.setAside.v < 0L ->
        "Ближайший месяц, где дохода не хватает, это " + monthTitle(next.ym.m) + ": нужно " +
            rubAmount(next.need) + ", а доход " + rubAmount(next.income) + ". Запас покрывает " +
            rubAmount(Kop(-next.setAside.v)) + "."
    m.setAside.v > 0L ->
        "Доход " + rubAmount(m.income) + " покрывает нужду " + rubAmount(m.need) + ": остаётся " +
            rubAmount(Kop(m.income.v - m.need.v)) + "."
    m.setAside.v < 0L ->
        "Доход " + rubAmount(m.income) + " меньше нужды " + rubAmount(m.need) + ". Из запаса уходит " +
            rubAmount(Kop(-m.setAside.v)) + "."
    else ->
        "Доход " + rubAmount(m.income) + " ровно покрывает нужду " + rubAmount(m.need) + ": запас не меняется."
}

/** Два числа строки таблицы: «доход 371 376,90 · нужно 284 285,44 ₽». Знак один на строку: при крупном шрифте второй удлиняет перенос. */
internal fun setAsidePartsLine(m: SetAsideMonth): String =
    "доход " + rubText(m.income) + " · нужно " + rubAmount(m.need)

/**
 * Сноска под таблицей: месяцы, где к отложенному пришло или ушло что-то помимо дохода и нужды.
 * Без неё строки таких месяцев не складываются у человека на экране.
 */
internal fun setAsideExtraNote(rows: List<SetAsideMonth>): String? {
    val withExtra = rows.filter { it.extra.v != 0L }
    if (withExtra.isEmpty()) return null
    val list = withExtra.joinToString(", ") { setAsideMonthName(it.ym) + " " + setAsideSigned(it.extra) }
    return "Помимо дохода и нужды: " + list + "."
}

/** Что показывает лист: месяц на экране, ближайший тонкий месяц и строки таблицы. */
internal class SetAsideView(
    val month: SetAsideMonth,
    val nextThin: SetAsideMonth?,
    val rows: List<SetAsideMonth>,
)

/**
 * Собирает лист из плана: месяц, который человек видит на «Деньгах», ближайший месяц с нехваткой
 * по всему плану и строки ближайших месяцев. Месяца нет в плане значит, что и карточки нет:
 * придуманных чисел экран не показывает.
 */
internal fun setAsideView(plan: List<MonthBudget>, from: YearMonth, count: Int = 12): SetAsideView? {
    if (plan.isEmpty()) return null
    val all = plan.map { it.setAside() }
    val month = all.firstOrNull { it.ym == from } ?: return null
    return SetAsideView(
        month = month,
        nextThin = all.firstOrNull { it.ym > from && it.setAside.v < 0L },
        rows = all.filter { it.ym >= from }.take(count),
    )
}
