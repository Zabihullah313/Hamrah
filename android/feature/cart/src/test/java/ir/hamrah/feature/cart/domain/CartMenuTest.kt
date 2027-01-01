package ir.hamrah.feature.cart.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CartMenuTest {
    private val customer = CustomerId("cart-customer")
    private val useCase = CartUseCase(object : CartRepository {
        private var cart = Cart.empty()
        override fun get(customerId: CustomerId) = cart
        override fun update(customerId: CustomerId, change: (Cart) -> CartResult): CartResult =
            change(cart).also { if (it is CartResult.Updated) cart = it.cart }
    })
    private val pizza = CartFood("pizza", "restaurant", 12_001, true, "Pizza", 7)
    private val kebab = CartFood("kebab", "restaurant", 23_001, true, "Kebab", 7)

    @Test
    fun revalidationKeepsDeletedLinesVisibleAndUpdatesNamesPricesAndTotals() {
        useCase.add(customer, pizza, quantity = 2)
        useCase.add(customer, kebab)

        val refreshed = useCase.refreshMenu(
            customer, "restaurant", 8, setOf("pizza", "kebab"),
            listOf(pizza.copy(name = "Tomato pizza", priceToman = 15_002)),
        ) as CartResult.Updated

        assertEquals("Tomato pizza", refreshed.cart.items.first().name)
        assertEquals(listOf(CartPriceChange("pizza", 12_001, 15_002)), refreshed.priceChanges)
        assertFalse(refreshed.cart.items.last().isAvailable)
        assertEquals("Kebab", refreshed.cart.items.last().name)
        assertEquals(30_004L, refreshed.cart.totalToman)
        assertEquals(8L, refreshed.cart.menuVersion)
        assertEquals(CartResult.Rejected(CartRejection.FOOD_UNAVAILABLE), useCase.increase(customer, kebab.foodId))
    }

    @Test
    fun earlierMenuResponsesCannotChangeSavedPricesOrAvailability() {
        val current = (useCase.add(customer, pizza.copy(menuVersion = 10)) as CartResult.Updated).cart
        assertEquals(
            CartResult.Rejected(CartRejection.STALE_MENU),
            useCase.refreshMenu(customer, "restaurant", 9, setOf("pizza"), emptyList()),
        )
        assertEquals(CartResult.Rejected(CartRejection.STALE_MENU), useCase.add(customer, pizza))
        assertSame(current, useCase.get(customer))
    }

    @Test
    fun onlyFoodsCheckedInTheCurrentRestaurantCanBeMarkedMissing() {
        useCase.add(customer, pizza)
        useCase.add(customer, kebab)
        val before = useCase.get(customer)
        useCase.refreshMenu(customer, "different-restaurant", 99, setOf("pizza"), emptyList())
        assertSame(before, useCase.get(customer))

        val refreshed = useCase.refreshMenu(customer, "restaurant", 8, setOf("pizza"), emptyList()) as CartResult.Updated
        assertFalse(refreshed.cart.items.first().isAvailable)
        assertTrue(refreshed.cart.items.last().isAvailable)
        assertEquals(23_001L, refreshed.cart.totalToman)
    }
}
