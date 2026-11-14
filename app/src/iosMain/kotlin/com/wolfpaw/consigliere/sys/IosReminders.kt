package com.wolfpaw.consigliere.sys

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Engine
import com.wolfpaw.consigliere.core.Profile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponents
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * Напоминание о сверке в последний день каждой части месяца, в 20:00, как на Android.
 * iOS не даёт приложению запускаться по будильнику, поэтому ставим сразу несколько ближайших
 * местных уведомлений (лимит системы 64) и переставляем их при каждом изменении данных и открытии.
 */
@OptIn(ExperimentalForeignApi::class)
object IosReminders {
    private const val ID = "reconcile-"
    private const val HOUR = 20
    private const val MAX = 8
    private const val MONTHS = 4

    /** Нажатие на уведомление: открыть сверку. Если экран ещё не готов, запомним нажатие. */
    var onOpen: (() -> Unit)? = null
        set(v) { field = v; if (v != null && pendingOpen) { pendingOpen = false; v() } }
    private var pendingOpen = false
    private var asked = false

    private val delegate = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
            val open = onOpen
            if (open != null) open() else pendingOpen = true
            withCompletionHandler()
        }
        // Пока приложение открыто, iOS по умолчанию молчит; показываем баннер, как Android.
        override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: UNNotification, withCompletionHandler: (UNNotificationPresentationOptions) -> Unit) {
            withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionSound)
        }
    }

    /** Вызвать один раз при запуске, до показа экрана: иначе нажатие на уведомление при холодном старте потеряется. */
    fun install() { UNUserNotificationCenter.currentNotificationCenter().delegate = delegate }

    fun schedule(p: Profile, today: Date) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllPendingNotificationRequests()
        if (p.demo || !p.remindReconcile || p.setup >= 0) return
        if (!asked) {
            asked = true
            center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { _, _ -> }
        }
        upcoming(p, today).forEachIndexed { i, d ->
            val c = NSDateComponents().apply {
                calendar = NSCalendar.calendarWithIdentifier(NSCalendarIdentifierGregorian)
                timeZone = NSTimeZone.localTimeZone
                year = d.y.toLong(); month = d.m.toLong(); day = d.d.toLong(); hour = HOUR.toLong(); minute = 0L
            }
            val content = UNMutableNotificationContent().apply {
                setTitle("Часть месяца заканчивается")
                setBody("Сверьте остатки: план узнает, сколько потрачено на самом деле.")
            }
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(c, repeats = false)
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier("$ID$i", content = content, trigger = trigger), withCompletionHandler = null)
        }
    }

    /** Дни концов частей, чьё 20:00 ещё впереди: сегодня только если 20:00 не наступило. */
    private fun upcoming(p: Profile, today: Date): List<Date> {
        val e = runCatching { Engine(p) }.getOrNull() ?: return emptyList()
        val hourNow = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
        val out = mutableListOf<Date>()
        var ym = today.ym
        repeat(MONTHS) {
            if (e.plan.none { it.ym == ym }) return out
            for (part in e.now(today, ym).parts) {
                val end = part.end
                if ((end > today || (end == today && hourNow < HOUR)) && end !in out) out += end
                if (out.size >= MAX) return out
            }
            ym = ym.next()
        }
        return out
    }
}
