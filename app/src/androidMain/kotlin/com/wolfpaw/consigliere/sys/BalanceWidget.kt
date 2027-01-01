package com.wolfpaw.consigliere.sys

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.wolfpaw.consigliere.MainActivity
import com.wolfpaw.consigliere.ui.StartupBook
import com.wolfpaw.consigliere.R
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.data.FileProfileStore
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.ui.widget.WidgetStart
import com.wolfpaw.consigliere.ui.widget.widgetEmptyLines
import com.wolfpaw.consigliere.ui.widget.widgetLines
import java.io.File
import java.time.LocalDate

/**
 * Виджет на рабочем столе: «на жизнь до конца части» и «можно расплатиться».
 *
 * Считает тот же движок, что и приложение, поэтому числа не расходятся с экраном.
 * Личных сумм в журнал не пишем. Если профиля нет или файл не читается, показываем прочерк
 * и приглашение открыть приложение, а не нули: ноль это сумма, а не отсутствие данных.
 */
class BalanceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        worker.execute {
            try {
                manager.updateAppWidget(ids, views(app))
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        /** Код нажатия на сам виджет и код «плюса»: коды разные, иначе два перехода слились бы в один. */
        private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        private val revision = java.util.concurrent.atomic.AtomicLong()
        private const val OPEN_REQUEST = 0
        private const val RECORD_REQUEST = 1

        /** Обновить все виджеты: вызывается при запуске и после сохранения профиля. */
        internal fun refresh(context: Context, startup: StartupBook? = null) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, BalanceWidget::class.java))
            if (ids.isEmpty()) return
            val app = context.applicationContext
            val request = revision.incrementAndGet()
            worker.execute {
                if (revision.get() == request) {
                    val updated = views(app, startup)
                    if (revision.get() == request) manager.updateAppWidget(ids, updated)
                }
            }
        }

        private fun views(context: Context, startup: StartupBook? = null): RemoteViews {
            val out = RemoteViews(context.packageName, R.layout.widget_consigliere)
            val open = PendingIntent.getActivity(
                context, OPEN_REQUEST,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            out.setOnClickPendingIntent(R.id.widget_title, open)
            out.setOnClickPendingIntent(R.id.widget_part, open)
            // «Плюс» просит не главный экран, а лист записи траты (B-48): с виджета человек
            // записывает трату сразу. Код запроса свой: PendingIntent сравнивается без вложений.
            val record = PendingIntent.getActivity(
                context, RECORD_REQUEST,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(WidgetStart.EXTRA_OPEN, WidgetStart.RECORD_SPEND)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            out.setOnClickPendingIntent(R.id.widget_add, record)

            val store = FileProfileStore(File(context.filesDir, "consigliere"))
            val loaded = store.load()
            val today = LocalDate.now()
            val asOf = Date(today.year, today.monthValue, today.dayOfMonth)
            // Строки готовит общий код: числа и три состояния проверяются тестом без Android.
            val lines = if (loaded is LoadResult.Ok) {
                try {
                    val shared = if (loaded.backupName == null)
                        startup?.matching(loaded.profileId, loaded.profile, asOf) else null
                    if (shared == null) widgetLines(loaded.profile, asOf) else widgetLines(shared.overview)
                } catch (_: IllegalArgumentException) {
                    com.wolfpaw.consigliere.ui.widget.widgetBlockedLines()
                }
            } else {
                widgetEmptyLines(emptyFile = loaded is LoadResult.Empty)
            }
            out.setTextViewText(R.id.widget_part_label, lines.partLabel)
            out.setTextViewText(R.id.widget_part, lines.part)
            out.setTextViewText(R.id.widget_can_label, lines.secondLabel)
            out.setTextViewText(R.id.widget_can, lines.second)
            return out
        }

    }
}
