package com.iiui.expiryguard.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.DialogRateBinding

/**
 * D1 Rate ExpiryGuard modal dialog.
 * Saves star rating and optional feedback locally to SharedPreferences (Prefs).
 */
class RateDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val prefs = Prefs(requireContext())
        val binding = DialogRateBinding.inflate(layoutInflater)

        // Restore any previously saved local rating and feedback
        if (prefs.ratingValue > 0f) {
            binding.ratingBar.rating = prefs.ratingValue
        }
        if (prefs.ratingFeedback.isNotEmpty()) {
            binding.etFeedback.setText(prefs.ratingFeedback)
        }

        binding.btnLater.setOnClickListener { dismiss() }
        binding.btnSubmit.setOnClickListener {
            prefs.ratingValue = binding.ratingBar.rating
            prefs.ratingFeedback = binding.etFeedback.text?.toString().orEmpty().trim()
            parentFragmentManager.setFragmentResult(REQUEST_RATE_SUBMITTED, Bundle.EMPTY)
            dismiss()
        }

        return Dialog(requireContext()).apply {
            setContentView(binding.root)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.88f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    companion object {
        const val TAG = "RateDialog"
        const val REQUEST_RATE_SUBMITTED = "request_rate_submitted"
    }
}
