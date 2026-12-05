package com.iiui.expiryguard.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivitySplashBinding

/**
 * Launch screen: applies the saved DayNight theme and routes either to Onboarding (first launch)
 * or directly to MainActivity (subsequent launches).
 */
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())
    private val navigateRunnable = Runnable { routeNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply saved Light/Dark theme before inflating UI
        Prefs(this).applyTheme()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.splashRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        handler.postDelayed(navigateRunnable, SPLASH_DELAY_MS)
    }

    private fun routeNext() {
        val prefs = Prefs(this)
        val nextIntent = if (prefs.onboardingDone) {
            Intent(this, MainActivity::class.java)
        } else {
            Intent(this, OnboardingActivity::class.java)
        }
        startActivity(nextIntent)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }

    companion object {
        private const val SPLASH_DELAY_MS = 1200L
    }
}
