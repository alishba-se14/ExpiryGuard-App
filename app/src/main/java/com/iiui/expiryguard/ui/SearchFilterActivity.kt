package com.iiui.expiryguard.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.PopupWindow
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivitySearchFilterBinding
import com.iiui.expiryguard.databinding.PopupItemActionsBinding
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.model.Item
import java.time.LocalDate
import kotlin.math.max

/**
 * A2 Search & Filter screen.
 * Filters active items by name as the user types combined with optional status chips
 * (All, Safe, Soon, Expired), ordered by expiry date soonest first.
 */
class SearchFilterActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySearchFilterBinding
    private lateinit var db: DatabaseHandler
    private lateinit var prefs: Prefs
    private lateinit var adapter: ItemAdapter

    private var selectedStatus: ExpiryStatus? = null
    private var activePopup: PopupWindow? = null
    private var latestSearchGeneration: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySearchFilterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = DatabaseHandler.getInstance(this)

        if (savedInstanceState != null) {
            selectedStatus = savedInstanceState.getString(STATE_STATUS)
                ?.let { runCatching { ExpiryStatus.valueOf(it) }.getOrNull() }
        }

        applyWindowInsets()
        setupToolbarAndSearch()
        setupStatusChips()
        setupRecyclerView()
        setupFragmentResults()
        restoreStatusChipSelection()
    }

    override fun onResume() {
        super.onResume()
        loadSearchResults()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_STATUS, selectedStatus?.name)
    }

    override fun onDestroy() {
        activePopup?.dismiss()
        activePopup = null
        super.onDestroy()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.searchRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, ime.bottom))
            insets
        }
    }

    private fun setupToolbarAndSearch() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnClear.setOnClickListener { clearAllFilters() }
        binding.btnClearEmpty.setOnClickListener { clearAllFilters() }

        binding.etSearch.doAfterTextChanged {
            loadSearchResults()
        }

        binding.etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(v)
                loadSearchResults()
                true
            } else {
                false
            }
        }
    }

    private fun setupStatusChips() {
        binding.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: R.id.chipStatusAll
            val newStatus = when (checkedId) {
                R.id.chipStatusSafe -> ExpiryStatus.SAFE
                R.id.chipStatusSoon -> ExpiryStatus.SOON
                R.id.chipStatusExpired -> ExpiryStatus.EXPIRED
                else -> null
            }
            if (newStatus != selectedStatus) {
                selectedStatus = newStatus
                loadSearchResults()
            }
        }
    }

    private fun restoreStatusChipSelection() {
        val chipId = when (selectedStatus) {
            ExpiryStatus.SAFE -> R.id.chipStatusSafe
            ExpiryStatus.SOON -> R.id.chipStatusSoon
            ExpiryStatus.EXPIRED -> R.id.chipStatusExpired
            null -> R.id.chipStatusAll
        }
        if (binding.chipGroupStatus.checkedChipId != chipId) {
            binding.chipGroupStatus.check(chipId)
        }
    }

    private fun setupRecyclerView() {
        adapter = ItemAdapter(
            onItemClick = { item ->
                startActivity(ItemDetailActivity.createEditIntent(this, item.id))
            },
            onItemLongClick = { item, anchorView ->
                showItemLongPressPopup(item, anchorView)
            }
        )
        binding.rvSearchResults.layoutManager = LinearLayoutManager(this)
        binding.rvSearchResults.adapter = adapter
    }

    private fun setupFragmentResults() {
        supportFragmentManager.setFragmentResultListener(
            DeleteConfirmDialog.REQUEST_DELETE_CONFIRMED,
            this
        ) { _, bundle ->
            val itemId = bundle.getLong(DeleteConfirmDialog.RESULT_ITEM_ID, -1L)
            val itemName = bundle.getString(DeleteConfirmDialog.RESULT_ITEM_NAME).orEmpty()
            if (itemId > 0L) {
                deleteItemById(itemId, itemName)
            }
        }
    }

    private fun showItemLongPressPopup(item: Item, anchorView: View) {
        activePopup?.dismiss()
        val actionBinding = PopupItemActionsBinding.inflate(layoutInflater)
        val popup = PopupWindow(
            actionBinding.root,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 8f * resources.displayMetrics.density
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        actionBinding.menuDeleteItem.setOnClickListener {
            popup.dismiss()
            DeleteConfirmDialog.newInstance(item.id, item.name)
                .show(supportFragmentManager, DeleteConfirmDialog.TAG)
        }

        activePopup = popup
        val xOffset = anchorView.width / 4
        val yOffset = -anchorView.height / 2
        popup.showAsDropDown(anchorView, xOffset, yOffset)
    }

    private fun clearAllFilters() {
        binding.etSearch.setText("")
        if (selectedStatus != null) {
            selectedStatus = null
            binding.chipGroupStatus.check(R.id.chipStatusAll)
        }
        loadSearchResults()
    }

    private fun deleteItemById(itemId: Long, itemName: String) {
        AppExecutors.diskIO.execute {
            val deleted = runCatching { db.deleteItem(itemId) > 0 }.getOrDefault(false)
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                loadSearchResults()
                Snackbar.make(
                    binding.searchRoot,
                    if (deleted) {
                        getString(R.string.deleted_snackbar_format, itemName)
                    } else {
                        getString(R.string.error_database_action_failed)
                    },
                    Snackbar.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun loadSearchResults() {
        val generation = ++latestSearchGeneration
        val query = binding.etSearch.text?.toString().orEmpty()
        val statusFilter = selectedStatus
        val today = LocalDate.now()
        val windowDays = prefs.soonWindowDays

        AppExecutors.diskIO.execute {
            val items = runCatching {
                db.searchActiveItems(
                    query = query,
                    statusFilter = statusFilter,
                    today = today,
                    soonWindowDays = windowDays
                )
            }.getOrDefault(emptyList())

            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed || generation != latestSearchGeneration) {
                    return@runOnMain
                }

                adapter.updateWindow(windowDays, today)
                adapter.submitList(items)

                if (items.isEmpty()) {
                    binding.rvSearchResults.visibility = View.GONE
                    binding.emptyStateContainer.visibility = View.VISIBLE
                    val filtersActive = query.isNotBlank() || statusFilter != null
                    if (filtersActive) {
                        binding.tvEmptyTitle.setText(R.string.search_empty_title)
                        binding.tvEmptyBody.setText(R.string.search_empty_body)
                        binding.btnClearEmpty.visibility = View.VISIBLE
                    } else {
                        binding.tvEmptyTitle.setText(R.string.search_pantry_empty_title)
                        binding.tvEmptyBody.setText(R.string.search_pantry_empty_body)
                        binding.btnClearEmpty.visibility = View.GONE
                    }
                } else {
                    binding.rvSearchResults.visibility = View.VISIBLE
                    binding.emptyStateContainer.visibility = View.GONE
                }
            }
        }
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    companion object {
        private const val STATE_STATUS = "state_status"

        fun createIntent(context: Context): Intent {
            return Intent(context, SearchFilterActivity::class.java)
        }
    }
}
