package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.fmtPpm
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.Rate
import com.wolfpaw.consigliere.core.parsePpm
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyField
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseDateText

/**
 * «Валюты и курсы» (раздел «Данные»): какие валюты известны, какой курс действует и вся история по валюте.
 *
 * Приложение работает без сети, поэтому курс вводит человек и он живёт с датой: прошлые записи считаются
 * по курсу своего дня и никогда не пересчитываются сегодняшним. Курс нужен только счетам в чужой валюте:
 * рубль всегда один, и в списке его нет.
 *
 * Новая запись на ту же дату заменяет прежнюю: исправление опечатки это не вторая история, а та же.
 */
@Composable
fun CurrenciesSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    // Какая валюта раскрыта для добавления курса; null значит, что ни одна.
    var adding by remember { mutableStateOf<String?>(null) }
    // Валюта справочника, которой пока нет ни у одного счёта: курс для неё вводят здесь же.
    var other by remember { mutableStateOf<String?>(null) }
    var othersOpen by remember { mutableStateOf(false) }
    // Последний курс используемой валюты: удаление меняет рублёвые итоги, спрашиваем подтверждение.
    var removing by remember { mutableStateOf<Pair<String, Rate>?>(null) }
    val needed = rateCurrencies(profile)
    val others = Currencies.all.map { it.code }.filter { it != Currencies.rub.code && it !in needed }

    ExplainSheet("Валюты и курсы", onClose) {
        KitLabel(
            "Курс нужен только для счетов в чужой валюте. Рубль всегда один: хранить его курс не надо, " +
                "а курс на дату прошлых записей не меняется задним числом.",
        )

        if (needed.isEmpty()) {
            KitCard {
                KitLabel("Курса пока нет и он не нужен: все счета в рублях.")
                KitLabel("Когда появится счёт в долларах или йенах, здесь можно будет ввести курс на дату.")
            }
        }
        needed.forEach { code ->
            val currency = Currencies.of(code)
            val rate = rateFor(profile.rates, code, state.asOf)
            KitCard {
                KitTitle(currency.code + " · " + currency.name + " · " + currency.sign)
                KitLabel(
                    when {
                        rate.missing -> "счёт в валюте: рубли посчитаются, когда появится курс"
                        rate.approx -> "на " + dateText(state.asOf) + " курса нет, взят самый ранний: " + fmtPpm(rate.ppm) + "\u00A0₽"
                        else -> "на " + dateText(state.asOf) + ": " + fmtPpm(rate.ppm) + "\u00A0₽ за единицу"
                    },
                    color = if (rate.missing) Kit.Warn else Kit.Muted,
                )
                // Связанные счета: видно, какие суммы зависят от этого курса.
                val used = profile.accountsInDisplayOrder().filter { Currencies.code(it.currency) == code }
                if (used.isNotEmpty()) {
                    KitLabel("Счета в этой валюте: " + used.joinToString(", ") { it.name })
                    used.forEach { a ->
                        KitRow(a.name, value = rubText(a.balance) + " " + code)
                    }
                }
                history(profile.rates, code).forEach { r ->
                    KitRow(
                        dateText(r.on),
                        value = fmtPpm(r.ppm) + "\u00A0₽",
                        modifier = Modifier.testTag("rate-row-" + code.lowercase() + "-" + r.on),
                    )
                    Text(
                        "убрать",
                        Modifier
                            .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                            .accessibleClick(
                                onClick = {
                                    val used = profile.accountsInDisplayOrder().filter { Currencies.code(it.currency) == code }
                                    val last = history(profile.rates, code).size == 1
                                    if (last && used.isNotEmpty()) {
                                        removing = code to r
                                    } else {
                                        state.edit { p -> p.copy(rates = p.rates.filterNot { it == r }) }
                                    }
                                },
                                description = "Убрать курс " + code + " от " + dateText(r.on),
                            )
                            .testTag("rate-remove-" + code.lowercase() + "-" + r.on),
                        color = Kit.Danger,
                        fontSize = KitType.Small.sp,
                    )
                }
                if (history(profile.rates, code).isEmpty()) {
                    KitLabel("История пуста: добавьте курс, иначе счёт в этой валюте не пересчитать в рубли.")
                }
                if (adding == code) {
                    AddRateForm(state, code, state.asOf) { adding = null }
                } else {
                    KitButton("Добавить курс", Modifier.testTag("rate-add-" + code.lowercase())) { adding = code }
                }
            }
        }

        // Курс можно ввести заранее, до счёта: справочник целиком, а не только то, что уже занято.
        if (others.isNotEmpty()) {
            KitCard {
                KitTitle("Другая валюта")
                KitLabel("Курс для валюты, которой пока нет ни у одного счёта. После записи она появится в списке выше.")
                KitRow(
                    "Выбрать из справочника",
                    expanded = othersOpen,
                    modifier = Modifier.testTag("rate-other-open"),
                    onClick = { othersOpen = !othersOpen; other = null },
                )
                if (othersOpen) {
                    others.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { code ->
                                val shown = Currencies.of(code)
                                Text(
                                    code + " " + shown.sign,
                                    Modifier
                                        .weight(1f)
                                        .accessibleClick({ other = code }, "Валюта " + code),
                                    color = if (other == code) Kit.Accent else Kit.Text,
                                    fontSize = KitType.Emphasis.sp,
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                other?.let { code ->
                    AddRateForm(state, code, state.asOf) { other = null }
                }
            }
        }
    }

    removing?.let { (code, rate) ->
        val used = profile.accountsInDisplayOrder().filter { Currencies.code(it.currency) == code }
        KitConfirm(
            tag = "rate-remove-dialog",
            title = "Убрать последний курс " + code + "?",
            sub = "Счета " + used.joinToString(", ") { it.name } +
                " перестанут считаться в рублях: их суммы выпадут из итогов, пока не появится новый курс.",
            confirmTag = "rate-remove-confirm",
            cancelTag = "rate-remove-cancel",
            confirmText = "Убрать",
            onCancel = { removing = null },
            onConfirm = {
                state.edit { p -> p.copy(rates = p.rates.filterNot { it == rate }) }
                removing = null
            },
        )
    }
}

/** История курса валюты по возрастанию даты: последняя запись это действующий курс. */
internal fun history(rates: List<Rate>, currency: String): List<Rate> =
    rates.filter { Currencies.code(it.currency) == Currencies.code(currency) }.sortedBy { it.on }

/**
 * Валюты, для которых нужен курс: валюты счетов (кроме рубля) и валюты, у которых уже есть история.
 * Порядок справочника, а неслучайный: так список не прыгает при каждой правке.
 */
internal fun rateCurrencies(profile: Profile): List<String> {
    val used = profile.accountsInDisplayOrder().map { Currencies.code(it.currency) } + profile.rates.map { Currencies.code(it.currency) }
    val wanted = used.filter { it != Currencies.rub.code }.toSet()
    return Currencies.all.map { it.code }.filter { it in wanted } + wanted.filter { !Currencies.known(it) }.sorted()
}

/** Счета в чужой валюте, у которых курса нет вовсе: для подсказки в «Данных» и на главном. */
internal fun accountsWithoutRate(profile: Profile, on: Date): List<Account> =
    profile.accountsInDisplayOrder().filter { account ->
        Currencies.code(account.currency) != Currencies.rub.code && rateFor(profile.rates, account.currency, on).missing
    }

@Composable
private fun AddRateForm(state: AppState, currency: String, asOf: Date, onDone: () -> Unit) {
    var dateInput by remember { mutableStateOf(dateText(asOf)) }
    var rateInput by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MoneyField(dateInput, { text -> dateInput = text; hint = null }, "Дата курса", "rate-date-" + currency.lowercase())
        MoneyField(rateInput, { text ->
            rateInput = text.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == ' ' }
            hint = null
        }, "Рублей за единицу", "rate-value-" + currency.lowercase())
        hint?.let { Text(it, Modifier.fillMaxWidth().testTag("rate-error"), color = Kit.Danger, fontSize = KitType.Label.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton("Сохранить курс", Modifier.testTag("rate-save-" + currency.lowercase())) {
                val date = parseDateText(dateInput)
                val ppm = parsePpm(rateInput)
                when {
                    date == null -> hint = "Дата не распознана: нужен день вида 21.11.2026"
                    ppm == null -> hint = "Курс не распознан: нужны рубли за единицу, например 92,5431"
                    else -> {
                        state.edit { p ->
                            val code = Currencies.code(currency)
                            // Новая запись на ту же дату заменяет прежнюю: это исправление, а не вторая история.
                            val kept = p.rates.filterNot { Currencies.code(it.currency) == code && it.on == date }
                            p.copy(rates = (kept + Rate(date, code, ppm)).sortedWith(compareBy({ it.on }, { it.currency })))
                        }
                        onDone()
                    }
                }
            }
        }
        Text(
            "Курс хранится с датой и действует до следующей записи. Прошлые записи уже посчитаны по своему курсу.",
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
            lineHeight = 16.sp,
        )
    }
}

/** Подпись строки списка валют в «Данных»: код и действующий курс. Внутренняя, чтобы её можно было проверить тестом. */
internal fun rateLine(profile: Profile, currency: String, on: Date): String {
    val rate = rateFor(profile.rates, currency, on)
    return if (rate.missing) "без курса" else fmtPpm(rate.ppm) + "\u00A0₽"
}
