package com.wolfpaw.consigliere

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.FileStorage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val model = holder ?: AppModel(FileStorage(filesDir)).also { holder = it }
        setContent { App(model) }
    }

    private companion object { var holder: AppModel? = null }
}
