package com.wolfpaw.consigliere.claude

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wolfpaw.consigliere.claude.app.App
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.FileStorage
import com.wolfpaw.consigliere.claude.app.systemMoment

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Модель живёт, пока жив процесс: поворот экрана не сбрасывает экран и историю «Вернуть».
        val model = holder ?: AppModel(FileStorage(filesDir), ::systemMoment).also { holder = it }
        setContent { App(model) }
    }

    private companion object {
        var holder: AppModel? = null
    }
}
