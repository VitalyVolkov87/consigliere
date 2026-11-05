package com.wolfpaw.consigliere.claude.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.screens.BalancesScreen
import com.wolfpaw.consigliere.claude.app.screens.DebtsScreen
import com.wolfpaw.consigliere.claude.app.screens.EntryScreen
import com.wolfpaw.consigliere.claude.app.screens.ExplainScreen
import com.wolfpaw.consigliere.claude.app.screens.ItemScreen
import com.wolfpaw.consigliere.claude.app.screens.MoreScreen
import com.wolfpaw.consigliere.claude.app.screens.NowScreen
import com.wolfpaw.consigliere.claude.app.screens.PeriodDetailScreen
import com.wolfpaw.consigliere.claude.app.screens.PlanScreen
import com.wolfpaw.consigliere.claude.app.screens.ReconScreen
import com.wolfpaw.consigliere.claude.app.screens.SectionScreen
import com.wolfpaw.consigliere.claude.app.screens.SetupScreen
import com.wolfpaw.consigliere.claude.app.screens.WelcomeScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import kotlinx.coroutines.delay

/** Корень интерфейса: тема, пересчёт, навигация и сообщения с кнопкой «Вернуть». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(model: AppModel) {
    ConsigliereTheme {
        val nav = model.nav
        val document = model.document
        LaunchedEffect(document) { model.recompute() }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                model.refreshIfDayChanged()
            }
        }

        val snackbar = remember { SnackbarHostState() }
        val notice = model.notice
        LaunchedEffect(notice) {
            val n = notice ?: return@LaunchedEffect
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(n.text, actionLabel = if (n.undoable) "Вернуть" else null, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) model.undo()
        }

        val budget = document.active
        PlatformBackHandler(enabled = nav.stack.isNotEmpty() || (budget != null && nav.tab != Tab.NOW)) {
            if (nav.stack.isNotEmpty()) nav.pop() else nav.tab = Tab.NOW
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { if (budget != null && nav.stack.isEmpty()) BottomBar(nav) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                val top = nav.top
                when {
                    top != null -> RouteScreen(top, model)
                    budget == null -> WelcomeScreen(model)
                    else -> TabScreen(model)
                }
            }
        }
    }
}

@Composable
private fun BottomBar(nav: Nav) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            val icon = when (tab) {
                Tab.NOW -> Icons.Home
                Tab.PLAN -> Icons.Plan
                Tab.DEBTS -> Icons.Debts
                Tab.MORE -> Icons.More
            }
            NavigationBarItem(
                selected = nav.tab == tab,
                onClick = { nav.tab = tab },
                icon = { Icon(icon, null) },
                label = { Text(tab.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = LocalExtraColors.current.nowBg,
                    unselectedIconColor = LocalExtraColors.current.muted,
                    unselectedTextColor = LocalExtraColors.current.muted,
                ),
            )
        }
    }
}

@Composable
private fun TabScreen(model: AppModel) {
    val o = model.overview ?: return Loading()
    when (model.nav.tab) {
        Tab.NOW -> NowScreen(model, o)
        Tab.PLAN -> PlanScreen(model, o)
        Tab.DEBTS -> DebtsScreen(model, o)
        Tab.MORE -> MoreScreen(model, o)
    }
}

@Composable
private fun RouteScreen(route: Route, model: AppModel) {
    when (route) {
        Route.Setup -> SetupScreen(model)
        is Route.Edit -> SectionScreen(model, route.section)
        else -> {
            val o = model.overview ?: return Loading()
            when (route) {
                is Route.Entry -> EntryScreen(model, o, route)
                Route.Balances -> BalancesScreen(model, o)
                is Route.Recon -> ReconScreen(model, o, route.snapshotId)
                Route.Explain -> ExplainScreen(model, o)
                is Route.Item -> ItemScreen(model, o, route.section, route.id)
                is Route.PeriodDetail -> PeriodDetailScreen(model, o, route.start)
                else -> Unit
            }
        }
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
    }
}
