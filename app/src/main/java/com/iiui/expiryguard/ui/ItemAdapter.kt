package com.iiui.expiryguard.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.iiui.expiryguard.R
import com.iiui.expiryguard.databinding.ItemExpiryCardBinding
import com.iiui.expiryguard.logic.RelativeDateFormatter
import com.iiui.expiryguard.logic.StatusCalculator
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.model.Item
import java.time.LocalDate

/**
 * RecyclerView adapter for active inventory cards on the Dashboard.
 * Computes status dynamically from LocalDate.now() and the user's Soon window.
 */
class ItemAdapter(
    private val onItemClick: (Item) -> Unit,
    private val onItemLongClick: (Item, View) -> Unit
) : ListAdapter<Item, ItemAdapter.ItemViewHolder>(DiffCallback) {

    private var soonWindowDays: Int = 7
    private var today: LocalDate = LocalDate.now()

    fun updateWindow(soonWindowDays: Int, today: LocalDate = LocalDate.now()) {
        val changed = this.soonWindowDays != soonWindowDays || this.today != today
        this.soonWindowDays = soonWindowDays
        this.today = today
        if (changed) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
        val binding = ItemExpiryCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ItemViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ItemViewHolder(
        private val binding: ItemExpiryCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: Item) {
            val context = binding.root.context
            val status = StatusCalculator.calculateStatus(item.expiryDate, today, soonWindowDays)
            val categoryLabel = context.getString(item.category.labelRes)
            val relativeDate = RelativeDateFormatter.format(context, item.expiryDate, today)

            binding.tvItemName.text = item.name
            binding.tvItemSubtitle.text = context.getString(
                R.string.item_subtitle_format,
                categoryLabel,
                item.quantity
            )
            binding.tvRelativeDate.text = relativeDate

            val showMedWarning = StatusCalculator.isExpiredMedicine(
                category = item.category,
                expiryDate = item.expiryDate,
                today = today,
                soonWindowDays = soonWindowDays
            )
            binding.tvMedicineWarning.visibility = if (showMedWarning) View.VISIBLE else View.GONE

            val statusColorRes: Int
            val onStatusColorRes: Int
            val statusIconRes: Int
            val statusLabelRes: Int

            when (status) {
                ExpiryStatus.SAFE -> {
                    statusColorRes = R.color.eg_status_safe
                    onStatusColorRes = R.color.eg_on_status_safe
                    statusIconRes = R.drawable.ic_status_safe
                    statusLabelRes = R.string.status_safe
                }
                ExpiryStatus.SOON -> {
                    statusColorRes = R.color.eg_status_soon
                    onStatusColorRes = R.color.eg_on_status_soon
                    statusIconRes = R.drawable.ic_status_soon
                    statusLabelRes = R.string.status_soon
                }
                ExpiryStatus.EXPIRED -> {
                    statusColorRes = R.color.eg_status_expired
                    onStatusColorRes = R.color.eg_on_status_expired
                    statusIconRes = R.drawable.ic_status_expired
                    statusLabelRes = R.string.status_expired
                }
            }

            val statusColorList = ContextCompat.getColorStateList(context, statusColorRes)
            val onStatusColor = ContextCompat.getColor(context, onStatusColorRes)
            val onStatusColorList = ContextCompat.getColorStateList(context, onStatusColorRes)

            binding.viewStatusBorder.setBackgroundColor(
                ContextCompat.getColor(context, statusColorRes)
            )
            ViewCompat.setBackgroundTintList(binding.pillStatus, statusColorList)
            binding.ivStatusIcon.setImageResource(statusIconRes)
            ImageViewCompat.setImageTintList(binding.ivStatusIcon, onStatusColorList)
            binding.tvStatusLabel.setText(statusLabelRes)
            binding.tvStatusLabel.setTextColor(onStatusColor)

            binding.cardItem.contentDescription = context.getString(
                R.string.item_card_summary_format,
                item.name,
                categoryLabel,
                context.getString(statusLabelRes),
                relativeDate
            )

            binding.cardItem.setOnClickListener { onItemClick(item) }
            binding.cardItem.setOnLongClickListener { view ->
                onItemLongClick(item, view)
                true
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Item>() {
        override fun areItemsTheSame(oldItem: Item, newItem: Item): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Item, newItem: Item): Boolean = oldItem == newItem
    }
}
