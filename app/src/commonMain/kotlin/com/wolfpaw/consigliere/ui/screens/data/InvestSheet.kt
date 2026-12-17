package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.core.model.portfoliosInDisplayOrder
import com.wolfpaw.consigliere.core.model.toolsInDisplayOrder
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.EditButton
import com.wolfpaw.consigliere.ui.screens.money.EditNote
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/**
 * Лист «Вложения» из «Данных» (макет 3.24): каталог инструментов и список портфелей.
 *
 * Инструмент это то, во что человек вкладывает: банк, рынок, крипта, опцион. Портфель это сумма
 * и доли инструментов. Ни то, ни другое не входит в план месяцев: вложения живут отдельным разделом,
 * и числа на главном от них не меняются.
 */
@Composable
fun InvestSheet(state: AppState, onClose: () -> Unit) {
    // Пустая строка значит «новый»: так окно правки отличает создание от изменения.
    var toolEdit by remember { mutableStateOf<String?>(null) }
    var portfolioEdit by remember { mutableStateOf<String?>(null) }
    var portfolioOpen by remember { mutableStateOf<String?>(null) }

    portfolioOpen?.let { id -> PortfolioScreen(state, id) { portfolioOpen = null }; return }
    toolEdit?.let { id -> ToolSheet(state, id.ifEmpty { null }) { toolEdit = null }; return }
    portfolioEdit?.let { id ->
        PortfolioSheet(state, id.ifEmpty { null }, onClose = { portfolioEdit = null })
        return
    }

    ExplainSheet("Вложения", onClose) {
        InvestmentsBlock(
            state = state,
            onTool = { id -> toolEdit = id },
            onPortfolioEdit = { id -> portfolioEdit = id },
            onPortfolioOpen = { id -> portfolioOpen = id },
        )
    }
}

/**
 * Вложения без своего каркаса. Три части собираются по-разному: лист «Вложения» из «Данных»
 * показывает обе, лист «Накопления» с «Целей» ставит их разворачиваемыми строками.
 *
 * Слова владельца 04.12: «Твои кнопки инструменты и портфели мне непонятны. Нельзя на одном листе
 * настроек накоплений вывести все настройки, которые позволят ... биткоины, акции и другие
 * инструменты?» Поэтому на экране нет слова «инструмент»: есть «Во что вкладывать» и примеры.
 */
@Composable
private fun ToolsContent(state: AppState, onTool: (String) -> Unit, title: Boolean) {
    val profile = state.profile ?: return
    if (title) KitTitle("Во что вкладывать")
    if (profile.tools.isEmpty()) {
        KitEmpty("Пока пусто. Акции, биткоин, вклад или валюта: добавьте и задайте свою доходность.")
    } else {
        profile.toolsInDisplayOrder().forEach { tool ->
            KitRow(tool.name, value = toolRowText(tool, profile.accounts), wide = true, onClick = { onTool(tool.id.v) })
        }
    }
    EditButton("Добавить вложение", "tool-add", Modifier.fillMaxWidth()) { onTool("") }
}

@Composable
internal fun ToolsBlock(state: AppState, onTool: (String) -> Unit, embedded: Boolean = false) {
    if (embedded) {
        ToolsContent(state, onTool, title = false)
    } else {
        KitCard { ToolsContent(state, onTool, title = true) }
    }
}

@Composable
private fun PortfoliosContent(
    state: AppState,
    onPortfolioEdit: (String) -> Unit,
    onPortfolioOpen: (String) -> Unit,
    title: Boolean,
) {
    val profile = state.profile ?: return
    if (title) KitTitle("Портфели")
    if (profile.portfolios.isEmpty()) {
        KitEmpty("Пока пусто. Портфель это несколько вложений с долями: из них видно пессимистичный, базовый и оптимистичный год.")
    } else {
        profile.portfoliosInDisplayOrder().forEach { portfolio ->
            KitRow(
                portfolio.name,
                value = portfolioRowText(portfolio, profile.tools),
                onClick = { onPortfolioOpen(portfolio.id.v) },
            )
        }
    }
    EditButton("Добавить портфель", "portfolio-add", Modifier.fillMaxWidth()) { onPortfolioEdit("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditNote("Пессимистичный год это не среднее: в кризис падает всё сразу, поэтому исходы считаются по границам.")
        EditNote("Базовый год считается, когда у всех частей состава есть доходность: выдумывать её нельзя.")
    }
}

@Composable
internal fun PortfoliosBlock(
    state: AppState,
    onPortfolioEdit: (String) -> Unit,
    onPortfolioOpen: (String) -> Unit,
    embedded: Boolean = false,
) {
    if (embedded) {
        PortfoliosContent(state, onPortfolioEdit, onPortfolioOpen, title = false)
    } else {
        KitCard { PortfoliosContent(state, onPortfolioEdit, onPortfolioOpen, title = true) }
    }
}

/** Обе части вместе: так их показывает лист «Вложения» из «Данных». */
@Composable
internal fun InvestmentsBlock(
    state: AppState,
    onTool: (String) -> Unit,
    onPortfolioEdit: (String) -> Unit,
    onPortfolioOpen: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
        KitLabel("Доходность задаёте вы. Приложение не подставляет за вас типичные числа и не выдаёт их за статистику.")
        ToolsBlock(state, onTool)
        PortfoliosBlock(state, onPortfolioEdit, onPortfolioOpen)
        KitLabel("Вложения не входят в план месяцев: числа на главном от них не меняются.", color = Kit.Muted)
    }
}