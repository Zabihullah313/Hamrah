package ir.hamrah.feature.restaurant.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ManageRestaurantTest {
    private val repository = TestRestaurantRepository()
    private val manage = ManageRestaurant(repository)
    private val owner = repository.restaurant
    private val soup = Food("soup", owner.id, "Soup", 25_000, true)

    @Test
    fun createsFoodWithTrimmedNameAndPersianIntegerPrice() = runBlocking {
        val version = manage.saveFood(owner, null, "  Salad ", " ۱۲۳۴۵ ", false)

        assertEquals(8L, version)
        assertEquals(7L, repository.expectedVersion)
        assertEquals(FoodChange.Create("Salad", 12_345, false), repository.change)
    }

    @Test
    fun editingSendsOnlyChangedFieldsAndAcceptsArabicIndicDigits() = runBlocking {
        assertEquals(8L, manage.saveFood(owner, soup, "Tomato soup", "٣٠٠٠٠", true))
        assertEquals(FoodChange.Edit(soup.id, name = "Tomato soup", priceToman = 30_000), repository.change)
    }

    @Test
    fun rejectsInvalidPricesBeforeCallingTheRepository() = runBlocking {
        for (price in listOf("", "-1", "1.5", "1,000", "1e5", "+1", "9007199254740992", "9223372036854775808")) {
            expectProblem(RestaurantProblem.INVALID_PRICE) { manage.saveFood(owner, null, "Salad", price, true) }
        }
        assertNull(repository.change)
        manage.saveFood(owner, null, "Salad", "9007199254740991", true)
        assertEquals(FoodChange.Create("Salad", 9_007_199_254_740_991L, true), repository.change)
        manage.saveFood(owner, null, "Salad", "0", true)
        assertEquals(FoodChange.Create("Salad", 0, true), repository.change)
    }

    @Test
    fun rejectsBlankNamesAndSkipsUnchangedEdits() = runBlocking {
        expectProblem(RestaurantProblem.INVALID_NAME) { manage.saveFood(owner, null, " \t ", "100", true) }
        expectProblem(RestaurantProblem.INVALID_NAME) { manage.updateRestaurant(owner, " ", false) }
        assertEquals(owner.menuVersion, manage.saveFood(owner, soup, " Soup ", "25000", true))
        assertNull(repository.change)
        assertNull(repository.restaurantPatch)
    }

    @Test
    fun changesAvailabilityWithoutDeletingFoodOrSendingItsPrice() = runBlocking {
        manage.setAvailability(owner, soup, false)
        assertEquals(FoodChange.Edit(soup.id, isAvailable = false), repository.change)
        manage.setAvailability(owner, soup.copy(isAvailable = false), true)
        assertEquals(FoodChange.Edit(soup.id, isAvailable = true), repository.change)
    }

    @Test
    fun deletesTheSelectedFoodAtTheKnownMenuVersion() = runBlocking {
        assertEquals(8L, manage.deleteFood(owner, soup))
        assertEquals(FoodChange.Delete(soup.id), repository.change)
        assertEquals(owner.menuVersion, repository.expectedVersion)
    }

    @Test
    fun doesNotSendEditsForAFoodFromAnotherRestaurant() = runBlocking {
        val other = soup.copy(restaurantId = "other")
        expectProblem(RestaurantProblem.FORBIDDEN) { manage.deleteFood(owner, other) }
        expectProblem(RestaurantProblem.FORBIDDEN) { manage.setAvailability(owner, other, false) }
        assertNull(repository.change)
    }

    @Test
    fun updatesRestaurantNameAndCanCloseAndReopenIt() = runBlocking {
        val closed = manage.updateRestaurant(owner, "  New name ", false)
        assertEquals("New name", closed.name)
        assertEquals(false, closed.isOpen)
        assertEquals("New name" to false, repository.restaurantPatch)

        val reopened = manage.updateRestaurant(closed, closed.name, true)
        assertTrue(reopened.isOpen)
        assertEquals(null to true, repository.restaurantPatch)
    }

    @Test
    fun rejectsOlderRestaurantResponsesAndKeepsVersionFloorOnRefresh() = runBlocking {
        repository.restaurant = owner.copy(menuVersion = 6)
        expectProblem(RestaurantProblem.MENU_CHANGED) { manage.loadRestaurant(owner) }
        repository.restaurant = owner.copy(menuVersion = 8)
        expectProblem(RestaurantProblem.MENU_CHANGED) { manage.loadRestaurant(owner, minimumVersion = 9) }
        repository.restaurant = owner.copy(menuVersion = 9)
        assertEquals(9L, manage.loadRestaurant(owner, minimumVersion = 9).menuVersion)
    }

    @Test
    fun pagesBelongToExactlyOneMenuVersionAndRestaurant() = runBlocking {
        repository.page = MenuPage(listOf(soup), 7, hasNext = true)
        assertEquals(listOf(soup), manage.menuPage(owner, 2, 20).items)
        assertEquals(2 to 20, repository.pageRequest)

        repository.page = repository.page.copy(version = 6)
        assertEquals(6L, expectProblem(RestaurantProblem.MENU_CHANGED) { manage.menuPage(owner, 3, 20) }.version)
        repository.page = repository.page.copy(version = 8)
        assertEquals(8L, expectProblem(RestaurantProblem.MENU_CHANGED) { manage.menuPage(owner, 3, 20) }.version)
        repository.page = MenuPage(listOf(soup.copy(restaurantId = "other")), 7, false)
        expectProblem(RestaurantProblem.FORBIDDEN) { manage.menuPage(owner, 1, 20) }
        Unit
    }

    @Test
    fun successfulFoodWritesMustAdvanceVersion() = runBlocking {
        repository.writeVersion = 7
        expectProblem(RestaurantProblem.MENU_CHANGED) { manage.deleteFood(owner, soup) }
        repository.writeVersion = 6
        expectProblem(RestaurantProblem.MENU_CHANGED) { manage.deleteFood(owner, soup) }
        Unit
    }

    private suspend fun expectProblem(problem: RestaurantProblem, action: suspend () -> Unit): RestaurantFailure {
        try {
            action()
        } catch (failure: RestaurantFailure) {
            assertEquals(problem, failure.problem)
            return failure
        }
        fail("Expected $problem")
        error("Unreachable")
    }

    private class TestRestaurantRepository : RestaurantRepository {
        var restaurant = Restaurant("owner-restaurant", "Restaurant", true, 7)
        var restaurantPatch: Pair<String?, Boolean?>? = null
        var change: FoodChange? = null
        var expectedVersion: Long? = null
        var writeVersion = 8L
        var page = MenuPage(emptyList(), 7, false)
        var pageRequest: Pair<Int, Int>? = null

        override suspend fun getRestaurant() = restaurant

        override suspend fun updateRestaurant(name: String?, isOpen: Boolean?): Restaurant {
            restaurantPatch = name to isOpen
            restaurant = restaurant.copy(name = name ?: restaurant.name, isOpen = isOpen ?: restaurant.isOpen)
            return restaurant
        }

        override suspend fun getMenuPage(restaurantId: String, page: Int, size: Int): MenuPage {
            pageRequest = page to size
            return this.page
        }

        override suspend fun changeFood(version: Long, change: FoodChange): Long {
            expectedVersion = version
            this.change = change
            return writeVersion
        }
    }
}
