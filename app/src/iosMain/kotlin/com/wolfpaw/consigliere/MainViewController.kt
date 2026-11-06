package com.wolfpaw.consigliere

import androidx.compose.ui.window.ComposeUIViewController
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.IosStorage

private val model by lazy { AppModel(IosStorage()) }

fun MainViewController() = ComposeUIViewController { App(model) }
