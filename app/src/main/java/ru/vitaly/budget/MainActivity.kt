package ru.vitaly.budget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import ru.vitaly.budget.ui.App
import ru.vitaly.budget.ui.AppTheme
import ru.vitaly.budget.ui.AppVM

class MainActivity : ComponentActivity() {
    private val vm: AppVM by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val st = vm.state.collectAsState().value
            AppTheme(st.theme) { App(vm) }
        }
    }
}
