package com.iiui.expiryguard.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.databinding.DialogDevToolsBinding

/**
 * Hidden QA testing dialog opened by long-pressing the version text in AboutDialog.
 * Lets the tester load the Section 5 relative-date sample dataset or clear all items/products.
 */
class DevToolsDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val binding = DialogDevToolsBinding.inflate(layoutInflater)
        val db = DatabaseHandler.getInstance(requireContext())

        binding.btnLoadSampleData.setOnClickListener {
            setButtonsEnabled(binding, false)
            AppExecutors.diskIO.execute {
                val ok = runCatching { db.seedSampleData() }.isSuccess
                AppExecutors.runOnMain {
                    if (!isAdded) return@runOnMain
                    setButtonsEnabled(binding, true)
                    parentFragmentManager.setFragmentResult(
                        REQUEST_DATA_CHANGED,
                        bundleOf(
                            RESULT_MESSAGE_RES to if (ok) {
                                R.string.dev_sample_loaded_snackbar
                            } else {
                                R.string.dev_action_failed_snackbar
                            }
                        )
                    )
                    dismiss()
                }
            }
        }

        binding.btnClearAllData.setOnClickListener {
            setButtonsEnabled(binding, false)
            AppExecutors.diskIO.execute {
                val ok = runCatching { db.clearItemsAndProducts() }.isSuccess
                AppExecutors.runOnMain {
                    if (!isAdded) return@runOnMain
                    setButtonsEnabled(binding, true)
                    parentFragmentManager.setFragmentResult(
                        REQUEST_DATA_CHANGED,
                        bundleOf(
                            RESULT_MESSAGE_RES to if (ok) {
                                R.string.dev_data_cleared_snackbar
                            } else {
                                R.string.dev_action_failed_snackbar
                            }
                        )
                    )
                    dismiss()
                }
            }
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

    private fun setButtonsEnabled(binding: DialogDevToolsBinding, enabled: Boolean) {
        binding.btnLoadSampleData.isEnabled = enabled
        binding.btnClearAllData.isEnabled = enabled
        binding.btnClose.isEnabled = enabled
    }

    companion object {
        const val TAG = "DevToolsDialog"
        const val REQUEST_DATA_CHANGED = "request_dev_data_changed"
        const val RESULT_MESSAGE_RES = "result_message_res"
    }
}
