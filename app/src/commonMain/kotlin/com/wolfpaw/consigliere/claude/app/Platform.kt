package com.wolfpaw.consigliere.claude.app

import androidx.compose.runtime.Composable
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Moment
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Системная кнопка «Назад» (на iOS её нет — назад ведёт кнопка в шапке). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Сейчас по часам телефона, в местном времени. */
fun systemMoment(): Moment {
    val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return Moment(Date.of(t.year, t.monthNumber, t.dayOfMonth), t.hour * 60 + t.minute)
}
