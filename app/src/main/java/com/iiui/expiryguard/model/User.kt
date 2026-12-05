package com.iiui.expiryguard.model

/**
 * Local user account stored in the users table with salted SHA-256 password hash.
 */
data class User(
    val id: Long = 0L,
    val email: String,
    val passwordHash: String,
    val salt: String,
    val createdAt: Long
)
