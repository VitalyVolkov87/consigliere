package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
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
 * Выбор месяца или части — внутри карточки: нажатие раскрывает список, повторное сворачивает.
 */

/** Что выплата в начале части: «с зарплаты», «с аванса». */
private fun startsWith(now: Now, p: Part): String? {
    val f = now.flows.firstOrNull { it.date == p.start && it.kind == Flow.Kind.INCOME && (it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") || it.title.startsWith("Отпускные")) }
        ?: return null
    return when { f.title.startsWith("Аванс") -> "аванса"; f.title.startsWith("Отпускные") -> "отпускных"; else -> "зарплаты" }
}

private fun partFill(now: Now, i: Int): Float = (now.spent[i].toFloat() / maxOf(1L, now.parts[i].allotted)).coerceIn(0f, 1f)

/**
 * Верхняя карточка (предложение Виталия 13 ноября): показывает месяц или выбранную часть.
 * Нажатие на карточку раскрывает внутри неё выбор «Весь месяц» и частей, повторное — сворачивает.
 * Выбор строки переключает карточку и сворачивает список. «i» открывает «как посчитано».
 */
@Composable
fun TopCard(now: Now, sel: Int?, onPick: (Int?) -> Unit, startOpen: Boolean = false, onInfo: () -> Unit) {
    var open by remember(now.month.ym) { mutableStateOf(startOpen) }
    val m = now.month.ym
    CardBox(radius = 24, padV = 16, padH = 16, gap = 4, onClick = { open = !open }) {
        if (sel == null) {
            val left = when { now.isFuture -> now.monthLife; now.isPast -> now.monthLife - now.spentMonth; else -> now.monthLeft }
            Head(when { now.isFuture -> "Будет на жизнь в ${PREP[m.m - 1]}"; now.isPast -> "Итог ${GEN[m.m - 1]}"; else -> "Осталось на жизнь в ${PREP[m.m - 1]}" }, open, onInfo)
            T("${money(left)} ₽", 42, 800, if (left < 0) C.red else C.text, spacing = (-0.02).em, lines = 1)
            Sub(if (now.isFuture) "делится на ${now.parts.size} ${plural(now.parts.size, "часть", "части", "частей")} по дням"
                else "из ${money(now.monthLife)} · потрачено ${money(now.spentMonth)}" + (if (now.waiting > 0) " · ${money(now.waiting)} ждёт сверки" else ""), size = 14)
            Spacer(Modifier.height(10.dp))
            MonthRibbon(now) { onPick(it); open = false }
        } else {
            val p = now.parts[sel]
            val left = now.partLeft(sel)
            Head(when {
                now.closed(sel) -> if (left >= 0) "Сэкономлено в ${partLong(p)}" else "Перерасход в ${partLong(p)}"
                left < 0 -> "Перерасход до ${dayMonth(p.end)}"
                else -> "Можно потратить до ${dayMonth(p.end)}"
            }, open, onInfo)
            T("${money(kotlin.math.abs(left))} ₽", 42, 800, if (left < 0) C.red else C.text, spacing = (-0.02).em, lines = 1)
            Sub("из ${money(p.allotted)} · потрачено ${money(now.spent[sel])}" + (startsWith(now, p)?.let { " · с $it" } ?: ""), size = 14)
            Spacer(Modifier.height(10.dp))
            PartRibbon(now, sel)
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
            Choice(if (now.isPast) "Весь ${monthLow(m)}" else "Весь ${monthLow(m)}", "${money(now.monthLife)} на жизнь", sel == null, "cal", C.accent) { onPick(null); open = false }
            now.parts.forEachIndexed { i, p ->
                val past = now.closed(i); val over = now.partLeft(i) < 0
                val cur = !now.isPast && !now.isFuture && i == now.partIndex
                val (ic, col) = when { past && over -> "warn" to C.red; past -> "check" to C.green; cur -> "now" to C.accent; else -> "cal" to C.muted }
                val sub = listOfNotNull(if (cur) "сейчас" else null, startsWith(now, p)?.let { "с $it" } ?: if (i == 0) "с начала месяца" else null, days(p.days)).joinToString(" · ")
                val right = when { past -> if (over) money(now.partLeft(i)) else "уложились"; else -> money(if (cur) now.partLeft(i) else p.allotted) }
                Choice(partLong(p), sub, sel == i, ic, col, right, if (over) C.red else if (past) C.green else C.text) { onPick(i); open = false }
            }
        }
    }
}

@Composable
private fun Head(title: String, open: Boolean, onInfo: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        T(title, 14, color = C.muted, lines = 1)
        Ic(if (open) "chevu" else "chevd", C.muted, 14)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onInfo), contentAlignment = Alignment.Center) { Ic("info", C.accent, 18) }
    }
}

@Composable
private fun Choice(title: String, sub: String, on: Boolean, ic: String, col: Color, right: String? = null, rightColor: Color = C.text, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) C.selected else Color.Transparent).clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(tint(col)), contentAlignment = Alignment.Center) { Ic(ic, col, 15, 2.4f) }
        Column(Modifier.weight(1f)) { T(title, 15, if (on) 700 else 600, lines = 1); Sub(sub, size = 12) }
        right?.let { T(it, 14, 700, rightColor, lines = 1) }
        if (on) Ic("check", C.accent, 16, 3f)
    }
}

/** Лента дней части с заливкой потраченного и отметкой «сегодня». */
@Composable
private fun PartRibbon(now: Now, i: Int) {
    val p = now.parts[i]
    val left = now.partLeft(i)
    val live = !now.isPast && !now.isFuture && i == now.partIndex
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
