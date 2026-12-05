package com.iiui.expiryguard.model

/**
 * Fixed SQL ORDER BY clauses mapped from user sort preferences.
 * Never built from raw user input.
 */
enum class SortOption(val key: String, val orderByClause: String) {
    EXPIRY_SOONEST("expiry_soonest", "expiry_date ASC, name ASC"),
    EXPIRY_LATEST("expiry_latest", "expiry_date DESC, name ASC"),
    NAME_ASC("name_asc", "name COLLATE NOCASE ASC"),
    RECENTLY_ADDED("recently_added", "created_at DESC"),
    CATEGORY("category", "category ASC, expiry_date ASC");

    companion object {
        fun fromKey(key: String?): SortOption {
            return entries.firstOrNull { it.key == key } ?: EXPIRY_SOONEST
        }
    }
}
