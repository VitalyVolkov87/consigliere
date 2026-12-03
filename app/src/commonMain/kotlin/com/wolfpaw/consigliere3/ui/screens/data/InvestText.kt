package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.core.invest.LossRisk
import com.wolfpaw.consigliere3.core.invest.PortfolioMoney
import com.wolfpaw.consigliere3.core.invest.canLoseAllNames
import com.wolfpaw.consigliere3.core.invest.portfolioOutcomes
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.InvestmentTool
import com.wolfpaw.consigliere3.core.model.Portfolio
import com.wolfpaw.consigliere3.core.model.YieldBp
import com.wolfpaw.consigliere3.ui.kit.rubText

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
 * Строка инструмента в списке: вид, обычная доходность и худший год.
 * Незаполненная обычная доходность называется словами, а не нулём: ноль это тоже доходность.
 */
internal fun toolRowText(tool: InvestmentTool): String {
    val normal = tool.normalBp?.let { yieldText(it) } ?: "обычная не вписана"
    return tool.kind.label + " · " + normal + " · худший " + yieldText(tool.worstBp)
}

/**
 * Строка портфеля в списке: сколько вложено и сколько будет через год в обычный год.
 * Если обычный исход не считается, так и сказано: прочерк читался бы как ноль.
 */
internal fun portfolioRowText(portfolio: Portfolio, tools: List<InvestmentTool>): String {
    val outcomes = portfolioOutcomes(portfolio, tools)
    val normal = outcomes?.normal
    val ending = when {
        outcomes == null -> "состав неполный"
        normal == null -> "обычный не считается"
        else -> "обычно " + rubText(normal) + "\u00A0₽"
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
