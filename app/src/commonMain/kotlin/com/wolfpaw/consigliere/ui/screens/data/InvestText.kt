package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.invest.LossRisk
import com.wolfpaw.consigliere.core.invest.PortfolioMoney
import com.wolfpaw.consigliere.core.invest.canLoseAllNames
import com.wolfpaw.consigliere.core.invest.portfolioOutcomes
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.InvestmentTool
import com.wolfpaw.consigliere.core.model.Portfolio
import com.wolfpaw.consigliere.core.model.YieldBp
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Подписи и разбор ввода для вложений. Денег здесь нет: копейки и исходы считает ядро
 * (`core/invest/Portfolio.kt`), а это только слова и перевод набранного в числа.
 */

/** Проценты из базисных пунктов: 1000 даёт «10%», −3000 даёт «−30%», 1050 даёт «10,5%». */
internal fun percentText(bp: Int): String {
    val abs = kotlin.math.abs(bp)
    val whole = abs / 100
    val frac = abs % 100
    val tail = when {
        frac == 0 -> ""
        frac % 10 == 0 -> "," + (frac / 10)
        else -> "," + frac.toString().padStart(2, '0')
    }
    return (if (bp < 0) "−" else "") + whole + tail + "%"
}

/** Доходность за год словами: знак минус означает потерю. */
internal fun yieldText(bp: YieldBp): String = percentText(bp.v)

/**
 * Строка инструмента в списке: вид, где лежат деньги и сколько, базовая доходность.
 * Незаполненная базовая доходность называется словами, а не нулём: ноль это тоже доходность.
 */
internal fun toolRowText(tool: InvestmentTool, accounts: List<com.wolfpaw.consigliere.core.model.Account> = emptyList()): String {
    val normal = tool.normalBp?.let { "базовая " + yieldText(it) } ?: "базовая не вписана"
    // Вложение это часть денег счёта (`B-406`): сначала где лежат деньги, потом доходность.
    val place = when (val id = tool.account) {
        null -> "без счёта"
        else -> {
            val account = accounts.firstOrNull { it.id == id }
            val currency = account?.currency ?: tool.currency
            val money = rubText(tool.value) + " " + if (currency == "RUB") "₽" else currency
            if (account == null) money + " на удалённом счёте" else money + " на счёте " + account.name
        }
    }
    // Прибыль это факт сделки, а не деньги: в сумму и в капитал она не входит (`B-417`).
    val profit = tool.profit?.let { p ->
        " · " + (if (p.v >= 0L) "прибыль " else "убыток ") +
            rubText(if (p.v >= 0L) p else com.wolfpaw.consigliere.core.Kop(-p.v)) + " ₽"
    }.orEmpty()
    return tool.kind.label + " · " + place + profit + " · " + normal
}

/**
 * Количество единиц словами: 10 000 это «10», а 15 это «0,015». Тысячные доли, чтобы дробная
 * монета не теряла копейку: количество живёт целым числом (`InvestmentTool.quantityMilli`).
 */
internal fun unitsText(milli: Long): String {
    val whole = milli / 1000
    val part = milli % 1000
    if (part == 0L) return whole.toString()
    return whole.toString() + "," + part.toString().padStart(3, '0').trimEnd('0')
}

/**
 * Разбор количества из поля: «10» это 10 000, «0,015» это 15, пусто это ноль.
 * null значит «не разобрано»: больше одного разделителя или больше трёх знаков после запятой.
 */
internal fun parseUnits(text: String): Long? {
    // Пробелы и буквы в поле количества не значат ничего; разделитель один, знаков после него до трёх.
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' }.replace(',', '.')
    if (cleaned.isEmpty()) return 0L
    if (cleaned.count { it == '.' } > 1) return null
    val parts = cleaned.split('.')
    val whole = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.length > 3 || frac.any { !it.isDigit() }) return null
    return whole * 1000 + frac.padEnd(3, '0').toLong()
}

/**
 * Строка портфеля в списке: сколько вложено и сколько будет через год в базовом году.
 * Если базовый исход не считается, так и сказано: прочерк читался бы как ноль.
 */
internal fun portfolioRowText(portfolio: Portfolio, tools: List<InvestmentTool>): String {
    val outcomes = portfolioOutcomes(portfolio, tools)
    val normal = outcomes?.normal
    val ending = when {
        outcomes == null -> "состав неполный"
        normal == null -> "базовый не считается"
        else -> "в базовом году " + rubText(normal) + "\u00A0₽"
    }
    return rubText(portfolio.amount) + "\u00A0₽ · " + ending
}

/** Состав портфеля словами: «Вклад 60% · Фонд акций 40%». */
internal fun compositionText(portfolio: Portfolio, tools: List<InvestmentTool>): String =
    portfolio.shares.joinToString(" · ") { share ->
        val name = tools.firstOrNull { it.id == share.tool }?.name ?: "инструмент убран"
        name + " " + percentText(share.shareBp.v)
    }

/**
 * Предупреждение о составе, который может потерять всё; null значит таких инструментов нет.
 * Названия идут по порядку долей, чтобы строка не прыгала при каждой правке.
 */
internal fun lossWarning(portfolio: Portfolio, tools: List<InvestmentTool>): String? {
    val names = canLoseAllNames(portfolio, tools)
    if (names.isEmpty()) return null
    return "Может потерять всё: " + names.joinToString(", ") + ". Это риск, а не прогноз."
}

/** Оценка полной потери деньгами и долей: «Может обнулиться 20 000 ₽, это 20% портфеля.» */
internal fun riskLine(risk: LossRisk): String =
    "Может обнулиться " + rubText(risk.amount) + "\u00A0₽, это " + percentText(risk.chance.v) + " портфеля."

/**
 * Строка «Деньги на счёте: <имя счёта>, <сумма>»: где лежат деньги портфеля.
 *
 * Счёт без курса назван словами, а не нулём: ноль выглядел бы как пустой счёт
 * и включил бы подсказку «меньше, чем в портфеле» без причины.
 */
internal fun portfolioMoneyText(money: PortfolioMoney): String {
    val sum = if (money.rateMissing) "без курса" else rubText(money.amount) + "\u00A0₽"
    return "Деньги на счёте: " + money.name + ", " + sum
}

/** Счёта у портфеля нет: он остаётся расчётом, а не деньгами. */
internal const val PORTFOLIO_WITHOUT_ACCOUNT =
    "Портфель без счёта: это расчёт без денег, в капитал он не входит."

/** Счёт портфеля указан, но его больше нет в профиле. */
internal const val PORTFOLIO_ACCOUNT_GONE = "Счёта портфеля больше нет: выберите брокерский счёт заново."

/** Сумма на счёте меньше суммы портфеля: подсказка, а не запрет. */
internal const val PORTFOLIO_SHORT_MONEY = "На счёте меньше, чем в портфеле"

/** Сколько процентов набрано в полях состава. */
internal fun sharesSumText(sumBp: Int): String = "Итого " + percentText(sumBp) + ", нужно ровно 100%"

/**
 * Процент из поля ввода в базисные пункты: «12,5» это 1250, «−30» это минус 3000.
 *
 * Пустое поле и мусор дают null: вызывающий сам решает, ошибка это или «не задано».
 * Минус принимается и обычный, и типографский: человек набирает на телефоне то, что видит.
 */
private fun percentInput(text: String, min: Int, max: Int): Int? {
    val cleaned = text.trim().replace(" ", "").replace("\u00A0", "").replace("\u202F", "")
    if (cleaned.isEmpty()) return null
    val negative = cleaned.startsWith("-") || cleaned.startsWith("−")
    val body = if (negative) cleaned.substring(1) else cleaned
    val normal = body.replace(',', '.')
    val dot = normal.indexOf('.')
    val wholePart = if (dot < 0) normal else normal.substring(0, dot)
    val fracPart = if (dot < 0) "" else normal.substring(dot + 1)
    if (wholePart.isEmpty() && fracPart.isEmpty()) return null
    if (wholePart.any { !it.isDigit() } || fracPart.any { !it.isDigit() }) return null
    if (fracPart.length > 2) return null
    val whole = wholePart.toIntOrNull() ?: 0
    val frac = (fracPart + "00").substring(0, 2).toIntOrNull() ?: 0
    val bp = whole * 100 + frac
    val signed = if (negative) -bp else bp
    return if (signed in min..max) signed else null
}

/** Доля инструмента в процентах: от нуля до ста. Ноль значит «этого инструмента в составе нет». */
internal fun parseShareBp(text: String): Bp? = percentInput(text, 0, 10_000)?.let { Bp(it) }

/** Доходность за год: минус означает потерю, ниже минус ста процентов опуститься нельзя. */
internal fun parseYieldBp(text: String): YieldBp? = percentInput(text, -10_000, 100_000)?.let { YieldBp(it) }
