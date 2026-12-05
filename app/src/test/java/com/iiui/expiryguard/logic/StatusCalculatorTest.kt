package com.iiui.expiryguard.logic

import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.ExpiryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StatusCalculatorTest {

    private val today = LocalDate.of(2026, 11, 20)

    @Test
    fun yesterdayIsExpired() {
        val yesterday = today.minusDays(1)
        assertEquals(ExpiryStatus.EXPIRED, StatusCalculator.calculateStatus(yesterday, today, 7))
        assertEquals(-1L, StatusCalculator.daysLeft(yesterday, today))
    }

    @Test
    fun todayCountsAsSoon() {
        assertEquals(ExpiryStatus.SOON, StatusCalculator.calculateStatus(today, today, 7))
        assertEquals(0L, StatusCalculator.daysLeft(today, today))
    }

    @Test
    fun windowEdgeCountsAsSoon() {
        val windowEdge = today.plusDays(7)
        assertEquals(ExpiryStatus.SOON, StatusCalculator.calculateStatus(windowEdge, today, 7))
        assertEquals(7L, StatusCalculator.daysLeft(windowEdge, today))
    }

    @Test
    fun oneDayPastWindowIsSafe() {
        val safeDate = today.plusDays(8)
        assertEquals(ExpiryStatus.SAFE, StatusCalculator.calculateStatus(safeDate, today, 7))
        assertEquals(8L, StatusCalculator.daysLeft(safeDate, today))
    }

    @Test
    fun expiredMedicineFlagOnlyTriggersForExpiredMedicine() {
        val yesterday = today.minusDays(1)
        assertTrue(StatusCalculator.isExpiredMedicine(Category.MEDICINE, yesterday, today, 7))
        assertFalse(StatusCalculator.isExpiredMedicine(Category.GROCERY, yesterday, today, 7))
        assertFalse(StatusCalculator.isExpiredMedicine(Category.MEDICINE, today, today, 7))
    }
}
