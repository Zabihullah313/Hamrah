package ir.hamrah.feature.restaurant.domain

internal data class Restaurant(val id: String, val name: String, val isOpen: Boolean, val menuVersion: Long)

internal data class Food(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
)

internal data class MenuPage(val items: List<Food>, val version: Long, val hasNext: Boolean)

internal sealed interface FoodChange {
    data class Create(val name: String, val priceToman: Long, val isAvailable: Boolean) : FoodChange

    data class Edit(
        val id: String,
        val name: String? = null,
        val priceToman: Long? = null,
        val isAvailable: Boolean? = null,
    ) : FoodChange

    data class Delete(val id: String) : FoodChange
}

internal enum class RestaurantProblem {
    INVALID_NAME, INVALID_PRICE, INVALID_INPUT, MENU_CHANGED, OFFLINE, UNAUTHORIZED, FORBIDDEN,
    NOT_FOUND, INTEGRATION_UNAVAILABLE, REQUEST_FAILED,
}

internal class RestaurantFailure(val problem: RestaurantProblem, val version: Long? = null) : Exception()

internal interface RestaurantRepository {
    suspend fun getRestaurant(): Restaurant
    suspend fun updateRestaurant(name: String?, isOpen: Boolean?): Restaurant
    suspend fun getMenuPage(restaurantId: String, page: Int, size: Int): MenuPage
    suspend fun changeFood(version: Long, change: FoodChange): Long
}
