package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.BankLine
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.dateText

/** Only older profiles can have manual overrides. Keep valid minima until explicitly corrected. */
@Composable
internal fun LegacyStatementReview(state: AppState, account: Account) {
    val terms = account.card ?: return
    for (record in terms.statements.filter { it.due >= state.asOf }) key(account.id, record) {
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var mode by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        val canMove = record.included.isEmpty() && (terms.lines.isEmpty() || terms.linesAt == record.checked)
        KitLabel(account.name + " · проверьте старую выписку", color = Kit.Warn)
        KitLabel(rubText(record.remaining) + " ₽ до " + dateText(record.due) +
            " внесены как обязательный минимум. Если это верно, ничего менять не нужно.")
        if (record.due.ym > record.checked.ym.next())
            KitLabel("Эта запись может скрыть промежуточный ежемесячный платёж.", color = Kit.Warn)
        if (mode.isEmpty()) {
            if (canMove) KitButton("В льготу", fullWidth = true, small = true,
                description = "Это сумма для льготы") { mode = "grace" }
            KitButton("Убрать минимум", secondary = true, small = true, fullWidth = true,
                description = "Убрать ручной минимум") { mode = "remove" }
        } else {
            val move = mode == "grace"
            KitLabel(if (move) "Сумма и срок останутся в расчёте льготы. Минимум будет рассчитан по условиям карты."
                else "Минимум будет рассчитан по условиям карты. Запись выписки будет удалена. Все переводы сохранятся.")
            KitButton(if (busy) "Проверяем" else "Подтвердить", fullWidth = true, enabled = !busy) {
                val changed = terms.copy(
                    statements = terms.statements - record,
                    linesAt = if (move) record.checked else terms.linesAt,
                    lines = if (move) terms.lines + BankLine(record.remaining, record.due, min = false) else terms.lines
                )
                val p = state.profile ?: return@KitButton
                if (account !in p.accounts) return@KitButton
                val next = p.copy(accounts = p.accounts.map { if (it.id == account.id) it.copy(card = changed) else it })
                busy = true
                error = null
                scope.launch {
                    try {
                        val preview = state.preparePreview(p, next)
                        if (preview == null || preview.blocked) {
                            error = "Не удалось пересчитать карту. Данные не изменены."
                        } else {
                            val outcome = state.edit { next }
                            if (outcome is SaveOutcome.Failed) error = outcome.message
                        }
                    } finally {
                        busy = false
                    }
                }
            }
            KitButton("Отмена", secondary = true, small = true, enabled = !busy) { mode = ""; error = null }
            error?.let { KitLabel(it, color = Kit.Danger) }
        }
    }
}
