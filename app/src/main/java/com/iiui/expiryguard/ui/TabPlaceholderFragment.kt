package com.iiui.expiryguard.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import com.iiui.expiryguard.R
import com.iiui.expiryguard.databinding.FragmentTabPlaceholderBinding

/**
 * Lightweight Phase 3 placeholder for Scan (Phase 5) and Stats (Phase 6) tabs
 * so the 3-tab shell works cleanly until those features are built.
 */
class TabPlaceholderFragment : Fragment() {

    private var _binding: FragmentTabPlaceholderBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTabPlaceholderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val titleRes = arguments?.getInt(ARG_TITLE_RES) ?: R.string.scan_tab_title
        val bodyRes = arguments?.getInt(ARG_BODY_RES) ?: R.string.scan_tab_placeholder
        val iconRes = arguments?.getInt(ARG_ICON_RES) ?: R.drawable.ic_scan_focus

        binding.tvPlaceholderTitle.setText(titleRes)
        binding.tvPlaceholderBody.setText(bodyRes)
        binding.ivPlaceholderIcon.setImageResource(iconRes)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TITLE_RES = "arg_title_res"
        private const val ARG_BODY_RES = "arg_body_res"
        private const val ARG_ICON_RES = "arg_icon_res"

        fun newInstance(
            @StringRes titleRes: Int,
            @StringRes bodyRes: Int,
            @DrawableRes iconRes: Int
        ): TabPlaceholderFragment {
            return TabPlaceholderFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARG_TITLE_RES, titleRes)
                    putInt(ARG_BODY_RES, bodyRes)
                    putInt(ARG_ICON_RES, iconRes)
                }
            }
        }
    }
}
