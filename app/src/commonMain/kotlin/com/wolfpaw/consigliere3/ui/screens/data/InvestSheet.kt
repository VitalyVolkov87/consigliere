package com.wolfpaw.consigliere3.ui.screens.data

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
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitEmpty
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.screens.money.EditButton
import com.wolfpaw.consigliere3.ui.screens.money.EditNote
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet

/**
 * Лист «Вложения» из «Данных» (макет 3.24): каталог инструментов и список портфелей.
 *
 * Инструмент это то, во что человек вкладывает: банк, рынок, крипта, опцион. Портфель это сумма
 * и доли инструментов. Ни то, ни другое не входит в план месяцев: вложения живут отдельным разделом,
 * и числа на главном от них не меняются.
 */
@Composable
fun InvestSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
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
        KitLabel("Доходность задаёте вы. Приложение не подставляет за вас типичные числа и не выдаёт их за статистику.")

        KitCard {
            KitTitle("Инструменты")
            if (profile.tools.isEmpty()) {
                KitEmpty("Пока пусто. Добавьте банк, рынок, крипту или опцион и задайте свои числа.")
            } else {
                profile.tools.forEach { tool ->
                    KitRow(tool.name, value = toolRowText(tool), onClick = { toolEdit = tool.id.v })
                }
            }
            EditButton("Добавить инструмент", "tool-add", Modifier.fillMaxWidth()) { toolEdit = "" }
        }

        KitCard {
            KitTitle("Портфели")
            if (profile.portfolios.isEmpty()) {
                KitEmpty("Пока пусто. Портфель это сумма и доли инструментов: из них видно худший, обычный и лучший год.")
            } else {
                profile.portfolios.forEach { portfolio ->
                    KitRow(
                        portfolio.name,
                        value = portfolioRowText(portfolio, profile.tools),
                        onClick = { portfolioOpen = portfolio.id.v },
                    )
                }
            }
            EditButton("Добавить портфель", "portfolio-add", Modifier.fillMaxWidth()) { portfolioEdit = "" }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            EditNote("Худший год это не среднее: в кризис падает всё сразу, поэтому исходы считаются по границам.")
            EditNote("Обычный год считается, когда у всех частей состава есть доходность: выдумывать её нельзя.")
            KitLabel("Вложения не входят в план месяцев: числа на главном от них не меняются.", color = Kit.Muted)
        }
    }
}
