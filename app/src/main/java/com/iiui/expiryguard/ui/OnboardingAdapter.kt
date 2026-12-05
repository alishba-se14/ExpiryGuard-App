package com.iiui.expiryguard.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.RecyclerView
import com.iiui.expiryguard.databinding.ItemOnboardingSlideBinding

data class OnboardingSlide(
    @DrawableRes val iconRes: Int,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int
)

/**
 * Simple ViewPager2 adapter displaying the 2 ExpiryGuard onboarding slides.
 */
class OnboardingAdapter(
    private val slides: List<OnboardingSlide>
) : RecyclerView.Adapter<OnboardingAdapter.SlideViewHolder>() {

    inner class SlideViewHolder(
        private val binding: ItemOnboardingSlideBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(slide: OnboardingSlide) {
            val ctx = binding.root.context
            binding.ivSlideIcon.setImageResource(slide.iconRes)
            binding.tvSlideTitle.text = ctx.getString(slide.titleRes)
            binding.tvSlideBody.text = ctx.getString(slide.bodyRes)
            binding.ivSlideIcon.contentDescription = ctx.getString(slide.titleRes)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlideViewHolder {
        val binding = ItemOnboardingSlideBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SlideViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SlideViewHolder, position: Int) {
        holder.bind(slides[position])
    }

    override fun getItemCount(): Int = slides.size
}
