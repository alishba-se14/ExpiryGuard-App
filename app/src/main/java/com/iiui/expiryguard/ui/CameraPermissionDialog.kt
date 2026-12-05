package com.iiui.expiryguard.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.iiui.expiryguard.databinding.DialogCameraPermissionBinding

/**
 * D5 Camera permission rationale modal shown before launching the OS camera prompt.
 * Lets the user either allow camera scanning or jump directly to manual entry.
 */
class CameraPermissionDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val binding = DialogCameraPermissionBinding.inflate(layoutInflater)

        binding.btnAllowCamera.setOnClickListener {
            sendChoice(ACTION_ALLOW_CAMERA)
            dismiss()
        }
        binding.btnEnterManually.setOnClickListener {
            sendChoice(ACTION_ENTER_MANUALLY)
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

    private fun sendChoice(action: String) {
        val bundle = Bundle().apply {
            putString(RESULT_ACTION, action)
        }
        parentFragmentManager.setFragmentResult(REQUEST_CAMERA_PERMISSION, bundle)
    }

    companion object {
        const val TAG = "CameraPermissionDialog"
        const val REQUEST_CAMERA_PERMISSION = "request_camera_permission_choice"
        const val RESULT_ACTION = "result_action"
        const val ACTION_ALLOW_CAMERA = "allow_camera"
        const val ACTION_ENTER_MANUALLY = "enter_manually"

        fun newInstance(): CameraPermissionDialog = CameraPermissionDialog()
    }
}
