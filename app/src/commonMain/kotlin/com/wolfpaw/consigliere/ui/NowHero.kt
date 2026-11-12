package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.wolfpaw.consigliere.core.*

/*
 * Верх «Сейчас» (переделано после отзыва 13 ноября).
 * Месяц: одна карточка — сколько осталось и лента месяца, где каждая часть залита тем, что в ней уже потрачено.
 * Части — строками списка под карточкой: в строку помещается любая часть, даже в один день, и никакие подписи не налезают.
 * Часть открывается нажатием на строку или на её отрезок ленты, назад — «‹ Весь ноябрь».
 */

/** Что выплата в начале части: «с зарплаты», «с аванса». */
private fun startsWith(now: Now, p: Part): String? {
    val f = now.flows.firstOrNull { it.date == p.start && it.kind == Flow.Kind.INCOME && (it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") || it.title.startsWith("Отпускные")) }
        ?: return null
    return when { f.title.startsWith("Аванс") -> "аванса"; f.title.startsWith("Отпускные") -> "отпускных"; else -> "зарплаты" }
}

private fun partFill(now: Now, i: Int): Float = (now.spent[i].toFloat() / maxOf(1L, now.parts[i].allotted)).coerceIn(0f, 1f)

@Composable
fun MonthHero(now: Now, onInfo: () -> Unit, onPart: (Int) -> Unit) {
    val m = now.month.ym
    val left = when { now.isFuture -> now.monthLife; now.isPast -> now.monthLife - now.spentMonth; else -> now.monthLeft }
    CardBox(radius = 24, padV = 16, padH = 16, gap = 4) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onInfo), verticalAlignment = Alignment.CenterVertically) {
            T(when { now.isFuture -> "Будет на жизнь в ${PREP[m.m - 1]}"; now.isPast -> "Итог ${GEN[m.m - 1]}"; else -> "Осталось на жизнь в ${PREP[m.m - 1]}" }, 14, color = C.muted, modifier = Modifier.weight(1f))
            Ic("info", C.accent, 18)
        }
        T("${money(left)} ₽", 42, 800, if (left < 0) C.red else C.text, Modifier.clickable(onClick = onInfo), spacing = (-0.02).em, lines = 1)
        Sub(when {
            now.isFuture -> "делится на ${now.parts.size} ${plural(now.parts.size, "часть", "части", "частей")} по дням"
            else -> "из ${money(now.monthLife)} · потрачено ${money(now.spentMonth)}"
        }, size = 14)
        Spacer(Modifier.height(10.dp))
        MonthRibbon(now, onPart)
    }
}

/**
 * Лента месяца: отрезки частей в настоящем масштабе. Прошлая часть залита полностью: зелёным, если уложились,
 * красным — если перерасход. Текущая залита на потраченную долю, над ней треугольник «сегодня».
 * Под лентой — числа, с которых начинаются части; слишком близкие не пишутся, они есть в списке.
 */
@Composable
private fun MonthRibbon(now: Now, onPart: (Int) -> Unit) {
    val ym = now.month.ym
    val n = ym.days
    val live = !now.isPast && !now.isFuture
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val w = maxWidth
        fun x(day0: Float): Dp = w * (day0 / n)
        Column {
            Box(Modifier.fillMaxWidth().height(26.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val y = 16.dp.toPx(); val h = 10.dp.toPx(); val gap = 3.dp.toPx()
                    fun px(day0: Float) = size.width * day0 / n
                    now.parts.forEachIndexed { i, p ->
                        val x0 = px(p.start.d - 1f) + if (i > 0) gap / 2 else 0f
                        val x1 = px(p.end.d.toFloat()) - if (i < now.parts.lastIndex) gap / 2 else 0f
                        val wd = maxOf(3f, x1 - x0)
                        drawRoundRect(C.raised2, Offset(x0, y - h / 2), Size(wd, h), CornerRadius(h / 2))
                        val over = now.partLeft(i) < 0
                        val (fill, color) = when {
                            now.closed(i) -> 1f to if (over) C.red else C.green.copy(alpha = .75f)
                            live && i == now.partIndex -> partFill(now, i) to if (over) C.red else C.accent
                            else -> 0f to Color.Transparent
                        }
                        if (fill > 0f) drawRoundRect(color, Offset(x0, y - h / 2), Size(maxOf(h, wd * fill), h), CornerRadius(h / 2))
                    }
                    if (live) {
                        val tx = px(now.today.d - 0.5f)
                        val tri = Path().apply { moveTo(tx - 6.dp.toPx(), 0f); lineTo(tx + 6.dp.toPx(), 0f); lineTo(tx, 7.dp.toPx()); close() }
                        drawPath(tri, C.text)
                    }
                }
                // Нажатие на отрезок открывает часть.
                Row(Modifier.matchParentSize()) {
                    now.parts.forEachIndexed { i, p -> Box(Modifier.weight(p.days.toFloat()).fillMaxHeight().clickable { onPart(i) }) }
                }
            }
            Box(Modifier.fillMaxWidth().height(16.dp)) {
                var lastEnd = (-100).dp
                now.parts.forEach { p ->
                    val at = x(p.start.d - 1f)
                    if (at - lastEnd >= 6.dp) {
                        val label = "${p.start.d}"
                        T(label, 11, 600, C.muted, Modifier.offset(x = at.coerceAtMost(w - 20.dp)), lines = 1)
                        lastEnd = at + 18.dp
                    }
                }
                T("${n}", 11, 600, C.faint, Modifier.align(Alignment.CenterEnd), lines = 1)
            }
        }
    }
}

/** Части месяца строками: состояние, с какой выплаты начинается, сколько осталось и полоска потраченного. */
@Composable
fun PeriodList(now: Now, onPick: (Int) -> Unit) {
    val live = !now.isPast && !now.isFuture
    CardBox(gap = 0, padV = 4, padH = 14, radius = 20) {
        now.parts.forEachIndexed { i, p ->
            val past = now.closed(i)
            val cur = live && i == now.partIndex
            val left = now.partLeft(i)
            val over = left < 0
            Column(Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val (ic, col) = when { past && over -> "warn" to C.red; past -> "check" to C.green; cur -> "now" to C.accent; else -> "cal" to C.muted }
                    Box(Modifier.size(36.dp).clip(CircleShape).background(tint(col)), contentAlignment = Alignment.Center) { Ic(ic, col, 18, 2.4f) }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            T(partLong(p), 15, if (cur) 700 else 600, lines = 1)
                            if (cur) Tag("сейчас", C.accent, C.selected)
                        }
                        val from = startsWith(now, p)?.let { "с $it" } ?: if (i == 0) "с начала месяца" else null
                        Sub(listOfNotNull(from, days(p.days)).joinToString(" · "), size = 12)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        when {
                            past -> { T(if (over) money(left) else "уложились", 15, 700, if (over) C.red else C.green, lines = 1); Sub("${money(now.spent[i])} из ${money(p.allotted)}", size = 12) }
                            cur -> { T(money(left), 17, 800, if (over) C.red else C.text, lines = 1); Sub("из ${money(p.allotted)}", size = 12) }
                            else -> { T(money(p.allotted), 15, 700, C.soft, lines = 1); Sub("на жизнь", size = 12) }
                        }
                    }
                }
                if (past || cur) Box(Modifier.padding(start = 48.dp, top = 8.dp)) {
                    Bar(partFill(now, i), if (over) C.red else if (past) C.green.copy(alpha = .75f) else C.accent, 4)
                }
            }
            if (i < now.parts.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 48.dp).height(1.dp).background(C.line))
        }
    }
}

/** Возврат из части к месяцу. */
@Composable
fun BackToMonth(ym: YearMonth, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(C.raised).clickable(onClick = onClick).padding(start = 8.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Ic("back", C.text, 16); T("Весь ${monthLow(ym)}", 14, 600)
    }
}

/** Часть месяца: сколько можно потратить до её конца и лента её дней. */
@Composable
fun PeriodHero(now: Now, i: Int, onInfo: () -> Unit) {
    val p = now.parts[i]
    val left = now.partLeft(i)
    val live = !now.isPast && !now.isFuture && i == now.partIndex
    CardBox(radius = 24, padV = 16, padH = 16, gap = 4, onClick = onInfo) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(when {
                now.closed(i) -> if (left >= 0) "Сэкономлено в ${partLong(p)}" else "Перерасход в ${partLong(p)}"
                left < 0 -> "Перерасход до ${dayMonth(p.end)}"
                else -> "Можно потратить до ${dayMonth(p.end)}"
            }, 14, color = C.muted, modifier = Modifier.weight(1f))
            Ic("info", C.accent, 18)
        }
        T("${money(kotlin.math.abs(left))} ₽", 42, 800, if (left < 0) C.red else C.text, spacing = (-0.02).em, lines = 1)
        Sub("из ${money(p.allotted)} · потрачено ${money(now.spent[i])}" + (startsWith(now, p)?.let { " · начинается с $it" } ?: ""), size = 14)
        Spacer(Modifier.height(10.dp))
        val fill = partFill(now, i)
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val y = 16.dp.toPx(); val h = 10.dp.toPx()
            drawRoundRect(C.raised2, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
            val c = when { left < 0 -> C.red; now.closed(i) -> C.green.copy(alpha = .75f); else -> C.accent }
            if (fill > 0f) drawRoundRect(c, Offset(0f, y - h / 2), Size(maxOf(h, size.width * fill), h), CornerRadius(h / 2))
            if (live) {
                val tx = size.width * (now.today.epochDay - p.start.epochDay + 0.5f) / p.days
                val tri = Path().apply { moveTo(tx - 6.dp.toPx(), 0f); lineTo(tx + 6.dp.toPx(), 0f); lineTo(tx, 7.dp.toPx()); close() }
                drawPath(tri, C.text)
            }
        }
        if (p.days > 1) Row(Modifier.fillMaxWidth()) {
            Sub(dayMonth(p.start), size = 11)
            Spacer(Modifier.weight(1f))
            if (live) { T("сегодня ${now.today.d}", 11, 600, C.text); Spacer(Modifier.weight(1f)) }
            Sub(dayMonth(p.end), size = 11)
        }
    }
}

/**
 * Нижняя полоса «Можно расплатиться сейчас» (FIN-PAY-NOW): одна сумма и полоса из двух частей —
 * свои деньги и свободный лимит кредиток. Накопления и долг — в раскрытом списке счетов.
 */
@Composable
fun PayStrip(now: Now, onClick: () -> Unit) {
    val own = maxOf(0L, now.ownMoney); val credit = maxOf(0L, now.freeCredit)
    val total = maxOf(1L, own + credit)
    Column(Modifier.fillMaxWidth().background(C.surface)) {
        Divider()
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Можно расплатиться", 14, color = C.muted, modifier = Modifier.weight(1f))
                    T("${money(now.canPayNow)} ₽", 18, 800)
                }
                Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.raised2)) {
                    if (own > 0) Box(Modifier.weight(own.toFloat() / total).fillMaxHeight().background(C.green))
                    if (own > 0 && credit > 0) Spacer(Modifier.width(2.dp))
                    if (credit > 0) Box(Modifier.weight(credit.toFloat() / total).fillMaxHeight().background(C.accent.copy(alpha = .55f)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Dot(C.green, 8); T("свои ${money(now.ownMoney)}", 12, 600, C.soft, lines = 1) }
                    if (now.accounts.any { it.kind == Account.Kind.CARD }) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dot(C.accent.copy(alpha = .55f), 8); T("кредитка ${money(now.freeCredit)}", 12, 600, C.soft, lines = 1)
                    }
                }
            }
            Ic("chevu", C.muted, 20)
        }
    }
}
