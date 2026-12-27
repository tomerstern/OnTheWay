package com.tomer.ontheway.domain.extraction

/**
 * Best-effort product/order info pulled from a shipment email (SPEC.md section 5.4). Any field
 * can be null when it can't be found - the user can always fill in/edit the product name
 * manually, and a missing image falls back to the store icon in the UI.
 */
data class ProductDetails(
    val productName: String?,
    val orderNumber: String?,
    val imageUrl: String?,
)
