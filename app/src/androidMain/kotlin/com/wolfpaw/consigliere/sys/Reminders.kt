package com.wolfpaw.consigliere.sys

import android.app.AlarmManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wolfpaw.consigliere.MainActivity
import com.wolfpaw.consigliere.ui.StartupBook
import com.wolfpaw.consigliere.R
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.core.model.prepayNotGoal
import com.wolfpaw.consigliere.core.model.withCashAccount
import com.wolfpaw.consigliere.core.finance.FinanceNotifyLine
import com.wolfpaw.consigliere.core.finance.daysSinceReconcile
import com.wolfpaw.consigliere.core.finance.financeNotifyLines
import com.wolfpaw.consigliere.profileStore
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.ui.ReminderSettings
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.concurrent.thread

/**
 * Напоминания: местные уведомления, без сервера и без сети (решение владельца 28.11, `B-46`).
 *
 * Что напоминается, решает [financeNotifyLines] в чистом ядре по [FinanceSnapshot]: платёж завтра,
 * поступление сегодня, остатки
 * в конце периода, а если сверки не было дольше порога, то и она. Здесь только будильник,
 * разрешение на уведомления и показ.
 *
 * Время выбирает человек в настройках, одно на все напоминания. Пока напоминания выключены,
 * будильника нет совсем. Суммы в тексте с копейками: это точность приложения, а не пересказ плана.
 * Если человек выключил «Показывать суммы» (`B-129`), суммы в текст не попадают: расчёт тот же,
 * убирает их [financeNotifyLines] по флагу, а не этот файл.
 */
object Reminders {
    private const val CHANNEL = "reminders"

    /** Канал прежней версии: остался бы висеть в настройках системы с чужим названием. */
    private const val OLD_CHANNEL = "reconcile"

    private const val REQUEST = 4101
    private const val JOB_ID = 4102

    /** Идентификатор первого уведомления: у каждого вида свой, чтобы они не затирали друг друга. */
    private const val NOTIFY = 4100

    const val KEY_ENABLED = "reminders"

    // После перезагрузки Activity ещё не привязала настройки к ReminderSettings.
    internal fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    /** Ключ порога сверки: его читает и приложение, и приёмник будильника. */
    const val KEY_DAYS = "reminder_days"

    /** Ключ времени напоминаний в минутах от полуночи. */
    const val KEY_TIME = "reminder_time"

    /** Ключ настройки «Показывать суммы» (решение владельца 29.11, `B-129`). */
    const val KEY_AMOUNTS = "reminder_amounts"

    /** Поставить ежедневную проверку на выбранное время. Вызывается при запуске и после перезагрузки. */
    fun schedule(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pending(context, ReminderReceiver::class.java)
        manager.cancel(pending)
        if (!enabled(context)) return
        // Повтор на сутки допускает окно 18 часов. Следующий день ставит ReminderReceiver.
        manager.setWindow(
            AlarmManager.RTC_WAKEUP,
            nextAt(timeOf(context)),
            10L * 60 * 1000,
            pending,
        )
    }

    /** Выключить напоминания совсем. */
    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        manager.cancel(pending(context, ReminderReceiver::class.java))
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }

    /** Расчёт может занять дольше срока жизни BroadcastReceiver. */
    internal fun enqueue(context: Context) {
        if (!enabled(context)) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, ReminderJob::class.java))
            .setMinimumLatency(0)
            .build()
        context.getSystemService(JobScheduler::class.java)?.schedule(job)
    }

    /**
     * Показать напоминания этого дня. Возвращает число показанных уведомлений: ноль значит,
     * что напоминать не о чем или что профиль не прочитался.
     */
    internal fun notifyIfDue(context: Context, startup: StartupBook? = null, active: () -> Boolean = { true }): Int {
        // Не читаем профиль и не строим второй план, если показать уведомления нельзя.
        // После выдачи разрешения MainActivity заново запускает проверку.
        if (!active() || !enabled(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return 0
        val store = profileStore(context.filesDir)
        val loaded = store.loadForDisplay() as? LoadResult.Ok ?: return 0
        val profile = loaded.profile.prepayNotGoal().withCashAccount()
        val now = LocalDate.now()
        val today = Date(now.year, now.monthValue, now.dayOfMonth)
        val shared = startup?.matching(loaded.profileId, profile, today)
        val snapshot = (shared ?: FinanceBook.calculate(profile, asOf = today)).overview
        if (snapshot.blocked || !active() || !enabled(context)) return 0
        val prefs = prefs(context)
        val lines = financeNotifyLines(
            snapshot = snapshot,
            today = today,
            daysSinceReconcile = daysSinceReconcile(
                profile.startDate,
                profile.observations.maxOfOrNull { it.date },
                today,
            ),
            reconcileAfterDays = prefs.getInt(KEY_DAYS, ReminderSettings.DEFAULT_DAYS).toLong(),
            showAmounts = prefs.getBoolean(KEY_AMOUNTS, true),
        )
        if (lines.isEmpty()) return 0

        createChannel(context)
        val open = PendingIntent.getActivity(
            context, REQUEST,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        var shown = 0
        lines.forEach { line ->
            if (active() && enabled(context) && show(context, line, open)) shown++ else return shown
        }
        return shown
    }

    /**
     * Проверка в фоне: чтение файла профиля и расчёт плана не должны держать первый кадр.
     * Поток короткий и демон, приложение от него не ждёт.
     */
    internal fun checkLater(context: Context, startup: StartupBook? = null) {
        val app = context.applicationContext
        thread(name = "consigliere-reminders", isDaemon = true) { notifyIfDue(app, startup) }
    }

    private fun show(context: Context, line: FinanceNotifyLine, open: PendingIntent): Boolean {
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_consigliere)
            .setContentTitle(line.title)
            .setContentText(line.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFY + line.kind.ordinal, notification)
            true
        } catch (e: SecurityException) {
            // Разрешение на уведомления не дали: приложение работает как обычно.
            false
        }
    }

    private fun createChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Напоминания", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Платёж завтра, поступление сегодня, остатки в конце периода"
            },
        )
        manager.deleteNotificationChannel(OLD_CHANNEL)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("consigliere-settings", Context.MODE_PRIVATE)

    private fun timeOf(context: Context): Int =
        prefs(context).getInt(KEY_TIME, ReminderSettings.DEFAULT_TIME).coerceIn(0, ReminderSettings.LAST_MINUTE)

    /** Ближайшее наступление выбранного времени: сегодня, если оно ещё впереди, иначе завтра. */
    private fun nextAt(minuteOfDay: Int): Long {
        val now = ZonedDateTime.now()
        var at = now
            .withHour(minuteOfDay / 60)
            .withMinute(minuteOfDay % 60)
            .withSecond(0)
            .withNano(0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.toInstant().toEpochMilli()
    }

    private fun <T> pending(context: Context, cls: Class<T>): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST, Intent(context, cls),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** Ежедневная проверка: показать напоминания и поставить следующий день. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // Время и порог читаются из настроек; приёмник только запускает проверку.
        Reminders.schedule(context)
        Reminders.enqueue(context)
    }
}

/** Остановленное задание не должно публиковать уведомления после нового запуска. */
class ReminderJob : JobService() {
    @Volatile private var running: JobParameters? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = params
        val app = applicationContext
        thread(name = "consigliere-reminder-job", isDaemon = true) {
            try {
                Reminders.notifyIfDue(app, active = { running === params })
            } finally {
                android.os.Handler(mainLooper).post {
                    if (running === params) {
                        running = null
                        jobFinished(params, false)
                    }
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        if (running === params) running = null
        return false
    }
}

/** После перезагрузки телефона будильники теряются: ставим заново. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        Reminders.schedule(context)
    }
}
