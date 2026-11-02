package ru.vitaly.budget.sys

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ru.vitaly.budget.data.BankParser
import ru.vitaly.budget.data.BankQueue
import ru.vitaly.budget.data.BankTx
import java.time.Instant
import java.time.ZoneId

/** Читает уведомления банковских приложений и СМС, находит траты и кладёт их в очередь на подтверждение. Данные не покидают телефон. */
class BankListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (!BankParser.relevant(pkg)) return
        val ex = sbn.notification?.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        val full = "$title $text".trim()
        val (amount, merchant) = BankParser.parse(full) ?: return
        val date = Instant.ofEpochMilli(sbn.postTime).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        BankQueue.add(applicationContext, BankTx("b" + sbn.postTime.toString(36) + amount, date, amount, merchant, full.take(300), pkg, BankParser.banks[pkg] ?: "СМС"))
    }

    companion object {
        fun enabled(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(ctx, BankListener::class.java).flattenToString()
            return flat.split(":").any { it == me }
        }
    }
}
