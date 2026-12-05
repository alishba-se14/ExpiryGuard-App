package com.iiui.expiryguard.model

/**
 * Lifecycle state of a tracked item in SQLite.
 */
enum class ItemState(val dbValue: String) {
    ACTIVE("ACTIVE"),
    CONSUMED("CONSUMED");

    companion object {
        fun fromDb(value: String?): ItemState {
            return entries.firstOrNull { it.dbValue.equals(value, ignoreCase = true) } ?: ACTIVE
        }
    }
}
