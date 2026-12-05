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
import com.iiui.expiryguard.databinding.ItemHistoryCardBinding
import com.iiui.expiryguard.logic.RelativeDateFormatter
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.Item
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * RecyclerView adapter for A3 History screen supporting both Consumed (Saved / On time)
 * and Expired active items.
 */
class HistoryAdapter(
    private val onItemClick: (Item) -> Unit
) : ListAdapter<Item, HistoryAdapter.HistoryViewHolder>(DiffCallback) {

    private var isExpiredMode: Boolean = false
    private var today: LocalDate = LocalDate.now()

    private val shortDateFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val fullDateFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    fun submitHistory(items: List<Item>, expiredMode: Boolean, today: LocalDate = LocalDate.now()) {
        val modeChanged = this.isExpiredMode != expiredMode || this.today != today
        this.isExpiredMode = expiredMode
        this.today = today
        submitList(items)
        if (modeChanged) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemHistoryCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class HistoryViewHolder(
        private val binding: ItemHistoryCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: Item) {
            val ctx = binding.root.context
            val categoryLabel = ctx.getString(item.category.labelRes)
            binding.tvItemName.text = item.name

            val stripeAndPillColorRes: Int
            val onPillColorRes: Int
            val iconRes: Int
            val chipLabelRes: Int
            val subtitleText: String
            val rightMetaText: String

            if (isExpiredMode) {
                stripeAndPillColorRes = R.color.eg_status_expired
                onPillColorRes = R.color.eg_on_status_expired
                iconRes = R.drawable.ic_status_expired
                chipLabelRes = R.string.status_expired

                subtitleText = ctx.getString(
                    R.string.item_subtitle_format,
                    categoryLabel,
                    item.quantity
                )
                rightMetaText = RelativeDateFormatter.format(ctx, item.expiryDate, today)
                binding.tvMedicineWarning.visibility =
                    if (item.category == Category.MEDICINE) View.VISIBLE else View.GONE
            } else {
                val consumedDate = item.consumedAt?.let { millis ->
                    Instant.ofEpochMilli(millis)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                } ?: today
                val dateFormatted = if (consumedDate.year == today.year) {
                    consumedDate.format(shortDateFormat)
                } else {
                    consumedDate.format(fullDateFormat)
                }

                if (item.consumedWhileSoon) {
                    stripeAndPillColorRes = R.color.eg_status_safe
                    onPillColorRes = R.color.eg_on_status_safe
                    chipLabelRes = R.string.history_chip_saved
                } else {
                    stripeAndPillColorRes = R.color.eg_primary
                    onPillColorRes = R.color.eg_on_primary
                    chipLabelRes = R.string.history_chip_on_time
                }
                iconRes = R.drawable.ic_status_safe

                subtitleText = ctx.getString(
                    R.string.history_consumed_subtitle_format,
                    categoryLabel,
                    dateFormatted
                )
                rightMetaText = ctx.getString(R.string.history_qty_format, item.quantity)
                binding.tvMedicineWarning.visibility = View.GONE
            }

            binding.tvItemSubtitle.text = subtitleText
            binding.tvSecondaryMeta.text = rightMetaText

            val pillColorList = ContextCompat.getColorStateList(ctx, stripeAndPillColorRes)
            val onPillColor = ContextCompat.getColor(ctx, onPillColorRes)
            val onPillColorList = ContextCompat.getColorStateList(ctx, onPillColorRes)

            binding.viewStatusBorder.setBackgroundColor(
                ContextCompat.getColor(ctx, stripeAndPillColorRes)
            )
            ViewCompat.setBackgroundTintList(binding.pillStatus, pillColorList)
            binding.ivStatusIcon.setImageResource(iconRes)
            ImageViewCompat.setImageTintList(binding.ivStatusIcon, onPillColorList)
            binding.tvStatusLabel.setText(chipLabelRes)
            binding.tvStatusLabel.setTextColor(onPillColor)

            binding.cardHistoryItem.contentDescription = ctx.getString(
                R.string.item_card_summary_format,
                item.name,
                subtitleText,
                ctx.getString(chipLabelRes),
                rightMetaText
            )

            binding.cardHistoryItem.setOnClickListener { onItemClick(item) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Item>() {
        override fun areItemsTheSame(oldItem: Item, newItem: Item): Boolean = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Item, newItem: Item): Boolean = oldItem == newItem
    }
}
