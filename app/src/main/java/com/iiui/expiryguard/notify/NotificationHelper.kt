package com.iiui.expiryguard.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.logic.RelativeDateFormatter
import com.iiui.expiryguard.logic.StatusCalculator
import com.iiui.expiryguard.model.DashboardCounts
import com.iiui.expiryguard.model.Item
import com.iiui.expiryguard.ui.ItemDetailActivity
import com.iiui.expiryguard.ui.MainActivity
import java.time.LocalDate

/**
 * Central helper for notification channels, permission checks, item reminder notifications
 * (with Mark consumed + Snooze 1 day actions), and optional daily summary notifications.
 */
object NotificationHelper {

    const val CHANNEL_REMINDERS = "expiry_reminders"
    const val CHANNEL_SUMMARY = "daily_summary"

    private const val NOTIFICATION_ID_SUMMARY = 9001
    private const val NOTIFICATION_ID_ITEM_BASE = 10_000
    private const val REQ_CODE_ITEM_TAP_OFFSET = 100_000
    private const val REQ_CODE_CONSUME_OFFSET = 200_000
    private const val REQ_CODE_SNOOZE_OFFSET = 300_000
    private const val REQ_CODE_SUMMARY_TAP = 9002

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.notif_channel_reminders_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_reminders_desc)
        }

        val summaryChannel = NotificationChannel(
            CHANNEL_SUMMARY,
            context.getString(R.string.notif_channel_summary_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_summary_desc)
        }

        manager.createNotificationChannel(remindersChannel)
        manager.createNotificationChannel(summaryChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (!launched) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(fallback)
        }
    }

    @SuppressLint("MissingPermission")
    fun showItemReminder(
        context: Context,
        item: Item,
        today: LocalDate,
        soonWindowDays: Int
    ) {
        if (!Prefs(context).notificationsEnabled || !hasNotificationPermission(context)) return
        ensureChannels(context)

        val notificationId = itemNotificationId(item.id)
        val daysLeft = StatusCalculator.daysLeft(item.expiryDate, today)
        val relative = RelativeDateFormatter.format(context, item.expiryDate, today)

        val title = when {
            daysLeft < 0L -> context.getString(R.string.notif_item_expired_title, item.name, relative)
            daysLeft == 0L -> context.getString(R.string.notif_item_today_title, item.name)
            else -> context.getString(R.string.notif_item_soon_title, item.name, relative)
        }

        val categoryLabel = context.getString(item.category.labelRes)
        val body = if (StatusCalculator.isExpiredMedicine(item.category, item.expiryDate, today, soonWindowDays)) {
            context.getString(R.string.medicine_expired_detail)
        } else {
            context.getString(R.string.item_subtitle_format, categoryLabel, item.quantity)
        }

        val mainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val detailIntent = ItemDetailActivity.createEditIntent(context, item.id)
        val contentPendingIntent = PendingIntent.getActivities(
            context,
            REQ_CODE_ITEM_TAP_OFFSET + notificationId,
            arrayOf(mainIntent, detailIntent),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val consumePendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_CODE_CONSUME_OFFSET + notificationId,
            NotificationActionReceiver.createConsumeIntent(context, item.id, notificationId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_CODE_SNOOZE_OFFSET + notificationId,
            NotificationActionReceiver.createSnoozeIntent(context, item.id, notificationId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notifications_bell)
            .setColor(ContextCompat.getColor(context, R.color.eg_primary))
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                context.getString(R.string.notif_action_mark_consumed),
                consumePendingIntent
            )
            .addAction(
                0,
                context.getString(R.string.notif_action_snooze_1_day),
                snoozePendingIntent
            )
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    @SuppressLint("MissingPermission")
    fun showDailySummary(context: Context, counts: DashboardCounts) {
        if (!Prefs(context).notificationsEnabled || !hasNotificationPermission(context)) return
        if (counts.expired <= 0 && counts.soon <= 0) return
        ensureChannels(context)

        val tapIntent = MainActivity.createOpenSoonIntent(context)
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            REQ_CODE_SUMMARY_TAP,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = context.getString(
            R.string.notif_summary_body_format,
            counts.expired,
            counts.soon
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notifications_bell)
            .setColor(ContextCompat.getColor(context, R.color.eg_primary))
            .setContentTitle(context.getString(R.string.notif_summary_title))
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(tapPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_SUMMARY, notification)
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        if (notificationId <= 0) return
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    fun cancelDailySummary(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_SUMMARY)
    }

    private fun itemNotificationId(itemId: Long): Int {
        return NOTIFICATION_ID_ITEM_BASE + (itemId.coerceAtLeast(0L) % 50_000L).toInt()
    }
}
