package com.iiui.expiryguard.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.google.android.material.snackbar.Snackbar
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityMainBinding
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.notify.NotificationHelper
import com.iiui.expiryguard.notify.ReminderScheduler

/**
 * Main application shell hosting:
 * - Side navigation drawer (Guest/user header, navigation items, optional Login/Logout)
 * - Fragment container for Home (Dashboard), Scan, and Stats
 * - Custom 3-item bottom bar with raised circular Scan button
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs
    private var currentTab: Int = TAB_HOME
    private var pendingStatusFilter: ExpiryStatus? = null

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshDrawerProfile()
    }

    private val reminderSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        syncDrawerNotificationsSwitch()
        if (result.resultCode == RESULT_OK) {
            showShellMessage(R.string.reminder_saved_snackbar)
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            NotificationHelper.ensureChannels(this)
            ReminderScheduler.ensureScheduled(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NotificationHelper.ensureChannels(this)
        ReminderScheduler.ensureScheduled(this)

        applyWindowInsets()
        setupBottomBar()
        setupDrawer()
        setupFragmentResults()
        setupBackNavigation()

        val launchFilter = extractStatusFilter(intent)
        if (savedInstanceState == null) {
            if (launchFilter != null) {
                currentTab = TAB_HOME
                pendingStatusFilter = launchFilter
            } else {
                currentTab = TAB_HOME
            }
            showTabFragment(currentTab)
        } else {
            currentTab = savedInstanceState.getInt(STATE_CURRENT_TAB, TAB_HOME)
            updateBottomBarSelection(currentTab)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedFilter = extractStatusFilter(intent) ?: return
        applyDashboardFilterFromIntent(requestedFilter)
    }

    override fun onResume() {
        super.onResume()
        refreshDrawerProfile()
        syncDrawerNotificationsSwitch()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_CURRENT_TAB, currentTab)
    }

    private fun applyWindowInsets() {
        val headerBaseTop = binding.drawerHeader.paddingTop
        val footerBaseBottom = binding.drawerFooter.paddingBottom
        val barBaseBottom = binding.bottomBarContainer.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.drawerLayout) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val isImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())

            // When the soft keyboard is open (e.g., editing Scan & Add form), hide the bottom
            // navigation bar and pad the fragment container above the keyboard.
            binding.bottomBarContainer.visibility = if (isImeVisible) View.GONE else View.VISIBLE
            binding.fragmentContainer.setPadding(
                bars.left,
                bars.top,
                bars.right,
                if (isImeVisible) ime.bottom else 0
            )
            binding.bottomBarContainer.setPadding(
                bars.left,
                0,
                bars.right,
                barBaseBottom + bars.bottom
            )
            binding.drawerHeader.setPadding(
                binding.drawerHeader.paddingLeft,
                headerBaseTop + bars.top,
                binding.drawerHeader.paddingRight,
                binding.drawerHeader.paddingBottom
            )
            binding.drawerFooter.setPadding(
                binding.drawerFooter.paddingLeft,
                binding.drawerFooter.paddingTop,
                binding.drawerFooter.paddingRight,
                footerBaseBottom + bars.bottom
            )
            insets
        }
    }

    private fun setupBottomBar() {
        binding.navHome.setOnClickListener { selectTab(TAB_HOME) }
        binding.navScan.setOnClickListener { selectTab(TAB_SCAN) }
        binding.navStats.setOnClickListener { selectTab(TAB_STATS) }
    }

    private fun setupFragmentResults() {
        supportFragmentManager.setFragmentResultListener(
            RateDialog.REQUEST_RATE_SUBMITTED,
            this
        ) { _, _ ->
            showShellMessage(R.string.rate_submitted_snackbar)
        }

        supportFragmentManager.setFragmentResultListener(
            DevToolsDialog.REQUEST_DATA_CHANGED,
            this
        ) { _, bundle ->
            val msgRes = bundle.getInt(
                DevToolsDialog.RESULT_MESSAGE_RES,
                R.string.dev_sample_loaded_snackbar
            )
            when (val current = supportFragmentManager.findFragmentById(R.id.fragmentContainer)) {
                is DashboardFragment -> current.loadDashboardData()
                is StatsFragment -> current.loadStats()
            }
            showShellMessage(msgRes)
        }
    }

    private fun setupDrawer() {
        binding.drawerSearchFilter.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(SearchFilterActivity.createIntent(this))
        }
        binding.drawerHistory.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(HistoryActivity.createIntent(this))
        }
        binding.drawerReminderSettings.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            reminderSettingsLauncher.launch(ReminderSettingsActivity.createIntent(this))
        }
        binding.drawerNotifications.setOnClickListener {
            binding.switchDrawerNotifications.toggle()
        }
        syncDrawerNotificationsSwitch()
        binding.drawerHelpTips.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            HelpTipsBottomSheetDialogFragment()
                .show(supportFragmentManager, HelpTipsBottomSheetDialogFragment.TAG)
        }
        binding.drawerRateApp.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            RateDialog().show(supportFragmentManager, RateDialog.TAG)
        }
        binding.drawerAbout.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            AboutDialog().show(supportFragmentManager, AboutDialog.TAG)
        }

        binding.btnDrawerAuth.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            if (prefs.isLoggedIn()) {
                prefs.logout()
                refreshDrawerProfile()
                showShellMessage(R.string.logged_out_message)
            } else {
                val intent = Intent(this, AuthActivity::class.java)
                authLauncher.launch(intent)
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.drawerLayout.isDrawerOpen(GravityCompat.START) -> {
                        binding.drawerLayout.closeDrawer(GravityCompat.START)
                    }
                    currentTab != TAB_HOME -> {
                        selectTab(TAB_HOME)
                    }
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    fun openDrawer() {
        binding.drawerLayout.openDrawer(GravityCompat.START)
    }

    fun showShellMessage(@StringRes messageRes: Int) {
        Snackbar.make(binding.mainContentRoot, messageRes, Snackbar.LENGTH_SHORT)
            .setAnchorView(binding.bottomBarContainer)
            .show()
    }

    fun showActionSnackbar(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        val snackbar = Snackbar.make(binding.mainContentRoot, message, Snackbar.LENGTH_LONG)
            .setAnchorView(binding.bottomBarContainer)
        if (actionLabel != null && onAction != null) {
            snackbar.setAction(actionLabel) { onAction() }
        }
        snackbar.show()
    }

    fun selectTab(tab: Int) {
        if (tab == currentTab) return
        currentTab = tab
        showTabFragment(tab)
    }

    fun onItemSavedFromScan(itemName: String) {
        selectTab(TAB_HOME)
        showActionSnackbar(getString(R.string.scan_item_saved_format, itemName))
        maybeRequestNotificationPermissionOnFirstSave()
    }

    /**
     * Prompts once for POST_NOTIFICATIONS (Android 13+) right after the user saves their first item.
     * If denied, notifications stay off and ReminderSettingsActivity displays the Enable banner.
     */
    fun maybeRequestNotificationPermissionOnFirstSave() {
        if (!prefs.notificationsEnabled) return
        if (prefs.notifPermissionAsked) return
        prefs.notifPermissionAsked = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        NotificationHelper.ensureChannels(this)
        ReminderScheduler.ensureScheduled(this)
    }

    private fun syncDrawerNotificationsSwitch() {
        binding.switchDrawerNotifications.setOnCheckedChangeListener(null)
        binding.switchDrawerNotifications.isChecked = prefs.notificationsEnabled
        binding.switchDrawerNotifications.setOnCheckedChangeListener { _, isChecked ->
            handleDrawerNotificationsToggle(isChecked)
        }
    }

    private fun handleDrawerNotificationsToggle(enabled: Boolean) {
        ReminderScheduler.setNotificationsEnabled(this, enabled)
        if (enabled && !NotificationHelper.hasNotificationPermission(this)) {
            // Do not fail silently when OS notification permission is denied:
            // open Reminder Settings where the permission banner and Enable button are displayed.
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            reminderSettingsLauncher.launch(ReminderSettingsActivity.createIntent(this))
        }
    }

    private fun extractStatusFilter(intent: Intent?): ExpiryStatus? {
        val raw = intent?.getStringExtra(EXTRA_FILTER_STATUS) ?: return null
        return runCatching { ExpiryStatus.valueOf(raw) }.getOrNull()
    }

    private fun applyDashboardFilterFromIntent(status: ExpiryStatus) {
        if (currentTab != TAB_HOME) {
            pendingStatusFilter = status
            selectTab(TAB_HOME)
        } else {
            val existing = supportFragmentManager.findFragmentById(R.id.fragmentContainer) as? DashboardFragment
            if (existing != null) {
                existing.applyStatusFilter(status)
            } else {
                pendingStatusFilter = status
                showTabFragment(TAB_HOME)
            }
        }
    }

    private fun showTabFragment(tab: Int) {
        val fragment: Fragment = when (tab) {
            TAB_SCAN -> ScanFragment()
            TAB_STATS -> StatsFragment()
            else -> {
                val initialStatus = pendingStatusFilter
                pendingStatusFilter = null
                DashboardFragment.newInstance(initialStatus)
            }
        }

        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()

        updateBottomBarSelection(tab)
    }

    private fun updateBottomBarSelection(tab: Int) {
        val activeColor = ContextCompat.getColorStateList(this, R.color.eg_primary)
        val inactiveColor = ContextCompat.getColorStateList(this, R.color.eg_text_secondary)

        val homeSelected = tab == TAB_HOME
        val scanSelected = tab == TAB_SCAN
        val statsSelected = tab == TAB_STATS

        ImageViewCompat.setImageTintList(
            binding.ivNavHome,
            if (homeSelected) activeColor else inactiveColor
        )
        binding.tvNavHome.setTextColor(if (homeSelected) activeColor else inactiveColor)
        binding.tvNavHome.setTypeface(null, if (homeSelected) Typeface.BOLD else Typeface.NORMAL)

        binding.tvNavScan.setTextColor(if (scanSelected) activeColor else inactiveColor)
        binding.tvNavScan.setTypeface(null, if (scanSelected) Typeface.BOLD else Typeface.NORMAL)

        ImageViewCompat.setImageTintList(
            binding.ivNavStats,
            if (statsSelected) activeColor else inactiveColor
        )
        binding.tvNavStats.setTextColor(if (statsSelected) activeColor else inactiveColor)
        binding.tvNavStats.setTypeface(null, if (statsSelected) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun refreshDrawerProfile() {
        val userId = prefs.loggedInUserId
        if (userId == Prefs.NO_USER) {
            binding.tvDrawerUserName.setText(R.string.guest_name)
            binding.tvDrawerSubtitle.setText(R.string.drawer_guest_subtitle)
            binding.btnDrawerAuth.setText(R.string.drawer_login_signup)
            return
        }

        val db = DatabaseHandler.getInstance(this)
        AppExecutors.diskIO.execute {
            val user = db.findUserById(userId)
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                if (user != null) {
                    binding.tvDrawerUserName.text = user.email
                    binding.tvDrawerSubtitle.setText(R.string.drawer_signed_in_subtitle)
                    binding.btnDrawerAuth.setText(R.string.drawer_logout)
                } else {
                    // Clean up stale preference if account was cleared
                    prefs.logout()
                    binding.tvDrawerUserName.setText(R.string.guest_name)
                    binding.tvDrawerSubtitle.setText(R.string.drawer_guest_subtitle)
                    binding.btnDrawerAuth.setText(R.string.drawer_login_signup)
                }
            }
        }
    }

    companion object {
        const val TAB_HOME = 0
        const val TAB_SCAN = 1
        const val TAB_STATS = 2

        private const val STATE_CURRENT_TAB = "state_current_tab"
        private const val EXTRA_FILTER_STATUS = "extra_filter_status"

        fun createOpenSoonIntent(context: Context): Intent {
            return Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_FILTER_STATUS, ExpiryStatus.SOON.name)
            }
        }
    }
}
