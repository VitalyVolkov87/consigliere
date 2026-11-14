package com.wolfpaw.consigliere

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.wolfpaw.consigliere.sys.IosReminders
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.IosBackup
import com.wolfpaw.consigliere.ui.IosStorage
import com.wolfpaw.consigliere.ui.SheetReq
import com.wolfpaw.consigliere.ui.UiState

private val model by lazy { AppModel(IosStorage(), backup = IosBackup()) }

fun MainViewController(): platform.UIKit.UIViewController {
    IosReminders.install()
    return ComposeUIViewController {
        val ui = remember { UiState() }
        // Нажатие на напоминание открывает сверку (в учебном профиле сверки нет, как на Android).
        LaunchedEffect(ui) { IosReminders.onOpen = { if (!model.profile.demo) ui.sheet = SheetReq("reconcile") } }
        // Напоминания переставляются после каждого изменения данных.
        val p = model.profile
        LaunchedEffect(p) { IosReminders.schedule(p, model.realToday) }
        App(model, ui)
    }
}
