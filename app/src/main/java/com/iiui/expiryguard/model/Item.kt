package com.iiui.expiryguard.model

import java.time.LocalDate

/**
 * Domain model representing a tracked pantry, medicine, or household item.
 */
data class Item(
    val id: Long = 0L,
    val name: String,
    val category: Category,
    val quantity: Int,
    val expiryDate: LocalDate,
    val barcode: String? = null,
    val notes: String? = null,
    val state: ItemState = ItemState.ACTIVE,
    val consumedAt: Long? = null,
    val consumedWhileSoon: Boolean = false,
    val snoozedUntil: LocalDate? = null,
    val createdAt: Long = System.currentTimeMillis()
)
