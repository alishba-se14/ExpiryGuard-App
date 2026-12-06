package com.iiui.expiryguard.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import java.time.LocalDate

/**
 * Triggered daily by AlarmManager at the user's configured reminder time.
 * Queries SQLite for items due for notification, posts item notifications + optional daily summary,
 * and schedules tomorrow's alarm.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        val pendingResult = goAsync()

        AppExecutors.diskIO.execute {
            try {
                val prefs = Prefs(appContext)
                if (!prefs.notificationsEnabled) {
                    return@execute
                }

                // Always reschedule for tomorrow when enabled, even if OS permission is temporarily off
                ReminderScheduler.scheduleNextDayReminder(appContext)

                if (!NotificationHelper.hasNotificationPermission(appContext)) {
                    return@execute
                }

                val db = DatabaseHandler.getInstance(appContext)
                val today = LocalDate.now()

                val dueItems = db.getItemsDueForReminder(
                    remindDays = prefs.remindDays,
                    today = today
                )
                for (item in dueItems) {
                    NotificationHelper.showItemReminder(
                        context = appContext,
                        item = item,
                        today = today,
                        soonWindowDays = prefs.soonWindowDays
                    )
                }

                if (prefs.dailySummaryEnabled) {
                    val counts = db.getDashboardCounts(
                        today = today,
                        soonWindowDays = prefs.soonWindowDays
                    )
                    NotificationHelper.showDailySummary(appContext, counts)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
