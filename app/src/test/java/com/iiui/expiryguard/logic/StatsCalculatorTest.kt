package com.iiui.expiryguard.logic

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatsCalculatorTest {

    @Test
    fun buildsFourMonthsAndFillsMissingWithZero() {
        val today = LocalDate.of(2026, 11, 20)
        val raw = mapOf(
            YearMonth.of(2026, 8) to 2,
            YearMonth.of(2026, 10) to 3
        )

        val series = StatsCalculator.buildLastFourMonths(raw, today)

        assertEquals(4, series.size)
        assertEquals(YearMonth.of(2026, 8), series[0].yearMonth)
        assertEquals(2, series[0].count)
        assertEquals(YearMonth.of(2026, 9), series[1].yearMonth)
        assertEquals(0, series[1].count)
        assertEquals(YearMonth.of(2026, 10), series[2].yearMonth)
        assertEquals(3, series[2].count)
        assertEquals(YearMonth.of(2026, 11), series[3].yearMonth)
        assertEquals(0, series[3].count)
    }
}
