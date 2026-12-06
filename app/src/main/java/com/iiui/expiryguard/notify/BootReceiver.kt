package com.iiui.expiryguard.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.iiui.expiryguard.data.Prefs

/**
 * Reschedules the daily expiry reminder alarm after device reboot or app update
 * when notifications are enabled.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val appContext = context.applicationContext
            if (!Prefs(appContext).notificationsEnabled) return
            NotificationHelper.ensureChannels(appContext)
            ReminderScheduler.scheduleDailyReminder(appContext)
        }
    }
}
