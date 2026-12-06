package com.iiui.expiryguard.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import java.time.LocalDate

/**
 * Handles inline notification action buttons ("Mark consumed" and "Snooze 1 day")
 * without opening the UI, updating SQLite on the disk executor and dismissing the notification.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (itemId <= 0L) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        AppExecutors.diskIO.execute {
            try {
                val db = DatabaseHandler.getInstance(appContext)
                val prefs = Prefs(appContext)
                val today = LocalDate.now()

                when (action) {
                    ACTION_MARK_CONSUMED -> {
                        db.markItemConsumed(
                            itemId = itemId,
                            nowMillis = System.currentTimeMillis(),
                            today = today,
                            soonWindowDays = prefs.soonWindowDays
                        )
                        NotificationHelper.cancelNotification(appContext, notificationId)
                    }
                    ACTION_SNOOZE_ONE_DAY -> {
                        db.snoozeItemOneDay(itemId = itemId, today = today)
                        NotificationHelper.cancelNotification(appContext, notificationId)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MARK_CONSUMED = "com.iiui.expiryguard.action.MARK_CONSUMED"
        const val ACTION_SNOOZE_ONE_DAY = "com.iiui.expiryguard.action.SNOOZE_ONE_DAY"

        private const val EXTRA_ITEM_ID = "extra_item_id"
        private const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        fun createConsumeIntent(context: Context, itemId: Long, notificationId: Int): Intent {
            return Intent(context, NotificationActionReceiver::class.java).apply {
                action = ACTION_MARK_CONSUMED
                putExtra(EXTRA_ITEM_ID, itemId)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
        }

        fun createSnoozeIntent(context: Context, itemId: Long, notificationId: Int): Intent {
            return Intent(context, NotificationActionReceiver::class.java).apply {
                action = ACTION_SNOOZE_ONE_DAY
                putExtra(EXTRA_ITEM_ID, itemId)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
        }
    }
}
