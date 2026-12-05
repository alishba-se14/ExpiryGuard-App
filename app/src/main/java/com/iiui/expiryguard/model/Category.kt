package com.iiui.expiryguard.model

import androidx.annotation.StringRes
import com.iiui.expiryguard.R

/**
 * Item categories stored in SQLite as uppercase strings.
 */
enum class Category(
    val dbValue: String,
    @StringRes val labelRes: Int
) {
    GROCERY("GROCERY", R.string.category_grocery),
    MEDICINE("MEDICINE", R.string.category_medicine),
    HOUSEHOLD("HOUSEHOLD", R.string.category_household);

    companion object {
        fun fromDb(value: String?): Category {
            return entries.firstOrNull { it.dbValue.equals(value, ignoreCase = true) } ?: GROCERY
        }
    }
}
