package com.iiui.expiryguard.ui

import android.content.Intent
import android.graphics.Typeface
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

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshDrawerProfile()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        setupBottomBar()
        setupDrawer()
        setupFragmentResults()
        setupBackNavigation()

        currentTab = savedInstanceState?.getInt(STATE_CURRENT_TAB, TAB_HOME) ?: TAB_HOME
        if (savedInstanceState == null) {
            showTabFragment(currentTab)
        } else {
            updateBottomBarSelection(currentTab)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDrawerProfile()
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
            closeDrawerAndNotify(R.string.coming_phase_8_reminders)
        }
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
    }

    private fun showTabFragment(tab: Int) {
        val fragment: Fragment = when (tab) {
            TAB_SCAN -> ScanFragment()
            TAB_STATS -> StatsFragment()
            else -> DashboardFragment()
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

    private fun closeDrawerAndNotify(@StringRes messageRes: Int) {
        binding.drawerLayout.closeDrawer(GravityCompat.START)
        showShellMessage(messageRes)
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
    }
}
