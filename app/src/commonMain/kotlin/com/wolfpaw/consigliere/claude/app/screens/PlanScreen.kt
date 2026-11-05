package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.amount
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.ScreenTitle
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PlanPeriod

/** «План»: деньги бюджета по периодам на весь горизонт — лентой, таблицей или графиком. */
@Composable
fun PlanScreen(model: AppModel, o: Overview) {
    val nav = model.nav
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenTitle("План", "Деньги на счетах бюджета, до ${o.plan.periods.last().period.end.full()}")
            Segmented(listOf("Лента", "Таблица", "График"), nav.planMode, { nav.planMode = it })
        }
        when (nav.planMode) {
            0 -> PlanFeed(model, o)
            1 -> PlanTable(model, o)
            else -> PlanChart(model, o)
        }
    }
}

private sealed interface FeedItem {
    val key: String

    data class Header(val text: String, override val key: String) : FeedItem
    data class Row(val p: PlanPeriod) : FeedItem {
        override val key get() = p.period.start.toString()
    }
    data class Note(val title: String, val text: String, override val key: String) : FeedItem
}

/** Год пишется, только если он не текущий. */
internal fun Date.short(today: Date): String = if (year == today.year) dayMonth() else full()

/** Движение денег периода одной строкой: «Доход +72 000 · платежи 25 200 · досрочка 20 000». */
internal fun PlanPeriod.flows(): String = buildList {
    if (isCurrent) add("осталось ${living.amount()}")
    if (!income.isZero) add("доход +${income.amount()}")
    if (!payments.isZero) add("платежи ${payments.amount()}")
    if (!prepay.isZero) add("досрочка ${prepay.amount()}")
    if (!savings.isZero) add("накопления ${savings.amount()}")
}.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { "Без операций" }

@Composable
private fun PlanFeed(model: AppModel, o: Overview) {
    val today = o.now.date
    val feed = remember(o.plan) {
        val plan = o.plan
        buildList<FeedItem> {
            plan.segments.forEachIndexed { k, s ->
                val last = k == plan.segments.lastIndex
                val range = when {
                    k == 0 -> "до ${s.to.end.short(today)}"
                    last -> "с ${s.from.start.short(today)}"
                    else -> "с ${s.from.start.short(today)} по ${s.to.end.short(today)}"
                }
                add(FeedItem.Header("${s.monthlyLiving.rub()} в месяц — $range", "h$k"))
                plan.periods.filter { (k == 0 && it.isCurrent) || (it.period >= s.from && it.period <= s.to) }.forEach { add(FeedItem.Row(it)) }
                if (k == 0 && !last) {
                    val binding = plan.periods.firstOrNull { it.period == s.to }
                    if (binding != null) add(
                        FeedItem.Note(
                            "Узкое место — ${binding.minimumDate.short(today)}",
                            "В этот день денег меньше всего. Если тратить больше ${s.monthlyLiving.rub()} в месяц, к нему на счетах будет минус. " +
                                "Дальше уровень считается заново — с ${plan.segments[1].monthlyLiving.rub()} в месяц.",
                            "n$k",
                        ),
                    )
                }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(feed, key = { it.key }) { item ->
            when (item) {
                is FeedItem.Header -> Text(
                    item.text, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground,
                )
                is FeedItem.Row -> FeedRow(item.p) { model.nav.push(Route.PeriodDetail(item.p.period.start)) }
                is FeedItem.Note -> Column(
                    Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(16.dp)).background(extra.warningBg).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = extra.warningInk)
                    Text(item.text, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun FeedRow(p: PlanPeriod, onClick: () -> Unit) {
    val bg = when {
        p.isCurrent -> extra.nowBg
        p.isBindingPoint -> extra.warningBg
        else -> Color.Transparent
    }
    Row(
        Modifier.fillMaxWidth().background(bg).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.period.title(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                if (p.isCurrent) Badge("сейчас", MaterialTheme.colorScheme.primary)
                if (p.isBindingPoint) Badge("узкое место", extra.warningInk)
            }
            Muted(p.flows(), size = 12)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(p.living.amount(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
            Text("на конец ${p.end.amount()}", fontSize = 12.sp,
                fontWeight = if (p.isBindingPoint) FontWeight.Bold else FontWeight.Normal,
                color = if (p.isBindingPoint) extra.warningInk else extra.muted)
        }
    }
}

@Composable
internal fun Badge(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}
