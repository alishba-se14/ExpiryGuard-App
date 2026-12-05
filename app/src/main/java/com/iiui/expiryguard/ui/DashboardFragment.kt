package com.iiui.expiryguard.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.FragmentDashboardBinding
import com.iiui.expiryguard.databinding.PopupDashboardMenuBinding
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.ExpiryStatus
import java.time.LocalDate

/**
 * Primary Inventory Dashboard screen.
 * Displays live SQLite summary counts, status/category filters, sorted item cards,
 * top-right overflow menu (Sort by + Light/Dark theme), and + Add FAB.
 */
class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: Prefs
    private lateinit var db: DatabaseHandler
    private lateinit var adapter: ItemAdapter

    private var selectedCategory: Category? = null
    private var selectedStatus: ExpiryStatus? = null
    private var activePopup: PopupWindow? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getString(STATE_CATEGORY)
                ?.let { runCatching { Category.valueOf(it) }.getOrNull() }
            selectedStatus = savedInstanceState.getString(STATE_STATUS)
                ?.let { runCatching { ExpiryStatus.valueOf(it) }.getOrNull() }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        db = DatabaseHandler.getInstance(requireContext())

        setupToolbar()
        setupSummaryTiles()
        setupCategoryChips()
        setupRecyclerView()
        setupFabAndEmptyActions()

        childFragmentManager.setFragmentResultListener(
            SortBottomSheetDialogFragment.REQUEST_SORT_CHANGED,
            viewLifecycleOwner
        ) { _, _ ->
            loadDashboardData()
        }

        updateTileSelectionUi()
        restoreCategoryChipSelection()
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_CATEGORY, selectedCategory?.name)
        outState.putString(STATE_STATUS, selectedStatus?.name)
    }

    override fun onDestroyView() {
        activePopup?.dismiss()
        activePopup = null
        super.onDestroyView()
        _binding = null
    }

    private fun setupToolbar() {
        binding.btnDrawer.setOnClickListener {
            (activity as? MainActivity)?.openDrawer()
        }
        binding.btnSearch.setOnClickListener {
            (activity as? MainActivity)?.showShellMessage(R.string.coming_phase_7_search)
        }
        binding.btnMore.setOnClickListener { anchor ->
            showOverflowMenu(anchor)
        }
    }

    private fun setupSummaryTiles() {
        binding.tileExpired.setOnClickListener { toggleStatusFilter(ExpiryStatus.EXPIRED) }
        binding.tileSoon.setOnClickListener { toggleStatusFilter(ExpiryStatus.SOON) }
        binding.tileSafe.setOnClickListener { toggleStatusFilter(ExpiryStatus.SAFE) }
    }

    private fun toggleStatusFilter(status: ExpiryStatus) {
        selectedStatus = if (selectedStatus == status) null else status
        updateTileSelectionUi()
        loadDashboardData()
    }

    private fun updateTileSelectionUi() {
        val activeStrokePx = (2.5f * resources.displayMetrics.density).toInt()
        val hasFilter = selectedStatus != null

        fun applyTileState(tile: com.google.android.material.card.MaterialCardView, isSelected: Boolean) {
            tile.strokeWidth = if (isSelected) activeStrokePx else 0
            tile.alpha = if (!hasFilter || isSelected) 1.0f else 0.65f
            tile.isSelected = isSelected
        }

        applyTileState(binding.tileExpired, selectedStatus == ExpiryStatus.EXPIRED)
        applyTileState(binding.tileSoon, selectedStatus == ExpiryStatus.SOON)
        applyTileState(binding.tileSafe, selectedStatus == ExpiryStatus.SAFE)
    }

    private fun setupCategoryChips() {
        binding.chipGroupCategories.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: R.id.chipAll
            val newCategory = when (checkedId) {
                R.id.chipGrocery -> Category.GROCERY
                R.id.chipMedicine -> Category.MEDICINE
                R.id.chipHousehold -> Category.HOUSEHOLD
                else -> null
            }
            if (newCategory != selectedCategory) {
                selectedCategory = newCategory
                loadDashboardData()
            }
        }
    }

    private fun restoreCategoryChipSelection() {
        val chipId = when (selectedCategory) {
            Category.GROCERY -> R.id.chipGrocery
            Category.MEDICINE -> R.id.chipMedicine
            Category.HOUSEHOLD -> R.id.chipHousehold
            null -> R.id.chipAll
        }
        if (binding.chipGroupCategories.checkedChipId != chipId) {
            binding.chipGroupCategories.check(chipId)
        }
    }

    private fun setupRecyclerView() {
        adapter = ItemAdapter(
            onItemClick = { _ ->
                (activity as? MainActivity)?.showShellMessage(R.string.coming_phase_4)
            },
            onItemLongClick = { _, _ ->
                (activity as? MainActivity)?.showShellMessage(R.string.coming_phase_4)
            }
        )
        binding.rvItems.layoutManager = LinearLayoutManager(requireContext())
        binding.rvItems.adapter = adapter
    }

    private fun setupFabAndEmptyActions() {
        binding.fabAdd.setOnClickListener {
            (activity as? MainActivity)?.showShellMessage(R.string.coming_phase_4)
        }
        binding.btnClearFilters.setOnClickListener {
            selectedStatus = null
            selectedCategory = null
            updateTileSelectionUi()
            binding.chipGroupCategories.check(R.id.chipAll)
            loadDashboardData()
        }
    }

    private fun showOverflowMenu(anchor: View) {
        activePopup?.dismiss()
        val menuBinding = PopupDashboardMenuBinding.inflate(layoutInflater)
        val isDark = prefs.isDarkTheme()

        menuBinding.ivRadioLight.setImageResource(
            if (isDark) R.drawable.ic_radio_unchecked else R.drawable.ic_radio_checked
        )
        menuBinding.ivRadioDark.setImageResource(
            if (isDark) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
        )

        val popup = PopupWindow(
            menuBinding.root,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 8f * resources.displayMetrics.density
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        menuBinding.menuSortBy.setOnClickListener {
            popup.dismiss()
            SortBottomSheetDialogFragment().show(
                childFragmentManager,
                SortBottomSheetDialogFragment.TAG
            )
        }

        menuBinding.menuThemeLight.setOnClickListener {
            popup.dismiss()
            if (prefs.isDarkTheme()) {
                prefs.theme = Prefs.THEME_LIGHT
                prefs.applyTheme()
            }
        }

        menuBinding.menuThemeDark.setOnClickListener {
            popup.dismiss()
            if (!prefs.isDarkTheme()) {
                prefs.theme = Prefs.THEME_DARK
                prefs.applyTheme()
            }
        }

        menuBinding.root.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val xOffset = anchor.width - menuBinding.root.measuredWidth
        val yOffset = (-4 * resources.displayMetrics.density).toInt()

        activePopup = popup
        popup.showAsDropDown(anchor, xOffset, yOffset)
    }

    fun loadDashboardData() {
        val ctx = context ?: return
        val today = LocalDate.now()
        val windowDays = prefs.soonWindowDays
        val sortOption = prefs.sortOrder
        val categoryFilter = selectedCategory
        val statusFilter = selectedStatus

        AppExecutors.diskIO.execute {
            val counts = db.getDashboardCounts(today = today, soonWindowDays = windowDays)
            val items = db.getActiveItems(
                categoryFilter = categoryFilter,
                statusFilter = statusFilter,
                sortOption = sortOption,
                today = today,
                soonWindowDays = windowDays
            )

            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain

                binding.tvExpiredCount.text = counts.expired.toString()
                binding.tvSoonCount.text = counts.soon.toString()
                binding.tvSafeCount.text = counts.safe.toString()

                binding.tileExpired.contentDescription = ctx.getString(
                    R.string.cd_filter_tile_format,
                    ctx.getString(R.string.status_expired),
                    counts.expired
                )
                binding.tileSoon.contentDescription = ctx.getString(
                    R.string.cd_filter_tile_format,
                    ctx.getString(R.string.status_expiring),
                    counts.soon
                )
                binding.tileSafe.contentDescription = ctx.getString(
                    R.string.cd_filter_tile_format,
                    ctx.getString(R.string.status_safe),
                    counts.safe
                )

                adapter.updateWindow(windowDays, today)
                adapter.submitList(items)

                if (items.isEmpty()) {
                    binding.rvItems.visibility = View.GONE
                    binding.emptyStateContainer.visibility = View.VISIBLE
                    val filtersActive = categoryFilter != null || statusFilter != null
                    if (filtersActive) {
                        binding.tvEmptyTitle.setText(R.string.dashboard_filtered_empty_title)
                        binding.tvEmptyBody.setText(R.string.dashboard_filtered_empty_body)
                        binding.btnClearFilters.visibility = View.VISIBLE
                    } else {
                        binding.tvEmptyTitle.setText(R.string.dashboard_empty_title)
                        binding.tvEmptyBody.setText(R.string.dashboard_empty_body)
                        binding.btnClearFilters.visibility = View.GONE
                    }
                } else {
                    binding.rvItems.visibility = View.VISIBLE
                    binding.emptyStateContainer.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        private const val STATE_CATEGORY = "state_category"
        private const val STATE_STATUS = "state_status"
    }
}
