package com.wolfpaw.consigliere.claude.app

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Точка входа iOS: этот контроллер показывает общий интерфейс из commonMain. */
fun MainViewController(): UIViewController = ComposeUIViewController { App("iOS") }
