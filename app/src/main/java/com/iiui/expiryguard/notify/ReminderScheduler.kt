package com.iiui.expiryguard.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.iiui.expiryguard.data.Prefs
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Schedules the daily expiry reminder alarm via AlarmManager.setAndAllowWhileIdle().
 * Uses inexact alarms (no SCHEDULE_EXACT_ALARM permission required), so delivery may occur
 * a few minutes after the chosen time to preserve device battery.
 */
object ReminderScheduler {

    private const val REQUEST_CODE_DAILY_REMINDER = 4001

    /**
     * Schedules the next daily reminder for today at the user's configured time if it has not
     * passed yet, or tomorrow at that time otherwise.
     */
    fun scheduleDailyReminder(context: Context) {
        val prefs = Prefs(context)
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        var triggerTime = now
            .withHour(prefs.reminderHour)
            .withMinute(prefs.reminderMinute)
            .withSecond(0)
            .withNano(0)

        if (!triggerTime.isAfter(now)) {
            triggerTime = triggerTime.plusDays(1)
        }

        scheduleAtMillis(context, triggerTime.toInstant().toEpochMilli())
    }

    /**
     * Schedules tomorrow's reminder strictly for LocalDate.now().plusDays(1).
     * Called by ReminderReceiver after firing so minor early/late inexact drift never double-fires today.
     */
    fun scheduleNextDayReminder(context: Context) {
        val prefs = Prefs(context)
        val tomorrowTrigger = LocalDate.now()
            .plusDays(1)
            .atTime(prefs.reminderHour, prefs.reminderMinute)
            .atZone(ZoneId.systemDefault())

        scheduleAtMillis(context, tomorrowTrigger.toInstant().toEpochMilli())
    }

    /**
     * Schedules the daily reminder only if no alarm PendingIntent is currently registered.
     */
    fun ensureScheduled(context: Context) {
        val existing = PendingIntent.getBroadcast(
            context.applicationContext,
            REQUEST_CODE_DAILY_REMINDER,
            Intent(context.applicationContext, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing == null) {
            scheduleDailyReminder(context)
        }
    }

    private fun scheduleAtMillis(context: Context, triggerAtMillis: Long) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_DAILY_REMINDER,
            Intent(appContext, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }
}
