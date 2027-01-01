package ir.hamrah.feature.cart

import java.util.UUID

/** Navigation handoff only. The cart checks the active account and looks up the food before saving. */
data class CartAddRequest(
    val customerId: String,
    val restaurantId: String,
    val foodId: String,
    val quotedPriceToman: Long? = null,
    val minimumMenuVersion: Long? = null,
    val requestId: UUID = UUID.randomUUID(),
)
