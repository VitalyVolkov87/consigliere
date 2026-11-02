@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

/**
 * Поле даты: по нажатию — календарь (дд.мм.гггг) или выбор месяца (мм.гггг).
 * Значение — текст в том же формате, что раньше вводился руками, поэтому подходит на место TextFieldY.
 * placeholder — что показать, когда пусто («сразу», «без конца»); если он задан, в окне есть «Очистить».
 */
@Composable
fun DateText(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", align: TextAlign = TextAlign.Center, month: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val clearable = placeholder.isNotBlank() && !placeholder.contains("гггг")
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { open = true }.padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(value.ifBlank { if (clearable) placeholder else "выбрать" }, Modifier.weight(1f), fontSize = 15.sp, textAlign = align,
            color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Icon(Icons.Filled.CalendarMonth, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!open) return
    if (month) MonthPickerDialog(parseMy(value), clearable, { ym -> onChange(ym?.let { fmtMy(it.toString()) } ?: ""); open = false }) { open = false }
    else {
        val init = parseDmy(value) ?: LocalDate.now()
        val st = rememberDatePickerState(initialSelectedDateMillis = init.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = {
                st.selectedDateMillis?.let { ms -> onChange(fmtDmy(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString())) }
                open = false }) { Text("Готово") } },
            dismissButton = {
                Row {
                    if (clearable) TextButton(onClick = { onChange(""); open = false }) { Text("Очистить") }
                    TextButton(onClick = { open = false }) { Text("Отмена") }
                }
            }) {
            DatePicker(st, title = null, headline = null, showModeToggle = false)
        }
    }
}

@Composable
private fun MonthPickerDialog(init: YearMonth?, clearable: Boolean, onPick: (YearMonth?) -> Unit, close: () -> Unit) {
    var year by remember { mutableIntStateOf((init ?: YearMonth.now()).year) }
    AlertDialog(onDismissRequest = close,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", fontSize = 26.sp, modifier = Modifier.clickable { year-- }.padding(horizontal = 14.dp))
                Text("$year", Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                Text("›", fontSize = 26.sp, modifier = Modifier.clickable { year++ }.padding(horizontal = 14.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..12).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { mo ->
                            val sel = init?.year == year && init.monthValue == mo
                            val name = java.time.Month.of(mo).getDisplayName(TextStyle.FULL_STANDALONE, Locale("ru"))
                            Text(name, Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (sel) C.acc else MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { onPick(YearMonth.of(year, mo)) }.padding(vertical = 12.dp),
                                textAlign = TextAlign.Center, fontSize = 13.sp, color = if (sel) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Отмена") } },
        dismissButton = { if (clearable) TextButton(onClick = { onPick(null) }) { Text("Очистить") } })
}
