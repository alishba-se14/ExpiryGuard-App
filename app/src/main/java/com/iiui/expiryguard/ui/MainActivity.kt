package com.iiui.expiryguard.ui

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.ActivityMainBinding

/**
 * Phase 2 placeholder MainActivity displaying current local session status (Guest or email).
 * Full DrawerLayout + 3-tab Dashboard/Scan/Stats shell will be built in Phase 3.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                view.paddingLeft,
                systemBars.top,
                view.paddingRight,
                systemBars.bottom
            )
            insets
        }

        loadSessionLabel()
    }

    private fun loadSessionLabel() {
        val prefs = Prefs(this)
        val userId = prefs.loggedInUserId
        if (userId == Prefs.NO_USER) {
            binding.tvSessionStatus.text = getString(R.string.signed_in_as_format, getString(R.string.guest_name))
            return
        }

        val db = DatabaseHandler.getInstance(this)
        AppExecutors.diskIO.execute {
            val user = db.findUserById(userId)
            AppExecutors.runOnMain {
                if (isFinishing || isDestroyed) return@runOnMain
                val label = user?.email ?: getString(R.string.guest_name)
                binding.tvSessionStatus.text = getString(R.string.signed_in_as_format, label)
            }
        }
    }
}
