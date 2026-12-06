package com.iiui.expiryguard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import com.iiui.expiryguard.model.SortOption

/**
 * Wrapper around SharedPreferences for all user settings and lightweight flags.
 * Stored locally on the device; never synced to any server.
 */
class Prefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var theme: String
        get() = prefs.getString(KEY_THEME, THEME_LIGHT) ?: THEME_LIGHT
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    fun isDarkTheme(): Boolean = theme == THEME_DARK

    fun applyTheme() {
        val mode = if (isDarkTheme()) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    /** Number of days before expiry to trigger an item reminder (D, default 3). */
    var remindDays: Int
        get() = prefs.getInt(KEY_REMIND_DAYS, DEFAULT_REMIND_DAYS)
        set(value) = prefs.edit().putInt(KEY_REMIND_DAYS, value.coerceAtLeast(0)).apply()

    /** Reminder time hour in 24h format (default 9 = 9:00 AM). */
    var reminderHour: Int
        get() = prefs.getInt(KEY_REMINDER_HOUR, DEFAULT_REMINDER_HOUR)
        set(value) = prefs.edit().putInt(KEY_REMINDER_HOUR, value.coerceIn(0, 23)).apply()

    /** Reminder time minute (default 0). */
    var reminderMinute: Int
        get() = prefs.getInt(KEY_REMINDER_MINUTE, DEFAULT_REMINDER_MINUTE)
        set(value) = prefs.edit().putInt(KEY_REMINDER_MINUTE, value.coerceIn(0, 59)).apply()

    /** Optional daily summary notification toggle (default off). */
    var dailySummaryEnabled: Boolean
        get() = prefs.getBoolean(KEY_DAILY_SUMMARY, false)
        set(value) = prefs.edit().putBoolean(KEY_DAILY_SUMMARY, value).apply()

    /** Expiring Soon window in days (N, default 7). */
    var soonWindowDays: Int
        get() = prefs.getInt(KEY_SOON_WINDOW_DAYS, DEFAULT_SOON_WINDOW_DAYS)
        set(value) = prefs.edit().putInt(KEY_SOON_WINDOW_DAYS, value.coerceAtLeast(1)).apply()

    /** Active dashboard list sort option. */
    var sortOrder: SortOption
        get() = SortOption.fromKey(prefs.getString(KEY_SORT_ORDER, SortOption.EXPIRY_SOONEST.key))
        set(value) = prefs.edit().putString(KEY_SORT_ORDER, value.key).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    var notifPermissionAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_PERMISSION_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_PERMISSION_ASKED, value).apply()

    /** Master notifications switch stored in SharedPreferences (default ON). */
    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, value).apply()

    /** Logged-in local user id, or NO_USER (-1L) for Guest mode. */
    var loggedInUserId: Long
        get() = prefs.getLong(KEY_LOGGED_IN_USER_ID, NO_USER)
        set(value) = prefs.edit().putLong(KEY_LOGGED_IN_USER_ID, value).apply()

    fun isLoggedIn(): Boolean = loggedInUserId != NO_USER

    fun logout() {
        loggedInUserId = NO_USER
    }

    var ratingValue: Float
        get() = prefs.getFloat(KEY_RATING_VALUE, 0f)
        set(value) = prefs.edit().putFloat(KEY_RATING_VALUE, value).apply()

    var ratingFeedback: String
        get() = prefs.getString(KEY_RATING_FEEDBACK, "") ?: ""
        set(value) = prefs.edit().putString(KEY_RATING_FEEDBACK, value).apply()

    companion object {
        private const val PREFS_NAME = "expiry_guard_prefs"

        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        const val NO_USER = -1L

        private const val DEFAULT_REMIND_DAYS = 3
        private const val DEFAULT_REMINDER_HOUR = 9
        private const val DEFAULT_REMINDER_MINUTE = 0
        private const val DEFAULT_SOON_WINDOW_DAYS = 7

        private const val KEY_THEME = "theme"
        private const val KEY_REMIND_DAYS = "remind_days"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_REMINDER_MINUTE = "reminder_minute"
        private const val KEY_DAILY_SUMMARY = "daily_summary"
        private const val KEY_SOON_WINDOW_DAYS = "soon_window_days"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_NOTIF_PERMISSION_ASKED = "notif_permission_asked"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_LOGGED_IN_USER_ID = "logged_in_user_id"
        private const val KEY_RATING_VALUE = "rating_value"
        private const val KEY_RATING_FEEDBACK = "rating_feedback"
    }
}
