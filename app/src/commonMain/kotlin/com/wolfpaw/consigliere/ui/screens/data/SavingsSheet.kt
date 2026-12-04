package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * Накопления одним листом: счета, вложения и портфели (слова владельца 04.12).
 *
 * Владелец: «Вложения это часть накоплений. Они в одном листе должны настраиваться»;
 * «Нельзя на одном листе настроек накоплений вывести все настройки, которые позволят как просто
 * тупо выбрать счёт, на котором будут копиться излишки зарплаты, так и завести накопительный счёт,
 * так и биткоины, акции и другие инструменты?»
 *
 * Поэтому лист это три разворачиваемые строки, а не гора кнопок:
 * 1. «Счета»: какие счета считаются накопительными и кнопка «Завести накопительный счёт».
 * 2. «Во что вкладывать»: акции, биткоин, вклад, валюта.
 * 3. «Портфели»: несколько вложений с долями, кому это нужно.
 *
 * Настройка «счёт накопительный» остаётся в правке самого счёта. Здесь она повторена
 * свёрнутой строкой, чтобы выбрать счёт одним движением, а не искать его в «Данных».
 * Галочка пишет тот же `Account.savings`.
 */
@Composable
fun SavingsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var toolEdit by remember { mutableStateOf<String?>(null) }
    var portfolioEdit by remember { mutableStateOf<String?>(null) }
    var portfolioOpen by remember { mutableStateOf<String?>(null) }
    var newAccount by remember { mutableStateOf(false) }
    var accountsOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var portfoliosOpen by remember { mutableStateOf(false) }

    if (newAccount) {
        AccountForm(
            state = state,
            account = null,
            initialSavings = true,
            onClose = { newAccount = false },
            onDelete = {},
        )
        return
    }
    portfolioOpen?.let { id -> PortfolioScreen(state, id) { portfolioOpen = null }; return }
    toolEdit?.let { id -> ToolSheet(state, id.ifEmpty { null }) { toolEdit = null }; return }
    portfolioEdit?.let { id ->
        PortfolioSheet(state, id.ifEmpty { null }, onClose = { portfolioEdit = null })
        return
    }

    val savingsAccounts = profile.accounts.filter { it.savings }
    val accountsSummary = if (savingsAccounts.isEmpty()) {
        "пока не отмечены"
    } else {
        savingsAccounts.joinToString(", ") { it.name }
    }
    val toolsSummary = if (profile.tools.isEmpty()) "пока пусто" else "добавлено: " + profile.tools.size
    val portfoliosSummary = if (profile.portfolios.isEmpty()) "пока пусто" else "собрано: " + profile.portfolios.size

    ExplainSheet("Накопления", onClose) {
        KitLabel("Здесь всё, куда можно откладывать: счёт, вклад, акции, биткоин.")

        SavingsRow(
            tag = "savings-row-accounts",
            title = "Счета",
            summary = accountsSummary,
            open = accountsOpen,
            onToggle = { accountsOpen = !accountsOpen },
        ) {
            profile.accounts.forEach { account -> SavingsAccountRow(state, account) }
            KitButton(
                "Завести счёт",
                Modifier.fillMaxWidth().testTag("savings-account-add"),
                fullWidth = true,
            ) { newAccount = true }
            KitLabel("Галочка убирает счёт из денег на жизнь. Остатки, валюты и виды счетов правятся в «Данных», раздел «Счета».")
        }

        SavingsRow(
            tag = "savings-row-tools",
            title = "Во что вкладывать",
            summary = toolsSummary,
            open = toolsOpen,
            onToggle = { toolsOpen = !toolsOpen },
        ) {
            ToolsBlock(state, onTool = { id -> toolEdit = id }, embedded = true)
        }

        SavingsRow(
            tag = "savings-row-portfolios",
            title = "Портфели",
            summary = portfoliosSummary,
            open = portfoliosOpen,
            onToggle = { portfoliosOpen = !portfoliosOpen },
        ) {
            PortfoliosBlock(
                state = state,
                onPortfolioEdit = { id -> portfolioEdit = id },
                onPortfolioOpen = { id -> portfolioOpen = id },
                embedded = true,
            )
        }

        KitLabel("Вложения не входят в план месяцев: числа на главном от них не меняются.")
    }
}

/**
 * Строка-разворот: название и сводка видны всегда, содержимое по нажатию.
 *
 * Слова владельца 04.12: настройку счетов «сверни до разворачиваемой строки». Так же свёрнуты
 * вложения и портфели: лист не вырастает в портянку, а всё нужное лежит в одном месте.
 */
@Composable
private fun SavingsRow(
    tag: String,
    title: String,
    summary: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    KitCard {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .accessibleClick(onToggle, title + ", " + if (open) "свернуть" else "раскрыть")
                .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                KitText(title, color = Kit.Text, size = KitType.Body, weight = FontWeight.Medium)
                KitLabel(summary)
            }
            KitIconView(if (open) KitIcon.UP else KitIcon.DOWN, Kit.Muted, 18.dp)
        }
        if (open) content()
    }
}

/** Один счёт в строке накоплений: название и галочка «Накопления». */
@Composable
private fun SavingsAccountRow(state: AppState, account: Account) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .testTag("savings-account-" + account.id.v),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        KitText(
            account.name,
            Modifier.weight(1f),
            color = Kit.Text,
            size = KitType.Body,
        )
        KitCheck(
            on = account.savings,
            tag = "savings-check-" + account.id.v,
            talk = "Счёт «" + account.name + "», накопления",
        ) {
            state.edit { p ->
                p.copy(
                    accounts = p.accounts.map { a ->
                        if (a.id == account.id) a.copy(savings = !account.savings) else a
                    },
                )
            }
        }
    }
}
