package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.fmtMoney
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.rub
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.kit.Months
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Подписи и разбор ввода для экрана «Деньги». Здесь нет денежной арифметики: копейки считает ядро,
 * а это только слова и перевод того, что человек набрал, в копейки.
 */

/**
 * Заголовок листа правки по виду записи. Раньше любой лист назывался «Правка траты»,
 * и человек, правя доход или перевод, читал неверное слово.
 */
/**
 * Заголовок листа новой записи (решение владельца 01.12, `B-220`).
 *
 * Рядом с «Назад» стояло слово «Записать», и шапка читалась как две команды: «Записать» и «Записать».
 * Заголовок называет, что за лист, а команда записи остаётся одна, в нижней панели.
 */
internal fun recordSheetTitle(type: OpType): String = "Новая запись"

internal fun opEditTitle(kind: OpKind): String = when (kind) {
    OpKind.SPEND -> "Правка траты"
    OpKind.INCOME -> "Правка дохода"
    OpKind.TRANSFER -> "Правка перевода"
    OpKind.CARD_CASH -> "Правка снятия"
    OpKind.RECONCILE -> "Правка сверки"
    OpKind.REFUND -> "Правка возврата"
    OpKind.FEE -> "Правка комиссии"
}

/**
 * Что правка этой записи делает с деньгами. Раньше любой лист обещал «сумма на жизнь не изменится»,
 * и это было верно только для траты: доход и перевод деньги двигают.
 */
internal fun opEditNote(kind: OpKind): String = when (kind) {
    OpKind.SPEND -> "Правка уточнит расходы. Сверенные остатки сохранятся, остальной бюджет пересчитается."
    OpKind.INCOME -> "Доход меняет свободные деньги месяца. План и сумма на жизнь пересчитаются."
    OpKind.TRANSFER -> "Перевод меняет остатки на счетах. Между обычными счетами свободные деньги те же."
    OpKind.CARD_CASH -> "Снятие увеличивает долг карты на сумму и комиссию."
    OpKind.RECONCILE -> "Сверка объясняет разницу остатков: правка меняет уточнение этого дня."
    OpKind.REFUND -> "Возврат уменьшает расход своей категории на дату возврата."
    OpKind.FEE -> "Комиссия уходит в расход и в долг карты, если это снятие."
}

/** Что удаление записи меняет в расчёте: у траты только состав трат, у дохода и перевода деньги. */
internal fun opDeleteNote(kind: OpKind): String = when (kind) {
    OpKind.SPEND -> "Бюджет пересчитается. Если сумма уже учтена сверкой, она может остаться в «Без категории»."
    OpKind.INCOME -> "Свободные деньги месяца уменьшатся на эту сумму."
    OpKind.TRANSFER -> "Остатки на обоих счетах вернутся к прежним."
    OpKind.CARD_CASH -> "Долг карты уменьшится на сумму и комиссию."
    OpKind.RECONCILE -> "Уточнение этого дня из расчёта уйдёт."
    OpKind.REFUND -> "Расход своей категории вернётся к прежнему."
    OpKind.FEE -> "Комиссия уйдёт из расхода."
}

/** Отказ перевода: получатель совпал с источником (тот же текст в листе записи и в правке, `B-762`). */
internal const val TRANSFER_SELF_HINT: String = "Перевод самому себе: выберите другой счёт"

/** Отказ перевода: счёт-получатель не выбран или его нет в профиле. */
internal const val TRANSFER_TARGET_HINT: String = "Выберите счёт, на который переводите"

/** Отказ перевода между валютами без курса: тот же текст в листе записи и в правке. */
internal const val TRANSFER_NO_RATE_HINT: String =
    "Перевод между разными валютами без курса не записывается: сначала добавьте курс"

/** Где вводится курс для счёта в валюте: подсказка листа записи и правки перевода. */
internal const val TRANSFER_RATE_NOTE: String =
    "Курс для счёта в валюте вводится в «Данных», раздел «Валюты и курсы». " +
        "Без курса перевод между разными валютами не записывается."

/** Быстрые кнопки суммы: сто, пятьсот, тысяча рублей. */
internal val QUICK_ADD: List<Kop> = listOf(rub(100), rub(500), rub(1_000))

/**
 * Прибавить к набранному. Пустое поле считается нулём, уже введённые копейки сохраняются:
 * «1 000,50» и «+100» дают «1 100,50». Пустой суммы не бывает: кнопка всегда добавляет деньги.
 */
internal fun addAmountText(text: String, add: Kop): String = rubText((parseRubText(text) ?: Kop(0)) + add)

/** Строка в родительном падеже: «до 30 ноября». */
fun monthName(m: Int): String = Months.genitive(m)

/** Название месяца для заголовков: «ноябрь». */
fun monthTitle(m: Int): String = Months.nominative(m)

/**
 * Месяц в предложном падеже: «в марте». Нужен там, где месяц стоит после «в»:
 * «придёт в марте 2027», «сумма на жизнь в марте 2027».
 */
fun monthTitlePrepositional(m: Int): String = Months.prepositional(m)

/**
 * Месяц в родительном падеже: «марта». Нужен там, где месяц стоит после «с» или «до»:
 * «льготный период с марта 2027», «копить можно с мая 2027».
 */
fun monthTitleGenitive(m: Int): String = Months.genitive(m)

/** Первая буква заглавная: «Ноябрь целиком». */
internal fun titleCase(text: String): String = text.replaceFirstChar { ch -> ch.uppercase() }

/**
 * Сумма в рублях с подписью валюты: «12 400,50 ₽», «−0,01 ₽», «0 ₽».
 * Округления нет: копейка видна, а хвоста «,00» у целого рубля нет. Годится для ввода,
 * ленты записей, сверки и отчётов: там человек сверяет факт. Решение владельца 28.11.
 *
 * Между суммой и знаком неразрывный пробел U+00A0: знак не уезжает на новую строку (`B-187`).
 * Разряды уже держит узкий U+202F, поэтому всё число со знаком это одно неразрывное целое.
 */
fun rubAmount(k: Kop): String = rubText(k) + "\u00A0₽"

/**
 * Та же сумма целыми рублями: главный экран, план на годы вперёд, цели, виджет.
 * Копейки в расчёте остаются, срезаются только при показе. Пробел перед знаком неразрывный,
 * как в [rubAmount].
 */
fun rubAmountRound(k: Kop): String = rubRoundText(k) + "\u00A0₽"

/**
 * Пояснение под числом блока: «потрачено 10 100 из 22 500 ₽» крупным планом, без копеек.
 * Пробел перед знаком неразрывный: при 411 dp и кегле 1,3 «₽» иначе остаётся на новой строке.
 */
fun spentText(spent: Kop, budget: Kop): String =
    "потрачено " + rubRoundText(spent) + " из " + rubRoundText(budget) + "\u00A0₽"

/**
 * Сумма с подписью валюты: «1 000,50 ₽» у рублёвого счёта, «10,80 $» у валютного.
 * Копейки не срезаются: пересчёт показывается таким, каким его посчитало ядро.
 * Пробел перед знаком неразрывный и у рубля, и у чужой валюты ([fmtMoney]).
 */
fun moneyText(minor: Long, currency: String): String =
    if (Currencies.code(currency) == Currencies.rub.code) rubAmount(Kop(minor))
    else fmtMoney(minor, currency)

/** Дата словами: «30 ноября». */
internal fun dateLabel(d: Date): String = "${d.d} ${monthName(d.m)}"

/**
 * Предупреждение про погашение больше долга: «Больше долга на 5 471 ₽. Излишек останется своими деньгами
 * на карте». Запись не запрещается: деньги не сгорают, они остаются на карте.
 */
internal fun cardPayHint(limit: CardPayLimit): String? = when {
    !limit.over -> null
    limit.surplus.v <= 0L -> null
    else -> "Больше долга на " + rubAmount(limit.surplus) + ". " + CARD_PAY_SURPLUS_HINT
}

/** «Свои деньги на карте: 5 471 ₽». Ноль не показывается: говорить не о чем. */
internal fun cardOwnLabel(money: CardMoney, currency: String): String? =
    if (money.own.v == 0L) null else "Свои деньги на карте: " + moneyText(money.own.v, currency)

/**
 * «Доступно по картам 100 000 ₽»: лимит минус долг, свои деньги сюда не входят (`B-520`).
 * Так карточка счёта называет лимит карты; свои деньги стоят рядом отдельным полем.
 */
internal fun cardLimitLabel(money: CardMoney, currency: String): String =
    CARD_AVAILABLE_LABEL + " " + moneyText(money.freeLimit.v, currency)

/**
 * Та же подпись для доступного лимита из снимка: лимит минус долг уже посчитаны ядром.
 * Второго расчёта здесь нет, а старый `CardMoney` в листе счетов не нужен.
 */
internal fun cardLimitLabel(available: Kop, currency: String): String =
    CARD_AVAILABLE_LABEL + " " + moneyText(available.v, currency)

/**
 * «Банковский остаток по карте 105 471 ₽, из них кредит 100 000 ₽»: свои деньги кредитом не считаются.
 * Это не лимит карты (`B-529`, ответ владельца 13.12, вариант Б): лимит называется «Доступно по картам».
 */
internal const val CARD_SPENDABLE_LABEL: String = "Банковский остаток по карте"

internal fun cardAvailableLabel(money: CardMoney, currency: String): String =
    CARD_SPENDABLE_LABEL + " " + moneyText(money.available.v, currency) +
        ", из них кредит " + moneyText(money.credit.v, currency)

/**
 * «Погасить весь кредит: 421 410,68 ₽»: сумма закрытия с процентами по фактическим дням (`B-477`).
 *
 * Число приходит из движка (`Engine.closeSumOn`), здесь только слова: второго расчёта нет.
 */
internal fun loanCloseLabel(sum: Kop, currency: String): String =
    "Погасить весь кредит: " + moneyText(sum.v, currency)

/**
 * Что будет с деньгами карты от траты: «Из 6 471 ₽: свои 5 471 ₽, в долг 1 000 ₽». Свои уходят первыми,
 * и только их нехватка создаёт долг. Покупка растит долг карты в свой день (`B-05`), а платёж по ней
 * в план не входит: деньги уходят один раз (решение владельца 28.11, `B-63`, ответ А).
 */
internal fun cardSpendLabel(money: CardMoney, amount: Kop, currency: String): String {
    val after = money.spend(amount)
    return "Из " + moneyText(amount.v, currency) +
        ": свои " + moneyText(money.own.v - after.own.v, currency) +
        ", в долг " + moneyText(after.debt.v - money.debt.v, currency) +
        ". В бюджете покупка учитывается один раз. Погашение уменьшит долг."
}

/**
 * Строка ленты снятия одним текстом: «Снятие 10 000 ₽» и «Комиссия 390 ₽».
 * Так её читает озвучивание экрана, и так же она собирается из подписи и суммы на экране.
 */
internal fun cashLineText(line: CashLine, currency: String): String =
    line.title + " " + moneyText(line.amount.v, currency)

/** Часть месяца словами: «с 21 по 30 ноября, 10 дн.». */
internal fun partLabel(p: MonthPart): String {
    val tail = if (p.start.d == p.end.d && p.start.m == p.end.m) {
        "${p.end.d} ${monthName(p.end.m)}"
    } else if (p.start.m == p.end.m) {
        "с ${p.start.d} по ${p.end.d} ${monthName(p.end.m)}"
    } else {
        "с ${p.start.d} ${monthName(p.start.m)} по ${p.end.d} ${monthName(p.end.m)}"
    }
    return "$tail, ${p.days} дн."
}

/** Дата для ввода и правки: «21.11.2026». */
internal fun dateText(d: Date): String =
    "${d.d.toString().padStart(2, '0')}.${d.m.toString().padStart(2, '0')}.${d.y}"

/** День и месяц без года: «21.11». Год лишний там, где строка уже внутри месяца или года. */
internal fun shortDateText(d: Date): String =
    "${d.d.toString().padStart(2, '0')}.${d.m.toString().padStart(2, '0')}"

/** «21.11.2026» или «21 11 2026» в дату. Кривой ввод не превращается в случайную дату. */
internal fun parseDateText(text: String): Date? {
    val pieces = text.split('.', ',', '-', '/', ' ', '\u202F', '\u00A0').filter { it.isNotBlank() }
    if (pieces.size != 3) return null
    val d = pieces[0].trim().toIntOrNull() ?: return null
    val m = pieces[1].trim().toIntOrNull() ?: return null
    val y = pieces[2].trim().toIntOrNull() ?: return null
    if (m !in 1..12) return null
    if (y !in 1900..2200) return null
    if (d !in 1..Date.daysIn(y, m)) return null
    return Date(y, m, d)
}

/**
 * «1 250,50» или «1250» в копейки. Пустая строка и ноль дают null: суммы нет, писать нечего.
 *
 * Запятая всегда отделяет копейки: «1,25» это 1 рубль 25 копеек, «1,250» тоже 1,25 ₽
 * (трёх знаков после запятой не бывает, лишний отбрасывается).
 * Точка с тремя знаками после себя это разделитель разрядов: «1.250» это 1 250 ₽, как и «1 250».
 * Точка с одним или двумя знаками отделяет копейки: «1.25» это 1,25 ₽.
 * Пробелы, неразрывные пробелы и знак ₽ выбрасываются: они разделяют разряды, а не число (K12).
 */
fun parseRubText(text: String): Kop? = parseRubAmount(text, zeroIsSum = false)

/**
 * Сумма из поля, где ноль это число, а не «суммы нет»: сумма на цели в месяц и закреплено на цели.
 * «0» и «0,00» дают ноль рублей, пустое поле и мусор по-прежнему null: пустое значит «по расчёту».
 */
fun parseRubSumText(text: String): Kop? = parseRubAmount(text, zeroIsSum = true)

private fun parseRubAmount(text: String, zeroIsSum: Boolean): Kop? {
    // Минус сохраняется, а не выбрасывается: «-500» это минус 500, а не плюс 500.
    // Минус допустим только один и только в начале; «1-000» это ошибка ввода, а не число.
    val minus = text.filter { it == '-' || it == '−' }
    if (minus.isNotEmpty()) {
        val first = text.indexOfFirst { it == '-' || it == '−' }
        if (minus.length > 1 || text.take(first).any { it.isDigit() }) return null
    }
    val negative = minus.isNotEmpty()
    // Всё, что не цифра и не разделитель, в том числе пробелы и знак рубля, к числу не относится.
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' }
    if (cleaned.none { it.isDigit() }) return null

    val lastSeparator = cleaned.indexOfLast { it == ',' || it == '.' }
    if (lastSeparator < 0) {
        // Разделителей нет: всё число это рубли.
        val rubles = cleaned.toLongOrNull() ?: return null
        return kopecks(rubles, 0L, negative, zeroIsSum)
    }

    val separator = cleaned[lastSeparator]
    val head = cleaned.substring(0, lastSeparator)
    val tail = cleaned.substring(lastSeparator + 1)
    val digits = head.filter { it.isDigit() }
    val rubles = if (digits.isEmpty()) 0L else digits.toLongOrNull() ?: return null

    // Точка перед ровно тремя цифрами это разряды, а не копейки: 1.250 и 1 250 читаются одинаково.
    if (separator == '.' && tail.length == 3) {
        return kopecks(cleaned.filter { it.isDigit() }.toLongOrNull() ?: return null, 0L, negative, zeroIsSum)
    }

    // Копеек не больше двух: третий знак отбрасывается, один знак дополняется нулём.
    val kopeks = tail.take(2).padEnd(2, '0').toLongOrNull() ?: return null
    return kopecks(rubles, kopeks, negative, zeroIsSum)
}

/** Потолок ввода: сто миллиардов рублей. Дальше копейки человеку уже не нужны. */
private const val MAX_RUBLES = 100_000_000_000L

/**
 * Сумма в валюте счёта: «1 000,50» у рубля и доллара, «1 000» у йены. У валюты с нулём мелких
 * разрядов дробная часть это ошибка ввода, а не копейки: 10,5 йены не бывает.
 * Ноль и пустое поле дают null: суммы нет, записывать нечего.
 */
fun parseMoneyText(text: String, currency: String): Long? {
    if (com.wolfpaw.consigliere.core.minorDigitsOf(currency) == 0) {
        val digits = text.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        if (text.any { it == ',' || it == '.' || it == '-' || it == '−' }) return null
        val value = digits.toLongOrNull() ?: return null
        return if (value > 0L) value else null
    }
    // У всех остальных валют мелких разрядов два, как у рубля.
    return parseRubText(text)?.v
}

/** Рубли и копейки в одну сумму. Ноль суммы нет, если [zeroIsSum] не говорит обратного. */
private fun kopecks(rubles: Long, kopeks: Long, negative: Boolean = false, zeroIsSum: Boolean = false): Kop? {
    if (rubles > MAX_RUBLES || kopeks > 99L) return null
    val value = rubles * 100 + kopeks
    if (value == 0L) return if (zeroIsSum) Kop(0) else null
    return Kop(if (negative) -value else value)
}

/**
 * Процент или ставка в базисные пункты без Double: «29,9» это 2990, «0,5» это 50.
 * Дробная часть читается как целое из двух цифр, поэтому сохранение без правки не теряет пункт.
 * Пусто значит «не задано» (null), кривой ввод тоже null: вызывающий покажет ошибку сам.
 */
fun parseBpText(text: String): com.wolfpaw.consigliere.core.model.Bp? {
    // Пробелы (обычный, неразрывный и узкий) и знак процента к числу не относятся:
    // человек может вставить ставку из письма банка как «29,9 %».
    val cleaned = text.trim()
        .replace(" ", "")
        .replace("\u00A0", "")
        .replace("\u202F", "")
        .replace("%", "")
    if (cleaned.isEmpty()) return null
    val onlyDigits = cleaned.replace(',', '.')
    val dot = onlyDigits.indexOf('.')
    val (wholePart, fracPart) = if (dot < 0) onlyDigits to "" else onlyDigits.substring(0, dot) to onlyDigits.substring(dot + 1)
    if (wholePart.any { !it.isDigit() } || fracPart.any { !it.isDigit() }) return null
    if (fracPart.length > 2) return null
    if (wholePart.isEmpty() && fracPart.isEmpty()) return null
    val whole = if (wholePart.isEmpty()) 0 else wholePart.toIntOrNull() ?: return null
    if (whole > 1000) return null
    val frac = (fracPart + "00").substring(0, 2).toIntOrNull() ?: 0
    val bp = whole * 100 + frac
    if (bp < 0 || bp > 100_000) return null
    return com.wolfpaw.consigliere.core.model.Bp(bp)
}

/** Обратное к [parseBpText]: 2990 → «29,9», 500 → «5». */
fun bpText(bp: com.wolfpaw.consigliere.core.model.Bp): String {
    val whole = bp.v / 100
    val frac = bp.v % 100
    return if (frac == 0) whole.toString() else whole.toString() + "," + frac.toString().padStart(2, '0').trimEnd('0')
}

/** Вставленный минус или лишний разделитель нельзя превращать в другую сумму. */
internal fun operationAmount(text: String, currency: String): Long? {
    if (text.any { !it.isDigit() && !it.isWhitespace() && it !in ",." }) return null
    if (text.count { it == '.' || it == ',' } > 1) return null
    val split = text.indexOfFirst { it == '.' || it == ',' }
    if (split >= 0 && text.substring(split + 1).trim().length > 2) return null
    return parseMoneyText(text, currency)?.takeIf { it > 0L }
}
