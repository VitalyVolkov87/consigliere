package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.YearMonth

/** Название месяца для выбора: с заглавной буквы, как заголовок. */
private fun monthChoiceName(m: Int): String {
    val name = Months.nominative(m)
    return name.substring(0, 1).uppercase() + name.substring(1)
}

/** Подпись выбранной даты в строке выбора месяца и года. */
internal fun monthYearText(ym: YearMonth): String = monthChoiceName(ym.m) + " " + ym.y

/** Месяцы для выбора: все двенадцать, а не шаг по одному стрелками. */
internal fun monthChoices(): List<Int> = (1..12).toList()

/** Годы для выбора в пределах допустимого диапазона. */
internal fun yearChoices(minYear: Int, maxYear: Int): List<Int> =
    if (maxYear < minYear) emptyList() else (minYear..maxYear).toList()

/**
 * Сетка месяцев: три столбца на телефоне, четыре на широком экране и два при крупном шрифте.
 * Общий [KitChipFlow] даёт на телефоне два столбца и растягивает выбор на шесть рядов; здесь
 * названия месяцев короткие, поэтому их можно компактно собрать по три в ряд.
 */
@Composable
private fun MonthGrid(ym: YearMonth, tag: String, months: List<Int>, onChange: (YearMonth) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("$tag-months")) {
        val scale = LocalDensity.current.fontScale
        val columns = when {
            fontStepOf(scale).isBig -> 2
            maxWidth >= 600.dp -> 4
            else -> 3
        }
        Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            months.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                    row.forEach { m ->
                        Box(Modifier.weight(1f)) {
                            KitChip(
                                monthChoiceName(m),
                                selected = m == ym.m,
                                modifier = Modifier.fillMaxWidth().height(Kit.Touch),
                                tag = "$tag-month-$m",
                                talk = "Месяц: " + monthChoiceName(m),
                            ) { onChange(YearMonth(ym.y, m)) }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Выбор месяца и года для точки начала расчёта (решение владельца 19.12).
 *
 * Вместо четырёх стрелок «раньше/позже» строка открывает сетку месяцев и список лет.
 * Месяц выбирается одним касанием; годы листаются вбок, выбранный год подсвечен.
 * Значение меняет только вызывающий код: до его команды профиль не пишется.
 */
@Composable
fun MonthYearStepper(
    ym: YearMonth,
    tag: String,
    minYear: Int = 2000,
    maxYear: Int = 2100,
    onChange: (YearMonth) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val months = remember { monthChoices() }
    val years = remember(minYear, maxYear) { yearChoices(minYear, maxYear) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
        KitRow(
            label = "Месяц и год",
            modifier = Modifier.testTag("$tag-open"),
            value = monthYearText(ym),
            expanded = open,
            onClick = { open = !open },
        )
        if (open) {
            KitLabel("Месяц")
            MonthGrid(ym, tag, months, onChange)
            KitLabel("Год")
            if (years.isNotEmpty()) {
                val state = rememberLazyListState(
                    initialFirstVisibleItemIndex = (ym.y - minYear).coerceIn(0, years.lastIndex),
                )
                LazyRow(
                    Modifier.fillMaxWidth().testTag("$tag-years"),
                    state = state,
                    horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
                ) {
                    items(years, key = { it }) { year ->
                        KitChip(
                            year.toString(),
                            selected = year == ym.y,
                            tag = "$tag-year-$year",
                            talk = "Год: $year",
                        ) { onChange(YearMonth(year, ym.m)) }
                    }
                }
            }
        }
    }
}
