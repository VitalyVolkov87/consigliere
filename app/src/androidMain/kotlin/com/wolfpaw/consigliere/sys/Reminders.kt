package com.wolfpaw.consigliere.sys

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wolfpaw.consigliere.MainActivity
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Engine
import com.wolfpaw.consigliere.core.Profile
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Напоминание о сверке в последний день каждой части месяца, в 20:00 (пункт 11 плана, требование Виталия).
 * Будильник один: после срабатывания и после любого изменения данных ставится на конец следующей части.
 */
object Reminders {
    private const val CHANNEL = "reconcile"
    const val EXTRA = "open"

    fun schedule(ctx: Context, p: Profile, today: Date) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ReconcileReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (p.demo || !p.remindReconcile || p.setup >= 0) return
        val at = nextTime(p, today) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Ближайший конец части (сегодня, если 20:00 ещё не наступило). */
    private fun nextTime(p: Profile, today: Date): Long? {
        val e = runCatching { Engine(p) }.getOrNull() ?: return null
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        var ym = today.ym
        repeat(3) {
            if (e.plan.none { it.ym == ym }) return null
            for (part in e.now(today, ym).parts) {
                val t = LocalDateTime.of(part.end.y, part.end.m, part.end.d, 20, 0).atZone(zone).toInstant().toEpochMilli()
                if (t > nowMs) return t
            }
            ym = ym.next()
        }
        return null
    }

    fun notify(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Сверка остатков", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java).putExtra(EXTRA, "reconcile").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(ctx, CHANNEL) else android.app.Notification.Builder(ctx)
        val n = b.setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Часть месяца заканчивается")
            .setContentText("Сверьте остатки: план узнает, сколько потрачено на самом деле.")
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(1, n) }
    }
}

class ReconcileReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Reminders.notify(ctx)
        // Следующий будильник поставится при следующем открытии приложения или изменении данных;
        // чтобы не пропустить часть, ставим его и отсюда по сохранённым данным.
        runCatching {
            val text = java.io.File(ctx.filesDir, "consigliere.json").takeIf { it.exists() }?.readText() ?: return
            val p = com.wolfpaw.consigliere.core.store.ProfileJson.read(text)
            val t = java.time.LocalDate.now()
            Reminders.schedule(ctx, p, Date(t.year, t.monthValue, t.dayOfMonth).plusDays(1))
        }
    }
}
