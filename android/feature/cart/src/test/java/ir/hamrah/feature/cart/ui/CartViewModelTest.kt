package ir.hamrah.feature.cart.ui

import ir.hamrah.feature.cart.CartAddRequest
import ir.hamrah.feature.cart.domain.Cart
import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartMenu
import ir.hamrah.feature.cart.domain.CartMenuFailure
import ir.hamrah.feature.cart.domain.CartMenuProblem
import ir.hamrah.feature.cart.domain.CartMenuSnapshot
import ir.hamrah.feature.cart.domain.CartRejection
import ir.hamrah.feature.cart.domain.CartRepository
import ir.hamrah.feature.cart.domain.CartResult
import ir.hamrah.feature.cart.domain.CartUseCase
import ir.hamrah.feature.cart.domain.CustomerId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CartViewModelTest {
    private val customer = CustomerId("a")
    private val other = CustomerId("b")
    private val pizza = CartFood("pizza", "one", 12_001, true, "Pizza", 1)
    private val kebab = CartFood("kebab", "two", 25_001, true, "Kebab", 1)
    private val catalog = TestMenu()

    @Test
    fun loadsEmptyCartAndBlocksUnavailableFoodBeforePersisting() = withCart { model ->
        assertTrue(model.state.value.cart!!.items.isEmpty())
        catalog.foods[pizza.foodId] = pizza.copy(isAvailable = false)
        assertTrue(model.offer(request(pizza)))
        runCurrent()

        assertEquals(CartRejection.FOOD_UNAVAILABLE, model.state.value.rejection)
        assertTrue(model.state.value.cart!!.items.isEmpty())
    }

    @Test
    fun restartsReadsWithoutReplayingAddAndAllowsReductionWhileOffline() = withCart { model ->
        val add = request(pizza)
        assertTrue(model.offer(add))
        assertTrue(model.offer(add))
        runCurrent()
        assertEquals(1, model.state.value.cart!!.items.single().quantity)
        model.onEvent(CartEvent.Increase(pizza.foodId))
        runCurrent()
        assertEquals(2, model.state.value.cart!!.items.single().quantity)

        catalog.offline = true
        model.onEvent(CartEvent.Increase(pizza.foodId))
        runCurrent()
        assertEquals(CartMenuProblem.OFFLINE, model.state.value.menuProblem)
        assertEquals(2, model.state.value.cart!!.items.single().quantity)
        model.onEvent(CartEvent.Decrease(pizza.foodId))
        runCurrent()
        assertEquals(1, model.state.value.cart!!.items.single().quantity)
        assertEquals(CartMenuProblem.OFFLINE, model.state.value.menuProblem)

        catalog.offline = false
        model.onEvent(CartEvent.Retry)
        runCurrent()
        assertEquals(12_001L, model.state.value.cart!!.totalToman)
        assertNull(model.state.value.menuProblem)
        model.onEvent(CartEvent.Remove(pizza.foodId))
        runCurrent()
        assertTrue(model.state.value.cart!!.items.isEmpty())
    }

    @Test
    fun reconnectReportsAPriceChangeAndFlagsDisappearingFood() = withCart { model ->
        model.offer(request(pizza))
        runCurrent()
        catalog.version = 2
        catalog.foods[pizza.foodId] = pizza.copy(priceToman = 15_002)

        model.onEvent(CartEvent.ConnectivityRestored)
        runCurrent()
        val notice = model.state.value.notices.single()
        assertEquals("Pizza", notice.name)
        assertEquals(12_001L, notice.change.previousPriceToman)
        assertEquals(15_002L, model.state.value.cart!!.totalToman)

        catalog.version = 3
        catalog.foods.remove(pizza.foodId)
        model.onEvent(CartEvent.Retry)
        runCurrent()
        assertFalse(model.state.value.cart!!.items.single().isAvailable)
        assertEquals(0L, model.state.value.cart!!.totalToman)
        model.onEvent(CartEvent.DismissNotices)
        runCurrent()
        assertTrue(model.state.value.notices.isEmpty())
    }

    @Test
    fun switchingRequiresConfirmationAndRevalidatesTheNewFoodBeforeReplacing() = withCart { model ->
        model.offer(request(pizza))
        runCurrent()
        model.offer(request(kebab))
        runCurrent()
        assertNotNull(model.state.value.pendingSwitch)
        assertEquals("one", model.state.value.cart!!.restaurantId)
        model.onEvent(CartEvent.CancelSwitch)
        runCurrent()
        assertNull(model.state.value.pendingSwitch)

        model.offer(request(kebab))
        runCurrent()
        catalog.foods[kebab.foodId] = kebab.copy(isAvailable = false)
        catalog.version = 2
        model.onEvent(CartEvent.ConfirmSwitch)
        runCurrent()
        assertEquals(CartRejection.FOOD_UNAVAILABLE, model.state.value.rejection)
        assertEquals("one", model.state.value.cart!!.restaurantId)

        catalog.foods[kebab.foodId] = kebab.copy(priceToman = 31_001)
        model.offer(request(kebab))
        runCurrent()
        assertEquals(31_001L, model.state.value.pendingSwitch!!.food.priceToman)
        model.onEvent(CartEvent.ConfirmSwitch)
        runCurrent()
        assertEquals("two", model.state.value.cart!!.restaurantId)
        assertEquals(31_001L, model.state.value.cart!!.totalToman)
        assertEquals(25_001L, model.state.value.notices.single().change.previousPriceToman)
    }

    @Test
    fun switchingAccountsDiscardsRequestsAndLateMenuResponses() = withCart { model ->
        model.offer(request(pizza))
        runCurrent()
        val response = CompletableDeferred<Unit>()
        catalog.waitFor = response
        model.offer(request(kebab))
        runCurrent()

        model.enter(other)
        runCurrent()
        response.complete(Unit)
        runCurrent()
        assertFalse(model.offer(request(kebab)))
        assertTrue(model.state.value.cart!!.items.isEmpty())
        assertNull(model.state.value.pendingSwitch)
        assertTrue(model.state.value.notices.isEmpty())

        model.enter(customer)
        runCurrent()
        assertEquals("pizza", model.state.value.cart!!.items.single().foodId)
    }

    private fun request(food: CartFood) =
        CartAddRequest(customer.value, food.restaurantId, food.foodId, food.priceToman, food.menuVersion)

    private fun withCart(test: TestScope.(CartViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = CartViewModel(CartUseCase(MemoryCartRepository()), catalog, dispatcher)
        try {
            model.enter(customer)
            runCurrent()
            test(model)
        } finally {
            model.leave()
            Dispatchers.resetMain()
        }
    }

    private inner class TestMenu : CartMenu {
        val foods = mutableMapOf(pizza.foodId to pizza, kebab.foodId to kebab)
        var offline = false
        var version = 1L
        var waitFor: CompletableDeferred<Unit>? = null

        override suspend fun lookup(restaurantId: String, foodIds: Set<String>, minimumVersion: Long): CartMenuSnapshot {
            waitFor?.await()
            if (offline) throw CartMenuFailure(CartMenuProblem.OFFLINE)
            return CartMenuSnapshot(version, foods.values.filter { it.restaurantId == restaurantId && it.foodId in foodIds })
        }
    }

    private class MemoryCartRepository : CartRepository {
        private val carts = mutableMapOf<CustomerId, Cart>()
        override fun get(customerId: CustomerId) = carts[customerId] ?: Cart.empty()
        override fun update(customerId: CustomerId, change: (Cart) -> CartResult) =
            change(get(customerId)).also { if (it is CartResult.Updated) carts[customerId] = it.cart }
    }
}
