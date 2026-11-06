package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

/**
 * Сверка остатков (макеты Reconcile1–5, FIN-RECONCILE): ввести, сколько на счетах → разобрать разницу своих денег → итог.
 * Разница накоплений и кредиток записывается «Сверкой» и на деньги на жизнь не влияет.
 */
@Composable
fun ReconcileSheet(model: AppModel, now: Now, onClose: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    val values = remember { mutableStateMapOf<String, String>() }
    var withdraw by remember { mutableStateOf(true) }
    var rest by remember { mutableStateOf("spend") }
    var result by remember { mutableStateOf<List<Pair<String, Kop>>>(emptyList()) }
    val leftBefore = remember { now.partLeft(now.partIndex) }
    val r = model.profile.reconciledAt
    fun shown(a: Account) = if (a.kind == Account.Kind.CARD) -a.balance else a.balance
    fun actual(a: Account): Kop? = values[a.name]?.let { parseRub(it.replace(" ", "")) }?.let { if (a.kind == Account.Kind.CARD) -it else it }
    fun diff(a: Account) = actual(a)?.let { it - a.balance } ?: 0L
    val own = now.accounts.filter { it.kind == Account.Kind.OWN }
    val ownDiff = own.sumOf { diff(it) }
    val minus = own.filter { diff(it) < 0 }.minByOrNull { diff(it) }
    val plus = own.filter { diff(it) > 0 }.maxByOrNull { diff(it) }
    val moved = if (minus != null && plus != null) minOf(-diff(minus), diff(plus)) else 0L
    Sheet(onClose) {
        when (step) {
            0 -> {
                Column { H1("Сверить остатки"); Sub("сколько денег сейчас — в приложении банка и в кошельке") }
                listOf("СВОИ ДЕНЬГИ" to Account.Kind.OWN, "НАКОПЛЕНИЯ" to Account.Kind.SAVINGS, "КРЕДИТНЫЕ КАРТЫ · ДОЛГ" to Account.Kind.CARD).forEach { (label, kind) ->
                    val list = now.accounts.filter { it.kind == kind }
                    if (list.isEmpty()) return@forEach
                    Lbl(label)
                    list.forEach { a ->
                        val v = values[a.name] ?: ""
                        val entered = v.isNotEmpty()
                        val same = entered && actual(a) == a.balance
                        val border = when { !entered -> C.line2; same -> Color(0xFF1F4A33); else -> C.accent }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg).border(2.dp, border, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    T(a.name, 16, 600)
                                    if (entered) { if (same) Tag("✓ совпадает", C.green, C.okBg) else Tag("новый", C.accent, C.selected) }
                                }
                                Sub("по расчёту ${money(shown(a))} · " + if (r == null) "не сверялось" else "сверено ${relDay(r, now.today)}", size = 12)
                            }
                            BasicTextField(v, { values[a.name] = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' } }, Modifier.width(120.dp), singleLine = true,
                                cursorBrush = SolidColor(C.accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = TextStyle(color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, fontFamily = LocalInter.current, fontFeatureSettings = "tnum"),
                                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { if (v.isEmpty()) T(money(shown(a)), 22, 700, C.faint); inner() } })
                            Spacer(Modifier.width(6.dp)); T("₽", 16, color = C.muted)
                        }
                    }
                }
                T("Остатки сохранятся сразу. Разницу можно разобрать сейчас или позже.", 13, color = C.muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Btn("Сохранить остатки", values.values.any { it.isNotBlank() }) { step = if (ownDiff != 0L) 1 else 2.also { result = apply(model, now, values.keys, ::diff, 0, "spend") } }
            }
            1 -> {
                Column { H1("Разберём разницу"); Sub("по умолчанию выбран самый вероятный ответ") }
                Well(gap = 6) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("check", C.green, 16); Sub("Остатки сохранены. Разницу можно разобрать позже.") }
                    T("Свои деньги ${money(ownDiff, true)}", 16, 700)
                    if (moved > 0) Sub("${minus!!.name} ${money(diff(minus), true)}, ${plus!!.name} ${money(diff(plus), true)} — смотрим вместе: деньги могли просто переехать.", size = 12)
                }
                if (moved > 0) CardBox(gap = 8) {
                    T("${minus!!.name} ${money(diff(minus), true)}, ${plus!!.name} ${money(diff(plus), true)}", 15, 700)
                    Sub("Похоже, вы сняли наличные или перевели между своими счетами.", size = 14)
                    Choice("Да, ${money(moved)} с «${minus.name}» на «${plus.name}» — записать перевод", withdraw) { withdraw = true }
                    Choice("Нет, это разные истории", !withdraw) { withdraw = false }
                }
                val unexplained = ownDiff
                if (unexplained != 0L) CardBox(gap = 8) {
                    T(if (unexplained < 0) "Не объяснено ${money(-unexplained)} ₽" else "Лишние ${money(unexplained)} ₽", 15, 700)
                    Sub(if (unexplained < 0) "Куда отнести?" else "Откуда они?", size = 14)
                    if (unexplained < 0) {
                        Choice("Траты без категории в ${partLong(now.parts[now.partIndex])}", rest == "spend") { rest = "spend" }
                        Choice("Взять из резерва — по всем месяцам плана", rest == "reserve") { rest = "reserve" }
                    } else {
                        Choice("Доход: вернули, подарили, кешбэк", rest == "spend") { rest = "spend" }
                    }
                }
                Btn("Готово") { result = apply(model, now, values.keys, ::diff, if (withdraw) moved else 0, rest, minus?.name, plus?.name); step = 2 }
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(C.okBg), contentAlignment = Alignment.Center) { Ic("check", C.green, 22) }
                    Column {
                        H1("Сверено")
                        val same = now.accounts.filter { values[it.name]?.isNotBlank() == true && diff(it) == 0L }.map { it.name }
                        Sub(dayMonth(now.today) + if (same.isNotEmpty()) " · ${same.joinToString()} — совпали" else "")
                    }
                }
                Well(gap = 6) {
                    Kv(listOf("Свои деньги по расчёту" to money(now.ownMoney)) + result.map { it.first to money(it.second, true) } + ("Свои деньги сейчас" to money(now.ownMoney + ownDiff)), total = true)
                }
                val after = model.now().let { it.partLeft(it.partIndex) }
                InfoBox {
                    T("Можно потратить до ${dayMonth(now.parts[now.partIndex].end)}", 15)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (after != leftBefore) androidx.compose.foundation.text.BasicText(money(leftBefore), style = TextStyle(color = C.muted, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.LineThrough, fontFamily = LocalInter.current))
                        if (after != leftBefore) Ic("chev", C.text, 20)
                        T("${money(after)} ₽", 26, 800)
                    }
                }
                Sub("Каждую строку можно открыть и поправить в ленте периода.", size = 13)
                Btn("Закрыть", onClick = onClose)
            }
        }
    }
}

@Composable
private fun Choice(text: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) C.primary else C.raised).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp)) {
        T(text, 14, if (on) 700 else 400, if (on) Color.White else C.text)
    }
}

/** Записать итог сверки; вернуть строки для итоговой таблицы. */
private fun apply(model: AppModel, now: Now, names: Set<String>, diff: (Account) -> Kop, moved: Kop, rest: String, from: String? = null, to: String? = null): List<Pair<String, Kop>> {
    val out = ArrayList<Pair<String, Kop>>()
    val adj = HashMap<String, Kop>()
    if (moved > 0 && from != null && to != null) { model.addTransfer(moved, from, to, note = "Сверка: $from → $to"); adj[from] = -moved; adj[to] = moved; out += "Перевод: $from → $to" to 0L }
    val actual = now.accounts.filter { it.name in names }.associate { a -> a.name to (a.balance + diff(a) - (adj[a.name] ?: 0L)) }
    val ownLeft = now.accounts.filter { it.kind == Account.Kind.OWN && it.name in names }.sumOf { diff(it) - (adj[it.name] ?: 0L) }
    if (rest == "reserve" && ownLeft < 0) {
        model.reconcile(actual, now, category = "Сверка")
        out += "Из резерва" to ownLeft
    } else {
        model.reconcile(actual, now)
        if (ownLeft != 0L) out += (if (ownLeft < 0) "Траты без категории, ${partLong(now.parts[now.partIndex])}" else "Доход при сверке") to ownLeft
    }
    return out
}
