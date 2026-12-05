package com.iiui.expiryguard.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.iiui.expiryguard.R
import com.iiui.expiryguard.databinding.DialogDeleteConfirmBinding

/**
 * Reusable D4 Delete confirmation modal shared between Dashboard long-press and ItemDetailActivity.
 * Posts confirmed item id + name via FragmentResult.
 */
class DeleteConfirmDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val itemId = requireArguments().getLong(ARG_ITEM_ID, -1L)
        val itemName = requireArguments().getString(ARG_ITEM_NAME).orEmpty()

        val binding = DialogDeleteConfirmBinding.inflate(layoutInflater)
        binding.tvDeleteTitle.text = getString(R.string.delete_confirm_title_format, itemName)

        binding.btnCancel.setOnClickListener { dismiss() }
        binding.btnConfirmDelete.setOnClickListener {
            val result = Bundle().apply {
                putLong(RESULT_ITEM_ID, itemId)
                putString(RESULT_ITEM_NAME, itemName)
            }
            parentFragmentManager.setFragmentResult(REQUEST_DELETE_CONFIRMED, result)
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
        const val TAG = "DeleteConfirmDialog"
        const val REQUEST_DELETE_CONFIRMED = "request_delete_confirmed"
        const val RESULT_ITEM_ID = "result_item_id"
        const val RESULT_ITEM_NAME = "result_item_name"

        private const val ARG_ITEM_ID = "arg_item_id"
        private const val ARG_ITEM_NAME = "arg_item_name"

        fun newInstance(itemId: Long, itemName: String): DeleteConfirmDialog {
            return DeleteConfirmDialog().apply {
                arguments = Bundle().apply {
                    putLong(ARG_ITEM_ID, itemId)
                    putString(ARG_ITEM_NAME, itemName)
                }
            }
        }
    }
}
