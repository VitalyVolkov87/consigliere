package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.SeriesId
import com.wolfpaw.consigliere.core.model.SeriesVersion
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.categoryIdFor
import com.wolfpaw.consigliere.core.series.activeVersion
import com.wolfpaw.consigliere.core.series.changeSeriesFrom
import com.wolfpaw.consigliere.core.series.deleteSeries
import com.wolfpaw.consigliere.core.series.seriesDeleteProblem
import com.wolfpaw.consigliere.core.series.nextSeriesEntry
import com.wolfpaw.consigliere.core.series.stopSeriesProblem
import com.wolfpaw.consigliere.core.series.stopSeriesAfter
import com.wolfpaw.consigliere.core.series.versionsOf
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitActionPair
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.signedMoneyTyping

/**
 * Горизонт вхождений серии для листа: последний день окна FinanceSnapshot. У заблокированного снимка
 * окна нет, тогда остаётся только дата расчёта: старый расчёт за горизонт не спрашивается.
 */
internal fun seriesHorizon(snapshot: FinanceSnapshot?, asOf: Date): Date =
    snapshot?.takeIf { !it.blocked }?.months?.lastOrNull()?.ym?.last ?: asOf

/** Название повтора в шапке листа и в списке: человек видит то, что сам назвал. */
internal fun seriesTitle(version: SeriesVersion): String = when {
    version.payCard -> "Погашение карты"
    version.kind == OpKind.TRANSFER && (version.note.isBlank() || version.note.trim().equals("Доход", ignoreCase = true)) -> "Перевод"
    version.note.isNotBlank() -> version.note.trim()
    version.kind == OpKind.INCOME -> "Доход"
    version.kind == OpKind.TRANSFER -> "Перевод"
    else -> "Трата"
}

/** Когда приходит повтор: «каждого 1 числа», «раз в 3 месяца», «каждые 30 дней». */
internal fun seriesWhen(version: SeriesVersion): String {
    val days = version.everyDays
    if (days != null) return daysText(days)
    return if (version.everyMonths <= 1) "каждого " + version.day + " числа"
    else version.day.toString() + " числа, " + everyMonthsText(version.everyMonths)
}

/**
 * Повтор это обычная транзакция со свойством повторяемости: те же поля, что при правке записи
 * (сумма, счёт, название, день, категория), и тумблер «Повторять».
 *
 * Сохранение меняет будущие платежи с ближайшего, прошлые месяцы не переписываются. Выключенный
 * тумблер и «Сохранить» останавливают повтор: с завтрашнего дня новых платежей нет, сегодняшний
 * и прошлые остаются. Удалить можно только повтор, у которого ещё не было платежей (`seriesDeleteProblem`).
 */
@Composable
fun SeriesSheet(state: AppState, seriesId: SeriesId, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val horizon = seriesHorizon(state.financeSnapshot, state.asOf)
    val entry = remember(profile, seriesId, state.asOf, horizon) { profile.nextSeriesEntry(seriesId, state.asOf, horizon) }
    val versions = versionsOf(profile.seriesVersions, seriesId)
    val first = versions.firstOrNull()
    if (first == null) {
        ExplainSheet("Повтор", onClose) { KitLabel("Повтора больше нет.") }
        return
    }
    val head = activeVersion(profile.seriesVersions, seriesId, entry?.originalDate ?: state.asOf) ?: first
    val title = seriesTitle(head)
    val payCard = head.payCard
    val transfer = head.kind == OpKind.TRANSFER && !payCard
    val deleteProblem = profile.seriesDeleteProblem(seriesId, state.asOf)
    var hint by remember(seriesId) { mutableStateOf<String?>(null) }
    var askDelete by remember(seriesId) { mutableStateOf(false) }

    if (entry == null) {
        Box(Modifier.fillMaxSize()) {
            ExplainSheet(title, onClose) {
                EditNote("Повтор завершён. Следующих платежей нет, прошлые платежи сохранены.")
                hint?.let { EditHint(it) }
                if (deleteProblem != null) EditNote(deleteProblem)
                if (deleteProblem == null) {
                    KitButton("Удалить", Modifier.testTag("series-delete"), danger = true, fullWidth = true) { askDelete = true }
                }
            }
            if (askDelete) {
                SeriesDeleteConfirm(state, seriesId, title, onClose, onCancel = { askDelete = false }, onFailed = { askDelete = false; hint = it })
            }
        }
        return
    }

    var amountText by remember(seriesId) {
        mutableStateOf(if (head.mode == SeriesAmountMode.COVER_SHORTFALL) "" else rubText(head.amount))
    }
    var dayText by remember(seriesId) { mutableStateOf(head.day.toString()) }
    var daysText by remember(seriesId) { mutableStateOf(head.everyDays?.toString() ?: "30") }
    var noteText by remember(seriesId) { mutableStateOf(head.note) }
    var account by remember(seriesId) { mutableStateOf(head.accountId) }
    var to by remember(seriesId) { mutableStateOf(head.to) }
    var category by remember(seriesId) { mutableStateOf(head.categoryName) }
    var mode by remember(seriesId) { mutableStateOf(head.mode) }
    var repeatOn by remember(seriesId) { mutableStateOf(true) }

    val customDays = head.everyDays != null
    val auto = transfer && mode == SeriesAmountMode.COVER_SHORTFALL
    val accounts = profile.accountsInDisplayOrder().filter { !it.savings }
    val targets = profile.accountsInDisplayOrder().filter { it.id != account }
    val cards = profile.accountsInDisplayOrder().filter { it.kind == Account.Kind.CREDIT_CARD }
    val sources = paymentSources(profile, state.asOf)

    /** Меняем ближайшую версию, не заменяя последующие условия. */
    fun draft(p: Profile, from: Date, sum: Kop, dayOfMonth: Int): Profile =
        p.changeSeriesFrom(
                seriesId = seriesId,
                from = from,
                notBefore = state.asOf,
                amount = sum,
                day = dayOfMonth,
                // Периодичность в правке не меняется: месяц остаётся месяцем, свой шаг шагом.
                everyMonths = head.everyMonths,
                everyDays = if (customDays) repeatEveryDays(RepeatPeriod.CUSTOM, daysText) else null,
                categoryId = if (head.kind == OpKind.SPEND) categoryIdFor(p, category) else head.categoryId,
                categoryName = if (head.kind == OpKind.SPEND) category else head.categoryName,
                note = noteText.trim(),
                account = account,
                to = to,
                mode = if (transfer) mode else head.mode,
            )

    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    fun submit(next: Profile) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                val outcome = state.editPrepared(profile, next)
                if (outcome is SaveOutcome.Failed) hint = outcome.message else onClose()
            } finally {
                saving = false
            }
        }
    }
    if (saving) {
        ExplainSheet("Сохранение", onClose) {
            EditNote("Проверяем план. Если закрыть форму до окончания расчёта, правка будет отменена.")
        }
        return
    }

    fun save() {
        if (!repeatOn) {
            profile.stopSeriesProblem(seriesId, state.asOf)?.let { hint = it; return }
            submit(profile.stopSeriesAfter(seriesId, state.asOf))
            return
        }
        val sum = if (auto) head.amount else parseRubText(amountText)
        if (!auto && (sum == null || sum.v <= 0L)) {
            hint = "Укажите сумму больше нуля."
            return
        }
        val sumKop = sum ?: head.amount
        if (transfer && (to == null || to == account)) {
            hint = "Куда переводить: выберите другой счёт."
            return
        }
        if (payCard && to == null) {
            hint = "Выберите карту, которую гасим."
            return
        }
        var day = head.day
        if (repeatOn) {
            if (customDays) {
                repeatPeriodProblem(RepeatPeriod.CUSTOM, daysText)?.let { hint = it; return }
            } else {
                val picked = dayText.trim().toIntOrNull()
                if (picked == null || picked !in 1..31) {
                    hint = "День месяца: число от 1 до 31."
                    return
                }
                day = picked
            }
        }
        val from = entry.originalDate
        val next = try {
            draft(profile, from, sumKop, day)
        } catch (_: IllegalArgumentException) {
            hint = "Проверьте день и сумму. Новая дата не должна затрагивать прошлое или другие условия повтора."
            return
        }
        submit(next)
    }

    Box(Modifier.fillMaxSize()) {
    ExplainSheet(title, onClose) {
        if (auto) {
            EditLabel("Сумма")
            EditNote("Считается каждый раз по нехватке получателя")
        } else {
            EditAmountField(
                value = amountText,
                onValueChange = { text ->
                    amountText = if (parseRubText(text) != null) signedMoneyTyping(text) else text
                    hint = null
                },
                onClear = { amountText = "" },
                tag = "series-amount",
            )
        }

        if (transfer) {
            EditLabel("Откуда")
            EditAccountChips(accounts, account, "series-account") { picked ->
                account = picked
                if (to == picked) to = null
                hint = null
            }
            EditLabel("Куда")
            EditAccountChips(targets, to, "series-to") { picked ->
                to = picked
                hint = null
            }
            EditLabel("Сумма перевода")
            Row(Modifier.fillMaxWidth()) {
                EditChip("Одна сумма", mode == SeriesAmountMode.FIXED, "series-mode-fixed") {
                    mode = SeriesAmountMode.FIXED
                    hint = null
                }
                EditChip("Покрывать нехватку", mode == SeriesAmountMode.COVER_SHORTFALL, "series-mode-cover") {
                    mode = SeriesAmountMode.COVER_SHORTFALL
                    hint = null
                }
            }
        } else if (payCard) {
            EditLabel("Какую карту гасим")
            EditAccountChips(cards, to, "series-card") { picked ->
                to = picked
                hint = null
            }
            EditLabel("С какого счёта")
            EditAccountChips(sources, account, "series-account") { picked ->
                account = picked
                hint = null
            }
        } else {
            EditLabel("С какого счёта")
            EditAccountChips(accounts, account, "series-account") { picked ->
                account = picked
                hint = null
            }
        }

        EditLabel("Название · необязательно")
        EditNameField(noteText, { text -> noteText = text; hint = null }, "Название повтора", "series-name")

        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .clickable { repeatOn = !repeatOn; hint = null }
                .testTag("series-repeat-toggle"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                EditLabel("Повторять")
                EditNote(
                    when {
                        !repeatOn -> "Остановить после сегодняшнего дня"
                        customDays -> "Раз в несколько дней"
                        head.everyMonths > 1 -> everyMonthsText(head.everyMonths)
                        else -> "Каждый месяц в это же число"
                    },
                )
            }
            OpSwitch(repeatOn)
        }
        if (!repeatOn) {
            EditNote("Если выключить, с завтрашнего дня новые платежи не появятся. Сегодняшний и прошлые сохранятся.")
        } else if (customDays) {
            EditLabel("Каждые сколько дней")
            SeriesField(daysText, { text -> daysText = text.trim().filter { it.isDigit() }; hint = null }, "series-days", "Каждые сколько дней", numeric = true)
        } else {
            EditLabel("День месяца")
            SeriesField(dayText, { text -> dayText = text.trim().filter { it.isDigit() }; hint = null }, "series-day", "День месяца", numeric = true)
        }

        if (head.kind == OpKind.SPEND) {
            EditLabel("Категория · можно не выбирать")
            OpSelectedCategory(category, "series-category-selected")
            CategoryTiles(categoriesFor(category), category, "series-category") { picked ->
                category = picked
                hint = null
            }
        }

        hint?.let { EditHint(it) }

        KitActionPair(
            modifier = Modifier.padding(top = Kit.Space4),
            first = { button ->
                if (deleteProblem == null) {
                    KitButton("Удалить", button.testTag("series-delete"), danger = true, fullWidth = true) { askDelete = true }
                } else {
                    KitButton("Закрыть", button.testTag("series-close"), secondary = true, fullWidth = true) { onClose() }
                }
            },
            second = { button ->
                KitButton("Сохранить", button.testTag("series-save"), fullWidth = true) { save() }
            },
        )
        deleteProblem?.let { EditNote(it) }
    }

    if (askDelete) {
        SeriesDeleteConfirm(state, seriesId, title, onClose, onCancel = { askDelete = false }, onFailed = { askDelete = false; hint = it })
    }
    }
}

/** Подтверждение удаления повтора, который ещё не начинался. */
@Composable
private fun SeriesDeleteConfirm(
    state: AppState,
    seriesId: SeriesId,
    title: String,
    onClose: () -> Unit,
    onCancel: () -> Unit,
    onFailed: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val base = state.profile ?: return
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        ExplainSheet("Сохранение", onCancel) { EditNote("Проверяем план после удаления.") }
        return
    }
    KitConfirm(
        tag = "series-delete-dialog",
        title = "Удалить повтор «" + title + "»?",
        sub = "Платежей по нему ещё не было. Расписание исчезнет, прошлые месяцы не изменятся.",
        confirmTag = "series-delete-confirm",
        cancelTag = "series-delete-cancel",
        onCancel = onCancel,
        onConfirm = {
            if (!deleting) {
                val issue = base.seriesDeleteProblem(seriesId, state.asOf)
                if (issue != null) onFailed(issue) else {
                    deleting = true
                    scope.launch {
                        val outcome = state.editPrepared(base, base.deleteSeries(seriesId))
                        if (outcome is SaveOutcome.Failed) onFailed(outcome.message) else onClose()
                    }
                }
            }
        },
    )
}

/** Числовое поле формы повтора. Набрано текстом, разбор отдельно, чтобы кривой ввод не стал числом. */
@Composable
private fun SeriesField(
    value: String,
    onValueChange: (String) -> Unit,
    tag: String,
    description: String,
    numeric: Boolean = false,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .kitInputBox(),
    ) {
        KitTextInput(
            value = value,
            onValueChange = onValueChange,
            numeric = numeric,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
