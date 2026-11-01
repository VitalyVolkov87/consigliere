@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.vitaly.budget.data.*
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun SettingsScreen(vm: AppVM, s: AppState) {
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    var fake by remember { mutableStateOf(fmtDmy(s.fakeToday)) }
    var importText by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var confirm by remember { mutableIntStateOf(0) }
    var newCat by remember { mutableStateOf("") }
    var newHol by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Section("Оформление")
        Card {
            Text("Тема", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Как в системе", "☀ Светлая", "🌙 Тёмная"), s.theme) { t -> vm.update { it.copy(theme = t) } }
        }

        Section("Категории покупок")
        Card {
            FlowRow {
                s.categories.forEach { c ->
                    ChipSel("$c  ✕", false) { vm.update { st -> st.copy(categories = st.categories - c) } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextFieldY(newCat, { newCat = it }, Modifier.weight(1f), "новая категория")
                Spacer(Modifier.width(8.dp))
                Pill("добавить", C.acc) {
                    val c = newCat.trim()
                    if (c.isNotEmpty() && c !in s.categories) vm.update { it.copy(categories = it.categories + c) }
                    newCat = ""
                }
            }
            Muted("Нажми на категорию, чтобы удалить. Старые покупки сохранят своё название категории.")
        }

        Section("Расчёт")
        Card {
            Text("Горизонт плана", fontWeight = FontWeight.Bold)
            Muted("На сколько вперёд считать доходы, платежи и сумму «на жизнь». Больше — точнее «резерв», но медленнее.")
            Spacer(Modifier.height(6.dp))
            val opts = listOf(36, 60, 120)
            Segmented(listOf("3 года", "5 лет", "10 лет"), opts.indexOf(s.horizonMonths).coerceAtLeast(0)) { i -> vm.update { it.copy(horizonMonths = opts[i]) } }
            KV("План начинается с", monthName(YearMonth.parse(s.startMonth)))
            Muted("Остатки долгов вводятся на начало плана. Сумма на жизнь выравнивается на ближайшие 13 месяцев: так большие траты и месяцы с низким доходом не проваливают отдельный период.")
        }
        Card {
            Text("Производственный календарь", fontWeight = FontWeight.Bold)
            Muted("Нужен для расчёта зарплаты: нормы рабочих дней, переносов выплат и отпускных. Для лет без списка берутся стандартные праздники.")
            val byYear = s.holidays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.groupBy { it.year }.toSortedMap()
            byYear.forEach { (y, ds) ->
                Text("$y — ${ds.size} праздничных будней", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                FlowRow { ds.sorted().forEach { dd -> ChipSel("${d(dd)} ✕", false) { vm.update { st -> st.copy(holidays = st.holidays - dd.toString()) } } } }
            }
            if (s.workSaturdays.isNotEmpty()) {
                Text("Рабочие субботы", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                FlowRow { s.workSaturdays.forEach { w -> ChipSel("${fmtDmy(w)} ✕", false) { vm.update { st -> st.copy(workSaturdays = st.workSaturdays - w) } } } }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                TextFieldY(newHol, { newHol = it }, Modifier.weight(1f), "дд.мм.гггг", TextAlign.Center)
                Spacer(Modifier.width(6.dp))
                Pill("праздник", C.acc) { parseDmy(newHol)?.let { x -> vm.update { it.copy(holidays = (it.holidays + x.toString()).distinct().sorted()) } }; newHol = "" }
                Spacer(Modifier.width(6.dp))
                Pill("раб. суббота", C.acc) { parseDmy(newHol)?.let { x -> vm.update { it.copy(workSaturdays = (it.workSaturdays + x.toString()).distinct().sorted()) } }; newHol = "" }
            }
        }
        Card(onClick = { vm.go(Route.Accounts) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Курсы валют", fontWeight = FontWeight.Bold); Muted(s.ratesDate?.let { "обновлены ${fmtDmy(it)}" + if (s.ratesAuto) ", автоматически по ЦБ" else ", вручную" } ?: "ещё не загружались") }
                Text("›")
            }
        }

        Section("Данные")
        Card {
            Text("Резервная копия", fontWeight = FontWeight.Bold)
            Muted("Все данные — одним текстом. Отправь себе в Telegram или заметки; восстановить — вставить текст ниже.")
            SecondaryButton("Поделиться копией…") {
                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "Деньги — резервная копия ${LocalDate.now()}"); putExtra(Intent.EXTRA_TEXT, vm.repo.exportJson()) }
                ctx.startActivity(Intent.createChooser(i, "Сохранить копию"))
            }
            SecondaryButton("Скопировать в буфер") { clip.setText(AnnotatedString(vm.repo.exportJson())); msg = "Скопировано" }
            TextFieldY(importText, { importText = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = "вставь сюда резервную копию")
            SecondaryButton("Загрузить из текста") { msg = if (vm.repo.importJson(importText)) "Загружено" else "Не удалось прочитать" }
            if (msg.isNotEmpty()) Muted(msg, color = C.live)
        }
        Card {
            Text("Проверка: подменить «сегодня»", fontWeight = FontWeight.Bold)
            Muted("Посмотреть, как всё будет выглядеть в другой день. Пусто — настоящая дата.")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                TextFieldY(fake, { fake = it }, Modifier.weight(1f), placeholder = "дд.мм.гггг")
                Spacer(Modifier.width(8.dp))
                Pill("применить", C.acc) { vm.update { st -> st.copy(fakeToday = parseDmy(fake)?.toString()) } }
            }
        }
        Card {
            Text("Начать заново", fontWeight = FontWeight.Bold)
            Muted("Сначала сделай резервную копию — всё введённое пропадёт.")
            when (confirm) {
                0 -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("С чистого листа", Modifier.weight(1f)) { confirm = 1 }
                    SecondaryButton("Мои исходные данные", Modifier.weight(1f)) { confirm = 2 }
                }
                1 -> PrimaryButton("Да, удалить всё и начать с нуля", C.pay) { vm.update { Defaults.empty(LocalDate.now()) }; confirm = 0; vm.tab(0) }
                else -> PrimaryButton("Да, вернуть данные из таблицы", C.pay) { vm.repo.reset(); confirm = 0; vm.tab(0) }
            }
            if (confirm != 0) SecondaryButton("Отмена") { confirm = 0 }
        }
        Muted("Версия ${ru.vitaly.budget.BuildConfig.VERSION_NAME}", Modifier.padding(top = 8.dp))
    }
}
