package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.InvestmentTool
import com.wolfpaw.consigliere.core.model.NewIds
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OpSource
import com.wolfpaw.consigliere.core.model.Portfolio
import com.wolfpaw.consigliere.core.model.PortfolioId
import com.wolfpaw.consigliere.core.model.ToolShare
import com.wolfpaw.consigliere.core.model.portfolioAccountsProblem
import com.wolfpaw.consigliere.core.model.portfolioSharesProblem
import com.wolfpaw.consigliere.core.rateSnapshot
import com.wolfpaw.consigliere.core.transferBreakdown
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditChip
import com.wolfpaw.consigliere.ui.screens.money.EditHint
import com.wolfpaw.consigliere.ui.screens.money.EditLabel
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyField
import com.wolfpaw.consigliere.ui.screens.money.OpCalendar
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.nextOpId
import com.wolfpaw.consigliere.ui.screens.money.parseMoneyText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Лист портфеля (макеты 3.26-3.27): название, сумма, инфляция, счёт, доли инструментов и дата.
 *
 * Доли задаются в процентах и в сумме дают ровно сто: иначе часть денег не учтена или учтена дважды.
 * Проверка стоит при сохранении, а сумма набранного видна сразу, чтобы человек не искал, чего не хватает.
 *
 * Счёт портфеля бывает только брокерским: деньги портфеля лежат на счёте, а не в отдельном котле.
 * Перевод на этот счёт это обычная запись дневника ([transferToBroker]): второго механизма движения
 * денег в приложении нет.
 *
 * [id] null значит новый портфель.
 */
@Composable
fun PortfolioSheet(state: AppState, id: String?, onClose: () -> Unit, onDeleted: () -> Unit = onClose) {
    val profile = state.profile ?: return
    val existing = id?.let { pid -> profile.portfolios.firstOrNull { it.id.v == pid } }
    val tools = profile.tools
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var amount by remember { mutableStateOf(existing?.amount?.let { rubText(it) }.orEmpty()) }
    var inflation by remember { mutableStateOf(percentText(existing?.inflationBp?.v ?: 0)) }
    var from by remember { mutableStateOf(existing?.from ?: state.asOf) }
    var picked by remember { mutableStateOf(existing?.accounts.orEmpty()) }
    var shares by remember {
        mutableStateOf(existing?.shares?.associate { it.tool.v to percentText(it.shareBp.v) }.orEmpty())
    }
    var calendarOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var transferOpen by remember { mutableStateOf(false) }
    var transferFrom by remember { mutableStateOf<AccountId?>(null) }
    var transferAmount by remember { mutableStateOf("") }
    var transferHint by remember { mutableStateOf<String?>(null) }
    val sumBp = tools.sumOf { tool -> parseShareBp(shares[tool.id.v].orEmpty())?.v ?: 0 }
    val brokers = profile.accountsInDisplayOrder().filter { it.kind == Account.Kind.BROKER }
    // Источник перевода это любой свой счёт, кроме карты и самого брокерского счёта: переводить самому себе нечего.
    val sources = profile.accountsInDisplayOrder().filter { it.kind != Account.Kind.CREDIT_CARD && it.id !in picked }
    val sourceId = transferFrom?.takeIf { chosen -> sources.any { it.id == chosen } } ?: sources.firstOrNull()?.id

    ExplainSheet(if (existing == null) "Новый портфель" else existing.name, onClose) {
        if (tools.isEmpty()) {
            KitLabel("Сначала добавьте вложение: портфель это доли вложений.")
            EditButton("Понятно", "portfolio-no-tools", Modifier.fillMaxWidth(), secondary = true) { onClose() }
        } else {
            KitLabel("Сумма и доли на дату. Базовый год считается по доходности, которую вы задали вложениям.")

            KitCard {
                KitTitle("Портфель")
                Field("Название", name, "portfolio-name", "Название портфеля") { name = it }
                MoneyField(
                    value = amount,
                    onValueChange = { text -> amount = text.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' } },
                    label = "Сумма",
                    tag = "portfolio-amount",
                    hint = "Например, 100 000",
                )
                Field("Инфляция за год, %", inflation, "portfolio-inflation", "Ожидаемая инфляция за год") {
                    inflation = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }
                }
                Text(
                    "с " + dateText(from),
                    Modifier
                        .fillMaxWidth()
                        .accessibleClick({ calendarOpen = true }, "Дата портфеля " + dateText(from)),
                    color = Kit.Accent,
                    fontSize = KitType.Emphasis.sp,
                )
                EditNote("Инфляция это ваше ожидание. На неё уменьшается базовый исход, чтобы видеть сегодняшние деньги.")
            }

            KitCard {
                KitTitle("Счета портфеля")
                // Портфель собирается из нескольких счетов (решение владельца 01.12, `B-211`):
                // накопительные и брокерские, любые свои. Капитал считает счета, портфель в него не входит.
                EditNote("Отметьте счета, где лежат эти деньги. На капитал это не влияет: капитал считает счета.")
                if (profile.accounts.none { it.savings } && brokers.isEmpty()) {
                    KitLabel("Счетов нет. Заведите их в «Данных», раздел «Счета»: без счёта портфель останется расчётом без денег.")
                } else {
                    KitChipFlow {
                        (profile.accountsInDisplayOrder().filter { it.savings } + brokers).distinctBy { it.id }.forEach { acc ->
                            EditChip(
                                acc.name,
                                acc.id in picked,
                                "portfolio-account-" + acc.id.v,
                                "Счёт " + acc.name,
                            ) {
                                picked = if (acc.id in picked) picked - acc.id else picked + acc.id
                            }
                        }
                    }
                    if (picked.isEmpty()) KitLabel(PORTFOLIO_WITHOUT_ACCOUNT, color = Kit.Muted)
                }
            }

            KitCard {
                KitTitle("Доли инструментов")
                EditNote("В процентах от суммы. Пустое поле значит, что инструмента в составе нет.")
                tools.forEach { tool ->
                    Field(tool.name + ", %", shares[tool.id.v].orEmpty(), "portfolio-share-" + tool.id.v, "Доля " + tool.name) {
                        shares = shares + (tool.id.v to it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' })
                    }
                }
                KitLabel(sharesSumText(sumBp), color = if (sumBp == 10_000) Kit.Green else Kit.Muted)
            }

            error?.let { EditHint(it) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton(if (existing == null) "Добавить" else "Сохранить", "portfolio-save", Modifier.weight(1f)) {
                    error = savePortfolio(state, existing, name, amount, inflation, from, picked, tools, shares, onClose)
                }
                EditButton("Отмена", "portfolio-cancel", Modifier.weight(1f), plain = true) { onClose() }
            }

            // Перевод это обычная запись: отдельного механизма движения денег нет.
            if (!existing?.accounts.isNullOrEmpty()) {
                // Подпись короткая (`B-85`): полное действие названо подписью над кнопкой.
                KitLabel("Перевести на брокерский счёт: перевод запишется обычной записью.")
                EditButton(
                    "Перевести",
                    "portfolio-transfer",
                    Modifier.fillMaxWidth(),
                    secondary = true,
                    talk = "Перевести на брокерский счёт",
                ) {
                    transferOpen = true
                    transferHint = null
                }
            }

            if (transferOpen && !existing?.accounts.isNullOrEmpty()) {
                // Сумма на счёте нужна только в открытом переводе: без него лишний расчёт не делается.
                val brokerMoney = portfolioMoneyFromSnapshot(profile, state.financeSnapshot, existing)
                KitCard {
                    KitTitle("Перевод на брокерский счёт")
                    EditLabel("С какого счёта")
                    if (sources.isEmpty()) {
                        EditNote("Других счетов нет: переводить не с чего.")
                    } else {
                        KitChipFlow {
                            sources.forEach { source ->
                                EditChip(
                                    source.name,
                                    source.id == sourceId,
                                    "portfolio-transfer-from-" + source.id.v,
                                    "Перевести со счёта " + source.name,
                                ) { transferFrom = source.id }
                            }
                        }
                    }
                    MoneyField(
                        value = transferAmount,
                        onValueChange = { text ->
                            transferAmount = text.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' }
                            transferHint = null
                        },
                        label = "Сумма перевода",
                        tag = "portfolio-transfer-amount",
                        hint = brokerMoney?.let { money -> "На счёте сейчас " + rubText(money.amount) + "\u00A0₽" },
                    )
                    transferHint?.let { EditHint(it) }
                    EditNote("Перевод двигает свободные деньги и остатки счетов. Капитал от него не меняется: деньги остаются у вас.")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditButton("Перевести", "portfolio-transfer-save", Modifier.weight(1f), secondary = true) {
                            transferHint = transferToBroker(state, existing, sourceId, transferAmount, state.asOf)
                            if (transferHint == null) onClose()
                        }
                        EditButton("Отмена", "portfolio-transfer-cancel", Modifier.weight(1f), plain = true) {
                            transferOpen = false
                        }
                    }
                }
            }

            if (existing != null) {
                EditButton("Удалить портфель", "portfolio-delete", Modifier.fillMaxWidth(), danger = true) { askDelete = true }
            }
        }
    }

    if (calendarOpen) {
        OpCalendar(
            asOf = state.asOf,
            selected = from,
            ops = emptyList(),
            onPick = { picked -> from = picked; calendarOpen = false },
            onClose = { calendarOpen = false },
        )
    }

    if (askDelete && existing != null) {
        KitConfirm(
            tag = "portfolio-delete-dialog",
            title = "Удалить «" + existing.name + "»?",
            sub = "Инструменты останутся в каталоге: удаляется только их состав в этом портфеле.",
            confirmTag = "portfolio-delete-confirm",
            cancelTag = "portfolio-delete-cancel",
            onCancel = { askDelete = false },
            onConfirm = {
                val outcome = state.edit { p -> p.copy(portfolios = p.portfolios.filterNot { it.id == existing.id }) }
                askDelete = false
                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = outcome.message else onDeleted()
            },
        )
    }
}

/**
 * Проверка формы и запись портфеля. Возвращает причину отказа или null после сохранения.
 *
 * Доли с нулём отбрасываются: ноль значит «в составе нет». Непонятная доля это ошибка, а не ноль,
 * иначе опечатка молча уменьшила бы состав. Сумма долей и вид счёта проверяются правилами модели:
 * считать портфель на неброкерском счёте значило бы завести второй котёл рядом с деньгами.
 */
internal fun savePortfolio(
    state: AppState,
    existing: Portfolio?,
    name: String,
    amount: String,
    inflation: String,
    from: Date,
    picked: List<AccountId>,
    tools: List<InvestmentTool>,
    shareTexts: Map<String, String>,
    onClose: () -> Unit,
): String? {
    if (name.isBlank()) return "Введите название: без него портфель не найти в списке."
    val sum = parseRubText(amount) ?: return "Введите сумму портфеля: без неё считать нечего."
    val inflationBp = parseShareBp(inflation) ?: return "Инфляция это число процентов, например 8."
    val shares = mutableListOf<ToolShare>()
    for (tool in tools) {
        val text = shareTexts[tool.id.v].orEmpty()
        if (text.isBlank()) continue
        val bp = parseShareBp(text) ?: return "Доля «" + tool.name + "» не распознана: нужно число процентов."
        if (bp.v > 0) shares += ToolShare(tool.id, bp)
    }
    val problem = portfolioSharesProblem(shares)
    if (problem != null) return problem
    val accountProblem = portfolioAccountsProblem(picked, state.profile?.accounts.orEmpty())
    if (accountProblem != null) return accountProblem

    val portfolio = Portfolio(
        id = existing?.id ?: PortfolioId(NewIds.next("portfolio")),
        name = name.trim(),
        amount = sum,
        shares = shares,
        inflationBp = inflationBp,
        from = from,
        accounts = picked,
    )
    val outcome = state.edit { p ->
        p.copy(
            portfolios = if (existing == null) p.portfolios + portfolio
            else p.portfolios.map { if (it.id == portfolio.id) portfolio else it },
        )
    }
    if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) return outcome.message
    onClose()
    return null
}

/**
 * Перевод со своего счёта на брокерский счёт портфеля; null значит запись сделана.
 *
 * Создаётся обычная запись перевода: её считает тот же расчёт, что и любой другой перевод с главного
 * экрана. Своего механизма движения денег здесь нет, поэтому свободные деньги на счёте-источнике тают,
 * на брокерском растут, а капитал не меняется: деньги остаются у человека.
 */
internal fun transferToBroker(
    state: AppState,
    portfolio: Portfolio,
    from: AccountId?,
    amountText: String,
    on: Date,
): String? {
    val profile = state.profile ?: return "Профиля нет: переводить не с чего."
    // Перевод идёт на первый счёт портфеля: деньги лежат на нём, второй счёт выбирается правкой портфеля.
    val target = portfolio.accounts.firstOrNull { id -> profile.accounts.any { it.id == id } }
        ?.let { id -> profile.accounts.first { it.id == id } }
        ?: return "Сначала отметьте счёт портфеля: переводить некуда."
    val source = from?.let { id -> profile.accounts.firstOrNull { it.id == id } }
        ?: return "Выберите счёт, с которого перевести."
    if (source.id == target.id) return "Перевод самому себе: выберите другой счёт."
    val sum = parseMoneyText(amountText, source.currency)?.let { Kop(it) }
        ?: return "Введите сумму перевода: без неё переводить нечего."
    if (transferBreakdown(source, target, sum, profile.rates, on) == null) {
        return "Перевод между разными валютами без курса не записывается: сначала добавьте курс."
    }
    state.addOp(
        Op(
            id = nextOpId(profile),
            date = on,
            amount = Kop(-sum.v),
            account = source.id,
            to = target.id,
            kind = OpKind.TRANSFER,
            recordedAt = on,
            source = OpSource.USER,
            note = "Перевод на брокерский счёт",
            ratePpm = rateSnapshot(profile.rates, source.currency, on),
        ),
    )
    return null
}

/** Поле ввода с подписью: название, проценты, доля. */
@Composable
private fun Field(label: String, value: String, tag: String, description: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch).kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
