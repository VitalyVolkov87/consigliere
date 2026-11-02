package ru.vitaly.budget.sys

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import ru.vitaly.budget.MainActivity
import ru.vitaly.budget.R
import ru.vitaly.budget.data.Repo
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.ui.d
import ru.vitaly.budget.ui.dayWord
import ru.vitaly.budget.ui.money

/** Виджет: сколько осталось на жизнь в текущем периоде. */
class BudgetWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread { runCatching { render(ctx, mgr, ids) }; pending.finish() }.start()
    }

    companion object {
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BudgetWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids)
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val s = Repo(ctx).state.value
            val r = Engine.compute(s)
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_title, "Осталось на жизнь")
            v.setTextViewText(R.id.w_amount, money(r.now.left) + " ₽")
            v.setTextColor(R.id.w_amount, if (r.now.left < 0) 0xFFE5484D.toInt() else 0xFF2FA36B.toInt())
            val next = r.now.nextIncomeDate?.let { " · выплата ${d(it)}" } ?: ""
            v.setTextViewText(R.id.w_sub, "${r.now.daysLeft} ${dayWord(r.now.daysLeft)} до конца периода$next")
            val pi = PendingIntent.getActivity(ctx, 10, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.w_root, pi)
            val add = PendingIntent.getActivity(ctx, 11, Intent(ctx, MainActivity::class.java).putExtra("open", "purchase").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.w_add, add)
            mgr.updateAppWidget(ids, v)
        }
    }
}
