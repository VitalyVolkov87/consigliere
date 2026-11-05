package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.EntryKind
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.describe
import com.wolfpaw.consigliere.claude.app.hm
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.plural
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.removedLabel
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signed
import com.wolfpaw.consigliere.claude.app.subtitle
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.Ring
import com.wolfpaw.consigliere.claude.app.ui.ScreenColumn
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.WarningCard
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.app.weekday
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.store.Commands

/** «Сейчас»: сколько можно тратить до конца периода, что спишется в ближайшие дни, что сделать. */
@Composable
fun NowScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val period = o.current
    val profile = o.profile
    val daysLeft = period.end - today + 1
    val remaining = o.remaining
    val overspent = remaining.isNegative

    ScreenColumn {
        Column(Modifier.padding(top = 8.dp)) {
            Text("${today.dayMonth()}, ${today.weekday()}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Muted("Период ${period.start.day}–${period.end.dayMonth()} · день ${today - period.start + 1} из ${period.days}", size = 14)
        }

        CardBox(padding = 20) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val fraction = if (o.allocated.minor <= 0) 0f else (remaining.minor.toFloat() / o.allocated.minor).coerceIn(0f, 1f)
                Ring(
                    fraction = if (overspent) 1f else fraction,
                    color = if (overspent) extra.overspend else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(212.dp),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Muted("На жизнь в этом периоде", size = 13)
                    Text(
                        (if (overspent) -remaining else remaining).rub(),
                        fontSize = 32.sp, fontWeight = FontWeight.Bold,
                        color = if (overspent) extra.overspend else MaterialTheme.colorScheme.onSurface,
                    )
                    Muted(if (overspent) "перерасход" else "осталось", size = 14)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("Выделено", o.allocated.rub())
                Stat("Потрачено", o.consumed.total.rub())
                Stat("Осталось дней", daysLeft.toString())
            }
            if (!overspent && daysLeft > 0 && remaining.minor > 0) {
                Muted("Примерно ${Money(remaining.minor / daysLeft).rub()} в день до ${period.end.dayMonth()}", Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            LinkText("Как посчитано") { model.nav.push(Route.Explain) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Записать трату", Modifier.weight(1f), icon = Icons.Plus) { model.nav.push(Route.Entry(EntryKind.SPENDING)) }
            SecondaryButton("Ввести остатки", Modifier.weight(1f)) { model.nav.push(Route.Balances) }
        }

        if (overspent) {
            val binding = o.plan.segments.firstOrNull()?.to?.end
            WarningCard(
                "Перерасход ${(-remaining).rub()} уже учтён в плане: " +
                    (if (profile.priority == PrepayPriority.KEEP_LIVING) "он покрывается из ближайшей досрочки."
                    else "на жизнь в следующих периодах будет меньше" + (binding?.let { " до ${it.dayMonth()}" } ?: "") + "."),
            )
        }

        // Советы о переводах: счёт уйдёт в минус в день платежа, хотя денег в целом хватает.
        o.liquidity.advice.filter { it.date <= today.plusDays(3) }.forEach { a ->
            val reason = a.reasons.firstOrNull()
            val why = reason?.let { " — ${it.date.relative(today)} ${it.title()} ${it.amount.rub()}" } ?: ""
            val now = a.date <= today
            WarningCard(
                (if (now) "Сегодня" else a.date.relative(today).replaceFirstChar { it.uppercase() }) +
                    " переведите ${a.amount.rub()} с ${profile.quoted(a.from)} на ${profile.quoted(a.to)}$why: иначе на счёте не хватит денег.",
                action = if (now) "Перевёл ${a.amount.rub()}" else null,
            ) {
                val id = model.newId("t")
                model.execute(Commands.AddFact(Transfer(id, model.now(), a.amount, a.from, a.to), "Записан перевод ${a.amount.rub()}"))
            }
        }

        val upcoming = o.plan.periods.asSequence().flatMap { it.events }
            .filter { it.date <= today.plusDays(14) && !it.amount.isZero }.take(8).toList()
        if (upcoming.isNotEmpty()) {
            SectionLabel("Ближайшие операции")
            CardBox(padding = 12) {
                upcoming.forEachIndexed { i, e ->
                    if (i > 0) Separator()
                    OperationRow(
                        badge = { DateBadge(e.date.day, e.date.monthShort()) },
                        title = e.title(),
                        subtitle = e.subtitle(profile),
                        amount = e.signed(),
                        amountColor = if (e.kind == EventKind.INCOME) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        o.plan.periods.getOrNull(1)?.let { next ->
            CardBox {
                Title("Следующий период — с ${next.period.start.dayMonth()}")
                Muted("На жизнь ${next.living.rub()} за ${plural(next.period.days, "день", "дня", "дней")}. Сумма закрепится в первый день периода.")
            }
        }

        val records = remember(budget.facts, period) {
            budget.facts.filter { it !is Snapshot && it.at.date >= period.start && it.at.date <= period.end }.sortedByDescending { it.at }
        }
        if (records.isNotEmpty()) {
            SectionLabel("Записи периода")
            CardBox(padding = 12) {
                records.forEachIndexed { i, f ->
                    if (i > 0) Separator()
                    val (title, sub) = f.describe(profile)
                    OperationRow(
                        badge = null,
                        title = title,
                        subtitle = "${f.at.date.relative(today)}, ${f.at.hm()} · $sub",
                        amount = f.signed(),
                        onClick = { model.nav.push(Route.Entry(kindOf(f), editId = f.id)) },
                        trailing = {
                            IconButton(onClick = { model.execute(Commands.RemoveFact(f.id, f.removedLabel())) }) {
                                Icon(Icons.Close, "Удалить", Modifier.size(18.dp), tint = extra.muted)
                            }
                        },
                    )
                }
            }
        }

        val lastSnapshot = remember(budget.facts) { budget.facts.filterIsInstance<Snapshot>().maxByOrNull { it.at } }
        Muted(
            lastSnapshot?.let { "Остатки введены ${it.at.date.relative(today)} в ${it.at.hm()}" }
                ?: "Остатки ещё не вводились — введите, когда удобно сверить",
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Muted(label, size = 12)
    }
}
