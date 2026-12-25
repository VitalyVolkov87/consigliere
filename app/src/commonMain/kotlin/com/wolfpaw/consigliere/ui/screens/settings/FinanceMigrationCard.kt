package com.wolfpaw.consigliere.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.data.FinanceMigration
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle

/**
 * Можно ли по плану нажать «Перенести»: есть что писать, запись разрешена, запретов нет.
 * Для старой схемы с журналом запись разрешает не canWrite, а requiresStoreWrite (B-757).
 */
internal fun financePlanCanRun(plan: FinanceMigration.Plan?): Boolean =
    plan != null && plan.problem == null && plan.duplicates.isEmpty() && plan.needsWrite &&
        (plan.canWrite || plan.requiresStoreWrite)

/**
 * План переноса словами для человека: схема, счётчики до и после, отличия и запреты.
 * Чистая функция: её же проверяют тесты.
 */
internal fun financePlanLines(plan: FinanceMigration.Plan): List<String> {
    val out = ArrayList<String>()
    val from = plan.sourceSchema?.toString() ?: "неизвестна"
    out += "Схема файла: $from → ${plan.targetSchema}"
    plan.source?.let { s ->
        out += "Сейчас: счетов ${s.accounts}, сверок ${s.reconciliations}, кредитов ${s.loans}, " +
            "записей ${s.ops}, снимков частей ${s.closedParts}."
    }
    plan.target?.let { t ->
        if (plan.source != t) {
            out += "После переноса: счетов ${t.accounts}, сверок ${t.reconciliations}, кредитов ${t.loans}, " +
                "записей ${t.ops}, снимков частей ${t.closedParts}."
        }
    }
    plan.differences.forEach { out += it }
    if (plan.duplicates.isNotEmpty()) out += "Повторы: " + plan.duplicates.joinToString("; ")
    plan.problem?.let { out += "Причина отказа: $it" }
    if (!plan.needsWrite && plan.problem == null) {
        out += "Файл уже на схеме ${plan.sourceSchema ?: plan.targetSchema}: перенос не нужен."
    }
    return out
}

/**
 * Карточка «Перенести профиль на 0.9» в настройках (`B-757`). План читается только по нажатию
 * и ничего не пишет; перенос идёт только после отдельного подтверждения ([onAsk]).
 */
@Composable
fun FinanceMigrationCard(state: AppState, onAsk: () -> Unit) {
    KitCard(Modifier.testTag("finance-migrate-card")) {
        KitRow(
            "Перенести профиль на 0.9",
            Modifier.testTag("finance-migrate-open"),
            value = if (state.financeMigrationBusy) "Идёт перенос" else null,
            onClick = { state.readFinanceMigrationPlan() },
        )
        KitLabel(
            "Перенос рабочего файла профиля на текущую схему 0.9. Сначала показываем план: " +
                "сколько счетов, сверок, кредитов и записей станет после переноса. Без подтверждения ничего не пишется.",
        )
        val plan = state.financeMigrationPlan
        if (plan != null) {
            KitTitle("План переноса")
            financePlanLines(plan).forEachIndexed { i, line ->
                KitLabel(line, Modifier.testTag("finance-migrate-plan-$i"))
            }
            when {
                plan.problem != null -> KitLabel(
                    "Перенос невозможен: ${plan.problem}",
                    Modifier.testTag("finance-migrate-plan-problem"),
                    color = Kit.Danger,
                )
                plan.duplicates.isNotEmpty() -> KitLabel(
                    "Перенос невозможен: сначала нужно разобрать повторы в профиле.",
                    Modifier.testTag("finance-migrate-plan-duplicates"),
                    color = Kit.Danger,
                )
                !plan.needsWrite -> KitLabel(
                    "Перенос не нужен: профиль уже на схеме ${plan.sourceSchema ?: plan.targetSchema}.",
                    Modifier.testTag("finance-migrate-noop"),
                )
                financePlanCanRun(plan) -> {
                    KitButton(
                        text = "Перенести профиль",
                        modifier = Modifier.fillMaxWidth().testTag("finance-migrate-ask"),
                        fullWidth = true,
                        enabled = !state.financeMigrationBusy,
                        onClick = onAsk,
                    )
                    KitLabel(
                        "Перед записью старые файлы сохранятся в отдельном снимке. " +
                            "При сбое файлы вернутся из снимка, профиль останется прежним.",
                    )
                }
                else -> KitLabel(
                    "Перенос пока невозможен: план не разрешает запись в этот файл.",
                    Modifier.testTag("finance-migrate-plan-blocked"),
                    color = Kit.Danger,
                )
            }
        }
        state.financeMigrationMessage?.let {
            KitLabel(it, Modifier.testTag("finance-migrate-done"), color = Kit.Text)
        }
        state.financeMigrationError?.let {
            KitLabel(it, Modifier.testTag("finance-migrate-error"), color = Kit.Danger)
        }
    }
}
