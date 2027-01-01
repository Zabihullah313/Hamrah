package ir.hamrah.feature.restaurant.ui

import androidx.paging.PagingSource
import androidx.paging.PagingState
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.ManageRestaurant
import ir.hamrah.feature.restaurant.domain.Restaurant
import ir.hamrah.feature.restaurant.domain.RestaurantFailure

internal const val MENU_PAGE_SIZE = 20

internal class RestaurantMenuPagingSource(
    private val manage: ManageRestaurant,
    private val restaurant: Restaurant,
) : PagingSource<Int, Food>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Food> {
        val page = params.key ?: 1
        return try {
            val result = manage.menuPage(restaurant, page, MENU_PAGE_SIZE)
            LoadResult.Page(
                data = result.items,
                prevKey = if (page > 1) page - 1 else null,
                nextKey = if (result.hasNext) page + 1 else null,
            )
        } catch (failure: RestaurantFailure) {
            LoadResult.Error(failure)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Food>): Int? = null
}
