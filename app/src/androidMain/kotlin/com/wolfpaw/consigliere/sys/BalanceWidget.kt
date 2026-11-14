package com.wolfpaw.consigliere.sys

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.wolfpaw.consigliere.MainActivity
import com.wolfpaw.consigliere.R
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.ui.AppModel
import com.wolfpaw.consigliere.ui.FileStorage
import com.wolfpaw.consigliere.ui.dayMonth
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Виджет «на жизнь до конца части» и «можно расплатиться».
 * Числа берутся из того же AppModel и Engine, что на экране «Сейчас»: свои расчёты здесь не нужны.
 * Данные читаются только из файла приложения; наружу ничего не уходит.
 * Обновляется после сохранения данных (FileStorage.onWritten) и раз в день после полуночи.
 */
class BalanceWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx, mgr, ids)
        scheduleDaily(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_DAILY) refresh(ctx)
    }

    override fun onDisabled(ctx: Context) = cancelDaily(ctx)

    companion object {
        private const val ACTION_DAILY = "com.wolfpaw.consigliere.WIDGET_DAILY"
        private const val DOTS = "•••"
        private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

        /** Перерисовать все виджеты (после сохранения данных, в фоне). */
        fun update(ctx: Context) {
            val app = ctx.applicationContext
            worker.execute { runCatching { refresh(app) } }
        }

        private fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BalanceWidget::class.java))
            if (ids.isEmpty()) { cancelDaily(ctx); return }
            render(ctx, mgr, ids)
            scheduleDaily(ctx)
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_balance)
            val open = PendingIntent.getActivity(ctx, 3, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            val ok = runCatching { fill(ctx, v) }.isSuccess
            if (!ok) {
                v.setTextViewText(R.id.widget_life_label, "Консильери")
                v.setTextViewText(R.id.widget_life, "Откройте приложение")
                v.setTextViewText(R.id.widget_pay, "")
            }
            mgr.updateAppWidget(ids, v)
        }

        private fun fill(ctx: Context, v: RemoteViews) {
            val model = AppModel(FileStorage(ctx.filesDir))
            val p = model.profile
            if (p.demo) {
                v.setTextViewText(R.id.widget_life_label, "Учебный пример")
                v.setTextViewText(R.id.widget_life, "Начните своё")
                v.setTextViewText(R.id.widget_pay, "")
                return
            }
            val now = model.now()
            val i = now.partIndex
            val left = now.partLeft(i)
            val hide = p.hideSums
            // Те же подписи и знак, что в верхней карточке «Сейчас» для выбранной части.
            v.setTextViewText(R.id.widget_life_label, (if (left < 0) "Перерасход до " else "На жизнь до ") + dayMonth(now.parts[i].end))
            v.setTextViewText(R.id.widget_life, if (hide) DOTS else "${fmtRub(kotlin.math.abs(left))} ₽")
            v.setTextColor(R.id.widget_life, if (left < 0) Color.parseColor("#FF8A8E") else Color.parseColor("#E6EAF1"))
            v.setTextViewText(R.id.widget_pay, if (hide) DOTS else "${fmtRub(now.canPayNow)} ₽")
        }

        /** Следующее обновление в 00:05 по часам телефона: меняется день, а с ним часть месяца. */
        private fun scheduleDaily(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val at = LocalDateTime.now().toLocalDate().plusDays(1).atStartOfDay().plusMinutes(5)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            am.setAndAllowWhileIdle(AlarmManager.RTC, at, dailyIntent(ctx))
        }

        private fun cancelDaily(ctx: Context) {
            ctx.getSystemService(AlarmManager::class.java)?.cancel(dailyIntent(ctx))
        }

        private fun dailyIntent(ctx: Context): PendingIntent =
            PendingIntent.getBroadcast(ctx, 4, Intent(ctx, BalanceWidget::class.java).setAction(ACTION_DAILY), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
