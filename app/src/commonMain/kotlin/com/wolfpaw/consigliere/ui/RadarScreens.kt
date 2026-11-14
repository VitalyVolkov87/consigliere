package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

private fun riskIcon(k: String) = when (k) { "short", "minus", "savings" -> "warn"; "move" -> "swap"; "grace" -> "card"; "stale" -> "check"; else -> "lock" }
private fun riskColor(k: String) = when (k) { "short", "minus" -> C.red; "move", "savings" -> C.amber; else -> C.accent }

/** Короткая карточка радара на «Сейчас»: самое важное предупреждение и сколько ещё. Без предупреждений не видна. */
@Composable
fun RadarCard(risks: List<Risk>, onOpen: () -> Unit) {
    if (risks.isEmpty()) return
    val r = risks.first()
    CardBox(bg = if (r.kind == "short" || r.kind == "minus") C.redBg else C.surface, gap = 4, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic(riskIcon(r.kind), riskColor(r.kind), 18)
            T(r.title + (r.date?.let { " · ${dayMonth(it)}" } ?: ""), 15, 700, modifier = Modifier.weight(1f), lines = 1)
            if (risks.size > 1) Tag("ещё ${risks.size - 1}", C.muted, C.raised)
            Ic("chev", C.faint, 16)
        }
        Sub(r.action, size = 13)
    }
}

/**
 * Радар (экран 3.29 из предложений ChatGPT): все предупреждения и деньги по дням на два месяца вперёд.
 * Каждое предупреждение — дата, сумма, причина и действие; советов «от себя» нет.
 */
@Composable
fun RadarSheet(model: AppModel, onClose: () -> Unit, onAction: (String) -> Unit) {
    val e = model.engine
    val today = model.today
    val risks = remember(model.profile) { Radar.risks(e, today, model.profile.reconciledAt, model.profile.backupAt) }
    val days = remember(model.profile) { Radar.cash(e, today) }
    Sheet(onClose, height = 780) {
        H1("Радар")
        Sub("Риски по правилам плана: дата, сумма, причина и что сделать.")
        if (risks.isEmpty()) Note("Рисков не видно: денег на счетах хватает каждый день, план сходится.", "ok")
        risks.forEach { r ->
            CardBox(bg = C.bg, gap = 6) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ic(riskIcon(r.kind), riskColor(r.kind), 18)
                    T(r.title, 15, 700, modifier = Modifier.weight(1f))
                    if (r.amount > 0) T("${money(r.amount)} ₽", 15, 700, riskColor(r.kind))
                }
                Sub(r.reason, size = 13)
                T(r.action, 13, color = C.soft)
                val btn = when (r.kind) { "move" -> "Перевести"; "grace" -> "Внести"; "stale" -> "Сверить остатки"; "backup" -> "Сохранить копию"; else -> null }
                if (btn != null) Row { Btn2(btn, height = 40, size = 14) { onAction(r.kind) } }
            }
        }
        if (days.isNotEmpty()) {
            Lbl("СВОИ ДЕНЬГИ ПО ДНЯМ, ПРОГНОЗ")
            CashChart(days, today)
            Sub("Только доходы и платежи по графику, в свои даты. Деньги на жизнь не вычитаются: тратить их можно когда угодно, лишь бы хватило на платежи.", size = 12)
        }
    }
}

@Composable
private fun CashChart(days: List<DayCash>, today: Date) {
    val vals = days.map { it.own }
    val hi = maxOf(vals.max(), 1L); val lo = minOf(vals.min(), 0L)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val w = size.width; val h = size.height
            fun x(i: Int) = w * i / (vals.size - 1).coerceAtLeast(1)
            fun y(v: Long) = h * (hi - v).toFloat() / (hi - lo).toFloat()
            // Ноль — пунктиром, начало каждого месяца — тонкой чертой.
            drawLine(C.line2, Offset(0f, y(0)), Offset(w, y(0)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            days.forEachIndexed { i, d -> if (d.date.d == 1) drawLine(C.line, Offset(x(i), 0f), Offset(x(i), h), 2f) }
            val path = Path()
            vals.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
            drawPath(path, C.accent, style = Stroke(4f))
            vals.forEachIndexed { i, v -> if (v < 0) drawCircle(C.red, 5f, Offset(x(i), y(v))) }
        }
        Row(Modifier.fillMaxWidth()) {
            Sub(dayMonth(days.first().date), size = 11); Spacer(Modifier.weight(1f))
            Sub("меньше всего ${money(vals.min())} ₽ · ${dayMonth(days[vals.indexOf(vals.min())].date)}", size = 11); Spacer(Modifier.weight(1f))
            Sub(dayMonth(days.last().date), size = 11)
        }
    }
}
