package com.iiui.expiryguard.model

import java.time.YearMonth

/**
 * Live summary counts displayed on the Inventory Dashboard tiles.
 */
data class DashboardCounts(
    val expired: Int = 0,
    val soon: Int = 0,
    val safe: Int = 0
)

/**
 * Aggregated waste and usage statistics for the Stats screen.
 */
data class StatsSummary(
    val saved: Int = 0,
    val consumed: Int = 0,
    val expired: Int = 0
)

/**
 * Single month bar entry for the 4-month consumption chart.
 */
data class MonthlyCount(
    val yearMonth: YearMonth,
    val label: String,
    val count: Int
)
