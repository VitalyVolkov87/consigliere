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

/** Для снимков экранов: с какого шага и с какими вводами открыть лист. */
class ReconcilePreset(
    val step: Int = 0,
    val values: Map<String, String> = emptyMap(),
    /** Счета, отмеченные «проверено, совпадает». */
    val ok: Set<String> = emptySet(),
    val splitOpen: Boolean = false,
)

/**
 * Сверка остатков (макеты Reconcile1–5, FIN-RECONCILE): ввести, сколько на счетах → ответить на вопросы о разнице → итог.
 * Остатки сохраняются сразу с ответами по умолчанию, потом ответы можно изменить. Всё считает ядро ([Reconcile]),
 * здесь только вопросы и показ результата.
 */
@Composable
fun ReconcileSheet(model: AppModel, now: Now, onClose: () -> Unit, preset: ReconcilePreset = ReconcilePreset()) {
    var step by remember { mutableStateOf(preset.step) }
    val values = remember { mutableStateMapOf<String, String>().apply { putAll(preset.values) } }
    val ok = remember { mutableStateListOf<String>().apply { addAll(preset.ok) } }
    val pendAns = remember { mutableStateMapOf<Int, PendingAnswer>() }
    var transfer by remember { mutableStateOf(true) }
    var spanSel by remember { mutableStateOf<Int?>(null) }
    var splitW by remember { mutableStateOf<List<Long>?>(null) }
    var splitOpen by remember { mutableStateOf(preset.splitOpen) }
    var frozen by remember { mutableStateOf<ReconDraft?>(null) }
    var baseProfile by remember { mutableStateOf<Profile?>(null) }
    var done by remember { mutableStateOf<ReconResult?>(null) }
    // Что было до сохранения: после него «Сейчас» уже пересчитано.
    val leftBefore = remember { now.partLeft(now.partIndex) }
    val ownBefore = remember { now.ownMoney }
    val profile = model.profile
    val engine = remember(profile) { model.engine }

    fun shown(a: Account) = if (a.kind == Account.Kind.CARD) -a.balance else a.balance
    fun actual(a: Account): Kop? {
        if (a.name in ok) return a.balance
        val v = parseRub(values[a.name] ?: "") ?: return null
        return if (a.kind == Account.Kind.CARD) -v else v
    }
    // «Сохранить» активна, только если введено новое число; дата сверки только у счетов с числом.
    val entered: Map<String, Kop> = now.accounts.mapNotNull { a -> actual(a)?.let { a.name to it } }.toMap()
    val live = remember(entered, profile) { Reconcile.draft(engine, now.today, entered) }
    val draft = frozen ?: live
    val ans = ReconAnswers(transfer, pendAns.toMap(), spanSel, splitW)
    val preview = remember(draft, ans) { Reconcile.resolve(draft, ans) { "p" } }

    Sheet(onClose) {
        when (step) {
            0 -> {
                Column { H1("Сверить остатки"); Sub("сколько денег сейчас: в приложении банка и в кошельке") }
                listOf("СВОИ ДЕНЬГИ" to Account.Kind.OWN, "НАКОПЛЕНИЯ" to Account.Kind.SAVINGS, "КРЕДИТНЫЕ КАРТЫ · ДОЛГ" to Account.Kind.CARD).forEach { (label, kind) ->
                    val list = now.accounts.filter { it.kind == kind }
                    if (list.isEmpty()) return@forEach
                    Lbl(label)
                    list.forEach { a ->
                        val v = values[a.name] ?: ""
                        val checked = a.name in ok
                        val has = actual(a) != null
                        val same = has && actual(a) == a.balance
                        val border = when { !has -> C.line2; same -> Color(0xFF1F4A33); else -> C.accent }
                        val last = Reconcile.lastDate(profile, a.name)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg).border(2.dp, border, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    T(a.name, 16, 600)
                                    if (has) { if (same) Tag("✓ совпадает", C.green, C.okBg) else Tag("новый", C.accent, C.selected) }
                                }
                                Sub("по расчёту ${money(shown(a))} · " + if (last == null) "не сверялось" else "сверено ${relDay(last, now.today)}", size = 12)
                            }
                            BasicTextField(v, { t -> values[a.name] = t.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' }; ok.remove(a.name) }, Modifier.width(120.dp), singleLine = true,
                                cursorBrush = SolidColor(C.accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = TextStyle(color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, fontFamily = LocalInter.current, fontFeatureSettings = "tnum"),
                                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { if (v.isEmpty()) T(money(shown(a)), 22, 700, if (checked) C.text else C.faint); inner() } })
                            Spacer(Modifier.width(6.dp)); T("₽", 16, color = C.muted)
                            if (!has) { Spacer(Modifier.width(6.dp)); IBtn("check", 34, 16, C.green, stroke = 2.6f) { ok.add(a.name); values.remove(a.name) } }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                T(if (entered.isEmpty()) "Введите, сколько сейчас на счёте, или нажмите ✓: «проверено, совпадает». Серым показан расчёт."
                else "Остатки сохранятся сразу. Разницу можно разобрать сейчас или позже.", 13, color = C.muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Btn(if (entered.isEmpty()) "Сохранить" else "Сохранить остатки", entered.isNotEmpty()) {
                    val d = live
                    baseProfile = model.profile
                    val r = model.reconcile(d)
                    frozen = d; done = r
                    step = if (d.ask) 1 else 2
                }
            }
            1 -> {
                val d = draft
                val own = d.entries.filter { it.kind == Account.Kind.OWN && it.diff != 0L }
                val applied = preview.lines.filter { it.kind == ReconLine.Kind.PENDING }
                Column { H1("Разберём разницу"); Sub("по умолчанию выбран самый вероятный ответ") }
                Well(gap = 4) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("check", C.green, 16); Sub("Остатки сохранены. Разницу можно разобрать позже.") }
                    T("Свои деньги ${money(d.ownDiff, true)}" + if (applied.isEmpty()) "" else
                        " = " + applied.joinToString(" + ") { "${it.title.lowercase()} ${money(it.amount, true)}" } + (if (preview.unexplained == 0L) "" else " + не объяснено ${money(preview.unexplained, true)}"), 14, 700)
                    if (own.size > 1) Sub(own.joinToString(", ") { "${it.name} ${money(it.diff, true)}" } + ": смотрим вместе, деньги могли просто переехать.", size = 12)
                }
                val t = d.transfer
                if (t != null) {
                    val from = d.entries.first { it.name == t.from }
                    val to = d.entries.first { it.name == t.to }
                    CardBox(gap = 8) {
                        T("${t.from} ${money(from.diff, true)}, ${t.to} ${money(to.diff, true)}", 15, 700)
                        Sub("Похоже, вы сняли наличные или перевели между своими счетами.", size = 14)
                        Choice("Да, ${money(t.amount)} ₽ с «${t.from}» на «${t.to}»: записать перевод", transfer) { transfer = true }
                        Choice("Нет, это разные истории", !transfer) { transfer = false }
                    }
                }
                d.pending.forEachIndexed { i, x ->
                    val cur = pendAns[i]?.takeIf { it in x.answers } ?: x.default
                    CardBox(gap = 8) {
                        if (x.marked) {
                            T("Прошла ли сумма «${x.flow.title}» ${money(kotlin.math.abs(x.flow.amount))} ₽ от ${dayMonth(x.flow.date)}?", 15, 700)
                            Sub("В прошлый раз она ещё не прошла. Счёт: ${x.account}.", size = 14)
                        } else {
                            T("Похоже, ещё не прошла сумма ${money(kotlin.math.abs(x.amount))} ₽", 15, 700)
                            Sub("«${x.flow.title}», ожидалась ${dayMonth(x.flow.date)}. Счёт: ${x.account}. Ничего не запишем: строка плана останется, спросим при следующей сверке.", size = 14)
                        }
                        x.answers.forEach { an ->
                            val text = when (an) {
                                PendingAnswer.DONE -> "Да, прошла"
                                PendingAnswer.WAIT -> if (x.marked) "Ещё нет" else "Возможно, ещё не прошла: пока не знаю"
                                PendingAnswer.WONT -> "Не будет: убрать только эту"
                                PendingAnswer.OTHER -> "Нет, это другая разница"
                            }
                            Choice(text, cur == an) { pendAns[i] = an }
                        }
                    }
                }
                val u = preview.unexplained
                val multi = preview.rest.keys.filter { d.multi(it) }
                if (multi.isNotEmpty()) {
                    val sel = if (splitW != null) -1 else spanSel ?: if (multi.map { d.defaultOf(it) }.distinct().size > 1) -2 else d.defaultOf(multi.first())
                    CardBox(gap = 8) {
                        T(if (u < 0) "Не объяснено ${money(-u)} ₽" else "Лишние ${money(u)} ₽", 15, 700)
                        val sinceOf = d.entries.filter { it.name in multi }
                        Sub((if (sinceOf.map { it.since }.distinct().size == 1) "Счёт «${sinceOf.first().name}», прошлая сверка ${dayMonth(sinceOf.first().since)}"
                        else sinceOf.joinToString("; ") { "«${it.name}»: прошлая сверка ${dayMonth(it.since)}" }) + ". Куда отнести?", size = 14)
                        if (sel == -2) Choice("Как предложено: " + multi.joinToString(", ") { "«$it» в ${spanName(d.spans[d.defaultOf(it)])}" }, true) { spanSel = null; splitW = null }
                        val first = if (sel == -2) null else d.defaultOf(multi.first())
                        val order = (listOfNotNull(first) + d.spans.indices.filter { it != first })
                        order.forEach { s ->
                            Choice((if (u < 0) "Траты без категории в " else "Лишние деньги в ") + spanName(d.spans[s]), sel == s) { spanSel = s; splitW = null }
                        }
                        val sw = splitW
                        Choice(if (sw != null) "Разделено по дням: " + sw.joinToString(" + ") { money(it) } else "Разделить по дням: " + d.spans.joinToString(", ") { spanShort(it) }, sel == -1) { splitOpen = true }
                    }
                }
                Spacer(Modifier.weight(1f))
                Btn("Готово") {
                    done = model.reconcile(d, ans, baseProfile)
                    step = 2
                }
            }
            else -> {
                val d = draft
                val r = done ?: preview
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(C.okBg), contentAlignment = Alignment.Center) { Ic("check", C.green, 22) }
                    Column {
                        H1("Сверено")
                        val same = d.entries.filter { it.diff == 0L }.map { it.name }
                        Sub(dayMonth(d.today) + if (same.isNotEmpty()) " · ${same.joinToString()}: совпали" else "")
                    }
                }
                val rows = ArrayList<Pair<String, String>>()
                rows += "Свои деньги по расчёту" to money(ownBefore)
                for (l in r.lines) {
                    val sp = l.span?.let { spanName(it) } ?: ""
                    when (l.kind) {
                        ReconLine.Kind.TRANSFER -> rows += "Перевод: ${l.title}" to "0"
                        ReconLine.Kind.PENDING -> rows += "Ждём, не записываем: ${l.title}" to "0"
                        ReconLine.Kind.CANCEL -> rows += "Не будет: ${l.title}" to "0"
                        ReconLine.Kind.SPEND -> rows += "Траты без категории, $sp" to money(l.amount, true)
                        ReconLine.Kind.REFUND -> rows += "Вернули в «Без категории», $sp" to money(l.amount, true)
                        ReconLine.Kind.INCOME -> rows += "Доход при сверке, $sp" to money(l.amount, true)
                        ReconLine.Kind.CAPITAL -> {}
                        ReconLine.Kind.INITIAL -> rows += "Поправка начальных остатков" to money(l.amount, true)
                    }
                }
                // В снимках сверка не сохраняется: считаем так, как будто записи уже добавлены.
                val afterNow = if (preset.step == 2) Engine(Reconcile.apply(profile, d.today, d.entries.map { it.name }.toSet(), r)).now(d.today) else model.now()
                rows += "Свои деньги сейчас" to money(afterNow.ownMoney)
                Well(gap = 6) { Kv(rows, total = true) }
                val capital = r.lines.filter { it.kind == ReconLine.Kind.CAPITAL }
                if (capital.isNotEmpty()) Sub(capital.joinToString(", ") { "${it.title} ${money(it.amount, true)}" } + ": не траты, на деньги на жизнь не влияет.", size = 13)
                val after = afterNow.partLeft(afterNow.partIndex)
                InfoBox {
                    T("Можно потратить до ${dayMonth(afterNow.parts[afterNow.partIndex].end)}", 15)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (after != leftBefore) androidx.compose.foundation.text.BasicText(money(leftBefore), style = TextStyle(color = C.muted, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.LineThrough, fontFamily = LocalInter.current))
                        if (after != leftBefore) Ic("chev", C.text, 20)
                        T("${money(after)} ₽", 26, 800)
                    }
                }
                if (r.lines.any { it.kind == ReconLine.Kind.PENDING }) Sub("Строка плана осталась, при следующей сверке спросим, прошла ли она.", size = 13)
                Sub("Каждую строку можно открыть и поправить в ленте периода.", size = 13)
                Spacer(Modifier.weight(1f))
                Btn("Закрыть", onClick = onClose)
            }
        }
    }
    if (splitOpen) SplitDialog(draft, preview.rest, { splitOpen = false }) { w -> splitW = w; spanSel = null; splitOpen = false }
}

/** Разделить не объяснённую разницу по дням (макет Reconcile4): можно поменять любую сумму, остальные пересчитаются. */
@Composable
private fun SplitDialog(d: ReconDraft, rest: Map<String, Kop>, onCancel: () -> Unit, onSplit: (List<Long>) -> Unit) {
    val auto = Reconcile.byDays(d, rest)
    val total = kotlin.math.abs(auto.sum())
    val weights = auto.map { kotlin.math.abs(it) }.let { w -> if (w.sum() > 0L) w else d.spans.map { it.days.toLong() } }
    val texts = remember { mutableStateMapOf<Int, String>() }
    val fixed = texts.entries.mapNotNull { (i, t) -> parseRub(t)?.let { v -> i to v / 100 * 100 } }.toMap()
    val shares = Reconcile.splitFixed(total, weights, fixed)
    val n = d.spans.size
    Dialog(onCancel) {
        T("Разделить ${money(total)} ₽ по дням", 17, 700)
        Sub("С ${dayMonth(d.spans.first().from)} по ${dayMonth(d.spans.last().to)}: ${days(d.spans.sumOf { it.days })}.", size = 14)
        d.spans.forEachIndexed { i, s ->
            val a = shares?.get(i)?.let { amountText(it) } ?: ""
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("${spanName(s)} · ${days(s.days)}", 14, modifier = Modifier.weight(1f))
                TextIn(texts[i] ?: a, { t -> texts[i] = t.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' } }, a, number = true, modifier = Modifier.width(120.dp), suffix = "₽", active = i in texts)
            }
        }
        if (shares != null) {
            Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                shares.forEachIndexed { i, x -> Box(Modifier.weight(maxOf(x, 1L).toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(if (i == n - 1) C.accent else C.spent)) }
            }
            Sub("Поменяйте любое число: остальные пересчитаются.")
            // Ровно то, что запишет ядро: прошлые части уходят вперёд, текущая остаётся.
            val placed = Reconcile.placed(d, rest, ReconAnswers(split = shares))
            val past = placed.dropLast(1).sumOf { kotlin.math.abs(it) }
            InfoBox { T("Прошлые части: ${money(past)} ₽, они перенесутся вперёд. Текущая: ${money(kotlin.math.abs(placed.last()))} ₽.", 13, color = C.soft) }
        } else Note("Суммы не сходятся: в сумме должно быть ${money(total)} ₽.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Отмена", bg = C.raised2, onClick = onCancel)
            Btn2("Разделить", bg = if (shares != null) C.primary else C.raised2) { if (shares != null) onSplit(shares) }
        }
    }
}

/** Одна подпись части везде — в списке и в окне деления: «10–24 ноября». */
private fun spanName(s: ReconSpan) = partLong(Part(s.start, s.end, 0))
/** «1–9», «10–24». */
private fun spanShort(s: ReconSpan) = partShort(Part(s.start, s.end, 0))

@Composable
private fun Choice(text: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) C.primary else C.raised).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp)) {
        T(text, 14, if (on) 700 else 400, if (on) Color.White else C.text)
    }
}
