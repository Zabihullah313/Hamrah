package ir.hamrah.feature.restaurant.domain

import ir.hamrah.feature.restaurant.domain.RestaurantProblem.*
import javax.inject.Inject

internal class ManageRestaurant @Inject constructor(private val repository: RestaurantRepository) {
    suspend fun loadRestaurant(previous: Restaurant? = null, minimumVersion: Long = 0): Restaurant =
        acceptRestaurant(repository.getRestaurant(), previous, minimumVersion)

    suspend fun updateRestaurant(current: Restaurant, name: String, isOpen: Boolean): Restaurant {
        val changedName = validName(name).takeUnless { it == current.name }
        val changedStatus = isOpen.takeUnless { it == current.isOpen }
        if (changedName == null && changedStatus == null) return current
        return acceptRestaurant(repository.updateRestaurant(changedName, changedStatus), current, current.menuVersion)
    }

    suspend fun menuPage(restaurant: Restaurant, page: Int, size: Int): MenuPage {
        val menu = repository.getMenuPage(restaurant.id, page, size)
        if (menu.version != restaurant.menuVersion) throw RestaurantFailure(MENU_CHANGED, menu.version)
        if (menu.items.any { it.restaurantId != restaurant.id }) throw RestaurantFailure(FORBIDDEN)
        return menu
    }

    suspend fun saveFood(
        restaurant: Restaurant,
        existing: Food?,
        name: String,
        price: String,
        isAvailable: Boolean,
    ): Long {
        val foodName = validName(name)
        val priceToman = validPrice(price)
        if (existing == null) {
            return changeFood(restaurant, FoodChange.Create(foodName, priceToman, isAvailable))
        }
        checkFood(restaurant, existing)
        val edit = FoodChange.Edit(
            existing.id,
            name = foodName.takeUnless { it == existing.name },
            priceToman = priceToman.takeUnless { it == existing.priceToman },
            isAvailable = isAvailable.takeUnless { it == existing.isAvailable },
        )
        if (edit.name == null && edit.priceToman == null && edit.isAvailable == null) return restaurant.menuVersion
        return changeFood(restaurant, edit)
    }

    suspend fun setAvailability(restaurant: Restaurant, food: Food, available: Boolean): Long {
        checkFood(restaurant, food)
        if (food.isAvailable == available) return restaurant.menuVersion
        return changeFood(restaurant, FoodChange.Edit(food.id, isAvailable = available))
    }

    suspend fun deleteFood(restaurant: Restaurant, food: Food): Long {
        checkFood(restaurant, food)
        return changeFood(restaurant, FoodChange.Delete(food.id))
    }

    private suspend fun changeFood(restaurant: Restaurant, change: FoodChange): Long {
        val version = repository.changeFood(restaurant.menuVersion, change)
        if (version <= restaurant.menuVersion) throw RestaurantFailure(MENU_CHANGED, version)
        return version
    }

    private fun acceptRestaurant(incoming: Restaurant, previous: Restaurant?, minimumVersion: Long): Restaurant {
        if (previous != null && incoming.id != previous.id) throw RestaurantFailure(FORBIDDEN)
        if (incoming.menuVersion < maxOf(previous?.menuVersion ?: 0, minimumVersion)) {
            throw RestaurantFailure(MENU_CHANGED, incoming.menuVersion)
        }
        return incoming
    }

    private fun checkFood(restaurant: Restaurant, food: Food) {
        if (food.restaurantId != restaurant.id) throw RestaurantFailure(FORBIDDEN)
        if (food.id.isBlank()) throw RestaurantFailure(INVALID_INPUT)
    }

    private fun validName(name: String): String = name.trim().ifEmpty { throw RestaurantFailure(INVALID_NAME) }

    private fun validPrice(raw: String): Long {
        val digits = raw.trim().map { digit ->
            when (digit) {
                in '0'..'9' -> digit
                in '۰'..'۹' -> '0' + (digit - '۰')
                in '٠'..'٩' -> '0' + (digit - '٠')
                else -> throw RestaurantFailure(INVALID_PRICE)
            }
        }.joinToString("")
        return digits.toLongOrNull()?.takeIf { it <= MAX_SAFE_PRICE_TOMAN } ?: throw RestaurantFailure(INVALID_PRICE)
    }

    private companion object {
        const val MAX_SAFE_PRICE_TOMAN = 9_007_199_254_740_991L
    }
}
