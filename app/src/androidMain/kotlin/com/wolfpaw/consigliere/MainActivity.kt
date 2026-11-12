package com.wolfpaw.consigliere

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.Backup
import com.wolfpaw.consigliere.ui.FileStorage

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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val model = holder?.takeIf { it.backup != null } ?: AppModel(FileStorage(filesDir), backup = Relay).also { holder = it }
        Relay.target = backup
        setContent { App(model) }
    }

    /** Модель переживает пересоздание экрана, а выбор файла должен идти через текущий экран. */
    private object Relay : Backup {
        var target: Backup? = null
        override fun save(fileName: String, text: String, mime: String, done: (Boolean) -> Unit) { target?.save(fileName, text, mime, done) ?: done(false) }
        override fun open(done: (String?) -> Unit) { target?.open(done) ?: done(null) }
    }

    private companion object { var holder: AppModel? = null }
}
