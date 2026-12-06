package com.iiui.expiryguard.data

import androidx.test.core.app.ApplicationProvider
import com.iiui.expiryguard.logic.StatsCalculator
import com.iiui.expiryguard.model.Category
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Verifies the Section 5 Database Spec v1 test seed against real SQLite via Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DatabaseHandlerTest {

    private lateinit var db: DatabaseHandler

    @Before
    fun setUp() {
        db = DatabaseHandler.getInstance(ApplicationProvider.getApplicationContext())
        db.clearItemsAndProducts()
    }

    @After
    fun tearDown() {
        db.clearItemsAndProducts()
    }

    @Test
    fun seedSampleData_producesExactExpectedCountsBarsAndReminders() {
        val today = LocalDate.of(2026, 12, 6)
        db.seedSampleData(today)

        val dashboardCounts = db.getDashboardCounts(today = today, soonWindowDays = 7)
        assertEquals(4, dashboardCounts.safe)
        assertEquals(5, dashboardCounts.soon)
        assertEquals(3, dashboardCounts.expired)

        val activeItems = db.getActiveItems(today = today, soonWindowDays = 7)
        assertEquals(12, activeItems.size)
        assertTrue(activeItems.any { it.category == Category.GROCERY })
        assertTrue(activeItems.any { it.category == Category.MEDICINE })
        assertTrue(activeItems.any { it.category == Category.HOUSEHOLD })
        assertTrue(activeItems.any { it.snoozedUntil != null && it.snoozedUntil.isAfter(today) })

        val stats = db.getStatsSummary(today = today)
        assertEquals(4, stats.saved)
        assertEquals(7, stats.consumed)
        assertEquals(3, stats.expired)

        val monthlyMap = db.getConsumedCountsByLastFourMonths(today = today)
        val fourMonthSeries = StatsCalculator.buildLastFourMonths(monthlyMap, today)
        assertEquals(listOf(2, 1, 2, 1), fourMonthSeries.map { it.count })

        val reminders = db.getItemsDueForReminder(remindDays = 3, today = today)
        assertEquals(listOf("Milk", "Yogurt"), reminders.map { it.name })
    }

    @Test
    fun clearItemsAndProducts_removesAllSeededItems() {
        val today = LocalDate.of(2026, 12, 6)
        db.seedSampleData(today)
        db.clearItemsAndProducts()

        val counts = db.getDashboardCounts(today = today, soonWindowDays = 7)
        assertEquals(0, counts.safe)
        assertEquals(0, counts.soon)
        assertEquals(0, counts.expired)
        assertEquals(0, db.getStatsSummary(today).consumed)
    }
}
