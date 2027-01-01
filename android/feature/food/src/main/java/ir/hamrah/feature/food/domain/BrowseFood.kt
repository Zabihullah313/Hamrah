package ir.hamrah.feature.food.domain

import ir.hamrah.feature.food.FoodRestaurant
import javax.inject.Inject

internal data class MenuFood(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
)

internal data class Page<T>(val items: List<T>, val hasNext: Boolean)
internal data class MenuPage(val items: List<MenuFood>, val version: Long, val hasNext: Boolean)

internal enum class BrowseProblem { OFFLINE, SIGN_IN, NOT_FOUND, UNAVAILABLE, STALE_MENU, MENU_CHANGED, REQUEST_FAILED }
internal class BrowseFailure(val problem: BrowseProblem) : Exception()

internal interface BrowseRepository {
    suspend fun restaurants(page: Int, size: Int): Page<FoodRestaurant>
    suspend fun menu(restaurantId: String, page: Int, size: Int): MenuPage
}

internal class BrowseFood @Inject constructor(private val repository: BrowseRepository) {
    suspend fun restaurants(page: Int, size: Int): Page<FoodRestaurant> = repository.restaurants(page, size)

    suspend fun menu(id: String, page: Int, size: Int): MenuPage {
        val result = repository.menu(id, page, size)
        if (result.items.any { it.restaurantId != id }) throw BrowseFailure(BrowseProblem.REQUEST_FAILED)
        return result
    }
}

/** Shared by browse and menu loads only within the current account's screen lifetime. */
internal class MenuVersions {
    private val highest = mutableMapOf<String, Long>()

    @Synchronized
    fun observe(restaurantId: String, version: Long) {
        highest[restaurantId] = maxOf(highest[restaurantId] ?: 0, version)
    }

    @Synchronized
    fun accept(restaurantId: String, version: Long, pinned: Long?) {
        if (version < (highest[restaurantId] ?: 0)) throw BrowseFailure(BrowseProblem.STALE_MENU)
        highest[restaurantId] = version
        if (pinned != null && pinned != version) throw BrowseFailure(BrowseProblem.MENU_CHANGED)
    }

    @Synchronized
    fun isCurrent(restaurantId: String, version: Long): Boolean = highest[restaurantId] == version
}
