package com.wolfpaw.consigliere

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.data.FileProfileStore
import com.wolfpaw.consigliere.data.draft.FileDraftStore
import com.wolfpaw.consigliere.ui.FileTransfer
import com.wolfpaw.consigliere.ui.Notifications
import com.wolfpaw.consigliere.sys.AppLockStore
import com.wolfpaw.consigliere.sys.BalanceWidget
import com.wolfpaw.consigliere.sys.ProfileTransfer
import com.wolfpaw.consigliere.sys.registerProfileTransfer
import com.wolfpaw.consigliere.sys.Reminders
import com.wolfpaw.consigliere.ui.AppLock
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.ReminderSettings
import com.wolfpaw.consigliere.ui.widget.StartAction
import com.wolfpaw.consigliere.ui.widget.WidgetStart
import com.wolfpaw.consigliere.ui.widget.startActionOf
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Вход в приложение на Android. Часы читаются здесь и только здесь: дальше «сегодня» приходит в расчёт
 * параметром, поэтому результат воспроизводим и проверяем тестом.
 */
class MainActivity : ComponentActivity() {
    /** Когда приложение ушло с экрана: ноль значит «не уходило». */
    private var leftAt = 0L


    /** Состояние экрана: нужно и в `onNewIntent`, когда приложение уже открыто. */
    private lateinit var state: AppState

    /**
     * Ответ системы на разрешение уведомлений. Регистрация идёт до `onCreate`.
     * После разрешения сегодняшние напоминания показываются сразу, а не ждут следующего дня.
     */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Notifications.set(granted)
            if (granted && ReminderSettings.enabled) Reminders.checkLater(this)
        }

    /** Можно ли показывать уведомления: до Android 13 разрешение не нужно. */
    private fun notificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        /** Папка данных приложения: профиль, черновик мастера и списки проверок, разными файлами. */
        internal const val DATA_DIR = "consigliere"

        /** Время последней правки черновика: те же правила, что у профиля. */
        private val STAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
    }

    override fun onResume() {
        super.onResume()
        // Человек мог разрешить или запретить уведомления в настройках Android, пока приложение спало.
        Notifications.set(notificationsAllowed())
    }

    override fun onStop() {
        super.onStop()
        // Пока открыт выбор файла, человек не выходил из приложения, хотя система и зовёт onStop.
        if (!FileTransfer.busy) leftAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        val at = leftAt
        leftAt = 0L
        // Возврат после переключения на другое приложение дольше половины минуты просит код снова.
        if (at != 0L) AppLock.onReturn(SystemClock.elapsedRealtime() - at)
    }

    /** Второе нажатие на виджет при открытом приложении приходит сюда, а не в `onCreate`. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeStartRequest(intent)
    }

    /**
     * Виджет просит открыть лист записи траты (`B-48`). Дополнение сразу убирается из интента:
     * иначе поворот экрана пересоздал бы активность и открыл лист второй раз.
     */
    private fun takeStartRequest(intent: Intent?) {
        val asked = intent ?: return
        val extra = asked.getStringExtra(WidgetStart.EXTRA_OPEN) ?: return
        asked.removeExtra(WidgetStart.EXTRA_OPEN)
        if (startActionOf(extra) == StartAction.RECORD_SPEND) state.requestRecordSpend()
    }

    /**
     * Состояние экрана переживает пересоздание Activity. Смена системного масштаба шрифта
     * пересоздаёт окно; без этого учебный режим и обход терялись и открывался стартовый экран
     * (ревью 20.12, B-694). При первом запуске сохранённого состояния нет.
     */
    override fun onRetainCustomNonConfigurationInstance(): Any? = state

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Разрешение на уведомления спрашивается по кнопке в настройках, а не на входе:
        // оно не должно закрывать первый экран. Без разрешения напоминания молчат.
        Notifications.ask = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                Notifications.set(notificationsAllowed())
            }
        }
        Notifications.set(notificationsAllowed())

        val dataDir = File(filesDir, DATA_DIR)
        val retained = lastCustomNonConfigurationInstance as? AppState
        val app = applicationContext
        state = retained ?: AppState.fromStore(
            store = FileProfileStore(dataDir),
            asOf = Date(LocalDate.now().year, LocalDate.now().monthValue, LocalDate.now().dayOfMonth),
            // Черновик мастера лежит отдельными файлами рядом с профилем: ошибка его записи
            // не трогает финансовые данные (требование 61).
            drafts = FileDraftStore(dataDir),
            draftStamp = { LocalDateTime.now().format(STAMP_FORMAT) },
            // Виджет читает файл профиля: после каждой записи он должен показывать новые числа,
            // а не те, что были при последнем запуске приложения (`B-502`). Контекст приложения:
            // состояние может пережить Activity, и держать старое окно ему нельзя.
            onSaved = { BalanceWidget.refresh(app) },
        )
        val startup = if (retained == null) state.beginStartup() else null
        state.localHistory = com.wolfpaw.consigliere.data.FileLocalHistory(File(noBackupFilesDir, "local-history"))
        val summaries = getSharedPreferences("last-summary-v1", MODE_PRIVATE)
        state.summaryStore = object : com.wolfpaw.consigliere.ui.SummaryStore {
            override fun read(id: String) = summaries.getString(id, null)
            override fun write(id: String, value: String?) {
                // На устройстве держим только одну сводку. При смене профиля чужие суммы не читаются.
                summaries.edit().clear().putString(id, value).apply()
            }
        }
        // Что просил виджет: запись траты открывается сразу после запуска (B-48).
        takeStartRequest(intent)
        AppLockStore.install(this)
        registerProfileTransfer()
        FileTransfer.export = { ProfileTransfer.export(this) }
        FileTransfer.import = { ProfileTransfer.import(this) }
        FileTransfer.exportCsv = { text, name -> ProfileTransfer.exportCsv(this, text, name) }
        FileTransfer.exportHtml = { text, name -> ProfileTransfer.exportHtml(this, text, name) }
        FileTransfer.importStatement = { ProfileTransfer.pickStatement(this) }
        FileTransfer.exportOps = { bytes, name -> ProfileTransfer.exportOps(this, bytes, name) }
        FileTransfer.onImported = { message ->
            state.reload()
            // Загрузка из файла обязана оставить след на экране: иначе человек не знает,
            // заменился профиль или нет. Строка состояния живёт над вкладками и гаснет по «Понятно».
            state.showNotice(message)
        }
        // Напоминания: местный будильник, без сети. Разрешение на уведомления не спрашиваем
        // на входе: оно не должно закрывать первый экран. Без разрешения напоминание просто молчит.
        // Выключенное напоминание помнит настройка, иначе будильник возвращался бы после каждого запуска.
        val prefs = getSharedPreferences("consigliere-settings", MODE_PRIVATE)
        state.planChart.bind(prefs.getBoolean("plan-chart-open", true)) { open ->
            prefs.edit().putBoolean("plan-chart-open", open).apply()
        }
        ReminderSettings.bindDays(prefs.getInt(Reminders.KEY_DAYS, ReminderSettings.DEFAULT_DAYS)) { days ->
            prefs.edit().putInt(Reminders.KEY_DAYS, days).apply()
        }
        // Время одно на все напоминания: выбор двигает будильник сразу, иначе следующий день ждал бы старый час.
        ReminderSettings.bindTime(prefs.getInt(Reminders.KEY_TIME, ReminderSettings.DEFAULT_TIME)) { minute ->
            prefs.edit().putInt(Reminders.KEY_TIME, minute).apply()
            if (ReminderSettings.enabled) Reminders.schedule(this)
        }
        // Показ сумм в напоминаниях: выбор помнится, иначе после перезапуска вернулось бы умолчание.
        ReminderSettings.bindAmounts(prefs.getBoolean(Reminders.KEY_AMOUNTS, true)) { show ->
            prefs.edit().putBoolean(Reminders.KEY_AMOUNTS, show).apply()
        }
        ReminderSettings.bind(prefs.getBoolean(Reminders.KEY_ENABLED, true)) { on ->
            prefs.edit().putBoolean(Reminders.KEY_ENABLED, on).apply()
            if (on) {
                Reminders.schedule(this)
                Reminders.checkLater(this)
            } else {
                Reminders.cancel(this)
            }
        }
        if (ReminderSettings.enabled) {
            Reminders.schedule(this)
            // Профиль читается в фоне: диск не должен держать первый кадр.
            if (retained == null) Reminders.checkLater(this, startup)
        } else {
            Reminders.cancel(this)
        }
        // Предложения записи из уведомлений банков и СМС: отдельный файл рядом с профилем,
        // потому что предложение это не данные человека и потерять его не страшно (B-47).

        if (retained == null) BalanceWidget.refresh(this, startup)
        // Альбом просит только полная таблица плана (решение владельца 02.12, пункт 11):
        // в манифесте стоит портрет, а это единственное место, где вид меняется.
        com.wolfpaw.consigliere.ui.Orientation.onLandscape = { on ->
            requestedOrientation = if (on) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            } else {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        setContent { AppShell(state) }
    }
}
