package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.LocalHistory
import com.wolfpaw.consigliere.data.RecordedMonth
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.summaryKey
import com.wolfpaw.consigliere.ui.kit.*
import kotlinx.coroutines.*

@Composable
internal fun FrozenMonth(state: AppState, p: Profile, archive: LocalHistory, id: String, ym: YearMonth, live: () -> Unit) {
    var record by remember(id, ym, p) { mutableStateOf<RecordedMonth?>(null) }
    var finished by remember(id, ym, p) { mutableStateOf(false) }
    LaunchedEffect(id, ym, p) {
        try {
            record = withContext(Dispatchers.IO) {
                archive.month(id, ym) ?: run {
                    val snapshot = historicalFeedSnapshot(p, ym)
                    val value = RecordedMonth.from(snapshot, ym, state.asOf)
                    if (value != null && state.summaryKey() == id && state.profile === p) archive.freeze(id, value)
                    archive.month(id, ym)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            record = null
        }
        finished = true
    }
    fun shift(step: Int) {
        state.moneyPart = null
        state.moneyPastOpen = false
        state.monthShift += step
    }
    Column(Modifier.fillMaxSize()) {
        KitStrip(Modifier.testTag("money-header")) {
            MonthNavigation(ym, true, ym > p.startMonth, true, { shift(it) }, onToday = { shift(-state.monthShift) })
        }
        val value = record
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = Kit.ScreenPad),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap), contentPadding = PaddingValues(bottom = Kit.ScreenPad)) {
            if (value == null) {
                item { KitLabel(if (finished) "Сохранённый месяц недоступен." else "Открываем месяц…") }
            } else {
                item {
                    KitCard {
                        KitTitle("Закрытый месяц")
                        KitLabel("Расчёт сохранён " + dayMonth(value.captured) + " " + value.captured.y +
                            ". Поздние правки видны в отдельном пересчёте.")
                        MoneyRow("Доходы", rubAmount(value.income), "fixed-income")
                        MoneyRow("Платежи", rubAmount(value.payments), "fixed-payments")
                        MoneyRow("Бюджет на покупки", rubAmount(value.budget), "fixed-budget")
                        MoneyRow("Занято покупками", rubAmount(value.spent), "fixed-used")
                        val over = value.signedBalance.v < 0
                        MoneyRow(if (over) "Перерасход" else "Остаток бюджета",
                            rubAmount(value.signedBalance), "fixed-left", valueColor = if (over) Kit.Warn else Kit.Text)
                        MoneyRow("На конец месяца", rubAmount(value.closing), "fixed-close")
                    }
                }
            }
            item { KitButton("Открыть пересчёт", fullWidth = true, secondary = true, onClick = live) }
            if (value != null) itemsIndexed(value.lines) { i, line ->
                MoneyRow(dayMonth(line.day) + " · " + line.title.ifBlank { "Движение" }, rubAmount(line.amount), "frozen-" + i)
            }
        }
    }
}
