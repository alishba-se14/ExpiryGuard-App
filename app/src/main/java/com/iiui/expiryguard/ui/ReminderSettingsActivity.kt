package com.iiui.expiryguard.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityReminderSettingsBinding
import com.iiui.expiryguard.notify.NotificationHelper
import com.iiui.expiryguard.notify.ReminderScheduler
import java.util.Calendar

/**
 * A4 Reminder Settings screen.
 * Allows configuring lead days (D), daily reminder time, daily summary toggle,
 * and Expiring Soon window (N). Displays a warning banner when notifications are off.
 */
class ReminderSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReminderSettingsBinding
    private lateinit var prefs: Prefs

    private val remindDayOptions = intArrayOf(0, 1, 2, 3, 5, 7)
    private val soonWindowOptions = intArrayOf(3, 5, 7, 14, 30)

    private var selectedHour: Int = 9
    private var selectedMinute: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityReminderSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.reminderSettingsRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        selectedHour = savedInstanceState?.getInt(STATE_HOUR, prefs.reminderHour) ?: prefs.reminderHour
        selectedMinute = savedInstanceState?.getInt(STATE_MINUTE, prefs.reminderMinute) ?: prefs.reminderMinute

        setupToolbar()
        setupPermissionBanner()
        setupSpinners()
        setupTimePicker()
        setupDailySummaryRow()
        setupSaveButton()

        if (savedInstanceState == null) {
            bindInitialValues()
        } else {
            updateTimeLabel()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_HOUR, selectedHour)
        outState.putInt(STATE_MINUTE, selectedMinute)
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { finish() }
    }

    private fun setupPermissionBanner() {
        binding.cardPermissionBanner.setOnClickListener {
            openAppNotificationSettings()
        }
    }

    private fun updatePermissionBanner() {
        val permitted = NotificationHelper.hasNotificationPermission(this)
        binding.cardPermissionBanner.visibility = if (permitted) View.GONE else View.VISIBLE
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        val launched = runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)

        if (!launched) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
            startActivity(fallback)
        }
    }

    private fun setupSpinners() {
        val remindLabels = remindDayOptions.map { days ->
            if (days == 0) {
                getString(R.string.reminder_days_same_day)
            } else {
                resources.getQuantityString(R.plurals.reminder_days_count, days, days)
            }
        }
        val remindAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            remindLabels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerRemindDays.adapter = remindAdapter

        val windowLabels = soonWindowOptions.map { days ->
            resources.getQuantityString(R.plurals.reminder_days_count, days, days)
        }
        val windowAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            windowLabels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerSoonWindow.adapter = windowAdapter
    }

    private fun setupTimePicker() {
        binding.rowReminderTime.setOnClickListener {
            val is24Hour = DateFormat.is24HourFormat(this)
            val picker = MaterialTimePicker.Builder()
                .setTimeFormat(if (is24Hour) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
                .setHour(selectedHour)
                .setMinute(selectedMinute)
                .setTitleText(R.string.reminder_time_picker_title)
                .build()

            picker.addOnPositiveButtonClickListener {
                selectedHour = picker.hour
                selectedMinute = picker.minute
                updateTimeLabel()
            }

            picker.show(supportFragmentManager, TAG_TIME_PICKER)
        }
    }

    private fun setupDailySummaryRow() {
        binding.rowDailySummary.setOnClickListener {
            binding.switchDailySummary.toggle()
        }
    }

    private fun bindInitialValues() {
        val remindIndex = remindDayOptions.indexOf(prefs.remindDays).let {
            if (it >= 0) it else remindDayOptions.indexOf(3)
        }
        binding.spinnerRemindDays.setSelection(remindIndex)

        val windowIndex = soonWindowOptions.indexOf(prefs.soonWindowDays).let {
            if (it >= 0) it else soonWindowOptions.indexOf(7)
        }
        binding.spinnerSoonWindow.setSelection(windowIndex)

        binding.switchDailySummary.isChecked = prefs.dailySummaryEnabled
        updateTimeLabel()
    }

    private fun updateTimeLabel() {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
        }
        binding.tvReminderTime.text = DateFormat.getTimeFormat(this).format(calendar.time)
    }

    private fun setupSaveButton() {
        binding.btnSave.setOnClickListener {
            val remindDays = remindDayOptions.getOrElse(
                binding.spinnerRemindDays.selectedItemPosition
            ) { 3 }
            val soonWindow = soonWindowOptions.getOrElse(
                binding.spinnerSoonWindow.selectedItemPosition
            ) { 7 }

            prefs.remindDays = remindDays
            prefs.reminderHour = selectedHour
            prefs.reminderMinute = selectedMinute
            prefs.dailySummaryEnabled = binding.switchDailySummary.isChecked
            prefs.soonWindowDays = soonWindow

            NotificationHelper.ensureChannels(this)
            ReminderScheduler.scheduleDailyReminder(this)

            setResult(RESULT_OK)
            finish()
        }
    }

    companion object {
        private const val TAG_TIME_PICKER = "reminder_time_picker"
        private const val STATE_HOUR = "state_hour"
        private const val STATE_MINUTE = "state_minute"

        fun createIntent(context: Context): Intent {
            return Intent(context, ReminderSettingsActivity::class.java)
        }
    }
}
