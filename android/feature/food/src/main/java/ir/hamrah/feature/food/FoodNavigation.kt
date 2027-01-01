package ir.hamrah.feature.food

data class FoodRestaurant(val id: String, val name: String, val isOpen: Boolean, val menuVersion: Long)

/** Search may have a restaurant ID without the listing's description (e.g. a food result). */
data class FoodDestination(val restaurantId: String, val details: FoodRestaurant? = null)

/** The host verifies the active account and applies the existing cart rules to this selection. */
data class FoodCartSelection(
    val customerId: String,
    val foodId: String,
    val restaurantId: String,
    val priceToman: Long,
    val menuVersion: Long,
)
