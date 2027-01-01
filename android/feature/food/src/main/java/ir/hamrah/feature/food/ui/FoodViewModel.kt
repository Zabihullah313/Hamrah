package ir.hamrah.feature.food.ui

import androidx.lifecycle.ViewModel
import androidx.paging.Pager
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.hamrah.feature.food.FoodCartSelection
import ir.hamrah.feature.food.FoodDestination
import ir.hamrah.feature.food.FoodRestaurant
import ir.hamrah.feature.food.domain.BrowseFood
import ir.hamrah.feature.food.domain.MenuVersions
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class FoodUiState(
    val customerId: String? = null,
    val restaurants: Flow<PagingData<FoodRestaurant>>? = null,
    val destination: FoodDestination? = null,
    val menu: Flow<PagingData<VersionedFood>>? = null,
)

internal sealed interface FoodEvent {
    data class OpenRestaurant(val restaurant: FoodRestaurant) : FoodEvent
    data object BackToRestaurants : FoodEvent
    data object ConnectivityRestored : FoodEvent
    data class NewMenuVersion(val previous: Flow<PagingData<VersionedFood>>) : FoodEvent
}

@HiltViewModel
internal class FoodViewModel @Inject constructor(private val browse: BrowseFood) : ViewModel() {
    private val mutableState = MutableStateFlow(FoodUiState())
    val state = mutableState.asStateFlow()
    private var versions = MenuVersions()

    fun enter(customerId: String?, destination: FoodDestination?) {
        versions = MenuVersions()
        mutableState.value = if (customerId == null) FoodUiState() else {
            FoodUiState(customerId, restaurantPager(), destination, destination?.let(::menuPager))
        }
    }

    fun leave() {
        enter(null, null)
    }

    fun onEvent(event: FoodEvent) {
        val current = mutableState.value
        if (current.customerId == null) return
        mutableState.value = when (event) {
            is FoodEvent.OpenRestaurant -> {
                val destination = FoodDestination(event.restaurant.id, event.restaurant)
                current.copy(destination = destination, menu = menuPager(destination))
            }
            FoodEvent.BackToRestaurants -> current.copy(destination = null, menu = null)
            FoodEvent.ConnectivityRestored -> current.copy(
                restaurants = restaurantPager(),
                menu = current.destination?.let(::menuPager),
            )
            is FoodEvent.NewMenuVersion -> if (current.menu === event.previous) {
                current.copy(menu = current.destination?.let(::menuPager))
            } else {
                current
            }
        }
    }

    fun cartSelection(item: VersionedFood, source: Flow<PagingData<VersionedFood>>): FoodCartSelection? {
        val current = mutableState.value
        val account = current.customerId ?: return null
        val food = item.food
        if (current.menu !== source || current.destination?.restaurantId != food.restaurantId ||
            !food.isAvailable || !versions.isCurrent(food.restaurantId, item.version)
        ) return null
        return FoodCartSelection(account, food.id, food.restaurantId, food.priceToman, item.version)
    }

    private fun restaurantPager(): Flow<PagingData<FoodRestaurant>> {
        val accountVersions = versions
        return Pager(browsePagingConfig) {
            BrowsePagingSource { page, size ->
                val result = browse.restaurants(page, size)
                currentCoroutineContext().ensureActive()
                result.items.forEach { accountVersions.observe(it.id, it.menuVersion) }
                result
            }
        }.flow
    }

    private fun menuPager(destination: FoodDestination): Flow<PagingData<VersionedFood>> {
        val accountVersions = versions
        destination.details?.takeIf { it.id == destination.restaurantId }?.let {
            accountVersions.observe(it.id, it.menuVersion)
        }
        return Pager(browsePagingConfig) { menuPagingSource(browse, destination.restaurantId, accountVersions) }.flow
    }
}
