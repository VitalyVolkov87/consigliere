package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Блокировка входа (задача №20). Само подтверждение личности делает платформа: на Android это экран блокировки телефона
 * (PIN, ключ, отпечаток). Пока работает только на Android; на iOS [supported] остаётся false и настройка не показывается.
 * Включена ли блокировка, хранит платформа на телефоне, а не файл данных: копия не должна переносить её на другой телефон.
 */
object AppLock {
    /** Платформа умеет блокировку и у телефона есть блокировка экрана. */
    var supported by mutableStateOf(false)
    var enabled by mutableStateOf(false)
    /** Сейчас закрыто: вместо приложения экран [LockScreen]. */
    var locked by mutableStateOf(false)
    var onToggle: (Boolean) -> Unit = {}
    var onUnlock: () -> Unit = {}
}

/** Экран закрытого приложения: суммы не видны, пока человек не подтвердит себя. */
@Composable
fun LockScreen() {
    Column(Modifier.fillMaxSize().background(C.bg).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        HatIcon(C.green, 40)
        Spacer(Modifier.height(16.dp))
        T("Консильери закрыт", 20, 800)
        Spacer(Modifier.height(6.dp))
        Sub("Подтвердите вход блокировкой телефона")
        Spacer(Modifier.height(20.dp))
        Btn("Открыть") { AppLock.onUnlock() }
    }
}
