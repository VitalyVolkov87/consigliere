package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Demo
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.Section
import com.wolfpaw.consigliere.claude.app.plural
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.ScreenColumn
import com.wolfpaw.consigliere.claude.app.ui.ScreenTitle
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.WarningCard
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.store.Commands

/** Первый запуск: что умеет приложение, начать со своими данными или посмотреть пример. */
@Composable
fun WelcomeScreen(model: AppModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0031B7)), contentAlignment = Alignment.Center) {
            Text("К", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Text("Консильери", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "Сколько можно тратить сегодня — так, чтобы хватило на все платежи, кредиты и досрочку до самого конца.",
            fontSize = 17.sp, lineHeight = 24.sp, color = MaterialTheme.colorScheme.onBackground,
        )
        model.loadProblem?.let { WarningCard(it) }
        CardBox {
            Feature("Сумма на жизнь", "Одинаковая каждый месяц, делится по периодам между зарплатами.")
            Feature("План на годы вперёд", "Лентой, таблицей и графиком: когда закроются кредиты и где денег впритык.")
            Feature("Сверка с банком", "Введите остатки — незаписанные траты станут «Без категории».")
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Начать со своими данными", Modifier.fillMaxWidth()) { model.nav.push(Route.Setup) }
        SecondaryButton("Посмотреть на примере", Modifier.fillMaxWidth()) {
            model.execute(Commands.CreateBudget(Demo.budget(model.now())), announce = false)
        }
        Muted("Данные хранятся только на этом телефоне.", Modifier.fillMaxWidth())
    }
}

@Composable
private fun Feature(title: String, text: String) {
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
        Column {
            Title(title)
            Muted(text)
        }
    }
}

/** «Ещё»: профиль, данные, о приложении. */
@Composable
fun MoreScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val p = budget.profile
    val today = o.now.date
    fun count(kind: FlowKind) = p.recurring.count { it.kind == kind && (it.until == null || it.until!! >= today) }

    ScreenColumn {
        ScreenTitle("Ещё", "Профиль «${budget.name}»")
        if (budget.id == "demo") {
            CardBox {
                Title("Это пример")
                Muted("Числа выдуманы. Посмотрите, как всё устроено, и начните со своими данными — пример можно удалить в «Профилях».")
                PrimaryButton("Начать со своими данными", Modifier.fillMaxWidth()) { model.nav.push(Route.Setup) }
            }
        }
        SectionLabel("Профиль")
        CardBox(padding = 12) {
            NavRow("Счета", "${plural(p.accounts.size, "счёт", "счёта", "счетов")} · в бюджете ${o.budgetCash.rub()}") { model.nav.push(Route.Edit(Section.ACCOUNTS)) }
            Separator()
            NavRow("Доходы", plural(count(FlowKind.INCOME), "регулярный", "регулярных", "регулярных")) { model.nav.push(Route.Edit(Section.INCOMES)) }
            Separator()
            NavRow("Обязательные платежи", plural(count(FlowKind.BILL) + count(FlowKind.SAVING), "платёж", "платежа", "платежей")) {
                model.nav.push(Route.Edit(Section.BILLS))
            }
            Separator()
            NavRow("Разовые операции", "Отпуск, ремонт, премия — заранее") { model.nav.push(Route.Edit(Section.ONE_OFFS)) }
            Separator()
            NavRow("Кредиты", if (o.debts.loans.isEmpty()) "Нет" else "${o.debts.loans.size} · ${o.debts.total.rub()}") { model.nav.push(Route.Edit(Section.LOANS)) }
            Separator()
            NavRow("Досрочка", p.strategy?.let { "${it.monthly.rub()} в месяц, ${it.prepayDay}-го" } ?: "Не настроена") { model.nav.push(Route.Edit(Section.STRATEGY)) }
            Separator()
            NavRow("Периоды", "Начинаются ${p.periodPolicy.startDays.joinToString(" и ")}-го") { model.nav.push(Route.Edit(Section.PERIODS)) }
        }
        SectionLabel("Данные")
        CardBox(padding = 12) {
            NavRow("Профили", plural(model.document.budgets.size, "профиль", "профиля", "профилей")) { model.nav.push(Route.Edit(Section.PROFILES)) }
            Separator()
            NavRow("Резервная копия", "Скопировать или восстановить") { model.nav.push(Route.Edit(Section.BACKUP)) }
        }
        Muted("Консильери C. Данные хранятся только на этом телефоне. Тема — как в системе.", Modifier.padding(vertical = 8.dp))
    }
}
