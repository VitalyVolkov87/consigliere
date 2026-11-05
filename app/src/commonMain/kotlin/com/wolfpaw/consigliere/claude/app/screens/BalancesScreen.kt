package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Loading
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.hm
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.BottomAction
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.WarningCard
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.FindingCode
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.store.Commands

/** Ввод остатков: сколько сейчас на счетах. Можно ввести не все. */
@Composable
fun BalancesScreen(model: AppModel, o: Overview) {
    val profile = o.profile
    val inputs = remember { mutableStateMapOf<String, String>() }
    val parsed = inputs.filterValues { it.isNotBlank() }.mapValues { parseMoney(it.value) }
    val valid = parsed.isNotEmpty() && parsed.values.all { it != null }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Ввести остатки", "Сколько сейчас на счетах", onBack = { model.nav.pop() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Muted("Введите то, что видите в банке. Можно не все счета — остальные останутся по расчёту. Разница станет тратами «Без категории» или доходом.")
            profile.accounts.forEach { a ->
                val calc = o.ledger.balances[a.id] ?: Money.zero()
                val text = inputs[a.id] ?: ""
                Field(
                    text, { inputs[a.id] = it }, a.name,
                    keyboard = KeyboardType.Decimal, suffix = "₽",
                    error = if (text.isNotBlank() && parseMoney(text) == null) "Сумма вида 13400 или 13400,50" else null,
                    hint = "По расчёту ${calc.rub()}" + if (a.inBudget) "" else " · накопления",
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        BottomAction("Сверить", enabled = valid) {
            val balances = parsed.mapValues { it.value!! }
            val id = model.newId("s")
            if (model.execute(Commands.AddFact(Snapshot(id, model.now(), balances), "Введены остатки"), announce = false)) {
                model.nav.replace(Route.Recon(id))
            }
        }
    }
}

/** Итог сверки: что сошлось, что стало тратами «Без категории», к какому периоду отнести. */
@Composable
fun ReconScreen(model: AppModel, o: Overview, snapshotId: String) {
    val budget = model.document.active ?: return
    val snapshot = budget.facts.firstOrNull { it.id == snapshotId } as? Snapshot
    if (snapshot == null) {
        Column(Modifier.fillMaxSize()) {
            SubHeader("Сверка", onBack = { model.nav.pop() })
            Muted("Ввод остатков удалён.", Modifier.padding(16.dp))
        }
        return
    }
    val rec = o.ledger.reconciliations.firstOrNull { it.snapshotId == snapshotId } ?: return Loading()
    val profile = o.profile
    val today = o.now.date
    val diff = rec.enteredBudget - rec.expectedBudget

    // Периоды, которые захватил интервал с прошлого ввода (ответ 10: спросить, предложив по умолчанию вариант В).
    val previous = budget.facts.filterIsInstance<Snapshot>().filter { it.at < snapshot.at }.maxByOrNull { it.at }?.at ?: budget.opening
    val options = Periods.between(previous.date.yearMonth, snapshot.at.date.yearMonth, profile.periodPolicy)
        .filter { it.end >= previous.date && it.start <= snapshot.at.date }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Сверка", "Остатки ${snapshot.at.date.relative(today)} в ${snapshot.at.hm()}", onBack = { model.nav.pop() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CardBox {
                Title("Деньги бюджета")
                Line("Ожидалось по расчёту", rec.expectedBudget.rub())
                Line("Введено", rec.enteredBudget.rub())
                Line("Разница", if (diff.isZero) "0 ₽" else diff.signedRub(), bold = true)
                if (diff.isZero && rec.capitalChange.isZero) Muted("Всё сходится — записи совпадают с банком.")
            }

            if (!rec.estimatedChange.isZero || !rec.unexplainedIncrease.isZero || !rec.capitalChange.isZero) {
                CardBox {
                    Title("Что это значит")
                    if (rec.estimatedChange.minor > 0) {
                        Line("Без категории", "−" + rec.estimatedChange.rub())
                        Muted("Траты, которые не записаны. Отнесены к периоду ${rec.attributedTo.title()} и уменьшают его остаток на жизнь.")
                    }
                    if (rec.estimatedChange.minor < 0) {
                        Line("Без категории", "+" + (-rec.estimatedChange).rub())
                        Muted("Денег больше, чем ожидалось: прежняя оценка трат периода ${rec.attributedTo.title()} уменьшена.")
                    }
                    if (rec.unexplainedIncrease.minor > 0) {
                        Line("Доход вне плана", rec.unexplainedIncrease.signedRub(), valueColor = MaterialTheme.colorScheme.primary)
                        Muted("Распределится на жизнь до ближайшей точки привязки. Если это известный доход, запишите его — так понятнее.")
                    }
                    if (!rec.capitalChange.isZero) {
                        Line("Накопления", rec.capitalChange.signedRub())
                        Muted("Изменились без записей. На деньги на жизнь это не влияет.")
                    }
                }
            }

            rec.findings.forEach { f ->
                when (f.code) {
                    FindingCode.SCHEDULED_NOT_OBSERVED -> WarningCard(
                        "Разница равна операции «${f.title ?: "по расписанию"}»" + (f.date?.let { " ${it.dayMonth()}" } ?: "") +
                            " (${f.amount.rub()}). Похоже, она ещё не прошла по банку. Тогда разница временная: когда пройдёт, введите остатки снова — всё сойдётся.",
                    )
                    FindingCode.PARTIAL_BUDGET_SNAPSHOT -> WarningCard(
                        "Введены не все счета бюджета, а денег больше на ${f.amount.rub()}. Возможно, был перевод с невведённого счёта — " +
                            "введите остатки и по нему, чтобы проверить.",
                    )
                }
            }

            if (options.size > 1 && (!rec.estimatedChange.isZero || !rec.unexplainedIncrease.isZero)) {
                CardBox {
                    Title("К какому периоду отнести разницу?")
                    Muted("С прошлого ввода прошло больше одного периода. Предложен тот, где прошла бо́льшая часть времени.")
                    options.forEach { p ->
                        val selected = p == rec.attributedTo
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (!selected) model.execute(Commands.UpdateFact(snapshot.copy(attributeTo = p), "Разница отнесена к ${p.title()}"))
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(
                                p.title() + if (p == rec.suggestedPeriod) " · предложено" else "",
                                Modifier.padding(start = 8.dp), fontSize = 15.sp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else extra.muted,
                            )
                        }
                    }
                }
            }

            val entered = snapshot.balances.keys.joinToString { profile.quoted(it) }
            Muted("Введены: $entered.", Modifier.padding(bottom = 8.dp))
            SecondaryButton("Удалить этот ввод", Modifier.fillMaxWidth()) {
                if (model.execute(Commands.RemoveFact(snapshot.id, "Удалён ввод остатков"))) model.nav.pop()
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.padding(16.dp)) {
            PrimaryButton("Готово", Modifier.fillMaxWidth()) { model.nav.pop() }
        }
    }
}
