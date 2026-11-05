package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signed
import com.wolfpaw.consigliere.claude.app.subtitle
import com.wolfpaw.consigliere.claude.app.thousands
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PlanView

/** График на весь срок: долги и накопления, сумма на жизнь в месяц, вехи. */
@Composable
internal fun PlanChart(model: AppModel, o: Overview) {
    val plan = o.plan
    val view = remember(plan) { PlanView(plan, o.profile) }
    val capital = remember(view) { view.capital(o.ledger.balances) }
    val milestones = remember(view) { view.milestones() }
    var selected by remember(plan) { mutableStateOf<Int?>(null) }
    val periods = plan.periods

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardBox {
            Title("Долги и накопления, тыс. ₽")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend("Долги", extra.debt)
                Legend("Накопления", extra.savings)
            }
            val measurer = rememberTextMeasurer()
            val debt = extra.debt
            val savings = extra.savings
            val grid = extra.line
            val muted = extra.muted
            val ink = MaterialTheme.colorScheme.onSurface
            Canvas(
                Modifier.fillMaxWidth().height(200.dp)
                    .pointerInput(periods) { detectTapGestures(onTap = { selected = indexAt(it.x, size.width.toFloat(), periods.size) }) }
                    .pointerInput(periods) {
                        detectHorizontalDragGestures { change, _ -> selected = indexAt(change.position.x, size.width.toFloat(), periods.size) }
                    },
            ) {
                val bottom = size.height - 20.dp.toPx()
                val x0 = periods.first().period.start.epochDay
                val x1 = periods.last().period.end.epochDay
                val maxValue = maxOf(periods.maxOf { it.debtEnd.minor }, capital.maxOf { it.second.minor }, 1L).toFloat() * 1.08f
                fun x(d: Date) = (d.epochDay - x0).toFloat() / (x1 - x0).coerceAtLeast(1) * size.width
                fun y(v: Long) = bottom - v / maxValue * bottom

                for (k in 1..3) {
                    val gy = bottom * k / 4f
                    drawLine(grid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                }
                drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.5f)

                val area = Path().apply {
                    moveTo(x(periods.first().period.start), bottom)
                    periods.forEach { lineTo(x(it.period.end), y(it.debtEnd.minor)) }
                    lineTo(x(periods.last().period.end), bottom)
                    close()
                }
                drawPath(area, debt.copy(alpha = 0.16f))
                val debtLine = Path().apply {
                    periods.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.period.start), y(p.debtEnd.minor)) else lineTo(x(p.period.end), y(p.debtEnd.minor)) }
                }
                drawPath(debtLine, debt, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                val capLine = Path().apply {
                    capital.forEachIndexed { i, (d, v) -> if (i == 0) moveTo(x(periods.first().period.start), y(v.minor)) else lineTo(x(d), y(v.minor)) }
                }
                drawPath(capLine, savings, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                yearTicks(measurer, periods.first().period.start, periods.last().period.end, ::x, bottom, muted)
                drawText(measurer, (maxValue / 100_000f).toInt().toString(), Offset(4f, 0f), TextStyle(fontSize = 10.sp, color = muted))

                selected?.let { i ->
                    val p = periods.getOrNull(i) ?: return@let
                    val sx = x(p.period.end)
                    drawLine(ink.copy(alpha = 0.5f), Offset(sx, 0f), Offset(sx, bottom), strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    drawCircle(debt, 5.dp.toPx(), Offset(sx, y(p.debtEnd.minor)))
                    drawCircle(savings, 5.dp.toPx(), Offset(sx, y(capital[i].second.minor)))
                }
            }
            val i = selected
            val p = i?.let { periods.getOrNull(it) }
            if (p == null || i == null) {
                Muted("Нажмите на график или ведите по нему пальцем — покажу месяц.")
            } else {
                Text(p.period.title() + " ${p.period.start.year}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Line("Долги", "${p.debtEnd.thousands()} тыс. ₽", valueColor = extra.debt)
                Line("Накопления", "${capital[i].second.thousands()} тыс. ₽", valueColor = extra.savings)
                Line("На жизнь в периоде", p.living.rub())
                LinkText("Открыть период") { model.nav.push(Route.PeriodDetail(p.period.start)) }
            }
            val crossing = remember(capital) {
                periods.indices.firstOrNull { capital[it].second.minor > periods[it].debtEnd.minor && periods[it].debtEnd.minor > 0 }
            }
            if (crossing != null && crossing > 0) Muted("${periods[crossing].period.month.let { "${it.year}" }}: накопления станут больше долгов.")
        }

        CardBox {
            Title("На жизнь в месяц, тыс. ₽")
            val measurer = rememberTextMeasurer()
            val color = MaterialTheme.colorScheme.primary
            val muted = extra.muted
            val grid = extra.line
            val segments = plan.segments
            Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                if (segments.isEmpty()) return@Canvas
                val bottom = size.height - 20.dp.toPx()
                val x0 = segments.first().from.start.epochDay
                val x1 = segments.last().to.end.epochDay
                val maxV = segments.maxOf { it.monthlyLiving.minor }.toFloat() * 1.15f
                val minV = segments.minOf { it.monthlyLiving.minor }.toFloat() * 0.7f
                fun x(d: Date) = (d.epochDay - x0).toFloat() / (x1 - x0).coerceAtLeast(1) * size.width
                fun y(v: Long) = bottom - (v - minV) / (maxV - minV).coerceAtLeast(1f) * bottom
                drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.5f)
                val path = Path()
                segments.forEachIndexed { k, s ->
                    val yy = y(s.monthlyLiving.minor)
                    if (k == 0) path.moveTo(x(s.from.start), yy) else path.lineTo(x(s.from.start), yy)
                    path.lineTo(x(s.to.end), yy)
                }
                drawPath(path, color, style = Stroke(2.5f.dp.toPx(), join = StrokeJoin.Round))
                val firstLabel = segments.first().monthlyLiving.thousands()
                drawText(measurer, firstLabel, Offset(0f, y(segments.first().monthlyLiving.minor) - 16.dp.toPx()), TextStyle(fontSize = 11.sp, color = muted))
                val last = segments.last()
                val lastLayout = measurer.measure(last.monthlyLiving.thousands(), TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color))
                drawText(lastLayout, topLeft = Offset(size.width - lastLayout.size.width, y(last.monthlyLiving.minor) - 16.dp.toPx()))
                yearTicks(measurer, segments.first().from.start, last.to.end, ::x, bottom, muted)
            }
        }

        if (milestones.isNotEmpty()) {
            CardBox {
                Title("Вехи")
                milestones.take(12).forEachIndexed { k, m ->
                    if (k > 0) Separator()
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(m.date.full(), Modifier.width(118.dp), fontSize = 13.sp, color = extra.muted)
                        Text(
                            m.loanName?.let { "Закроется $it" } ?: "На жизнь ${m.level?.rub()} в месяц",
                            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun indexAt(x: Float, width: Float, count: Int): Int = ((x / width.coerceAtLeast(1f)) * count).toInt().coerceIn(0, count - 1)

/** Подписи лет под осью: не чаще, чем помещаются. */
private fun DrawScope.yearTicks(measurer: TextMeasurer, from: Date, to: Date, x: (Date) -> Float, bottom: Float, color: Color) {
    val years = (from.year + 1)..to.year
    if (years.isEmpty()) return
    val step = maxOf(1, (years.count() + 4) / 5)
    for (year in years) {
        if ((year - years.first) % step != 0) continue
        val px = x(Date.of(year, 1, 1))
        drawLine(color.copy(alpha = 0.4f), Offset(px, bottom), Offset(px, bottom + 4.dp.toPx()), strokeWidth = 1f)
        val layout = measurer.measure(year.toString(), TextStyle(fontSize = 10.sp, color = color))
        val left = (px - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
        drawText(layout, topLeft = Offset(left, bottom + 5.dp.toPx()))
    }
}

@Composable
private fun Legend(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text, fontSize = 12.sp, color = extra.muted)
    }
}

/** Период подробно: деньги на начало, отложенное на жизнь, операции по дням и сколько свободно после каждой. */
@Composable
fun PeriodDetailScreen(model: AppModel, o: Overview, start: Date) {
    val p = o.plan.periods.firstOrNull { it.period.start == start }
    Column(Modifier.fillMaxSize()) {
        SubHeader(p?.period?.title()?.let { "$it ${start.year}" } ?: "Период", p?.let { o.plan.levelAt(it.period)?.let { l -> "${l.rub()} в месяц на жизнь" } },
            onBack = { model.nav.pop() })
        if (p == null) {
            Muted("Этот период уже прошёл или вне плана.", Modifier.padding(16.dp))
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardBox {
                Line(if (p.isCurrent) "Деньги бюджета сейчас" else "На начало периода", p.start.rub())
                Line(if (p.isCurrent) "Ещё на жизнь до конца периода" else "На жизнь, отложено с первого дня", "−" + p.living.rub())
                if (!p.income.isZero) Line("Доходы", "+" + p.income.rub(), valueColor = MaterialTheme.colorScheme.primary)
                if (!p.payments.isZero) Line("Платежи", "−" + p.payments.rub())
                if (!p.prepay.isZero) Line("Досрочка", "−" + p.prepay.rub())
                if (!p.savings.isZero) Line("В накопления", "−" + p.savings.rub())
                Separator()
                Line("На конец", p.end.rub(), bold = true)
                Line("Меньше всего", "${p.minimum.rub()} · ${p.minimumDate.dayMonth()}",
                    valueColor = if (p.isBindingPoint) extra.warningInk else Color.Unspecified)
                Line("Долги на конец", p.debtEnd.rub())
                if (p.isBindingPoint) Muted("Узкое место: денег впритык. Тратить больше нельзя — не хватит на платежи.")
            }
            o.plan.prepayCuts[p.period.month]?.let { (was, now) ->
                CardBox { Muted("Досрочка в этом месяце уменьшена: ${was.rub()} → ${now.rub()}, чтобы хватило на платежи и жизнь.") }
            }
            SectionLabel("Операции по дням")
            if (p.events.isEmpty()) {
                Muted("Плановых операций нет.")
            } else {
                CardBox(padding = 12) {
                    val firstDay = if (p.isCurrent) o.now.date else p.period.start
                    var free = p.start.minor - p.living.minor
                    p.events.groupBy { it.date }.entries.sortedBy { it.key }.forEachIndexed { k, (date, events) ->
                        if (k > 0) Separator()
                        free += events.sumOf { it.budgetDelta }
                        events.forEachIndexed { j, e ->
                            val badge: @Composable () -> Unit =
                                if (j == 0) {
                                    { DateBadge(date.day, date.monthShort(), highlight = date == firstDay) }
                                } else {
                                    { Spacer(Modifier.width(44.dp)) }
                                }
                            OperationRow(
                                badge = badge,
                                title = e.title(),
                                subtitle = e.subtitle(o.profile),
                                amount = e.signed(),
                                amountColor = if (e.kind == EventKind.INCOME) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Muted("Свободно после: ${Money(free).rub()}", Modifier.padding(start = 56.dp, bottom = 4.dp), size = 12)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
