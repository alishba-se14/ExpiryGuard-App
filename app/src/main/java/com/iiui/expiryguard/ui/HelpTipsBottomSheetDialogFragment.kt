package com.iiui.expiryguard.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.iiui.expiryguard.databinding.BottomSheetHelpTipsBinding

/**
 * D3 Help & Tips modal bottom sheet presenting the 4 scanning tips.
 */
class HelpTipsBottomSheetDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetHelpTipsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetHelpTipsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnGotIt.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "HelpTipsBottomSheet"
    }
}
