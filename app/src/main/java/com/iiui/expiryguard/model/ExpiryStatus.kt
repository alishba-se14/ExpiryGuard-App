package com.iiui.expiryguard.model

/**
 * Computed expiry status (never stored in SQLite; always derived from LocalDate.now()).
 */
enum class ExpiryStatus {
    SAFE,
    SOON,
    EXPIRED
}
