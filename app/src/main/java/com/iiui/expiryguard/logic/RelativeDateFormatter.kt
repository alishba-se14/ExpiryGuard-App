package com.iiui.expiryguard.logic

import android.content.Context
import com.iiui.expiryguard.R
import java.time.LocalDate
import kotlin.math.abs

/**
 * Converts a day offset or expiry date into localized relative-date text using strings.xml plurals
 * (e.g. "today", "in 2 days", "2 days ago", "in 8 months").
 */
object RelativeDateFormatter {

    enum class Bucket {
        TODAY,
        DAYS_FUTURE,
        DAYS_PAST,
        MONTHS_FUTURE,
        MONTHS_PAST
    }

    data class RelativeDescription(
        val bucket: Bucket,
        val count: Int
    )

    fun describe(expiryDate: LocalDate, today: LocalDate = LocalDate.now()): RelativeDescription {
        val days = StatusCalculator.daysLeft(expiryDate, today)
        return when {
            days == 0L -> RelativeDescription(Bucket.TODAY, 0)
            days >= 30L -> RelativeDescription(Bucket.MONTHS_FUTURE, (days / 30L).toInt().coerceAtLeast(1))
            days > 0L -> RelativeDescription(Bucket.DAYS_FUTURE, days.toInt())
            abs(days) >= 30L -> RelativeDescription(Bucket.MONTHS_PAST, (abs(days) / 30L).toInt().coerceAtLeast(1))
            else -> RelativeDescription(Bucket.DAYS_PAST, abs(days).toInt())
        }
    }

    fun format(context: Context, expiryDate: LocalDate, today: LocalDate = LocalDate.now()): String {
        val desc = describe(expiryDate, today)
        val res = context.resources
        return when (desc.bucket) {
            Bucket.TODAY -> res.getString(R.string.rel_today)
            Bucket.DAYS_FUTURE -> res.getQuantityString(R.plurals.rel_in_days, desc.count, desc.count)
            Bucket.DAYS_PAST -> res.getQuantityString(R.plurals.rel_days_ago, desc.count, desc.count)
            Bucket.MONTHS_FUTURE -> res.getQuantityString(R.plurals.rel_in_months, desc.count, desc.count)
            Bucket.MONTHS_PAST -> res.getQuantityString(R.plurals.rel_months_ago, desc.count, desc.count)
        }
    }
}
