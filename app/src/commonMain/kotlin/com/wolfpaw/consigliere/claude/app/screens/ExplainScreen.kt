package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.plural
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PrepayPriority

/** «Как посчитано»: откуда сумма периода и уровень жизни в месяц. Все числа — из того же расчёта, что на главном экране. */
@Composable
fun ExplainScreen(model: AppModel, o: Overview) {
    val period = o.current
    val segment = o.plan.segments.firstOrNull()
    val upTo = segment?.to ?: period
    val rows = o.plan.periods.filter { it.period <= upTo }
    fun sum(f: (com.wolfpaw.consigliere.claude.core.PlanPeriod) -> Money) = Money(rows.sumOf { f(it).minor })

    Column(Modifier.fillMaxSize()) {
        SubHeader("Как посчитано", onBack = { model.nav.pop() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CardBox {
                Title("Этот период, ${period.start.day}–${period.end.dayMonth()}")
                Line("Выделено на жизнь", o.allocated.rub())
                Line("Записано трат", (-o.consumed.recorded).signedRub())
                if (!o.consumed.estimated.isZero) Line("Без категории, по сверке", (-o.consumed.estimated).signedRub())
                Separator()
                Line(if (o.remaining.isNegative) "Перерасход" else "Осталось", o.remaining.rub(), bold = true)
                Muted(
                    "Сумма закрепляется в первый день периода и дальше не меняется. Уровень жизни в месяц делится между периодами " +
                        "месяца по дням: в этом периоде ${plural(period.days, "день", "дня", "дней")} из ${period.monthDays}.",
                )
            }

            if (segment != null && rows.isNotEmpty()) {
                CardBox {
                    Title("Откуда ${segment.monthlyLiving.rub()} в месяц")
                    Line("Деньги бюджета сейчас", rows.first().start.rub())
                    Line("Поступит до ${upTo.end.dayMonth()}", sum { it.income }.signedRub())
                    Line("Обязательные платежи", (-sum { it.payments }).signedRub())
                    if (!sum { it.prepay }.isZero) Line("Досрочка", (-sum { it.prepay }).signedRub())
                    if (!sum { it.savings }.isZero) Line("В накопления", (-sum { it.savings }).signedRub())
                    Line("Отложено на этот период", (-rows.first().living).signedRub())
                    Separator()
                    Line("На жизнь до ${upTo.end.dayMonth()}", Money(rows.drop(1).sumOf { it.living.minor }).rub(), bold = true)
                    Line("Останется ${upTo.end.dayMonth()}", rows.last().end.rub())
                    Muted(
                        "${upTo.end.full()} — точка привязки: в этот день денег меньше всего. Если тратить больше, к этому дню не хватит " +
                            "на платежи. Поэтому до него каждый месяц одинаково — ${segment.monthlyLiving.rub()}, а после уровень считается заново.",
                    )
                }
            }

            if (o.plan.segments.size > 1) {
                CardBox {
                    Title("Ступеньки дальше")
                    o.plan.segments.take(6).forEach { s ->
                        Line("с ${s.from.start.full()}", "${s.monthlyLiving.rub()} в месяц")
                    }
                    Muted("Уровень растёт, когда закрываются кредиты и освобождаются платежи.")
                }
            }

            CardBox {
                Title("Перерасход и остаток")
                Muted(
                    "Если потратить меньше, остаток не сгорает — он распределяется на следующие периоды до точки привязки. " +
                        (if (o.profile.priority == PrepayPriority.KEEP_LIVING) "Перерасход покрывается из ближайшей досрочки — так выбрано в «Долгах». "
                        else "Перерасход тоже распределяется: следующие периоды получают немного меньше. ") +
                        "Деньги на счетах и плановые платежи пересчитываются при каждой записи и каждом вводе остатков.",
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
