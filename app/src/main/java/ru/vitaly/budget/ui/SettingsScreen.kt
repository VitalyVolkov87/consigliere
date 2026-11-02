@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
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
    var msg by remember { mutableStateOf("") }
    var confirm by remember { mutableIntStateOf(0) }
    var newCat by remember { mutableStateOf("") }
    var newHol by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Section("Профили")
        Card {
            val pr by vm.repo.profiles.collectAsState()
            var newName by remember { mutableStateOf("") }
            var del by remember { mutableStateOf<String?>(null) }
            var edit by remember { mutableStateOf<String?>(null) }
            pr.list.forEach { p ->
                val on = p.id == pr.active
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    androidx.compose.material3.RadioButton(on, { if (!on) { vm.repo.switchTo(p.id); vm.tab(0) } })
                    if (edit == p.id) {
                        var nm by remember(p.id) { mutableStateOf(p.name) }
                        TextFieldY(nm, { nm = it }, Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        RoundIcon(androidx.compose.material.icons.Icons.Filled.Check, "Сохранить", 34.dp) { if (nm.isNotBlank()) vm.repo.rename(p.id, nm.trim()); edit = null }
                    } else {
                        Text(p.name, Modifier.weight(1f).clickable { if (!on) { vm.repo.switchTo(p.id); vm.tab(0) } }, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                        if (del == p.id) {
                            Pill(if (pr.list.size == 1) "удалить — будет чистое приложение" else "удалить навсегда", C.pay, filled = true) { vm.repo.delete(p.id); del = null; vm.tab(0) }
                            Spacer(Modifier.width(6.dp))
                            RoundIcon(androidx.compose.material.icons.Icons.Filled.Close, "Отмена", 34.dp) { del = null }
                        } else {
                            RoundIcon(androidx.compose.material.icons.Icons.Filled.Edit, "Переименовать", 34.dp) { edit = p.id }
                            Spacer(Modifier.width(6.dp))
                            RoundIcon(androidx.compose.material.icons.Icons.Filled.ContentCopy, "Копия", 34.dp) { vm.repo.copyOf(p.id, p.name + " (копия)") }
                            Spacer(Modifier.width(6.dp))
                            RoundIcon(androidx.compose.material.icons.Icons.Filled.Delete, "Удалить", 34.dp) { del = p.id }
                        }
                    }
                }
            }
            // новый профиль — последняя строка
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Spacer(Modifier.width(48.dp))
                TextFieldY(newName, { newName = it }, Modifier.weight(1f), "новый профиль: название")
                Spacer(Modifier.width(6.dp))
                RoundIcon(androidx.compose.material.icons.Icons.Filled.Add, "Создать", 34.dp) {
                    vm.repo.create(newName.trim().ifBlank { "Новый профиль" }, Defaults.empty(LocalDate.now())); newName = ""; vm.tab(0)
                }
            }
            Muted("Кружок слева — активный профиль. Копия — проверить сценарий, не трогая исходные данные. Новый профиль начинается с мастера настройки.")
        }

        Section("Резервная копия")
        Card {
            Muted("В файл сохраняются все профили сразу. При загрузке профили из файла добавляются к твоим; профиль, который уже есть, заменяется версией из файла.")
            val today = LocalDate.now()
            val save = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) msg = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(vm.repo.exportAll().toByteArray()) }; "Сохранено" }.getOrDefault("Не удалось сохранить")
            }
            val load = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) msg = runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText() }.getOrNull()
                    ?.let { t -> vm.repo.importAll(t)?.let { "Загружено профилей: $it" } ?: "Это не резервная копия «Денег»" } ?: "Не удалось открыть файл"
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                PrimaryButton("Сохранить в файл", modifier = Modifier.weight(1f)) { save.launch("dengi_$today.json") }
                SecondaryButton("Загрузить из файла", Modifier.weight(1f)) { load.launch(arrayOf("application/json", "text/plain", "*/*")) }
            }
            SecondaryButton("Текстовая версия ›") { vm.go(Route.BackupText) }
            if (msg.isNotEmpty()) Muted(msg, color = C.live)
        }

        Section("Оформление")
        Card {
            Text("Тема", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Как в системе", "☀ Светлая", "🌙 Тёмная"), s.theme) { t -> vm.update { it.copy(theme = t) } }
        }

        Card(onClick = { vm.go(Route.Categories) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Категории трат", fontWeight = FontWeight.Bold); Muted(s.categories.joinToString().ifEmpty { "нет" }) }
                Text("›")
            }
        }

        Section("Расчёт")
        Card {
            Text("Периоды внутри месяца", fontWeight = FontWeight.Bold)
            val (b1, b2) = ru.vitaly.budget.engine.Engine.bounds(s)
            Muted("Месяц делится на три части по дням поступлений: сейчас 1–${b1 - 1}, ${b1}–${b2 - 1}, $b2–конец. По умолчанию — дни выплаты зарплаты и аванса. «Сегодня» показывает текущую часть.")
            FieldRow("Первая граница (число)") { IntField(b1, { v -> vm.update { it.copy(periodDays = listOf(v, b2)) } }) }
            FieldRow("Вторая граница (число)") { IntField(b2, { v -> vm.update { it.copy(periodDays = listOf(b1, v)) } }) }
            if (s.periodDays.isNotEmpty()) Pill("как в зарплате", C.acc) { vm.update { it.copy(periodDays = emptyList()) } }
            Spacer(Modifier.height(10.dp))
            Text("Горизонт плана", fontWeight = FontWeight.Bold)
            Muted("На сколько вперёд считать доходы, платежи и сумму «на жизнь». Больше — точнее «резерв», но медленнее.")
            Spacer(Modifier.height(6.dp))
            val opts = listOf(36, 60, 120)
            Segmented(listOf("3 года", "5 лет", "10 лет"), opts.indexOf(s.horizonMonths).coerceAtLeast(0)) { i -> vm.update { it.copy(horizonMonths = opts[i]) } }
            var stT by remember(s.startMonth) { mutableStateOf(fmtMy(s.startMonth)) }
            var ask by remember { mutableStateOf(false) }
            FieldRow("Учёт ведётся с (мм.гггг)") { DateText(stT, { stT = it; ask = false }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
            val newYm = parseMy(stT)
            if (newYm != null && newYm.toString() != s.startMonth) {
                if (!ask) Pill("изменить начало учёта", C.acc) { ask = true }
                else {
                    Muted("Остатки кредитов в их карточках — это остатки на начало учёта. После смены впиши их на ${monthName(newYm).lowercase()}, а остатки счетов — на день до начала (или через «сверить»). Ручные правки периодов сохранятся за своими месяцами.", color = C.bill)
                    PrimaryButton("Да, считать с ${monthName(newYm).lowercase()}") { vm.update { Defaults.changeStart(it, newYm) }; ask = false }
                }
            }
            Muted("Это месяц, на начало которого введены остатки счетов и долгов. Раньше него данных нет, поэтому в прошлое план не листается; каждый прожитый месяц остаётся в истории. Сумма на жизнь выравнивается на ближайшие 13 месяцев: так большие траты и месяцы с низким доходом не проваливают отдельный период.")
        }
        Card(onClick = { vm.go(Route.Taxes) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Налог с зарплаты", fontWeight = FontWeight.Bold); Muted(if (s.tax.enabled) "${s.tax.name}: " + s.tax.main.joinToString(" → ") { "${pct(it.ratePct)}%" } else "не удерживается") }
                Text("›")
            }
        }
        Card(onClick = { vm.go(Route.Currencies) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Валюты и курсы", fontWeight = FontWeight.Bold); Muted(if (s.currencies.isEmpty()) "только рубли" else s.currencies.joinToString { "$it ${pct(s.rate(it))} ₽" }) }
                Text("›")
            }
        }

        Section("На жизнь")
        Card {
            val ls = s.live
            fun setL(f: (LiveSettings) -> LiveSettings) = vm.update { it.copy(live = f(it.live)) }
            Text("Горизонт сглаживания", fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 4.dp)) {
                listOf(6 to "6 мес.", 12 to "12 мес.", 24 to "24 мес.", 0 to "весь план").forEach { (v, t) -> ChipSel(t, ls.horizonMonths == v) { setL { it.copy(horizonMonths = v) } } }
            }
            Muted("Сумма «на жизнь» одинаковая ступеньками: до самой «узкой» точки впереди (где денег впритык) или до края горизонта. Длиннее горизонт — ровнее сумма, но откладывать на будущие траты начнёшь раньше. Ступеньки считаются от начала плана и не пересчитываются сами по себе — только когда факт расходится с планом или ты меняешь данные.")
            Muted("Потратил больше или меньше — это факт: разница сама раскладывается на следующие периоды до «узкой» точки.", Modifier.padding(top = 6.dp))
            FieldRow("Рост на жизнь, % в год") { NumField(ls.growthPct, { v -> setL { it.copy(growthPct = v.coerceIn(0.0, 50.0)) } }, 70.dp) }
            Muted("С каждым январём сумма растёт на этот процент — под инфляцию. 0 — без роста.")
            FieldRow("Своя сумма в месяц") { MoneyField(ls.fixedMonthly.takeIf { it > 0 }, { v -> setL { it.copy(fixedMonthly = v ?: 0) } }, width = 120.dp, placeholder = "авто") }
            Muted("Если задать — на жизнь будет ровно столько, остальное уйдёт в резерв. В «Месяцах» видно, не уходит ли остаток в минус.")
        }

        Section("Напоминания")
        Card {
            val nt = s.notify
            fun setN(f: (NotifySettings) -> NotifySettings) = vm.update { it.copy(notify = f(it.notify)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Платежи завтра"); Muted("кредиты и постоянные платежи") }; androidx.compose.material3.Switch(nt.payments, { v -> setN { it.copy(payments = v) } }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Поступления сегодня"); Muted("подтвердить, что зарплата пришла") }; androidx.compose.material3.Switch(nt.income, { v -> setN { it.copy(income = v) } }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Внести остатки в конце периода"); Muted("вечером последнего дня каждого периода") }; androidx.compose.material3.Switch(nt.balances, { v -> setN { it.copy(balances = v) } }) }
            FieldRow("Утром с, час") { IntField(nt.morningHour, { v -> setN { it.copy(morningHour = v.coerceIn(5, 14)) } }) }
            FieldRow("Вечером с, час") { IntField(nt.eveningHour, { v -> setN { it.copy(eveningHour = v.coerceIn(15, 23)) } }) }
            Muted("Если уведомления не приходят — разреши их приложению в настройках Android.")
        }
        Card {
            val ctx2 = androidx.compose.ui.platform.LocalContext.current
            var on by remember { mutableStateOf(ru.vitaly.budget.sys.BankListener.enabled(ctx2)) }
            val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(life) {
                val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) on = ru.vitaly.budget.sys.BankListener.enabled(ctx2) }
                life.lifecycle.addObserver(o); onDispose { life.lifecycle.removeObserver(o) }
            }
            Text("Траты из уведомлений банка", fontWeight = FontWeight.Bold)
            Muted("Приложение читает уведомления банков (Сбер, ВТБ, Т-Банк, Альфа и др.) и СМС, находит покупки и показывает их на «Сегодня» — остаётся нажать «записать». Текст уведомлений никуда не отправляется, всё остаётся на телефоне.")
            Text(if (on) "✓ включено" else "выключено", color = if (on) C.live else C.res, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            SecondaryButton(if (on) "Настройки доступа к уведомлениям" else "Включить доступ к уведомлениям") {
                ctx2.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            if (s.bankAccounts.isNotEmpty()) {
                Muted("Куда записываются траты (запоминается при первой записи из формы):", Modifier.padding(top = 6.dp))
                s.bankAccounts.forEach { (pkg, acc) -> KV(ru.vitaly.budget.data.BankParser.banks[pkg] ?: "СМС", s.acc(acc)?.name ?: s.loans.firstOrNull { it.id == acc }?.name ?: "—") }
            }
        }

        Section("Данные")
        Card {
            Text("Автокопии", fontWeight = FontWeight.Bold)
            Muted("Каждый день приложение само сохраняет копию профиля (последние 14 дней). Копии хранятся в профиле и удаляются вместе с ним. Чтобы сохранить копию вне телефона — «Сохранить в файл» выше.")
            val pid = vm.repo.profiles.collectAsState().value.active
            val list = remember(s) { vm.repo.backups().filter { it.profile == pid }.take(7) }
            if (list.isEmpty()) Muted("Копий пока нет — появится после первого изменения.")
            var ask by remember { mutableStateOf<ru.vitaly.budget.data.Repo.Backup?>(null) }
            list.forEach { b ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(runCatching { dy(LocalDate.parse(b.date)) }.getOrDefault(b.date), Modifier.weight(1f))
                    if (ask == b) {
                        Pill("точно вернуть?", C.pay, filled = true) { msg = if (vm.repo.restore(b)) "Восстановлено на ${b.date}" else "Не удалось"; ask = null }
                    } else Pill("вернуть", C.acc) { ask = b }
                }
            }
        }
        Card {
            Text("Удалить все данные", fontWeight = FontWeight.Bold)
            Muted("Все данные хранятся только в профилях, вместе с их автокопиями. Удаление профиля удаляет и их; удаление последнего — чистое приложение с мастером настройки.")
            var ask by remember { mutableStateOf(false) }
            if (ask) {
                PrimaryButton("Удалить все профили и копии", C.pay) { vm.repo.wipeAll(); ask = false; vm.tab(0) }
                SecondaryButton("Отмена") { ask = false }
            } else SecondaryButton("Удалить все данные…") { ask = true }
        }
        Muted("Версия ${ru.vitaly.budget.BuildConfig.VERSION_NAME}", Modifier.padding(top = 8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaxScreen(vm: AppVM, s: AppState) {
    var t by remember { mutableStateOf(s.tax) }
    var ytdM by remember { mutableStateOf(fmtMy(t.ytdMonth)) }
    @Composable
    fun Brackets(title: String, list: List<TaxBracket>, onChange: (List<TaxBracket>) -> Unit) {
        Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        list.forEachIndexed { i, b ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                key(i, list.size) { NumField(b.ratePct, { v -> onChange(list.mapIndexed { j, x -> if (j == i) x.copy(ratePct = v) else x }) }, 64.dp) }
                Text(" %  ", modifier = Modifier.padding(horizontal = 2.dp))
                Text(if (i == list.lastIndex) "свыше" else "до", modifier = Modifier.width(44.dp))
                if (i < list.lastIndex) key(i, list.size) { MoneyField(b.upTo, { v -> onChange(list.mapIndexed { j, x -> if (j == i) x.copy(upTo = v ?: 0) else x }) }, width = 120.dp) }
                else Text(if (i > 0) money(list[i - 1].upTo) else "0", modifier = Modifier.width(120.dp), textAlign = TextAlign.End)
                Spacer(Modifier.weight(1f))
                if (list.size > 1) Pill("✕", C.res) { onChange(list.filterIndexed { j, _ -> j != i }.let { l -> l.mapIndexed { j, x -> if (j == l.lastIndex) x.copy(upTo = 0) else x } }) }
            }
        }
        Pill("+ ступень", C.acc) {
            val last = list.lastOrNull()
            val prev = if (list.size >= 2) list[list.size - 2].upTo else 0L
            onChange(list.dropLast(1) + TaxBracket(prev + 1_000_000, last?.ratePct ?: 13.0) + TaxBracket(0, (last?.ratePct ?: 13.0) + 2))
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Удерживать налог с зарплаты", fontWeight = FontWeight.Bold); Muted("Выключи, если зарплата указывается уже «на руки» или налога нет.") }
                androidx.compose.material3.Switch(t.enabled, { t = t.copy(enabled = it) })
            }
            if (t.enabled) {
                FieldRow("Название") { TextFieldY(t.name, { t = t.copy(name = it) }, Modifier.width(150.dp)) }
                Brackets("Шкала: оклад, отпускные, премии", t.main) { t = t.copy(main = it) }
                Muted("Ставка применяется к доходу с начала года: например, 13% до 2,4 млн, с суммы сверх — 15%.")
                Brackets("Районный коэффициент и северные надбавки", t.allowance) { t = t.copy(allowance = it) }
                Muted("В РФ облагаются отдельно: 13% до 5 млн, сверх — 15%. Удали все ступени, чтобы считать по основной шкале.")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Column(Modifier.weight(1f)) { Text("Удерживать налог с аванса"); Muted("большинство работодателей удерживают сразу") }
                    androidx.compose.material3.Switch(t.withholdAdvance, { t = t.copy(withholdAdvance = it) })
                }
            }
        }
        if (t.enabled) Card {
            Text("Доход с начала года", fontWeight = FontWeight.Bold)
            Muted("Нужен, чтобы понять, когда начнётся повышенная ставка. Возьми из расчётного листка «облагаемый доход с начала года» (без районного и северных).")
            FieldRow("на начало месяца (мм.гггг)") { DateText(ytdM, { x -> ytdM = x; parseMy(x)?.let { t = t.copy(ytdMonth = it.toString()) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
            FieldRow("сумма") { MoneyField(t.ytdBase, { t = t.copy(ytdBase = it ?: 0) }, width = 130.dp) }
        }
        PrimaryButton("Сохранить") { vm.update { it.copy(tax = t) }; vm.back() }
        SecondaryButton("Вернуть НДФЛ РФ по умолчанию") { t = TaxSettings(ytdMonth = t.ytdMonth, ytdBase = t.ytdBase) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurrencyScreen(vm: AppVM, s: AppState) {
    var code by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Text("Основная валюта: рубль ₽", fontWeight = FontWeight.Bold)
            Muted("Все итоги считаются в рублях. Счета, зарплаты и доходы в других валютах пересчитываются по курсу.")
        }
        Section("Мои валюты")
        Card {
            if (s.currencies.isEmpty()) Muted("Пока только рубли.")
            s.currencies.forEach { c ->
                val manual = c in s.manualRates
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("1 ${Rates.names[c] ?: c} =", fontWeight = FontWeight.SemiBold)
                        Muted(if (manual) "курс задан вручную" else if (s.rate(c) > 0) "по ЦБ${s.ratesDate?.let { " на ${fmtDmy(it)}" } ?: ""}" else "ЦБ не даёт курс — впиши вручную")
                    }
                    key(c, s.ratesDate) { NumField(s.rate(c), { v -> vm.update { it.copy(rates = it.rates + (c to v), manualRates = (it.manualRates + c).distinct()) } }, 100.dp) }
                    Text(" ₽")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (manual) Pill("брать курс ЦБ", C.acc) { vm.update { it.copy(manualRates = it.manualRates - c) }; vm.refreshRates(true) }
                    val used = s.accounts.any { it.currency == c } || s.otherIncomes.any { it.currency == c } || s.salaries.any { it.currency == c }
                    if (!used) Pill("убрать", C.res) { vm.update { it.copy(currencies = it.currencies - c) } }
                }
            }
            Text("Добавить валюту", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            FlowRow(Modifier.padding(top = 4.dp)) {
                Rates.names.filterKeys { it !in s.currencies }.forEach { (c, n) ->
                    ChipSel("${Rates.sign(c)} $n", false) { vm.update { st -> st.copy(currencies = (st.currencies + c).distinct()) }; vm.refreshRates(true) }
                }
            }
            Muted("Нет нужной? Впиши её международный код из трёх букв — он есть в банковском приложении рядом с суммой (например, GBP — фунт, THB — бат).")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                TextFieldY(code, { code = it.uppercase().filter { ch -> ch.isLetter() }.take(3) }, Modifier.weight(1f), "код, например GBP")
                Spacer(Modifier.width(8.dp))
                Pill("добавить", C.acc) {
                    if (code.length == 3 && code != "RUB") { val c = code; vm.update { it.copy(currencies = (it.currencies + c).distinct()) }; vm.refreshRates(true) }
                    code = ""
                }
            }
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Обновлять курсы по ЦБ"); Muted("раз в день при открытии, нужен интернет") }
                androidx.compose.material3.Switch(s.ratesAuto, { v -> vm.update { it.copy(ratesAuto = v) }; if (v) vm.refreshRates(true) })
            }
            Pill("обновить сейчас", C.acc) { vm.refreshRates(true) }
        }
    }
}

@Composable
fun CategoriesScreen(vm: AppVM, s: AppState) {
    var newCat by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Muted("Категории помогают понять, куда уходят деньги. Можно переименовать, поменять порядок или удалить. Переименование меняет категорию и у уже записанных трат. Лимит — сколько готов тратить на категорию в месяц: в «Расходах» будет видно, сколько осталось.", Modifier.padding(4.dp))
        Card {
            s.categories.forEachIndexed { i, c ->
                var ask by remember(c) { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    var t by remember(c) { mutableStateOf(c) }
                    TextFieldY(t, { t = it }, Modifier.weight(1f))
                    if (t.isNotBlank() && t != c) { Spacer(Modifier.width(4.dp)); Pill("✓", C.live, filled = true) {
                        val nn = t.trim()
                        vm.update { st -> st.copy(categories = st.categories.map { if (it == c) nn else it }.distinct(),
                            purchases = st.purchases.map { if (it.category == c) it.copy(category = nn) else it },
                            catLimits = st.catLimits[c]?.let { v -> st.catLimits - c + (nn to v) } ?: st.catLimits,
                            plans = st.plans.map { if (it.category == c) it.copy(category = nn) else it }) }
                    } }
                    Spacer(Modifier.width(4.dp))
                    if (i > 0) Pill("↑", C.acc) { vm.update { st -> st.copy(categories = st.categories.toMutableList().apply { add(i - 1, removeAt(i)) }) } }
                    Spacer(Modifier.width(4.dp))
                    if (ask) Pill("удалить", C.pay, filled = true) { vm.update { st -> st.copy(categories = st.categories - c) } }
                    else Pill("✕", C.res) { ask = true }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)) {
                    Muted("лимит в месяц", Modifier.weight(1f))
                    MoneyField(s.catLimits[c], { v -> vm.update { st -> st.copy(catLimits = if (v == null || v <= 0) st.catLimits - c else st.catLimits + (c to v)) } }, width = 110.dp, placeholder = "нет")
                }
            }
            if (s.categories.isEmpty()) Muted("Категорий нет — траты попадут в «Без категории».")
        }
        Card {
            Text("Новая категория", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                TextFieldY(newCat, { newCat = it }, Modifier.weight(1f), "например, Спорт")
                Spacer(Modifier.width(8.dp))
                Pill("добавить", C.acc) {
                    val c = newCat.trim()
                    if (c.isNotEmpty() && c !in s.categories) vm.update { it.copy(categories = it.categories + c) }
                    newCat = ""
                }
            }
            Muted("Удалённая категория остаётся у старых трат, но в выборе её больше не будет.")
        }
    }
}


/** Текстовая версия резервной копии: все профили одним текстом. */
@Composable
fun BackupTextScreen(vm: AppVM) {
    val clip = LocalClipboardManager.current
    var text by remember { mutableStateOf(vm.repo.exportAll()) }
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Muted("Все профили одним текстом. «Обновить» загружает текст из поля: профили добавятся, существующие заменятся.")
        androidx.compose.foundation.text.BasicTextField(text, { text = it },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(androidx.compose.material3.MaterialTheme.colorScheme.primary),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest).padding(8.dp).verticalScroll(rememberScrollState()))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Скопировать", Modifier.weight(1f)) { clip.setText(AnnotatedString(text)); msg = "Скопировано в буфер" }
            SecondaryButton("Вставить", Modifier.weight(1f)) { clip.getText()?.text?.let { text = it; msg = "Вставлено — нажми «Обновить»" } }
        }
        PrimaryButton("Обновить") { msg = vm.repo.importAll(text)?.let { n -> text = vm.repo.exportAll(); "Загружено профилей: $n" } ?: "Текст не читается как резервная копия" }
        if (msg.isNotEmpty()) Muted(msg, color = C.live)
    }
}
