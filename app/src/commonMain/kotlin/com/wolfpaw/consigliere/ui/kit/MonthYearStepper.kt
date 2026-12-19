package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Крутилки месяца и года для точки начала расчёта (решение владельца 17.12, `B-593`):
 * месяц вверх-вниз и год вверх-вниз, без текстового поля. Стрелка вверх значит раньше,
 * вниз позже. Значение месяца и года меняет вызывающий код: здесь только выбор.
 */
@Composable
fun MonthYearStepper(
    ym: YearMonth,
    tag: String,
    minYear: Int = 2000,
    maxYear: Int = 2100,
    onChange: (YearMonth) -> Unit,
) {
    val canPrev = ym > YearMonth(minYear, 1)
    val canNext = ym < YearMonth(maxYear, 12)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            KitLabel("Месяц")
            KitIconButton(
                KitIcon.UP,
                "Месяц раньше",
                Modifier.testTag("$tag-month-prev"),
                enabled = canPrev,
            ) { onChange(ym.prev()) }
            Text(
                Months.nominative(ym.m),
                Modifier.widthIn(min = 112.dp).testTag("$tag-month"),
                textAlign = TextAlign.Center,
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.SemiBold,
            )
            KitIconButton(
                KitIcon.DOWN,
                "Месяц позже",
                Modifier.testTag("$tag-month-next"),
                enabled = canNext,
            ) { onChange(ym.next()) }
        }
        Spacer(Modifier.width(20.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            KitLabel("Год")
            KitIconButton(
                KitIcon.UP,
                "Год раньше",
                Modifier.testTag("$tag-year-prev"),
                enabled = ym.y > minYear,
            ) { onChange(YearMonth(ym.y - 1, ym.m)) }
            Text(
                ym.y.toString(),
                Modifier.widthIn(min = 64.dp).testTag("$tag-year"),
                textAlign = TextAlign.Center,
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.SemiBold,
            )
            KitIconButton(
                KitIcon.DOWN,
                "Год позже",
                Modifier.testTag("$tag-year-next"),
                enabled = ym.y < maxYear,
            ) { onChange(YearMonth(ym.y + 1, ym.m)) }
        }
    }
}
