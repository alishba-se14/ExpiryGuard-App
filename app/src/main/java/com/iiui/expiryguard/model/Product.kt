package com.iiui.expiryguard.model

/**
 * Learned barcode-to-product mapping stored in the products table.
 */
data class Product(
    val barcode: String,
    val name: String,
    val category: Category
)
