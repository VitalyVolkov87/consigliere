package com.wolfpaw.consigliere.claude.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Periods
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

private val monthsGenitive = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)

private fun Date.human(): String = "$day ${monthsGenitive[month - 1]}"

/** Первый экран-заглушка: проверяет, что сборка, подпись и общее ядро работают на телефоне. */
@Composable
fun App(buildLabel: String) {
    val today = remember {
        val t = Clock.System.todayIn(TimeZone.currentSystemDefault())
        Date.of(t.year, t.monthNumber, t.dayOfMonth)
    }
    val periods = remember(today) { Periods.inMonth(today.yearMonth) }

    ConsigliereTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Консильери C", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Новая версия в разработке. $buildLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text("Сегодня ${today.human()}", style = MaterialTheme.typography.titleMedium)
                Text("Периоды месяца", style = MaterialTheme.typography.titleSmall)
                periods.forEach { p ->
                    val current = today in p
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${p.start.day}–${p.end.day}" + if (current) " · сейчас" else "",
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Text(
                            "${p.days} из ${p.monthDays} дн.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
