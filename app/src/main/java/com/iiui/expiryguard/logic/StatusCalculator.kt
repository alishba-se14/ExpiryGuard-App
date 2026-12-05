package com.iiui.expiryguard.logic

import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.ExpiryStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Pure-Kotlin status and day-difference calculator.
 * Matches DATABASE SPEC v1 date rules:
 * - Safe: expiry > today + window (S)
 * - Expiring Soon: today (T) <= expiry <= S
 * - Expired: expiry < today (T)
 */
object StatusCalculator {

    fun daysLeft(expiryDate: LocalDate, today: LocalDate = LocalDate.now()): Long {
        return ChronoUnit.DAYS.between(today, expiryDate)
    }

    fun calculateStatus(
        expiryDate: LocalDate,
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ): ExpiryStatus {
        val windowEnd = today.plusDays(soonWindowDays.coerceAtLeast(1).toLong())
        return when {
            expiryDate.isBefore(today) -> ExpiryStatus.EXPIRED
            !expiryDate.isAfter(windowEnd) -> ExpiryStatus.SOON
            else -> ExpiryStatus.SAFE
        }
    }

    fun isExpiredMedicine(
        category: Category,
        expiryDate: LocalDate,
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ): Boolean {
        return category == Category.MEDICINE &&
            calculateStatus(expiryDate, today, soonWindowDays) == ExpiryStatus.EXPIRED
    }
}
