package com.iiui.expiryguard.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.Prefs
import com.iiui.expiryguard.databinding.BottomSheetSortBinding
import com.iiui.expiryguard.model.SortOption

/**
 * Modal bottom sheet presenting the 5 SortOption choices.
 * Saves selection immediately to Prefs and notifies DashboardFragment via FragmentResult.
 */
class SortBottomSheetDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetSortBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSortBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val prefs = Prefs(requireContext())
        val current = prefs.sortOrder

        binding.ivSortSoonest.setImageResource(iconFor(current == SortOption.EXPIRY_SOONEST))
        binding.ivSortLatest.setImageResource(iconFor(current == SortOption.EXPIRY_LATEST))
        binding.ivSortName.setImageResource(iconFor(current == SortOption.NAME_ASC))
        binding.ivSortRecent.setImageResource(iconFor(current == SortOption.RECENTLY_ADDED))
        binding.ivSortCategory.setImageResource(iconFor(current == SortOption.CATEGORY))

        binding.rowSortSoonest.setOnClickListener { selectAndDismiss(prefs, SortOption.EXPIRY_SOONEST) }
        binding.rowSortLatest.setOnClickListener { selectAndDismiss(prefs, SortOption.EXPIRY_LATEST) }
        binding.rowSortName.setOnClickListener { selectAndDismiss(prefs, SortOption.NAME_ASC) }
        binding.rowSortRecent.setOnClickListener { selectAndDismiss(prefs, SortOption.RECENTLY_ADDED) }
        binding.rowSortCategory.setOnClickListener { selectAndDismiss(prefs, SortOption.CATEGORY) }
    }

    private fun iconFor(selected: Boolean): Int {
        return if (selected) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
    }

    private fun selectAndDismiss(prefs: Prefs, option: SortOption) {
        prefs.sortOrder = option
        parentFragmentManager.setFragmentResult(REQUEST_SORT_CHANGED, Bundle.EMPTY)
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "SortBottomSheet"
        const val REQUEST_SORT_CHANGED = "request_sort_changed"
    }
}
