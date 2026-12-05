package com.iiui.expiryguard.logic

import com.iiui.expiryguard.model.MonthlyCount
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Builds the 4-month consumption series (filling missing months with 0) for the Stats bar chart.
 */
object StatsCalculator {

    private val MONTH_LABEL_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM", Locale.getDefault())

    fun buildLastFourMonths(
        countsByMonth: Map<YearMonth, Int>,
        today: LocalDate = LocalDate.now()
    ): List<MonthlyCount> {
        val currentMonth = YearMonth.from(today)
        return (3L downTo 0L).map { offset ->
            val ym = currentMonth.minusMonths(offset)
            MonthlyCount(
                yearMonth = ym,
                label = ym.format(MONTH_LABEL_FORMAT),
                count = countsByMonth[ym] ?: 0
            )
        }
    }
}
