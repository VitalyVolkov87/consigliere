package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AddKind
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.describe
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.Big
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.Progress
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.StackBar
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.store.Commands

private const val OTHER = "Другое"

/**
 * «Расходы»: на что ушли деньги на жизнь за месяц — по категориям с лимитами, без категории (по сверке),
 * покупки по плану впереди и все траты месяца.
 */
@Composable
fun SpendScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val p = o.profile
    var month by remember { mutableStateOf(today.yearMonth) }
    var open by remember { mutableStateOf<String?>(null) }
    val spendings = budget.facts.filterIsInstance<Spending>().filter { !it.planned && it.at.date.yearMonth == month && it.at.date <= today }
    val consumption = o.ledger.consumption.filterKeys { it.month == month }.values
    val estimated = Money(consumption.sumOf { it.estimated.minor })
    val recorded = Money(spendings.sumOf { it.amount.minor })
    val total = recorded + estimated
    val allocated = Money(
        com.wolfpaw.consigliere.claude.core.Periods.inMonth(month, p.periodPolicy).sumOf { per ->
            when {
                per == o.current -> o.allocated.minor
                per.end < today -> budget.locked[per.start]?.minor ?: 0L
                else -> o.plan.periods.firstOrNull { it.period == per }?.living?.minor ?: 0L
            }
        },
    )
    val byCategory = spendings.groupBy { it.category ?: OTHER }.mapValues { (_, list) -> Money(list.sumOf { it.amount.minor }) }
        .entries.sortedByDescending { it.value }
    val planned = budget.facts.filterIsInstance<Spending>().filter { it.at.date > today }.sortedBy { it.at }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.plusMonths(-1); open = null }) { Icon(Icons.Back, "Предыдущий месяц") }
                Text(month.title(), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                IconButton(onClick = { if (month < today.yearMonth) { month = month.plusMonths(1); open = null } }) { Icon(Icons.Forward, "Следующий месяц") }
            }
        }
        item {
            CardBox {
                Muted("Потрачено на жизнь")
                Row(verticalAlignment = Alignment.Bottom) {
                    Big(total.rub(), 30, if (allocated.minor > 0 && total > allocated) pal.overspend else MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    if (allocated.minor > 0) Muted("из ${allocated.rub()}")
                }
                if (allocated.minor > 0) Progress(total.minor.toFloat() / allocated.minor, if (total > allocated) pal.overspend else pal.live, 8.dp)
                if (!estimated.isZero) Line("Записано", recorded.rub())
                if (!estimated.isZero) Line("Без категории — по вводу остатков", estimated.rub(), sub = "траты, которые не записали: разница остатков с расчётом")
            }
        }
        if (byCategory.isNotEmpty()) {
            item { SectionLabel("По категориям", "лимиты") { model.nav.push(Route.Categories) } }
            item {
                CardBox(padding = 12) {
                    StackBar(byCategory.mapIndexed { i, e -> e.value.minor to pal.tiles[i % pal.tiles.size] }, 10.dp)
                    byCategory.forEachIndexed { i, (cat, sum) ->
                        if (i > 0) Separator()
                        val limit = p.categoryLimits[cat]
                        Column(Modifier.fillMaxWidth().clickable { open = if (open == cat) null else cat }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                com.wolfpaw.consigliere.claude.app.ui.Dot(pal.tiles[i % pal.tiles.size], 9.dp)
                                Text(cat, Modifier.weight(1f).padding(start = 8.dp), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                                Text(sum.rub() + (limit?.let { " из ${it.rub()}" } ?: ""), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (limit != null && sum > limit) pal.overspend else MaterialTheme.colorScheme.onSurface)
                            }
                            if (limit != null && limit.minor > 0) Progress(sum.minor.toFloat() / limit.minor, if (sum > limit) pal.overspend else pal.live, 5.dp)
                            if (open == cat) spendings.filter { (it.category ?: OTHER) == cat }.sortedByDescending { it.at }.forEach { s ->
                                val (t, sub) = s.describe(p)
                                OperationRow(badge = { Text(s.at.date.dayShort(), Modifier.width(48.dp), fontSize = 12.sp, color = pal.muted) }, title = t, subtitle = sub,
                                    amount = (-s.amount).signedRub(), onClick = { model.nav.push(Route.FactEdit(s.id)) })
                            }
                        }
                    }
                }
            }
        } else item {
            CardBox { Muted(if (month == today.yearMonth) "Трат в этом месяце пока не записано. Нажмите «+» — или введите остатки, и незаписанное посчитается само." else "Трат за месяц не записано.") }
        }
        item { SectionLabel("Покупки по плану", "запланировать") { model.nav.sheet = AddKind.SPENDING } }
        item {
            CardBox(padding = 12) {
                if (planned.isEmpty()) Muted("Крупную покупку на будущую дату приложение учтёт заранее: отложит деньги из «на жизнь», чтобы к дате хватило. Выберите в «+» будущую дату.")
                planned.forEachIndexed { i, s ->
                    if (i > 0) Separator()
                    OperationRow(
                        badge = { DateBadge(s.at.date.day, s.at.date.monthShort(), pal.planned) },
                        title = s.note ?: s.category ?: "Покупка", subtitle = s.at.date.relative(today) + (s.category?.let { " · $it" } ?: ""),
                        amount = s.amount.rub(), amountColor = pal.planned, onClick = { model.nav.push(Route.FactEdit(s.id)) },
                    )
                }
            }
        }
        item {
            CardBox(padding = 12) {
                NavRow("Обязательные платежи", "${p.recurring.count { it.kind == FlowKind.BILL && (it.until == null || it.until!! >= today) }} · связь, коммунальные, подписки", Icons.Calendar) {
                    model.nav.push(Route.Bills)
                }
            }
        }
    }
}

/** Категории трат и лимиты в месяц. */
@Composable
fun CategoriesScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val names = remember { mutableStateListOf<String>().apply { addAll(p.categories) } }
    val limits = remember { p.categories.associateWith { mutableStateOf(p.categoryLimits[it]?.input() ?: "") }.toMutableMap() }
    var newName by remember { mutableStateOf("") }
    FormScreen("Категории и лимиты", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val map = names.mapNotNull { n -> limits[n]?.value?.let { parseMoney(it) }?.takeIf { it.minor > 0 }?.let { n to it } }.toMap()
        if (model.execute(Commands.EditProfile("Категории сохранены") { it.copy(categories = names.toList(), categoryLimits = map) })) model.nav.pop()
    }) {
        Muted("Лимит — сколько готовы тратить на категорию в месяц. Пусто — без лимита. Траты удалённой категории останутся с её названием.", size = 12)
        names.toList().forEach { n ->
            val state = limits.getOrPut(n) { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(n, Modifier.weight(1f), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                MoneyField(state.value, { state.value = it }, "Лимит", Modifier.width(150.dp))
                Icon(Icons.Trash, "Удалить", Modifier.size(32.dp).clip(CircleShape).clickable { names.remove(n) }.padding(6.dp), tint = pal.muted)
            }
        }
        Separator()
        Title("Новая категория")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(newName, { newName = it }, "Название", Modifier.weight(1f))
            Pill("Добавить") {
                val n = newName.trim()
                if (n.isNotEmpty() && n !in names) {
                    names.add(n)
                    limits[n] = mutableStateOf("")
                    newName = ""
                }
            }
        }
    }
}
