package ir.hamrah.feature.restaurant.ui

import androidx.paging.PagingSource
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.FoodChange
import ir.hamrah.feature.restaurant.domain.ManageRestaurant
import ir.hamrah.feature.restaurant.domain.MenuPage
import ir.hamrah.feature.restaurant.domain.Restaurant
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import ir.hamrah.feature.restaurant.domain.RestaurantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestaurantViewModelTest {
    private val repository = TestRepository()
    private val manage = ManageRestaurant(repository)
    private val model = RestaurantViewModel(manage)

    @Test
    fun outdatedRefreshCannotReplaceAnAlreadyDisplayedMenu() = withModel {
        val before = model.state.value
        repository.owner = repository.owner.copy(menuVersion = 6)

        model.onEvent(RestaurantEvent.Refresh)
        runCurrent()

        assertEquals(7L, model.state.value.restaurant?.menuVersion)
        assertSame(before.menu, model.state.value.menu)
        assertEquals(RestaurantProblem.MENU_CHANGED, model.state.value.problem)
    }

    @Test
    fun versionConflictDropsTheOldEditorAndDoesNotReplayTheEdit() = withModel {
        val before = model.state.value
        repository.writeProblem = RestaurantFailure(RestaurantProblem.MENU_CHANGED, 10)
        repository.owner = repository.owner.copy(menuVersion = 9)

        model.onEvent(RestaurantEvent.EditFood(repository.foods.first(), 7))
        model.onEvent(RestaurantEvent.ChangePrice("99000"))
        model.onEvent(RestaurantEvent.Submit)
        runCurrent()

        assertNull(model.state.value.editor)
        assertNull(model.state.value.menu)
        assertEquals(RestaurantProblem.MENU_CHANGED, model.state.value.problem)
        assertEquals(1, repository.writes)

        repository.owner = repository.owner.copy(menuVersion = 10)
        model.onEvent(RestaurantEvent.Refresh)
        runCurrent()

        assertEquals(10L, model.state.value.restaurant?.menuVersion)
        assertNotSame(before.menu, model.state.value.menu)
        assertEquals(1, repository.writes)
        model.onEvent(RestaurantEvent.DeleteFood(repository.foods.first(), 7))
        assertNull(model.state.value.editor)
    }

    @Test
    fun networkRestorationRefreshesTheMenuWithoutRetryingAWritingRequest() = withModel {
        repository.writeProblem = RestaurantFailure(RestaurantProblem.OFFLINE)
        model.onEvent(RestaurantEvent.SetAvailability(repository.foods.first(), 7))
        runCurrent()
        assertEquals(RestaurantProblem.OFFLINE, model.state.value.problem)

        repository.owner = repository.owner.copy(menuVersion = 8)
        model.onConnectivityRestored()
        runCurrent()

        assertEquals(8L, model.state.value.restaurant?.menuVersion)
        assertNull(model.state.value.problem)
        assertEquals(1, repository.writes)
    }

    @Test
    fun ownerSwitchClearsTheEditorAndRejectsFoodEventsFromThePreviousRestaurant() = withModel {
        val oldItem = repository.foods.first()
        model.onEvent(RestaurantEvent.EditFood(oldItem, 7))
        assertTrue(model.state.value.editor is RestaurantEditor.MenuItem)
        repository.owner = repository.owner.copy(id = "other-restaurant")

        model.enter("other-owner")
        assertNull(model.state.value.editor)
        assertNull(model.state.value.restaurant)
        runCurrent()
        assertEquals("other-restaurant", model.state.value.restaurant?.id)
        model.onEvent(RestaurantEvent.EditFood(oldItem, 7))
        model.onEvent(RestaurantEvent.SetAvailability(oldItem, 7))
        runCurrent()
        assertNull(model.state.value.editor)
        assertEquals(0, repository.writes)

        model.enter(null)
        model.onEvent(RestaurantEvent.Refresh)
        runCurrent()
        assertNull(model.state.value.restaurant)
        assertEquals(2, repository.reads)
    }

    @Test
    fun loadingLaterPagesUsesTheSameVersionAndStopsAtTheLastPage() = runTest {
        val source = RestaurantMenuPagingSource(manage, repository.owner)
        val first = source.load(PagingSource.LoadParams.Refresh(null, 20, false))
        val second = source.load(PagingSource.LoadParams.Append(2, 20, false))
        val last = source.load(PagingSource.LoadParams.Append(3, 20, false))
        assertEquals(listOf(20, 20, 5), listOf(first, second, last).map { (it as PagingSource.LoadResult.Page).data.size })
        assertEquals(2, (first as PagingSource.LoadResult.Page).nextKey)
        assertEquals(3, (second as PagingSource.LoadResult.Page).nextKey)
        assertNull((last as PagingSource.LoadResult.Page).nextKey)

        repository.owner = repository.owner.copy(menuVersion = 8)
        val differentVersion = source.load(PagingSource.LoadParams.Append(2, 20, false))
        assertTrue(differentVersion is PagingSource.LoadResult.Error)
        assertEquals(8L, ((differentVersion as PagingSource.LoadResult.Error).throwable as RestaurantFailure).version)
    }

    private fun withModel(test: TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            model.enter("first-owner")
            runCurrent()
            test()
        } finally {
            model.leave()
            Dispatchers.resetMain()
        }
    }

    private class TestRepository : RestaurantRepository {
        var owner = Restaurant("test-restaurant", "Restaurant", true, 7)
        val foods = (1..45).map { Food("food-$it", owner.id, "Food $it", 35_000, true) }
        var writeProblem: RestaurantFailure? = null
        var writes = 0
        var reads = 0

        override suspend fun getRestaurant() = owner.also { reads++ }

        override suspend fun updateRestaurant(name: String?, isOpen: Boolean?): Restaurant = error("Unexpected update")

        override suspend fun getMenuPage(restaurantId: String, page: Int, size: Int): MenuPage =
            MenuPage(foods.drop((page - 1) * size).take(size), owner.menuVersion, page * size < foods.size)

        override suspend fun changeFood(version: Long, change: FoodChange): Long {
            writes++
            writeProblem?.let { throw it }
            return version + 1
        }
    }
}
