package com.wolfpaw.consigliere.claude.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.screens.AbsenceEditScreen
import com.wolfpaw.consigliere.claude.app.screens.AccountEditScreen
import com.wolfpaw.consigliere.claude.app.screens.AccountsScreen
import com.wolfpaw.consigliere.claude.app.screens.AddSheet
import com.wolfpaw.consigliere.claude.app.screens.BackupScreen
import com.wolfpaw.consigliere.claude.app.screens.BillsScreen
import com.wolfpaw.consigliere.claude.app.screens.CapitalScreen
import com.wolfpaw.consigliere.claude.app.screens.CategoriesScreen
import com.wolfpaw.consigliere.claude.app.screens.DebtsScreen
import com.wolfpaw.consigliere.claude.app.screens.ExplainScreen
import com.wolfpaw.consigliere.claude.app.screens.ExtraPrepayEditScreen
import com.wolfpaw.consigliere.claude.app.screens.FactEditScreen
import com.wolfpaw.consigliere.claude.app.screens.GoalEditScreen
import com.wolfpaw.consigliere.claude.app.screens.IncomesScreen
import com.wolfpaw.consigliere.claude.app.screens.LoanEditScreen
import com.wolfpaw.consigliere.claude.app.screens.LoanScheduleScreen
import com.wolfpaw.consigliere.claude.app.screens.MoreScreen
import com.wolfpaw.consigliere.claude.app.screens.PeriodDetailScreen
import com.wolfpaw.consigliere.claude.app.screens.PlanScreen
import com.wolfpaw.consigliere.claude.app.screens.PrepaySettingsScreen
import com.wolfpaw.consigliere.claude.app.screens.ProfilesScreen
import com.wolfpaw.consigliere.claude.app.screens.ReconScreen
import com.wolfpaw.consigliere.claude.app.screens.RecurringEditScreen
import com.wolfpaw.consigliere.claude.app.screens.SalaryEditScreen
import com.wolfpaw.consigliere.claude.app.screens.SavingsSettingsScreen
import com.wolfpaw.consigliere.claude.app.screens.SettingsScreen
import com.wolfpaw.consigliere.claude.app.screens.SetupScreen
import com.wolfpaw.consigliere.claude.app.screens.SpendScreen
import com.wolfpaw.consigliere.claude.app.screens.StrategyInfoScreen
import com.wolfpaw.consigliere.claude.app.screens.TaxScreen
import com.wolfpaw.consigliere.claude.app.screens.TodayScreen
import com.wolfpaw.consigliere.claude.app.screens.WelcomeScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.pal
import kotlinx.coroutines.delay

/** Телефон лежит боком: экраны становятся компактнее, нижние панели прячутся. */
val LocalLandscape = staticCompositionLocalOf { false }

/** Корень интерфейса: тема, пересчёт, навигация, окно «+» и сообщения с кнопкой «Вернуть». */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun App(model: AppModel) {
    val document = model.document
    ConsigliereTheme(document.theme) {
        val nav = model.nav
        LaunchedEffect(document) { model.recompute() }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                model.refreshIfDayChanged()
            }
        }
        val snackbar = remember { SnackbarHostState() }
        val snack = model.snack
        LaunchedEffect(snack) {
            val n = snack ?: return@LaunchedEffect
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(n.text, actionLabel = if (n.undoable) "Вернуть" else null, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) model.undo()
        }

        val budget = document.active
        PlatformBackHandler(enabled = nav.sheet != null || nav.stack.isNotEmpty() || (budget != null && nav.tab != Tab.TODAY)) {
            when {
                nav.sheet != null -> nav.sheet = null
                nav.stack.isNotEmpty() -> nav.pop()
                else -> nav.tab = Tab.TODAY
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            CompositionLocalProvider(LocalLandscape provides landscape) {
                val top = nav.top
                val onTabs = budget != null && top == null
                // Боком на плане — только таблица: без шапки, нижнего меню и кнопки «+».
                val bare = landscape && onTabs && nav.tab == Tab.PLAN
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbar) },
                    topBar = { if (onTabs && !bare) TabTopBar(model) },
                    bottomBar = { if (onTabs && !bare) BottomBar(nav) },
                    floatingActionButton = {
                        if (onTabs && !bare && nav.tab in setOf(Tab.TODAY, Tab.PLAN, Tab.SPEND)) {
                            FloatingActionButton(
                                onClick = { nav.sheet = AddKind.SPENDING },
                                shape = RoundedCornerShape(16.dp),
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White,
                            ) { Icon(Icons.Plus, "Записать") }
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                        when {
                            top != null -> RouteScreen(top, model)
                            budget == null -> WelcomeScreen(model)
                            else -> TabScreen(model)
                        }
                    }
                }
                val sheet = nav.sheet
                val o = model.overview
                if (sheet != null && budget != null && o != null) {
                    ModalBottomSheet(
                        onDismissRequest = { nav.sheet = null },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = MaterialTheme.colorScheme.background,
                    ) { AddSheet(model, o, sheet) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabTopBar(model: AppModel) {
    val o = model.overview
    TopAppBar(
        title = { Text(model.nav.tab.title, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        actions = {
            if (model.nav.tab == Tab.TODAY && o != null) Text("${o.now.date.dayMonth()}, ${o.now.date.weekday()}", color = pal.muted, fontSize = 13.sp)
            IconButton(onClick = { model.nav.push(Route.More) }) { Icon(Icons.Menu, "Ещё: доходы, счета, настройки") }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun BottomBar(nav: Nav) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            val icon = when (tab) {
                Tab.TODAY -> Icons.Today
                Tab.PLAN -> Icons.Plan
                Tab.SPEND -> Icons.Spend
                Tab.CAPITAL -> Icons.Capital
                Tab.DEBTS -> Icons.Debts
            }
            NavigationBarItem(
                selected = nav.tab == tab,
                onClick = { nav.tab = tab },
                icon = { Icon(icon, null) },
                label = { Text(tab.title, fontSize = 11.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = pal.nowBg,
                    unselectedIconColor = pal.muted,
                    unselectedTextColor = pal.muted,
                ),
            )
        }
    }
}

@Composable
private fun TabScreen(model: AppModel) {
    val o = model.overview ?: return Loading()
    when (model.nav.tab) {
        Tab.TODAY -> TodayScreen(model, o)
        Tab.PLAN -> PlanScreen(model, o)
        Tab.SPEND -> SpendScreen(model, o)
        Tab.CAPITAL -> CapitalScreen(model, o)
        Tab.DEBTS -> DebtsScreen(model, o)
    }
}

@Composable
private fun RouteScreen(route: Route, model: AppModel) {
    if (route == Route.Setup) return SetupScreen(model)
    val o = model.overview ?: return Loading()
    when (route) {
        is Route.FactEdit -> FactEditScreen(model, o, route.id)
        is Route.Recon -> ReconScreen(model, o, route.snapshotId)
        Route.Explain -> ExplainScreen(model, o)
        is Route.PeriodDetail -> PeriodDetailScreen(model, o, route.start)
        is Route.LoanEdit -> LoanEditScreen(model, o, route.id)
        is Route.LoanSchedule -> LoanScheduleScreen(model, o, route.id)
        Route.PrepaySettings -> PrepaySettingsScreen(model, o)
        is Route.ExtraPrepayEdit -> ExtraPrepayEditScreen(model, o, route.id)
        is Route.GoalEdit -> GoalEditScreen(model, o, route.id)
        Route.SavingsSettings -> SavingsSettingsScreen(model, o)
        is Route.StrategyInfo -> StrategyInfoScreen(model, o, route.id)
        Route.Incomes -> IncomesScreen(model, o)
        is Route.SalaryEdit -> SalaryEditScreen(model, o, route.id)
        is Route.AbsenceEdit -> AbsenceEditScreen(model, o, route.id)
        is Route.RecurringEdit -> RecurringEditScreen(model, o, route.id, route.kind)
        Route.Bills -> BillsScreen(model, o)
        Route.Accounts -> AccountsScreen(model, o)
        is Route.AccountEdit -> AccountEditScreen(model, o, route.id)
        Route.Categories -> CategoriesScreen(model, o)
        Route.Settings -> SettingsScreen(model, o)
        Route.Tax -> TaxScreen(model, o)
        Route.Profiles -> ProfilesScreen(model)
        Route.Backup -> BackupScreen(model)
        Route.More -> MoreScreen(model, o)
        Route.Setup -> Unit
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
    }
}
