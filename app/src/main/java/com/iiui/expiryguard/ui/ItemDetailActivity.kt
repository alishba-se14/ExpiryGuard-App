package com.iiui.expiryguard.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.snackbar.Snackbar
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityItemDetailBinding
import com.iiui.expiryguard.logic.RelativeDateFormatter
import com.iiui.expiryguard.logic.StatusCalculator
import com.iiui.expiryguard.logic.Validators
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.model.Item
import com.iiui.expiryguard.model.ItemState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Dual-mode screen for Manual Add (itemId == -1L) and Item Detail / Edit (itemId > 0L).
 * Performs TextInputLayout field validation, shows non-blocking warning on past expiry dates,
 * and allows saving, marking consumed, or deleting with confirmation.
 */
class ItemDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityItemDetailBinding
    private lateinit var db: DatabaseHandler
    private lateinit var prefs: Prefs

    private var itemId: Long = NO_ITEM_ID
    private var loadedItem: Item? = null
    private var selectedCategory: Category = Category.GROCERY
    private var selectedExpiryDate: LocalDate? = null

    private val displayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityItemDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = DatabaseHandler.getInstance(this)
        itemId = intent.getLongExtra(EXTRA_ITEM_ID, NO_ITEM_ID)

        ViewCompat.setOnApplyWindowInsetsListener(binding.detailRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setupToolbar()
        setupCategoryDropdown()
        setupQuantityStepper()
        setupExpiryPicker()
        setupValidationClearListeners()
        setupActionButtons()
        setupDeleteConfirmationListener()

        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getString(STATE_CATEGORY)
                ?.let { runCatching { Category.valueOf(it) }.getOrNull() }
                ?: Category.GROCERY
            selectedExpiryDate = savedInstanceState.getString(STATE_EXPIRY)
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            binding.actvCategory.setText(getString(selectedCategory.labelRes), false)
            refreshExpiryDisplayAndBanner()
        }

        if (isEditMode()) {
            bindEditChrome()
            loadExistingItem(restoreForm = savedInstanceState == null)
        } else {
            bindAddChrome(initializeDefaults = savedInstanceState == null)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_CATEGORY, selectedCategory.name)
        outState.putString(STATE_EXPIRY, selectedExpiryDate?.toString())
    }

    private fun isEditMode(): Boolean = itemId > 0L

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnDeleteToolbar.setOnClickListener { promptDelete() }
    }

    private fun setupCategoryDropdown() {
        val categories = Category.entries
        val labels = categories.map { getString(it.labelRes) }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        binding.actvCategory.setAdapter(adapter)
        binding.actvCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = categories[position]
            updateStatusBanner()
        }
    }

    private fun setupQuantityStepper() {
        binding.tilQuantity.setStartIconOnClickListener {
            val current = binding.etQuantity.text?.toString()?.trim()?.toIntOrNull() ?: 1
            val next = (current - 1).coerceIn(1, 9999)
            binding.etQuantity.setText(next.toString())
            binding.tilQuantity.error = null
        }

        binding.tilQuantity.setEndIconOnClickListener {
            val current = binding.etQuantity.text?.toString()?.trim()?.toIntOrNull() ?: 0
            val next = (current + 1).coerceIn(1, 9999)
            binding.etQuantity.setText(next.toString())
            binding.tilQuantity.error = null
        }
    }

    private fun setupExpiryPicker() {
        binding.etExpiry.setOnClickListener { openDatePicker() }
        binding.tilExpiry.setStartIconOnClickListener { openDatePicker() }
    }

    private fun openDatePicker() {
        val initialDate = selectedExpiryDate ?: LocalDate.now()
        val initialUtcMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.hint_expiry_date)
            .setSelection(initialUtcMillis)
            .build()

        picker.addOnPositiveButtonClickListener { utcMillis ->
            selectedExpiryDate = Instant.ofEpochMilli(utcMillis)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            refreshExpiryDisplayAndBanner()
        }

        picker.show(supportFragmentManager, TAG_DATE_PICKER)
    }

    private fun refreshExpiryDisplayAndBanner() {
        val date = selectedExpiryDate
        if (date != null) {
            binding.etExpiry.setText(date.format(displayFormatter))
            binding.tilExpiry.error = null
            val expiryCheck = Validators.validateExpiryDate(date)
            binding.tilExpiry.helperText = if (expiryCheck.isPastWarning) {
                getString(R.string.warning_past_date)
            } else {
                null
            }
        } else {
            binding.etExpiry.setText("")
            binding.tilExpiry.helperText = null
        }
        updateStatusBanner()
    }

    private fun setupValidationClearListeners() {
        binding.etName.doAfterTextChanged { binding.tilName.error = null }
        binding.etQuantity.doAfterTextChanged { binding.tilQuantity.error = null }
    }

    private fun setupActionButtons() {
        binding.btnSave.setOnClickListener { saveItem() }
        binding.btnMarkConsumed.setOnClickListener { markAsConsumed() }
        binding.btnDelete.setOnClickListener { promptDelete() }
    }

    private fun setupDeleteConfirmationListener() {
        supportFragmentManager.setFragmentResultListener(
            DeleteConfirmDialog.REQUEST_DELETE_CONFIRMED,
            this
        ) { _, _ ->
            deleteCurrentItem()
        }
    }

    private fun bindAddChrome(initializeDefaults: Boolean) {
        binding.tvToolbarTitle.setText(R.string.title_add_item)
        binding.btnDeleteToolbar.visibility = View.GONE
        binding.btnSave.setText(R.string.btn_save_item)
        binding.btnMarkConsumed.visibility = View.GONE
        binding.btnDelete.visibility = View.GONE

        if (initializeDefaults) {
            selectedCategory = Category.GROCERY
            binding.actvCategory.setText(getString(selectedCategory.labelRes), false)
            binding.etQuantity.setText("1")
        }
        updateStatusBanner()
    }

    private fun bindEditChrome() {
        binding.tvToolbarTitle.setText(R.string.title_item_details)
        binding.btnDeleteToolbar.visibility = View.VISIBLE
        binding.btnSave.setText(R.string.btn_save_changes)
        binding.btnMarkConsumed.visibility = View.VISIBLE
        binding.btnDelete.visibility = View.VISIBLE
    }

    private fun loadExistingItem(restoreForm: Boolean) {
        AppExecutors.diskIO.execute {
            val item = runCatching { db.getItemById(itemId) }.getOrNull()
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                if (item == null) {
                    Toast.makeText(this, R.string.error_item_not_found, Toast.LENGTH_SHORT).show()
                    finish()
                    return@runOnMain
                }
                loadedItem = item
                if (restoreForm) {
                    binding.etName.setText(item.name)
                    selectedCategory = item.category
                    binding.actvCategory.setText(getString(item.category.labelRes), false)
                    binding.etQuantity.setText(item.quantity.toString())
                    selectedExpiryDate = item.expiryDate
                    binding.etNotes.setText(item.notes.orEmpty())
                    refreshExpiryDisplayAndBanner()
                } else {
                    updateStatusBanner()
                }
                if (item.state == ItemState.CONSUMED) {
                    binding.btnMarkConsumed.visibility = View.GONE
                }
            }
        }
    }

    private fun updateStatusBanner() {
        val item = loadedItem
        if (item?.state == ItemState.CONSUMED) {
            binding.cardStatusBanner.visibility = View.VISIBLE
            binding.cardStatusBanner.setCardBackgroundColor(
                ContextCompat.getColor(this, R.color.eg_primary)
            )
            val onPrimary = ContextCompat.getColor(this, R.color.eg_on_primary)
            val onPrimaryList = ContextCompat.getColorStateList(this, R.color.eg_on_primary)
            binding.ivBannerIcon.setImageResource(R.drawable.ic_status_safe)
            ImageViewCompat.setImageTintList(binding.ivBannerIcon, onPrimaryList)
            binding.tvBannerTitle.setText(R.string.banner_consumed)
            binding.tvBannerTitle.setTextColor(onPrimary)
            binding.tvBannerSubtitle.visibility = View.GONE
            return
        }

        val expiryDate = selectedExpiryDate
        if (expiryDate == null) {
            binding.cardStatusBanner.visibility = View.GONE
            return
        }

        val today = LocalDate.now()
        val windowDays = prefs.soonWindowDays
        val status = StatusCalculator.calculateStatus(expiryDate, today, windowDays)
        val daysLeft = StatusCalculator.daysLeft(expiryDate, today)
        val relativeText = RelativeDateFormatter.format(this, expiryDate, today)

        val bgRes: Int
        val fgRes: Int
        val iconRes: Int
        val titleText: String

        when (status) {
            ExpiryStatus.EXPIRED -> {
                bgRes = R.color.eg_status_expired
                fgRes = R.color.eg_on_status_expired
                iconRes = R.drawable.ic_status_expired
                titleText = getString(R.string.banner_expired_format, relativeText)
            }
            ExpiryStatus.SOON -> {
                bgRes = R.color.eg_status_soon
                fgRes = R.color.eg_on_status_soon
                iconRes = R.drawable.ic_status_soon
                titleText = if (daysLeft == 0L) {
                    getString(R.string.banner_expires_today)
                } else {
                    getString(R.string.banner_expiring_format, relativeText)
                }
            }
            ExpiryStatus.SAFE -> {
                bgRes = R.color.eg_status_safe
                fgRes = R.color.eg_on_status_safe
                iconRes = R.drawable.ic_status_safe
                titleText = getString(R.string.banner_safe_format, relativeText)
            }
        }

        val fgColor = ContextCompat.getColor(this, fgRes)
        val fgColorList = ContextCompat.getColorStateList(this, fgRes)

        binding.cardStatusBanner.visibility = View.VISIBLE
        binding.cardStatusBanner.setCardBackgroundColor(ContextCompat.getColor(this, bgRes))
        binding.ivBannerIcon.setImageResource(iconRes)
        ImageViewCompat.setImageTintList(binding.ivBannerIcon, fgColorList)
        binding.tvBannerTitle.text = titleText
        binding.tvBannerTitle.setTextColor(fgColor)

        val showMedicineWarning = StatusCalculator.isExpiredMedicine(
            category = selectedCategory,
            expiryDate = expiryDate,
            today = today,
            soonWindowDays = windowDays
        )
        binding.tvBannerSubtitle.visibility = if (showMedicineWarning) View.VISIBLE else View.GONE
        binding.tvBannerSubtitle.setTextColor(fgColor)
    }

    private fun saveItem() {
        val nameRaw = binding.etName.text?.toString().orEmpty()
        val qtyRaw = binding.etQuantity.text?.toString().orEmpty()
        val notesRaw = binding.etNotes.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        val nameResult = Validators.validateItemName(nameRaw)
        val qtyResult = Validators.validateQuantity(qtyRaw)
        val expiryResult = Validators.validateExpiryDate(selectedExpiryDate)

        var hasError = false
        if (!nameResult.isValid) {
            binding.tilName.error = getString(R.string.error_item_name_required)
            hasError = true
        }
        if (!qtyResult.isValid) {
            binding.tilQuantity.error = getString(R.string.error_quantity_invalid)
            hasError = true
        }
        if (!expiryResult.isValid) {
            binding.tilExpiry.error = getString(R.string.error_expiry_required)
            hasError = true
        }
        if (hasError) return

        val expiryDate = selectedExpiryDate ?: return
        binding.btnSave.isEnabled = false

        AppExecutors.diskIO.execute {
            val success = runCatching {
                if (isEditMode()) {
                    val existing = loadedItem ?: db.getItemById(itemId)
                    if (existing != null) {
                        db.updateItem(
                            existing.copy(
                                name = nameRaw.trim(),
                                category = selectedCategory,
                                quantity = qtyResult.value,
                                expiryDate = expiryDate,
                                notes = notesRaw
                            )
                        ) > 0
                    } else {
                        false
                    }
                } else {
                    val newItem = Item(
                        name = nameRaw.trim(),
                        category = selectedCategory,
                        quantity = qtyResult.value,
                        expiryDate = expiryDate,
                        notes = notesRaw,
                        state = ItemState.ACTIVE,
                        createdAt = System.currentTimeMillis()
                    )
                    db.insertItem(newItem) > 0L
                }
            }.getOrDefault(false)

            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                binding.btnSave.isEnabled = true
                if (success) {
                    setResult(RESULT_OK)
                    finish()
                } else {
                    Snackbar.make(
                        binding.detailRoot,
                        R.string.error_save_item_failed,
                        Snackbar.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun markAsConsumed() {
        if (!isEditMode()) return
        binding.btnMarkConsumed.isEnabled = false

        val today = LocalDate.now()
        val nowMillis = System.currentTimeMillis()
        val windowDays = prefs.soonWindowDays

        AppExecutors.diskIO.execute {
            val ok = runCatching {
                db.markItemConsumed(
                    itemId = itemId,
                    nowMillis = nowMillis,
                    today = today,
                    soonWindowDays = windowDays
                )
            }.isSuccess
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                if (ok) {
                    setResult(RESULT_OK)
                    finish()
                } else {
                    binding.btnMarkConsumed.isEnabled = true
                    Snackbar.make(
                        binding.detailRoot,
                        R.string.error_database_action_failed,
                        Snackbar.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun promptDelete() {
        if (!isEditMode()) return
        val displayName = binding.etName.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: loadedItem?.name
            ?: getString(R.string.title_item_details)

        DeleteConfirmDialog.newInstance(itemId, displayName)
            .show(supportFragmentManager, DeleteConfirmDialog.TAG)
    }

    private fun deleteCurrentItem() {
        AppExecutors.diskIO.execute {
            val ok = runCatching { db.deleteItem(itemId) > 0 }.getOrDefault(false)
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                if (ok) {
                    setResult(RESULT_OK)
                    finish()
                } else {
                    Snackbar.make(
                        binding.detailRoot,
                        R.string.error_database_action_failed,
                        Snackbar.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    companion object {
        private const val EXTRA_ITEM_ID = "extra_item_id"
        private const val NO_ITEM_ID = -1L
        private const val STATE_CATEGORY = "state_category"
        private const val STATE_EXPIRY = "state_expiry"
        private const val TAG_DATE_PICKER = "expiry_date_picker"

        fun createAddIntent(context: Context): Intent {
            return Intent(context, ItemDetailActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, NO_ITEM_ID)
        }

        fun createEditIntent(context: Context, itemId: Long): Intent {
            return Intent(context, ItemDetailActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, itemId)
        }
    }
}
