package com.wolfpaw.consigliere3.core.invest

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.InvestmentTool
import com.wolfpaw.consigliere3.core.model.Portfolio
import com.wolfpaw.consigliere3.core.model.of

/**
 * Что будет с портфелем через год: четыре числа в копейках.
 *
 * Год один, не десять: в постановке исход это доходность одного года, а не итог аннуитета.
 * Все четыре числа это стоимость портфеля через год, а не прибыль: 100 000 при обычных 15 процентах
 * дают 115 000.
 */
data class Outcomes(
    /** Плохой год: все инструменты дают свой худший результат одновременно. */
    val worst: Kop,
    /** Обычный год. null значит «не считается»: у части состава нет доходности. */
    val normal: Kop?,
    /** Хороший год: все дают свой лучший результат одновременно. */
    val best: Kop,
    /** Обычный исход по сегодняшней покупательной способности; null вместе с [normal]. */
    val afterInflation: Kop?,
)

/**
 * Исходы портфеля через год.
 *
 * Худший год это не среднее по инструментам, а плохой год для всех сразу: так устроен кризис, когда
 * падает всё. Обычный год это взвешенная доходность состава. Если хотя бы у одного инструмента обычная
 * доходность не задана, обычного исхода нет: приложение не подставляет за человека типичное число.
 *
 * null означает, что состав ссылается на инструмент, которого в профиле нет. Считать по части состава
 * нельзя: числа были бы меньше настоящих.
 *
 * Округление до копейки на каждом шаге: сначала доля инструмента от суммы, потом год по его доходности.
 * Двойное округление стоит не больше копейки на инструмент, зато ни одно число не выходит из Long.
 */
fun portfolioOutcomes(portfolio: Portfolio, tools: List<InvestmentTool>): Outcomes? {
    val composition = portfolio.shares.map { share -> tools.firstOrNull { it.id == share.tool } ?: return null }
    var worst = 0L
    var best = 0L
    var normal = 0L
    var normalMissing = false
    portfolio.shares.forEachIndexed { i, share ->
        val tool = composition[i]
        val part = portfolio.amount.of(share.shareBp)
        worst += tool.worstBp.on(part).v
        best += tool.bestBp.on(part).v
        val rate = tool.normalBp
        if (rate == null) normalMissing = true else normal += rate.on(part).v
    }
    val normalOutcome = if (normalMissing) null else Kop(normal)
    return Outcomes(
        worst = Kop(worst),
        normal = normalOutcome,
        best = Kop(best),
        // Инфляция уменьшает обычный исход: 115 000 при 8 процентах это 105 800.
        // Спецификация 11.8 предлагает формулу Фишера (115 000 / 1,08 = 106 481,48): здесь принято
        // правило волны «обычный исход минус инфляция», разница вынесена вопросом владельцу.
        afterInflation = normalOutcome?.let { Kop(divRound(it.v * (10_000 - portfolio.inflationBp.v), 10_000)) },
    )
}

/**
 * Оценка полной потери: сколько денег может обнулиться и какая это доля портфеля.
 *
 * Считаются только инструменты, у которых вид допускает потерю всего: у банковского вклада такой
 * возможности нет, и его шанс не входит в сумму, даже если человек ввёл число.
 *
 * Оценка худшая: доли инструментов, которые могут обнулиться, складываются, будто обнулятся все сразу.
 * Это не вероятность, а предел: [note] прямо говорит, что оценка принадлежит человеку.
 *
 * null означает тот же неполный состав, что и у [portfolioOutcomes].
 */
fun lossChance(portfolio: Portfolio, tools: List<InvestmentTool>): LossRisk? {
    val composition = portfolio.shares.map { share -> tools.firstOrNull { it.id == share.tool } ?: return null }
    var atRisk = 0L
    portfolio.shares.forEachIndexed { i, share ->
        val tool = composition[i]
        if (!tool.kind.canLoseAll) return@forEachIndexed
        atRisk += divRound(portfolio.amount.of(share.shareBp).v * tool.lossChanceBp.v, 10_000)
    }
    // Доля не бывает больше ста процентов: округление долей может дать копейку сверху.
    val chance = if (portfolio.amount.v > 0L) minOf(10_000L, divRound(atRisk * 10_000, portfolio.amount.v)) else 0L
    return LossRisk(Bp(chance.toInt()), Kop(atRisk), LOSS_NOTE)
}

/** Итог оценки полной потери: доля портфеля, сумма в копейках и подпись, что это оценка человека. */
data class LossRisk(val chance: Bp, val amount: Kop, val note: String)

/** Подпись к оценке полной потери: она принадлежит человеку и гарантией не является. */
const val LOSS_NOTE = "Это ваша оценка, а не гарантия: рынок может повести себя иначе."

/**
 * Названия инструментов состава, которые могут потерять всё: по порядку долей.
 * Пустой список значит, что таких в составе нет, и предупреждать не о чем.
 */
fun canLoseAllNames(portfolio: Portfolio, tools: List<InvestmentTool>): List<String> =
    portfolio.shares
        .mapNotNull { share -> tools.firstOrNull { it.id == share.tool } }
        .filter { it.kind.canLoseAll }
        .map { it.name }

/**
 * Деньги портфеля там, где они лежат: имя счёта, сумма на нём и признак нехватки.
 *
 * [amount] это рублёвый эквивалент денег счёта по расчёту приложения: перевод на счёт двигает его,
 * как и любую другую запись. [rateMissing] значит, что у счёта нет курса и сравнивать не с чем:
 * выдуманный ноль назвал бы портфель дороже денег без причины. [short] включается только тогда,
 * когда сумма известна и она меньше суммы портфеля.
 */
data class PortfolioMoney(val name: String, val amount: Kop, val rateMissing: Boolean, val short: Boolean)
