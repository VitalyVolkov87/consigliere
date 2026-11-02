package ru.vitaly.budget.sys

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ru.vitaly.budget.MainActivity
import ru.vitaly.budget.data.Repo
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.ui.money
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Раз в час проверяет, о чём напомнить: платежи завтра, ожидаемый доход, конец периода (внести остатки). */
class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        runCatching { check(applicationContext) }
        runCatching { BudgetWidget.refresh(applicationContext) }
        return Result.success()
    }

    private fun check(ctx: Context) {
        val s = Repo(ctx).state.value
        if (!s.onboarded) return
        val r = Engine.compute(s)
        val today = r.today
        val hour = LocalTime.now().hour
        val sent = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        fun once(key: String, f: () -> Unit) {
            if (sent.getBoolean(key, false)) return
            f(); sent.edit().putBoolean(key, true).apply()
        }
        val items = r.periods.filter { !it.end.isBefore(today) && !it.start.isAfter(today.plusDays(1)) }.flatMap { it.items }
        if (s.notify.payments && hour >= s.notify.morningHour) {
            val tomorrow = items.filter { it.date == today.plusDays(1) && !it.done && (it.kind == ItemKind.LOAN || it.kind == ItemKind.BILL) }
            if (tomorrow.isNotEmpty()) once("pay|${today.plusDays(1)}") {
                post(ctx, 1, "Завтра платежи: ${money(tomorrow.sumOf { it.amount })} ₽", tomorrow.joinToString(", ") { "${it.title} ${money(it.amount)}" }, null)
            }
        }
        if (s.notify.income && hour >= s.notify.morningHour + 3) {
            val inc = items.filter { it.date == today && !it.done && it.kind == ItemKind.INCOME }
            if (inc.isNotEmpty()) once("inc|$today") {
                post(ctx, 2, "Сегодня поступления: ${money(inc.sumOf { it.amount })} ₽", "Пришли? Нажми, чтобы подтвердить сумму — план пересчитается.", null)
            }
        }
        if (s.notify.balances && hour >= s.notify.eveningHour) {
            val p = r.now.period
            val snapToday = s.snapshots.any { it.date == today.toString() }
            if (p.end == today && !snapToday) once("bal|$today") {
                post(ctx, 3, "Период заканчивается — внеси остатки", "Остатки на счетах за минуту уточнят, сколько потрачено и сколько можно тратить дальше.", "balances")
            }
        }
        // чистим старые ключи
        if (sent.all.size > 200) sent.edit().clear().apply()
    }

    companion object {
        const val CH = "reminders"
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("reminders", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun channel(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel(CH, "Напоминания", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }

        fun post(ctx: Context, id: Int, title: String, text: String, open: String?) {
            if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            channel(ctx)
            val i = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP; if (open != null) putExtra("open", open) }
            val pi = PendingIntent.getActivity(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CH)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi).setAutoCancel(true).build()
            runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
        }
    }
}
