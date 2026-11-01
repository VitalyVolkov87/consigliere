package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.engine.Result
import java.time.YearMonth

@Composable
fun PeriodScreen(vm: AppVM, s: AppState, r: Result, idx: Int) {
    val p = r.periods.getOrNull(idx) ?: return
    val key = "${p.m}|${p.q}"
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (idx > 0) Pill("‹ ${d(r.periods[idx - 1].start)}", C.acc) { vm.replace(Route.PeriodR(idx - 1)) }
                Spacer(Modifier.weight(1f))
                if (idx == r.now.period.idx) Muted("текущий") else Pill("к текущему", C.res) { vm.replace(Route.PeriodR(r.now.period.idx)) }
                Spacer(Modifier.weight(1f))
                if (idx < r.periods.lastIndex) Pill("${d(r.periods[idx + 1].start)} ›", C.acc) { vm.replace(Route.PeriodR(idx + 1)) }
            }
        }
        item {
            Card {
                Muted("${d(p.start)} – ${d(p.end)} · ${p.label} · ${p.days} ${dayWord(p.days)}")
                Spacer(Modifier.height(6.dp))
                StackBar(listOf(p.loanPay to C.pay, p.bills to C.bill, p.prepay to C.pre, p.plans to C.big, p.save to C.tiles[6], p.fund.coerceAtLeast(0) to C.tiles[4], p.live to C.live, p.endMoney.coerceAtLeast(0) to C.res), 16.dp)
                Spacer(Modifier.height(8.dp))
                KV("Было на начало", money(p.startMoney))
                KV("+ Пришло", signed(p.income), vColor = C.live)
                KV("− Платежи по кредитам", money(p.loanPay))
                KV("− Обязательные расходы", money(p.bills))
                KV("− Досрочно", money(p.prepay))
                KV("− Покупки по плану", money(p.plans))
                if (p.save > 0) KV("− В накопления", money(p.save))
                if (p.fund != 0L) KV("− Отложено на цели", money(p.fund))
                KV("− На жизнь", money(p.live))
                KV("= Резерв на конец", money(p.endMoney), bold = true, vColor = if (p.endMoney < 0) C.pay else androidx.compose.ui.graphics.Color.Unspecified,
                    sub = "не трогать: это деньги на следующие периоды")
            }
        }
        item { Section("Доход периода") }
        item {
            SideCard(C.live) {
                FieldRow("Пришло (план → факт)") {
                    MoneyField(p.income, { v -> vm.update { st -> st.copy(incomeOverride = if (v == null) st.incomeOverride - key else st.incomeOverride + (key to v)) } })
                }
                val base = s.incomeBase.getOrNull(p.m)?.getOrNull(p.q) ?: 0
                if (s.incomeOverride.containsKey(key)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Muted("по расчёту было ${money(base)}", Modifier.weight(1f))
                    Pill("вернуть", C.acc) { vm.update { st -> st.copy(incomeOverride = st.incomeOverride - key) } }
                }
            }
        }
        if (s.strategies.isNotEmpty()) {
            item { Section("Досрочка") }
            s.strategies.forEach { st ->
                item {
                    SideCard(C.pre) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${st.emoji} ${st.name}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Muted("можно ${money(p.prepayCanByStrategy[st.id] ?: 0)}")
                        }
                        val k = "${st.id}|${p.m}|${p.q}"
                        FieldRow("Вношу в этом периоде") {
                            MoneyField(p.prepayByStrategy[st.id] ?: 0, { v -> vm.update { a -> a.copy(prepayOverride = if (v == null) a.prepayOverride - k else a.prepayOverride + (k to v)) } })
                        }
                        if (s.prepayOverride.containsKey(k)) Pill("по рекомендации", C.acc) { vm.update { a -> a.copy(prepayOverride = a.prepayOverride - k) } }
                        Muted(if (p.q == 2) "по умолчанию досрочка вносится 26-го — остаток лимита месяца" else "можно внести раньше — лимит в конце месяца уменьшится")
                    }
                }
            }
        }
        item { Section("На жизнь") }
        item {
            SideCard(C.live) {
                FieldRow("На жизнь за период") {
                    MoneyField(p.live, { v -> vm.update { st -> st.copy(liveOverride = if (v == null) st.liveOverride - key else st.liveOverride + (key to v)) } })
                }
                Muted("рекомендация ${money(p.liveRecommended)} · ${money(p.liveRecommended / p.days)} ₽/день")
                if (p.liveIsManual) Pill("вернуть рекомендацию", C.acc) { vm.update { st -> st.copy(liveOverride = st.liveOverride - key) } }
                if (p.snapshotDate != null) Muted("по остаткам на ${d(p.snapshotDate)} потрачено ${money(p.spentKnown)}")
                else if (p.purchases > 0) Muted("записано покупок: ${money(p.purchases)}")
            }
        }
        item { Section("Операции периода") }
        item {
            Card {
                if (p.items.isEmpty()) Muted("нет операций")
                p.items.forEach { it ->
                    val color = when (it.kind) { ItemKind.INCOME -> C.live; ItemKind.LOAN -> C.pay; ItemKind.BILL -> C.bill; ItemKind.PLAN -> C.big; ItemKind.PREPAY -> C.pre; ItemKind.SAVE -> C.tiles[6]; ItemKind.FUND -> C.tiles[4] }
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(color); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${d(it.date)} ${it.emoji} ${it.title}")
                            if (it.account.isNotEmpty()) Muted(it.account)
                        }
                        Text((if (it.kind == ItemKind.INCOME) "+" else "") + money(it.amount), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(6.dp))
                        when (it.kind) {
                            ItemKind.PLAN -> Pill(if (it.done) "✓" else "›", if (it.done) C.live else C.acc, filled = it.done) { vm.go(Route.PlanR(it.refId)) }
                            ItemKind.BILL -> Pill(if (it.done) "✓" else "оплачено?", if (it.done) C.live else C.acc, filled = it.done) {
                                val bk = "${it.refId}|${YearMonth.from(it.date)}"
                                vm.update { st -> st.copy(billPaid = if (it.done) st.billPaid - bk else st.billPaid + (bk to it.amount)) }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
    }
}
