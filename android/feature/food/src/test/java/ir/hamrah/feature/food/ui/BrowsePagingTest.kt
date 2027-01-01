package ir.hamrah.feature.food.ui

import androidx.paging.PagingSource
import ir.hamrah.feature.food.FoodDestination
import ir.hamrah.feature.food.FoodRestaurant
import ir.hamrah.feature.food.domain.BrowseFailure
import ir.hamrah.feature.food.domain.BrowseFood
import ir.hamrah.feature.food.domain.BrowseProblem
import ir.hamrah.feature.food.domain.BrowseRepository
import ir.hamrah.feature.food.domain.MenuFood
import ir.hamrah.feature.food.domain.MenuPage
import ir.hamrah.feature.food.domain.MenuVersions
import ir.hamrah.feature.food.domain.Page
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class BrowsePagingTest {
    @Test
    fun usesTwentyItemsPerPageAndStopsAfterAShortThirdPage() = runBlocking {
        val source = BrowsePagingSource { page, size ->
            assertEquals(20, size)
            Page((1..45).drop((page - 1) * size).take(size), hasNext = page < 3)
        }
        val first = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
        val second = source.load(PagingSource.LoadParams.Append(first.nextKey!!, 20, false)) as PagingSource.LoadResult.Page
        val third = source.load(PagingSource.LoadParams.Append(second.nextKey!!, 20, false)) as PagingSource.LoadResult.Page
        assertEquals((1..45).toList(), first.data + second.data + third.data)
        assertNull(third.nextKey)
    }

    @Test
    fun anEmptyMenuIsAValidPageAndHasNoNextKey() = runBlocking {
        val repository = FakeBrowseRepository(MenuPage(emptyList(), 7, false))
        val source = menuPagingSource(BrowseFood(repository), "restaurant", MenuVersions())
        val page = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
        assertEquals(emptyList<VersionedFood>(), page.data)
        assertNull(page.nextKey)
    }

    @Test
    fun aNewerAppendIsNotMixedWithOlderItemsAndRaisesTheFloorForLaterLoads() = runBlocking {
        val item = MenuFood("food", "restaurant", "Soup", 12_001, true)
        val repository = FakeBrowseRepository(MenuPage(listOf(item), 7, true))
        val versions = MenuVersions()
        val source = menuPagingSource(BrowseFood(repository), "restaurant", versions)

        val first = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
        assertEquals(listOf(VersionedFood(item, 7)), first.data)
        repository.menu = MenuPage(listOf(item.copy(priceToman = 15_002)), 8, false)
        val mixed = source.load(PagingSource.LoadParams.Append(2, 20, false)) as PagingSource.LoadResult.Error
        assertEquals(BrowseProblem.MENU_CHANGED, (mixed.throwable as BrowseFailure).problem)

        val restart = menuPagingSource(BrowseFood(repository), "restaurant", versions)
        repository.menu = repository.menu.copy(version = 7)
        val stale = restart.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Error
        assertEquals(BrowseProblem.STALE_MENU, (stale.throwable as BrowseFailure).problem)
        repository.menu = repository.menu.copy(version = 8)
        val current = restart.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
        assertEquals(15_002L, current.data.single().food.priceToman)
    }

    @Test
    fun aVersionObservedInTheListCannotBeDowngradedByAnOldMenuResponse() = runBlocking {
        val versions = MenuVersions()
        versions.observe("restaurant", 9)
        versions.observe("restaurant", 7)
        val repository = FakeBrowseRepository(MenuPage(emptyList(), 8, false))
        val source = menuPagingSource(BrowseFood(repository), "restaurant", versions)
        val result = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Error
        assertEquals(BrowseProblem.STALE_MENU, (result.throwable as BrowseFailure).problem)
    }

    @Test
    fun reconnectReplacesTheVisiblePagerAndOldMenuEventsCannotAffectAnotherAccount() {
        val repository = FakeBrowseRepository(MenuPage(emptyList(), 8, false))
        val model = FoodViewModel(BrowseFood(repository))
        val restaurant = FoodDestination("restaurant")
        model.enter("customer-a", restaurant)
        val before = checkNotNull(model.state.value.menu)

        model.onEvent(FoodEvent.ConnectivityRestored)
        val refreshed = checkNotNull(model.state.value.menu)
        assertEquals(restaurant, model.state.value.destination)
        assertNotSame(before, refreshed)

        model.enter("customer-b", restaurant)
        val otherAccount = checkNotNull(model.state.value.menu)
        model.onEvent(FoodEvent.NewMenuVersion(refreshed))
        assertSame(otherAccount, model.state.value.menu)
        val oldFood = VersionedFood(MenuFood("food", "restaurant", "Soup", 10_000, true), 8)
        assertNull(model.cartSelection(oldFood, refreshed))
    }

    private class FakeBrowseRepository(var menu: MenuPage) : BrowseRepository {
        override suspend fun restaurants(page: Int, size: Int) = Page(emptyList<FoodRestaurant>(), false)
        override suspend fun menu(restaurantId: String, page: Int, size: Int) = menu
    }
}
