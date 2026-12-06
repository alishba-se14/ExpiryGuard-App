package com.iiui.expiryguard.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewpager2.widget.ViewPager2
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityOnboardingBinding

/**
 * 2-slide Onboarding screen shown only on first launch.
 * Sets Prefs.onboardingDone = true and advances to optional AuthActivity.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding

    private val slides = listOf(
        OnboardingSlide(
            iconRes = R.drawable.ic_scan_focus,
            titleRes = R.string.onboarding_slide1_title,
            bodyRes = R.string.onboarding_slide1_body
        ),
        OnboardingSlide(
            iconRes = R.drawable.ic_notifications_bell,
            titleRes = R.string.onboarding_slide2_title,
            bodyRes = R.string.onboarding_slide2_body
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs(this).applyTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val baseHorizontal = resources.getDimensionPixelSize(R.dimen.eg_screen_padding_h)
        val baseVertical = resources.getDimensionPixelSize(R.dimen.eg_screen_padding_v)
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                bars.left + baseHorizontal,
                bars.top + baseVertical,
                bars.right + baseHorizontal,
                bars.bottom + baseVertical
            )
            insets
        }

        binding.viewPager.adapter = OnboardingAdapter(slides)
        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateIndicators(position)
            }
        })

        binding.btnSkip.setOnClickListener { finishOnboarding() }
        binding.btnPrimary.setOnClickListener {
            val current = binding.viewPager.currentItem
            if (current < slides.lastIndex) {
                binding.viewPager.currentItem = current + 1
            } else {
                finishOnboarding()
            }
        }

        updateIndicators(0)
    }

    private fun updateIndicators(position: Int) {
        val density = resources.displayMetrics.density
        val activeWidth = (22 * density).toInt()
        val inactiveWidth = (8 * density).toInt()

        val dotOneParams = binding.dotOne.layoutParams
        val dotTwoParams = binding.dotTwo.layoutParams

        if (position == 0) {
            dotOneParams.width = activeWidth
            dotTwoParams.width = inactiveWidth
            binding.dotOne.setBackgroundResource(R.drawable.bg_onboarding_dot_active)
            binding.dotTwo.setBackgroundResource(R.drawable.bg_onboarding_dot_inactive)
            binding.btnSkip.visibility = View.VISIBLE
            binding.btnPrimary.setText(R.string.action_next)
        } else {
            dotOneParams.width = inactiveWidth
            dotTwoParams.width = activeWidth
            binding.dotOne.setBackgroundResource(R.drawable.bg_onboarding_dot_inactive)
            binding.dotTwo.setBackgroundResource(R.drawable.bg_onboarding_dot_active)
            binding.btnSkip.visibility = View.INVISIBLE
            binding.btnPrimary.setText(R.string.action_get_started)
        }
        binding.dotOne.layoutParams = dotOneParams
        binding.dotTwo.layoutParams = dotTwoParams
        binding.dotsContainer.contentDescription = getString(
            R.string.cd_onboarding_page_format,
            position + 1,
            slides.size
        )
    }

    private fun finishOnboarding() {
        Prefs(this).onboardingDone = true
        startActivity(
            Intent(this, AuthActivity::class.java).apply {
                putExtra(AuthActivity.EXTRA_FROM_ONBOARDING, true)
            }
        )
        finish()
    }
}
