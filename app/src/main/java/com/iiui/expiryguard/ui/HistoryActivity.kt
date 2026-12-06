package com.iiui.expiryguard.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityHistoryBinding
import java.time.LocalDate

/**
 * A3 History screen showing Consumed items ("Saved" / "On time" + date consumed)
 * and Expired active items, ordered per Database Spec v1.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var db: DatabaseHandler
    private lateinit var prefs: Prefs
    private lateinit var adapter: HistoryAdapter

    private var selectedTab: Int = TAB_CONSUMED

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = DatabaseHandler.getInstance(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.historyRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        selectedTab = savedInstanceState?.getInt(STATE_SELECTED_TAB)
            ?: intent.getIntExtra(EXTRA_INITIAL_TAB, TAB_CONSUMED)

        binding.btnBack.setOnClickListener { finish() }
        binding.tabConsumed.setOnClickListener { switchTab(TAB_CONSUMED) }
        binding.tabExpired.setOnClickListener { switchTab(TAB_EXPIRED) }

        adapter = HistoryAdapter { item ->
            startActivity(ItemDetailActivity.createEditIntent(this, item.id))
        }
        binding.rvHistory.layoutManager = LinearLayoutManager(this)
        binding.rvHistory.adapter = adapter

        updateTabUi()
    }

    override fun onResume() {
        super.onResume()
        loadHistory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_TAB, selectedTab)
    }

    private fun switchTab(tab: Int) {
        if (selectedTab == tab) return
        selectedTab = tab
        updateTabUi()
        loadHistory()
    }

    private fun updateTabUi() {
        val primaryColor = ContextCompat.getColor(this, R.color.eg_primary)
        val onPrimaryColor = ContextCompat.getColor(this, R.color.eg_on_primary)
        val textPrimaryColor = ContextCompat.getColor(this, R.color.eg_text_primary)

        if (selectedTab == TAB_EXPIRED) {
            binding.tabExpired.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabExpired.setTextColor(onPrimaryColor)
            binding.tabConsumed.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabConsumed.setTextColor(textPrimaryColor)
        } else {
            binding.tabConsumed.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabConsumed.setTextColor(onPrimaryColor)
            binding.tabExpired.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabExpired.setTextColor(textPrimaryColor)
        }
    }

    private fun loadHistory() {
        val today = LocalDate.now()
        val isExpiredTab = selectedTab == TAB_EXPIRED

        AppExecutors.diskIO.execute {
            val items = runCatching {
                if (isExpiredTab) {
                    db.getExpiredHistory(today)
                } else {
                    db.getConsumedHistory()
                }
            }.getOrDefault(emptyList())

            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain

                adapter.submitHistory(items, expiredMode = isExpiredTab, today = today)

                if (items.isEmpty()) {
                    binding.rvHistory.visibility = View.GONE
                    binding.emptyStateContainer.visibility = View.VISIBLE
                    if (isExpiredTab) {
                        binding.ivEmptyIcon.setImageResource(R.drawable.ic_status_safe)
                        binding.ivEmptyIcon.imageTintList =
                            ContextCompat.getColorStateList(this, R.color.eg_status_safe)
                        binding.tvEmptyTitle.setText(R.string.history_empty_expired_title)
                        binding.tvEmptyBody.setText(R.string.history_empty_expired_body)
                    } else {
                        binding.ivEmptyIcon.setImageResource(R.drawable.ic_history)
                        binding.ivEmptyIcon.imageTintList =
                            ContextCompat.getColorStateList(this, R.color.eg_on_primary_container)
                        binding.tvEmptyTitle.setText(R.string.history_empty_consumed_title)
                        binding.tvEmptyBody.setText(R.string.history_empty_consumed_body)
                    }
                } else {
                    binding.rvHistory.visibility = View.VISIBLE
                    binding.emptyStateContainer.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        const val TAB_CONSUMED = 0
        const val TAB_EXPIRED = 1

        private const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        private const val STATE_SELECTED_TAB = "state_selected_tab"

        fun createIntent(context: Context, initialTab: Int = TAB_CONSUMED): Intent {
            return Intent(context, HistoryActivity::class.java)
                .putExtra(EXTRA_INITIAL_TAB, initialTab)
        }
    }
}
