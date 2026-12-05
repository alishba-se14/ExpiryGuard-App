package com.iiui.expiryguard.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.databinding.FragmentStatsBinding
import com.iiui.expiryguard.logic.StatsCalculator
import com.iiui.expiryguard.model.StatsSummary
import java.time.LocalDate

/**
 * P4 Waste & Usage Statistics screen.
 * Queries SQLite for live Saved / Consumed / Expired counts and 4-month consumption totals,
 * renders the custom Canvas bar chart, builds dynamic tip text, and opens HistoryActivity on tap.
 */
class StatsFragment : Fragment() {

    private var _binding: FragmentStatsBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: DatabaseHandler

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        db = DatabaseHandler.getInstance(requireContext())

        binding.cardSaved.setOnClickListener {
            openHistory(HistoryActivity.TAB_CONSUMED)
        }
        binding.cardConsumed.setOnClickListener {
            openHistory(HistoryActivity.TAB_CONSUMED)
        }
        binding.cardExpired.setOnClickListener {
            openHistory(HistoryActivity.TAB_EXPIRED)
        }
        binding.rowViewHistory.setOnClickListener {
            openHistory(HistoryActivity.TAB_CONSUMED)
        }
    }

    override fun onResume() {
        super.onResume()
        loadStats()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun openHistory(initialTab: Int) {
        startActivity(HistoryActivity.createIntent(requireContext(), initialTab))
    }

    private fun loadStats() {
        val ctx = context ?: return
        val today = LocalDate.now()

        AppExecutors.diskIO.execute {
            val summary = db.getStatsSummary(today)
            val monthlyCounts = db.getConsumedCountsByLastFourMonths(today)
            val fourMonthSeries = StatsCalculator.buildLastFourMonths(monthlyCounts, today)

            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain

                binding.tvSavedCount.text = summary.saved.toString()
                binding.tvConsumedCount.text = summary.consumed.toString()
                binding.tvExpiredCount.text = summary.expired.toString()

                binding.cardSaved.contentDescription = ctx.getString(
                    R.string.cd_stats_card_format,
                    ctx.getString(R.string.stats_label_saved),
                    summary.saved
                )
                binding.cardConsumed.contentDescription = ctx.getString(
                    R.string.cd_stats_card_format,
                    ctx.getString(R.string.stats_label_consumed),
                    summary.consumed
                )
                binding.cardExpired.contentDescription = ctx.getString(
                    R.string.cd_stats_card_format,
                    ctx.getString(R.string.stats_label_expired),
                    summary.expired
                )

                binding.chartMonthly.setData(fourMonthSeries)
                binding.tvTipMessage.text = buildTipMessage(summary)
            }
        }
    }

    private fun buildTipMessage(summary: StatsSummary): String {
        return when {
            summary.saved > 0 -> {
                resources.getQuantityString(R.plurals.stats_tip_saved, summary.saved, summary.saved)
            }
            summary.consumed > 0 -> {
                resources.getQuantityString(
                    R.plurals.stats_tip_consumed_only,
                    summary.consumed,
                    summary.consumed
                )
            }
            summary.expired > 0 -> {
                resources.getQuantityString(
                    R.plurals.stats_tip_expired_only,
                    summary.expired,
                    summary.expired
                )
            }
            else -> getString(R.string.stats_tip_empty)
        }
    }
}
