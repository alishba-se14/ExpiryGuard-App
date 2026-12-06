package com.iiui.expiryguard.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.iiui.expiryguard.BuildConfig
import com.iiui.expiryguard.R
import com.iiui.expiryguard.databinding.DialogAboutBinding

/**
 * D2 About modal dialog displaying app version from BuildConfig, authors, course, and AI disclosure.
 */
class AboutDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val binding = DialogAboutBinding.inflate(layoutInflater)
        binding.tvAboutVersion.text = getString(
            R.string.about_version_format,
            BuildConfig.VERSION_NAME
        )
        binding.tvAboutVersion.setOnLongClickListener {
            val manager = parentFragmentManager
            dismiss()
            DevToolsDialog().show(manager, DevToolsDialog.TAG)
            true
        }
        binding.btnClose.setOnClickListener { dismiss() }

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
        const val TAG = "AboutDialog"
    }
}
