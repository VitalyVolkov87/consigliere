package ru.vitaly.budget

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import ru.vitaly.budget.data.BankQueue
import ru.vitaly.budget.sys.ReminderWorker
import ru.vitaly.budget.ui.App
import ru.vitaly.budget.ui.AppTheme
import ru.vitaly.budget.ui.AppVM
import ru.vitaly.budget.ui.Sheet

class MainActivity : ComponentActivity() {
    private val vm: AppVM by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BankQueue.load(applicationContext)
        runCatching { ReminderWorker.channel(this); ReminderWorker.schedule(this) }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        handle(intent)
        setContent {
            val st = vm.state.collectAsState().value
            AppTheme(st.theme) { App(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        when (i?.getStringExtra("open")) {
            "balances" -> vm.sheet.value = Sheet.BALANCES
            "purchase" -> vm.sheet.value = Sheet.PURCHASE
        }
        i?.removeExtra("open")
    }
}
