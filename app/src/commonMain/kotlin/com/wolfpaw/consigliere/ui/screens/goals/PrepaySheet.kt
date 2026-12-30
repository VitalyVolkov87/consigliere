package com.wolfpaw.consigliere.ui.screens.goals

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.RemainderPolicy
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.prepayEffectHint
import com.wolfpaw.consigliere.ui.screens.data.prepayEffectLabel
import com.wolfpaw.consigliere.ui.screens.data.prepaySavingsNote
import com.wolfpaw.consigliere.ui.screens.data.prepayRoomNote
import com.wolfpaw.consigliere.ui.screens.data.prepayRoomText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Досрочка (3.15) и свой порядок долгов (3.16).
 *
 * Досрочка уменьшает долг, а не жизнь. Порядок: сначала дорогие, сначала маленькие, быстрее освободить
 * платёж или свой порядок стрелками. Настройка пишется в профиль и сразу меняет график.
 *
 * У регулярной досрочки свои условия (решения владельца 28.11): день месяца (`B-42`), минимальная сумма,
 * которую принимает банк (`B-42`), и выбор «уменьшать платёж или срок» (`B-44`), как у разовой.
 */
@Composable
fun PrepaySheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var dayText by remember { mutableStateOf(profile.prepayDay.toString()) }
    // Остаток месяца в досрочку (ответ владельца 05.12): политика остатка PREPAY.
    var rest by remember { mutableStateOf(profile.remainderPolicy == com.wolfpaw.consigliere.core.model.RemainderPolicy.PREPAY) }
    // Платёж закрытого кредита: 0 следующий кредит, 1 накопления, 2 остаётся на счёте.
    var freed by remember {
        mutableStateOf(if (profile.snowball) 0 else if (profile.freedToSavings) 1 else 2)
    }
    var effect by remember { mutableStateOf(profile.prepayEffect) }
    var strategy by remember { mutableStateOf(profile.strategy) }
    var order by remember { mutableStateOf(profile.prepayOrder.ifEmpty { profile.loans.map { it.id } }) }
    var error by remember { mutableStateOf<String?>(null) }

    ExplainSheet("Досрочка", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            val budget = profile.goalMonthly
            KitTitle("Сколько отдавать")
            if (budget.v > 0L) {
                KitLabel(
                    "Досрочка приходит из суммы на цели: " + rubText(budget) +
                        " ₽ в месяц. Сумма задаётся в одном месте, в «Плане взносов» на экране «Цели», и делится по порядку ступеней." +
                        " Отдельное поле суммы здесь не нужно.",
                )
            } else if (profile.goalsBudget?.v == 0L) {
                KitLabel(
                    "Взносы отключены. Задайте сумму в «Плане взносов» на экране «Цели» " +
                        "или включите остаток месяца в досрочку ниже.",
                )
            } else {
                KitLabel(
                    "Сумма на цели пока не введена. Задайте её в «Плане взносов» на экране «Цели»: досрочка это часть этой суммы, " +
                        "а не отдельное поле.",
                )
            }
            ChoiceRow(
                title = "Остаток месяца в досрочку",
                hint = "сверх жизни и платежей, запас прошлых месяцев не трогаем",
                selected = rest,
                tag = "prepay-mode-rest",
            ) { rest = !rest }
            // Два режима не работают одновременно: сумма на цели уже говорит, куда идут деньги.
            // Человек должен видеть это здесь, а не искать, почему остаток не сработал.
            val goalSum = profile.goalsBudget ?: com.wolfpaw.consigliere.core.Kop(0)
            if (rest && goalSum.v > 0L) {
                KitLabel(
                    "Сумма на цели " + com.wolfpaw.consigliere.ui.kit.rubText(goalSum) +
                        " ₽ уже распределяет деньги месяца. Пока она больше нуля, остаток месяца " +
                        "не работает. Поставьте 0 на цели, чтобы включить.",
                    Modifier.testTag("prepay-rest-blocked"),
                    color = Kit.Warn,
                )
            }
            Field("День месяца", dayText, "prepay-day", "День досрочки, от 1 до 31") { dayText = it; error = null }
            KitLabel("Общий день досрочки. У кредита можно задать свой день в его карточке.")

            // Сколько можно отдать в досрочку, не роняя уровень: свободный остаток месяца и
            // остаток долга на конец месяца из одного снимка. У blocked-снимка чисел нет.
            val room = prepayRoomNumbers(state.financeSnapshot)
            if (room != null) {
                KitCard {
                    KitText(
                        prepayRoomText(room.level, room.free, room.debt),
                        Modifier.fillMaxWidth().testTag("prepay-room"),
                        color = Kit.Text,
                        size = KitType.Body,
                    )
                    prepayRoomNote(profile.remainderPolicy)?.let { KitLabel(it) }
                }
            }

            KitTitle("Что уменьшает досрочка")
            PrepayEffect.values().forEach { kind ->
                ChoiceRow(
                    title = prepayEffectLabel(kind),
                    selected = effect == kind,
                    tag = "prepay-effect-" + kind.name.lowercase(),
                ) { effect = kind }
            }
            KitLabel(prepayEffectHint(effect))

            KitTitle("Порядок долгов")
            // Описания вернулись (слова владельца 05.12: «пропало описание каждой стратегии»):
            // надпись без объяснения не говорит, что произойдёт с долгами.
            prepayStrategyOptions.forEach { option ->
                ChoiceRow(
                    title = option.title,
                    hint = option.hint,
                    selected = strategy == option.key,
                    tag = "prepay-strategy-" + option.key,
                ) { strategy = option.key }
            }

            if (strategy == "custom") {
                KitCard {
                    KitTitle("Свой порядок")
                    order.forEachIndexed { index, id ->
                        val loan = profile.loans.firstOrNull { it.id == id }
                        val name = loan?.name ?: id.v
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            KitText(
                                (index + 1).toString() + " · " + name,
                                Modifier.weight(1f),
                                color = Kit.Text,
                                size = KitType.Body,
                            )
                            KitQuietButton(
                                "выше",
                                Modifier.testTag("prepay-up-" + id.v),
                                description = prepayMoveTalk(name, up = true),
                                enabled = index > 0,
                            ) { order = moveOrder(order, index, -1) }
                            KitQuietButton(
                                "ниже",
                                Modifier.testTag("prepay-down-" + id.v),
                                description = prepayMoveTalk(name, up = false),
                                enabled = index < order.lastIndex,
                            ) { order = moveOrder(order, index, 1) }
                        }
                    }
                }
            }

            KitTitle("Платёж закрытого кредита")
            // Три состояния словами (ответ владельца 05.12): снежный ком включён, выключен с переводом
            // в накопления или выключен совсем. Два поля профиля показываются одним выбором.
            listOf(
                Triple("Следующему кредиту", "снежный ком: платёж идёт в досрочку по порядку", "prepay-freed-next"),
                Triple("В накопления", "освободившиеся платежи копятся на счёте накоплений", "prepay-freed-savings"),
                Triple("Остаётся на счёте", "деньги месяца остаются свободными", "prepay-freed-account"),
            ).forEachIndexed { index, (title, hint, tag) ->
                ChoiceRow(title = title, hint = hint, selected = freed == index, tag = tag) { freed = index }
            }
            if (freed == 1) KitLabel(prepaySavingsNote(profile))

            error?.let {
                KitText(
                    it,
                    Modifier.fillMaxWidth().testTag("prepay-error"),
                    color = Kit.Danger,
                    size = KitType.Label,
                )
            }

            KitButton("Сохранить", Modifier.fillMaxWidth().testTag("prepay-save"), fullWidth = true) {
                val day = dayText.trim().toIntOrNull()
                if (day == null || day !in 1..31) {
                    error = "День месяца от 1 до 31"
                } else {
                    val result = state.edit { p ->
                        p.copy(
                            // Суммы здесь нет: она живёт в «Плане взносов» на экране «Цели». Старое поле prepay
                            // не трогаем, иначе можно потерять сумму у учебного профиля.
                            prepayDay = day,
                                    snowball = freed == 0,
                                    freedToSavings = freed != 2,
                                    prepayEffect = effect,
                                    strategy = strategy,
                                    prepayOrder = if (strategy == "custom") order else emptyList(),
                                    // «Остаток месяца в досрочку» это политика остатка месяца PREPAY.
                                    // Выключение возвращает NONE только если включённой была именно досрочка:
                                    // накопления и «ничего» человек настраивал в своём листе, их не трогаем.
                                    remainderPolicy = when {
                                        rest -> com.wolfpaw.consigliere.core.model.RemainderPolicy.PREPAY
                                        p.remainderPolicy == com.wolfpaw.consigliere.core.model.RemainderPolicy.PREPAY ->
                                            com.wolfpaw.consigliere.core.model.RemainderPolicy.NONE
                                        else -> p.remainderPolicy
                                    },
                                    fixedSide = if (rest) com.wolfpaw.consigliere.core.model.FixedSide.LIFE else p.fixedSide,
                        )
                    }
                    if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = result.message else onClose()
                }
            }

            KitLabel("Досрочка уменьшает долг и не тратит жизнь. Порядок решает, кому уйдёт платёж закрытого кредита.")
            // Сравнение с досрочкой и без неё живёт здесь, рядом с кредитами, а не на главном «Целей»:
            // цели это не только кредиты (слова владельца 07.12).
            state.prepayCompare?.let { compare ->
                PrepayCompareCard(compare, profile.goalMonthly)
            }
        }
    }
}

/** Один выбор в листе: точка, подпись и озвучивание с отметкой «выбран». */
@Composable
private fun ChoiceRow(
    title: String,
    selected: Boolean,
    tag: String,
    hint: String? = null,
    onPick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .accessibleClick(onPick, title + (hint?.let { ". " + it } ?: "") + if (selected) ", выбран" else ""),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitText(if (selected) "•" else "", color = Kit.Accent, size = KitType.Emphasis)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            KitText(title, color = if (selected) Kit.Accent else Kit.Text, size = KitType.Emphasis)
            if (hint != null) {
                KitText(hint, color = Kit.Muted, size = KitType.Label, lineHeight = 16f)
            }
        }
    }
}

/**
 * Есть ли у человека досрочка: сумма в месяц или весь остаток месяца по политике `PREPAY`.
 * Проверять одну сумму мало: в режиме остатка она равна нулю, и карточка долгов писала «досрочки нет»,
 * хотя деньги в долг шли.
 */
internal fun hasPrepay(profile: Profile): Boolean =
    profile.goalMonthly.v > 0L || profile.remainderPolicy == RemainderPolicy.PREPAY

/** Вариант порядка долгов: ключ для профиля, надпись и объяснение, что он делает. */
internal data class PrepayStrategyOption(val key: String, val title: String, val hint: String)

/** Четыре порядка долгов с описаниями (3.16). Проценты и даты считает один движок. */
internal val prepayStrategyOptions: List<PrepayStrategyOption> = listOf(
    PrepayStrategyOption("rate", "Лавина: сначала дорогие", "досрочка уходит в кредит с самой высокой ставкой: меньше процентов"),
    PrepayStrategyOption("small", "Снежный ком: сначала маленькие", "закрываем маленькие долги: платежи освобождаются быстрее"),
    PrepayStrategyOption("free", "Быстрее освободить платёж", "сначала долг с самым большим платежом: освободить деньги месяца"),
    PrepayStrategyOption("custom", "Свой порядок", "очередь задаёте вы: стрелками ниже"),
)

/** Меняет местами две соседние строки порядка. */
private fun moveOrder(list: List<LoanId>, index: Int, delta: Int): List<LoanId> {
    val j = index + delta
    if (j !in list.indices) return list
    val out = list.toMutableList()
    val tmp = out[index]
    out[index] = out[j]
    out[j] = tmp
    return out
}

/** Что диктор слышит на стрелке своего порядка: имя кредита и куда он переедет. */
internal fun prepayMoveTalk(name: String, up: Boolean): String =
    if (up) "Поднять кредит «" + name + "» выше" else "Опустить кредит «" + name + "» ниже"

/** Месяц в виде 02.2027 из поля. */
private fun parseMonth(text: String): YearMonth? {
    val parts = text.trim().split(".", "/", "-")
    if (parts.size != 2) return null
    val m = parts[0].toIntOrNull() ?: return null
    val y = parts[1].toIntOrNull() ?: return null
    if (m !in 1..12 || y !in 2000..2100) return null
    return YearMonth(y, m)
}

/**
 * Числа строки «сколько можно досрочить» из одного снимка: жизнь месяца, свободный остаток
 * месяца до политики и остаток долга на конец месяца. У blocked-снимка и без остатка чисел нет.
 */
internal data class PrepayRoomNumbers(val level: Kop, val free: Kop, val debt: Kop)

internal fun prepayRoomNumbers(snapshot: FinanceSnapshot?): PrepayRoomNumbers? {
    if (snapshot == null || snapshot.blocked) return null
    val month = snapshot.months.firstOrNull { it.ym == snapshot.asOf.ym } ?: return null
    val free = snapshot.remainder?.freeOn(month.ym) ?: return null
    val debt = month.journal.loanDebt
    return PrepayRoomNumbers(level = month.row.cap, free = free, debt = debt)
}

private fun monthText(ym: YearMonth?): String =
    if (ym == null) "" else ym.m.toString().padStart(2, '0') + "." + ym.y

@Composable
private fun Field(
    label: String,
    value: String,
    tag: String,
    description: String,
    placeholder: String = "",
    onChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitText(label, color = Kit.Muted, size = KitType.Label)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Emphasis.sp),
            placeholder = placeholder,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
