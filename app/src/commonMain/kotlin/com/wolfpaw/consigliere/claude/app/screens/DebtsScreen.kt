package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.Section
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.inMonth
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.ScreenColumn
import com.wolfpaw.consigliere.claude.app.ui.ScreenTitle
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.WarningCard
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.LoanOutlook
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.store.Commands
import kotlin.math.roundToLong

/** «Долги»: сколько, когда закроются, досрочка и что делать, если денег меньше, чем по плану. */
@Composable
fun DebtsScreen(model: AppModel, o: Overview) {
    val d = o.debts
    val today = o.now.date
    val strategy = o.profile.strategy

    ScreenColumn {
        ScreenTitle("Долги", if (d.loans.isEmpty()) "Кредитов нет" else "Всего ${d.total.rub()} · на ${today.dayMonth()}")

        if (d.loans.isEmpty()) {
            CardBox {
                Title("Кредитов нет")
                Muted("Добавьте кредиты, ипотеку или рассрочки — план учтёт платежи, а досрочка покажет, когда вы станете свободны от долгов.")
            }
        }

        if (d.hasStrategy && strategy != null) {
            CardBox {
                Muted("Снежный ком", size = 13)
                Text("${strategy.monthly.rub()} в месяц, ${strategy.prepayDay}-го", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface)
                d.strategyDone?.let { done ->
                    Text("Кредиты стратегии закроются ${done.yearMonth.inMonth()}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                val without = d.strategyDoneWithout?.let { "Без досрочки — ${it.yearMonth.inMonth()}. " } ?: ""
                if (without.isNotEmpty() || !d.interestSaved.isZero) {
                    Muted(without + if (d.interestSaved.isZero) "" else "Экономия на процентах — около ${d.interestSaved.rub()}.")
                }
                d.nextPrepay?.let { e ->
                    Separator()
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DateBadge(e.date.day, e.date.monthShort(), highlight = true)
                        Column {
                            Text("Следующая досрочка — ${e.amount.rub()}", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            Muted("На «${e.title}», ${o.profile.quoted(e.account)}")
                        }
                    }
                }
                SecondaryButton("Настроить досрочку", Modifier.fillMaxWidth()) { model.nav.push(Route.Edit(Section.STRATEGY)) }
            }
        } else if (d.loans.isNotEmpty()) {
            CardBox {
                Title("Досрочка не настроена")
                Muted("Снежный ком: каждый месяц одна сумма идёт на самый дорогой кредит, а когда он закрыт — вместе с его платежом на следующий.")
                SecondaryButton("Настроить досрочку", Modifier.fillMaxWidth()) { model.nav.push(Route.Edit(Section.STRATEGY)) }
            }
        }

        val next = d.nextPrepay
        if (strategy != null && next != null) PrepaySlider(model, o, next.date.yearMonth)

        o.plan.prepayCuts.entries.minByOrNull { it.key }?.let { (month, cut) ->
            WarningCard("Досрочка ${month.inMonth()} уменьшена: ${cut.first.rub()} → ${cut.second.rub()}, чтобы хватило на платежи и жизнь.")
        }

        if (strategy != null && d.hasStrategy) {
            CardBox {
                Title("Если денег меньше, чем по плану")
                val keepLiving = o.profile.priority == PrepayPriority.KEEP_LIVING
                Segmented(listOf("Уменьшать жизнь", "Уменьшать досрочку"), if (keepLiving) 1 else 0, { i ->
                    val target = if (i == 1) PrepayPriority.KEEP_LIVING else PrepayPriority.KEEP_PREPAY
                    if (target != o.profile.priority) model.execute(Commands.SetPriority(target))
                })
                Muted(
                    if (keepLiving) "Перерасход покрывается из ближайшей досрочки — деньги на жизнь не уменьшаются, пока есть из чего уменьшить досрочку."
                    else "Как в «Деньгах»: перерасход уменьшает деньги на жизнь в следующих периодах. Досрочка уменьшится сама, только если денег не хватит даже без трат на жизнь.",
                )
            }
        }

        val inStrategy = d.loans.filter { it.loan.strategyOrder != null }
        val others = d.loans.filter { it.loan.strategyOrder == null }
        if (inStrategy.isNotEmpty()) {
            SectionLabel("В стратегии — по очереди")
            CardBox(padding = 12) {
                val firstOpen = inStrategy.firstOrNull { it.closes == null || it.closes!! > today }
                inStrategy.forEachIndexed { i, l ->
                    if (i > 0) Separator()
                    LoanRow(model, o, l, order = i + 1, current = l == firstOpen)
                }
            }
        }
        if (others.isNotEmpty()) {
            SectionLabel(if (inStrategy.isEmpty()) "Кредиты" else "Вне стратегии")
            CardBox(padding = 12) {
                others.forEachIndexed { i, l ->
                    if (i > 0) Separator()
                    LoanRow(model, o, l, order = null, current = false)
                }
            }
        }
        SecondaryButton("Добавить кредит", Modifier.fillMaxWidth()) { model.nav.push(Route.Item(Section.LOANS, null)) }
        Muted("Кредитная карта как резерв появится в следующей версии.", Modifier.padding(bottom = 8.dp), size = 12)
    }
}

@Composable
private fun LoanRow(model: AppModel, o: Overview, l: LoanOutlook, order: Int?, current: Boolean) {
    val loan = l.loan
    Row(
        Modifier.fillMaxWidth().clickable { model.nav.push(Route.Item(Section.LOANS, loan.id)) }.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (order != null) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(order.toString(), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row {
                Text(loan.name, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(loan.balance.rub(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            Muted("Платёж ${loan.payment.rub()}, ${loan.paymentDay}-го · ${rateText(loan.annualRateBp)}" + if (current) " · гасим сейчас" else "")
            val closes = l.closes
            val text = when {
                closes == null -> "Не закроется в горизонте плана"
                closes.yearMonth == o.now.date.yearMonth || closes <= o.now.date.plusDays(62) -> "Последний платёж ${closes.dayMonth()}"
                else -> "Закроется ${closes.yearMonth.inMonth()}"
            } + (l.closesWithout?.takeIf { order != null && it != closes }?.let { " · без досрочки — ${it.yearMonth.inMonth()}" } ?: "")
            Text(text, fontSize = 13.sp, color = if (current) MaterialTheme.colorScheme.primary else extra.muted)
        }
    }
}

/**
 * Ползунок досрочки ближайшего месяца. Стоит на расчётной сумме (сумма стратегии плюс платежи закрытых кредитов очереди);
 * сдвинутый вручную действует только в этом месяце, в следующем снова встаёт на расчёт (решение Виталия).
 */
@Composable
private fun PrepaySlider(model: AppModel, o: Overview, month: YearMonth) {
    val s = o.profile.strategy ?: return
    val computed = s.monthly + Money(o.profile.loans.filter { it.strategyOrder != null && it.balance.isZero }.sumOf { it.payment.minor })
    val override = o.profile.prepayOverrides[month]
    val chosen = override ?: computed
    val max = maxOf(computed.minor * 2, chosen.minor, 100_000L)
    var value by remember(chosen) { mutableStateOf(chosen.minor.toFloat()) }
    val step = 50_000f // 500 ₽
    val shown = Money(((value / step).roundToLong() * step).toLong())
    CardBox {
        Title("Досрочка ${month.inMonth()}")
        Text(shown.rub(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Slider(
            value = value,
            onValueChange = { value = it },
            valueRange = 0f..max.toFloat(),
            onValueChangeFinished = {
                val amount = Money(((value / step).roundToLong() * step).toLong())
                if (amount != chosen) model.execute(Commands.SetPrepayOverride(month, if (amount == computed) null else amount))
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Muted("По расчёту ${computed.rub()}", Modifier.weight(1f))
            if (override != null) LinkText("Вернуть расчёт") { model.execute(Commands.SetPrepayOverride(month, null)) }
        }
        Muted(
            if (override != null) "Выбрано вручную только на этот месяц. В следующем ползунок снова встанет на расчётную сумму."
            else "Сдвиньте, если в этом месяце хотите внести больше или меньше. Со следующего месяца — снова по расчёту.",
        )
    }
}
