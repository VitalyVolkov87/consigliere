package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.invest.PortfolioMoney
import com.wolfpaw.consigliere.core.invest.lossChance
import com.wolfpaw.consigliere.core.invest.portfolioOutcomes
import com.wolfpaw.consigliere.core.model.Portfolio
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.dateText

/**
 * Экран портфеля (макеты 3.26-3.27): три исхода через год и четвертое число по сегодняшним деньгам.
 *
 * Числа берутся из одного расчёта (`core/invest/Portfolio.kt`), а не считаются на экране: иначе строка
 * списка и этот экран могли бы разойтись. Рядом с суммами стоит предупреждение о полной потере, если
 * она возможна по составу, и подпись, что доходность это оценка человека.
 *
 * После удаления портфеля закрывается и этот экран: показывать удалённое нечего.
 */
@Composable
fun PortfolioScreen(state: AppState, id: String, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val portfolio = profile.portfolios.firstOrNull { it.id.v == id } ?: return
    var edit by remember { mutableStateOf(false) }
    if (edit) {
        PortfolioSheet(state, portfolio.id.v, onClose = { edit = false }, onDeleted = onClose)
        return
    }

    val outcomes = portfolioOutcomes(portfolio, profile.tools)
    val risk = lossChance(portfolio, profile.tools)
    val money = portfolioMoneyFromSnapshot(profile, state.financeSnapshot, portfolio)

    ExplainSheet(portfolio.name, onClose) {
        KitLabel("Сумма и доли на " + dateText(portfolio.from) + ". Исходы это год, а не обещание.")
        OutcomeBig("вложено", rubText(portfolio.amount) + "\u00A0₽", "portfolio-amount")
        PortfolioMoneyLine(portfolio, money)

        if (outcomes == null) {
            Text(
                "Состав ссылается на инструмент, которого больше нет. Откройте лист портфеля и выберите инструменты заново.",
                Modifier.fillMaxWidth().testTag("portfolio-broken"),
                color = Kit.Warn,
                fontSize = KitType.Body.sp,
                lineHeight = 20.sp,
            )
        } else {
            OutcomeBig("пессимистичный год", rubText(outcomes.worst) + "\u00A0₽", "portfolio-worst", Kit.Danger)
            OutcomeBig(
                "базовый год",
                outcomes.normal?.let { rubText(it) + "\u00A0₽" } ?: "не считается",
                "portfolio-normal",
                Kit.Text,
            )
            OutcomeBig("оптимистичный год", rubText(outcomes.best) + "\u00A0₽", "portfolio-best", Kit.Green)
            OutcomeBig(
                "после инфляции",
                outcomes.afterInflation?.let { rubText(it) + "\u00A0₽" } ?: "не считается",
                "portfolio-after",
                Kit.Text,
            )
            if (outcomes.normal == null) {
                KitLabel(
                    "Базовый год посчитается, когда доходность будет у всех частей состава: " +
                        "пессимистичный и оптимистичный считаются уже сейчас.",
                    color = Kit.Warn,
                )
            }
        }

        val warning = lossWarning(portfolio, profile.tools)
        if (warning != null) {
            Text(
                warning,
                Modifier.fillMaxWidth().testTag("portfolio-warning"),
                color = Kit.Warn,
                fontSize = KitType.Body.sp,
                lineHeight = 20.sp,
            )
        }
        if (risk != null && risk.amount.v > 0L) {
            KitLabel(riskLine(risk), color = Kit.Warn)
            EditNote(risk.note)
        }

        KitCard {
            KitTitle("Состав")
            KitLabel(compositionText(portfolio, profile.tools))
            portfolio.shares.forEach { share ->
                val tool = profile.tools.firstOrNull { it.id == share.tool }
                KitRow(
                    tool?.name ?: "инструмент убран",
                    value = percentText(share.shareBp.v) + " · " +
                        (tool?.normalBp?.let { "базовая " + yieldText(it) } ?: "базовая не вписана"),
                )
            }
            KitLabel("Инфляция в расчёте: " + percentText(portfolio.inflationBp.v) + " в год.")
        }

        EditButton("Изменить портфель", "portfolio-edit", Modifier.fillMaxWidth()) { edit = true }
        EditNote("Доходность задаёте вы. Приложение не подставляет типичные значения и не выдаёт их за статистику.")
    }
}

/** Крупная подпись с числом: исход года читают глазами, а не ищут в строке таблицы. */
@Composable
private fun OutcomeBig(label: String, value: String, tag: String, color: Color = Kit.Text) {
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .semantics(mergeDescendants = true) { contentDescription = label + ": " + value }
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Где лежат деньги портфеля: строка «Деньги на счёте» и подсказка, если на счёте меньше.
 *
 * Счёта нет это не ошибка, а решение: портфель тогда только расчёт, и на экране так и написано.
 * Сумма берётся из счетов чистого снимка ([portfolioMoneyFromSnapshot]),
 * поэтому перевод на брокерский счёт виден здесь сразу, без второго расчёта на экране.
 */
@Composable
private fun PortfolioMoneyLine(portfolio: Portfolio, money: PortfolioMoney?) {
    if (portfolio.accounts.isEmpty()) {
        Text(
            PORTFOLIO_WITHOUT_ACCOUNT,
            Modifier.fillMaxWidth().testTag("portfolio-no-account"),
            color = Kit.Muted,
            fontSize = KitType.Body.sp,
            lineHeight = 20.sp,
        )
        return
    }
    if (money == null) {
        Text(
            PORTFOLIO_ACCOUNT_GONE,
            Modifier.fillMaxWidth().testTag("portfolio-account-gone"),
            color = Kit.Warn,
            fontSize = KitType.Body.sp,
            lineHeight = 20.sp,
        )
        return
    }
    Text(
        portfolioMoneyText(money),
        Modifier.fillMaxWidth().testTag("portfolio-money"),
        color = Kit.Text,
        fontSize = KitType.Emphasis.sp,
        lineHeight = 20.sp,
    )
    if (money.short) {
        Text(
            PORTFOLIO_SHORT_MONEY,
            Modifier.fillMaxWidth().testTag("portfolio-short"),
            color = Kit.Warn,
            fontSize = KitType.Body.sp,
            lineHeight = 20.sp,
        )
    }
}
