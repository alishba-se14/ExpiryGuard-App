package com.iiui.expiryguard.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.FragmentDashboardBinding
import com.iiui.expiryguard.databinding.PopupDashboardMenuBinding
import com.iiui.expiryguard.databinding.PopupItemActionsBinding
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.model.Item
import java.time.LocalDate

/**
 * Primary Inventory Dashboard screen.
 * Displays live SQLite summary counts, status/category filters, sorted item cards,
 * swipe-to-consume with Undo, long-press Delete confirmation, top-right overflow menu, and + Add FAB.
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

    private val addItemLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            (activity as? MainActivity)?.maybeRequestNotificationPermissionOnFirstSave()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getString(STATE_CATEGORY)
                ?.let { runCatching { Category.valueOf(it) }.getOrNull() }
            selectedStatus = savedInstanceState.getString(STATE_STATUS)
                ?.let { runCatching { ExpiryStatus.valueOf(it) }.getOrNull() }
        } else {
            selectedStatus = arguments?.getString(ARG_INITIAL_STATUS)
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
        setupFragmentResults()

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

    private fun setupFragmentResults() {
        childFragmentManager.setFragmentResultListener(
            SortBottomSheetDialogFragment.REQUEST_SORT_CHANGED,
            viewLifecycleOwner
        ) { _, _ ->
            loadDashboardData()
        }

        childFragmentManager.setFragmentResultListener(
            DeleteConfirmDialog.REQUEST_DELETE_CONFIRMED,
            viewLifecycleOwner
        ) { _, bundle ->
            val itemId = bundle.getLong(DeleteConfirmDialog.RESULT_ITEM_ID, -1L)
            val itemName = bundle.getString(DeleteConfirmDialog.RESULT_ITEM_NAME).orEmpty()
            if (itemId > 0L) {
                deleteItemById(itemId, itemName)
            }
        }
    }

    private fun setupToolbar() {
        binding.btnDrawer.setOnClickListener {
            (activity as? MainActivity)?.openDrawer()
        }
        binding.btnSearch.setOnClickListener {
            startActivity(SearchFilterActivity.createIntent(requireContext()))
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

    fun applyStatusFilter(status: ExpiryStatus?) {
        selectedStatus = status
        if (_binding != null && isAdded) {
            updateTileSelectionUi()
            loadDashboardData()
        }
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
            onItemClick = { item ->
                startActivity(ItemDetailActivity.createEditIntent(requireContext(), item.id))
            },
            onItemLongClick = { item, anchorView ->
                showItemLongPressPopup(item, anchorView)
            }
        )
        binding.rvItems.layoutManager = LinearLayoutManager(requireContext())
        binding.rvItems.adapter = adapter
        attachSwipeToConsume()
    }

    private fun attachSwipeToConsume() {
        val density = resources.displayMetrics.density
        val cornerRadius = 16f * density
        val cardMarginV = 5f * density
        val iconPadding = (18f * density).toInt()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(requireContext(), R.color.eg_status_safe)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(requireContext(), R.color.eg_on_status_safe)
            textSize = 13f * resources.displayMetrics.scaledDensity
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val consumedLabel = getString(R.string.swipe_action_consumed)
        val checkIcon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_status_safe)?.mutate()?.also {
            DrawableCompat.setTint(it, ContextCompat.getColor(requireContext(), R.color.eg_on_status_safe))
        }

        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                val item = adapter.currentList.getOrNull(pos)
                if (item != null) {
                    consumeItemWithUndo(item)
                } else {
                    loadDashboardData()
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX < 0f) {
                    val itemView = viewHolder.itemView
                    val top = itemView.top.toFloat() + cardMarginV
                    val bottom = itemView.bottom.toFloat() - cardMarginV
                    val right = itemView.right.toFloat()
                    val left = (right + dX).coerceAtLeast(itemView.left.toFloat())

                    val rect = RectF(left, top, right, bottom)
                    c.save()
                    c.clipRect(rect)
                    c.drawRoundRect(
                        RectF(itemView.left.toFloat(), top, right, bottom),
                        cornerRadius,
                        cornerRadius,
                        bgPaint
                    )

                    val iconSize = (20f * density).toInt()
                    val centerY = ((top + bottom) / 2f).toInt()
                    val iconRight = itemView.right - iconPadding
                    val iconLeft = iconRight - iconSize
                    checkIcon?.setBounds(
                        iconLeft,
                        centerY - iconSize / 2,
                        iconRight,
                        centerY + iconSize / 2
                    )
                    checkIcon?.draw(c)

                    val textX = (iconLeft - (8f * density)).toFloat()
                    val textY = ((top + bottom) / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
                    c.drawText(consumedLabel, textX, textY, textPaint)
                    c.restore()
                }

                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }

        ItemTouchHelper(callback).attachToRecyclerView(binding.rvItems)
    }

    private fun consumeItemWithUndo(item: Item) {
        val today = LocalDate.now()
        val nowMillis = System.currentTimeMillis()
        val windowDays = prefs.soonWindowDays

        AppExecutors.diskIO.execute {
            val ok = runCatching {
                db.markItemConsumed(
                    itemId = item.id,
                    nowMillis = nowMillis,
                    today = today,
                    soonWindowDays = windowDays
                )
            }.isSuccess
            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain
                loadDashboardData()
                if (!ok) {
                    (activity as? MainActivity)?.showShellMessage(R.string.error_database_action_failed)
                    return@runOnMain
                }
                (activity as? MainActivity)?.showActionSnackbar(
                    message = getString(R.string.consumed_snackbar_format, item.name),
                    actionLabel = getString(R.string.action_undo),
                    onAction = {
                        AppExecutors.diskIO.execute {
                            runCatching { db.undoConsumeItem(item.id) }
                            AppExecutors.runOnMain {
                                if (_binding != null && isAdded) {
                                    loadDashboardData()
                                }
                            }
                        }
                    }
                )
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
                .show(childFragmentManager, DeleteConfirmDialog.TAG)
        }

        activePopup = popup
        val xOffset = anchorView.width / 4
        val yOffset = -anchorView.height / 2
        popup.showAsDropDown(anchorView, xOffset, yOffset)
    }

    private fun deleteItemById(itemId: Long, itemName: String) {
        AppExecutors.diskIO.execute {
            val ok = runCatching { db.deleteItem(itemId) > 0 }.getOrDefault(false)
            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain
                loadDashboardData()
                val msg = if (ok) {
                    getString(R.string.deleted_snackbar_format, itemName)
                } else {
                    getString(R.string.error_database_action_failed)
                }
                (activity as? MainActivity)?.showActionSnackbar(message = msg)
            }
        }
    }

    private fun setupFabAndEmptyActions() {
        binding.fabAdd.setOnClickListener {
            addItemLauncher.launch(ItemDetailActivity.createAddIntent(requireContext()))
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
                    binding.tvSwipeHint.visibility = View.GONE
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
                    binding.tvSwipeHint.visibility = View.VISIBLE
                    binding.rvItems.visibility = View.VISIBLE
                    binding.emptyStateContainer.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        private const val ARG_INITIAL_STATUS = "arg_initial_status"
        private const val STATE_CATEGORY = "state_category"
        private const val STATE_STATUS = "state_status"

        fun newInstance(initialStatus: ExpiryStatus? = null): DashboardFragment {
            return DashboardFragment().apply {
                if (initialStatus != null) {
                    arguments = Bundle().apply {
                        putString(ARG_INITIAL_STATUS, initialStatus.name)
                    }
                }
            }
        }
    }
}
