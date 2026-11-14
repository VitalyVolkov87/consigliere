package com.wolfpaw.consigliere

import android.Manifest
import android.app.KeyguardManager
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.wolfpaw.consigliere.ui.BackStack
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppLock
import com.wolfpaw.consigliere.ui.LockScreen
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.Backup
import com.wolfpaw.consigliere.ui.FileStorage
import com.wolfpaw.consigliere.ui.SheetReq
import com.wolfpaw.consigliere.ui.UiState
import com.wolfpaw.consigliere.sys.BalanceWidget
import com.wolfpaw.consigliere.sys.Reminders
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {

    // Резервная копия: системный выбор файла. Приложение не получает доступа ни к чему, кроме выбранного файла.
    private var pendingText: String? = null
    private var onSaved: ((Boolean) -> Unit)? = null
    private var onOpened: ((String?) -> Unit)? = null

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? -> saved(uri) }
    private val createCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> saved(uri) }

    private fun saved(uri: Uri?) {
        val text = pendingText; val done = onSaved
        pendingText = null; onSaved = null
        val ok = uri != null && text != null && runCatching {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }.isSuccess
        done?.invoke(ok)
    }

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val done = onOpened; onOpened = null
        val text = uri?.let { u -> runCatching { contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
        done?.invoke(text)
    }

    private val backup = object : Backup {
        override fun save(fileName: String, text: String, mime: String, done: (Boolean) -> Unit) {
            pendingText = text; onSaved = done
            if (mime == "text/csv") createCsv.launch(fileName) else createDoc.launch(fileName)
        }
        override fun open(done: (String?) -> Unit) {
            onOpened = done
            openDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }

    // Блокировка входа: экран блокировки телефона (PIN, ключ, отпечаток). Включена ли она, помнит только этот телефон.
    private val unlockAsk = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) AppLock.locked = false
    }

    private fun askUnlock() {
        val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        val i = km.createConfirmDeviceCredentialIntent("Консильери", "Подтвердите, что это вы")
        // Блокировку экрана сняли: закрывать нечем, чтобы не запереть человека.
        if (i == null) AppLock.locked = false else unlockAsk.launch(i)
    }

    override fun onStart() {
        super.onStart()
        if (AppLock.enabled && !AppLock.locked && System.currentTimeMillis() - stoppedAt > 30_000) { AppLock.locked = true; askUnlock() }
    }

    override fun onStop() { stoppedAt = System.currentTimeMillis(); super.onStop() }

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val model = holder?.takeIf { it.backup != null } ?: AppModel(FileStorage(filesDir) { BalanceWidget.update(applicationContext) }, backup = Relay).also { holder = it }
        Relay.target = backup
        val prefs = getSharedPreferences("lock", MODE_PRIVATE)
        AppLock.supported = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure
        AppLock.enabled = AppLock.supported && prefs.getBoolean("on", false)
        AppLock.onToggle = { on -> AppLock.enabled = on; prefs.edit().putBoolean("on", on).apply() }
        AppLock.onUnlock = { askUnlock() }
        // Системная «Назад» закрывает верхний лист или экран приложения; если закрывать нечего — обычное поведение.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val h = BackStack.handlers.lastOrNull()
                if (h != null) h() else { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true }
            }
        })
        val openReconcile = intent?.getStringExtra(Reminders.EXTRA) == "reconcile"
        setContent {
            val ui = remember { UiState(sheet = if (openReconcile && !model.profile.demo) SheetReq("reconcile") else null) }
            val p = model.profile
            // Напоминание о сверке переставляется после каждого изменения данных.
            LaunchedEffect(p) {
                Reminders.schedule(this@MainActivity, p, model.realToday)
                if (p.remindReconcile && !p.demo && p.setup < 0 && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !asked) {
                    asked = true; askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            // Поворот нужен только «Плану» (альбомная таблица); остальные вкладки и мастер — только портрет.
            LaunchedEffect(ui.tab, ui.screen, p.setup) {
                requestedOrientation = if (ui.tab == 1 && ui.screen == null && p.setup < 0) ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                    else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            if (AppLock.locked) LockScreen() else App(model, ui)
        }
    }

    private var asked = false

    /** Модель переживает пересоздание экрана, а выбор файла должен идти через текущий экран. */
    private object Relay : Backup {
        var target: Backup? = null
        override fun save(fileName: String, text: String, mime: String, done: (Boolean) -> Unit) { target?.save(fileName, text, mime, done) ?: done(false) }
        override fun open(done: (String?) -> Unit) { target?.open(done) ?: done(null) }
    }

    private companion object {
        var holder: AppModel? = null
        /** Когда приложение ушло с экрана. Хранится вне экземпляра: при повороте экран пересоздаётся, а блокировка после него не нужна. */
        var stoppedAt = 0L
    }
}
