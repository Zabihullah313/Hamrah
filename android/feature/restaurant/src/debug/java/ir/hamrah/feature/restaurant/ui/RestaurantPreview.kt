package ir.hamrah.feature.restaurant.ui

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hamrah.core.designsystem.HamrahTheme
import ir.hamrah.feature.restaurant.R
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.FoodChange
import ir.hamrah.feature.restaurant.domain.ManageRestaurant
import ir.hamrah.feature.restaurant.domain.MenuPage
import ir.hamrah.feature.restaurant.domain.Restaurant
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import ir.hamrah.feature.restaurant.domain.RestaurantRepository

@Preview(locale = "en", showBackground = true)
@Preview(locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun RestaurantManagementPreview() {
    val restaurantName = stringResource(R.string.restaurant_preview_name)
    val foods = (1..45).map { stringResource(R.string.restaurant_preview_food, it) }
    val model: RestaurantViewModel = viewModel {
        RestaurantViewModel(ManageRestaurant(PreviewRestaurantRepository(restaurantName, foods)))
    }
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model) {
        model.enter("preview-restaurant-owner")
        onDispose(model::leave)
    }
    HamrahTheme {
        Surface { RestaurantScreen(state, model::onEvent) }
    }
}

private class PreviewRestaurantRepository(restaurantName: String, names: List<String>) : RestaurantRepository {
    private var restaurant = Restaurant("preview-restaurant", restaurantName, isOpen = true, menuVersion = 1)
    private var nextId = names.size + 1
    private val foods = names.mapIndexed { index, name ->
        val id = index + 1
        id.toString() to Food(id.toString(), restaurant.id, name, 25_000L * id, id % 3 != 0)
    }.toMap().toMutableMap()

    override suspend fun getRestaurant() = restaurant

    override suspend fun updateRestaurant(name: String?, isOpen: Boolean?): Restaurant {
        restaurant = restaurant.copy(name = name ?: restaurant.name, isOpen = isOpen ?: restaurant.isOpen)
        return restaurant
    }

    override suspend fun getMenuPage(restaurantId: String, page: Int, size: Int): MenuPage {
        val ordered = foods.values.sortedWith(compareBy(Food::name, Food::id))
        val start = (page - 1) * size
        return MenuPage(ordered.drop(start).take(size), restaurant.menuVersion, ordered.size - start > size)
    }

    override suspend fun changeFood(version: Long, change: FoodChange): Long {
        if (version != restaurant.menuVersion) throw RestaurantFailure(RestaurantProblem.MENU_CHANGED, restaurant.menuVersion)
        when (change) {
            is FoodChange.Create -> {
                val id = (nextId++).toString()
                foods[id] = Food(id, restaurant.id, change.name, change.priceToman, change.isAvailable)
            }
            is FoodChange.Edit -> {
                val food = foods[change.id] ?: throw RestaurantFailure(RestaurantProblem.NOT_FOUND)
                foods[change.id] = food.copy(
                    name = change.name ?: food.name,
                    priceToman = change.priceToman ?: food.priceToman,
                    isAvailable = change.isAvailable ?: food.isAvailable,
                )
            }
            is FoodChange.Delete -> foods.remove(change.id) ?: throw RestaurantFailure(RestaurantProblem.NOT_FOUND)
        }
        restaurant = restaurant.copy(menuVersion = version + 1)
        return restaurant.menuVersion
    }
}
