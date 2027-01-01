package ir.hamrah.feature.cart.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CartUseCaseTest {
    private val repository = FakeCartRepository()
    private val cart = CartUseCase(repository)
    private val customer = CustomerId("customer-a")
    private val otherCustomer = CustomerId("customer-b")
    private val pizza = CartFood("pizza", "restaurant-a", 120_001L, isAvailable = true)
    private val salad = CartFood("salad", "restaurant-a", 30_002L, isAvailable = true)
    private val kebab = CartFood("kebab", "restaurant-b", 80_003L, isAvailable = true)

    @Test
    fun addsItemsAndMergesRepeatedFoodUsingIntegerTomans() {
        assertEquals(0L, cart.get(customer).totalToman)

        cart.add(customer, pizza, quantity = 2)
        cart.add(customer, pizza)
        val updated = cart.add(customer, salad) as CartResult.Updated

        assertEquals("restaurant-a", updated.cart.restaurantId)
        assertEquals(mapOf("pizza" to 3, "salad" to 1), updated.cart.items.associate {
            it.foodId to it.quantity
        })
        assertEquals(390_005L, updated.cart.totalToman)
    }

    @Test
    fun increasesDecreasesAndRemovesItems() {
        cart.add(customer, pizza)
        cart.add(customer, salad)

        val increased = cart.increase(customer, pizza.foodId, 2) as CartResult.Updated
        assertEquals(390_005L, increased.cart.totalToman)
        val decreased = cart.decrease(customer, pizza.foodId) as CartResult.Updated
        assertEquals(270_004L, decreased.cart.totalToman)
        val withoutPizza = cart.decrease(customer, pizza.foodId, 2) as CartResult.Updated
        assertEquals(30_002L, withoutPizza.cart.totalToman)

        val emptyCart = (cart.remove(customer, salad.foodId) as CartResult.Updated).cart
        assertTrue(emptyCart.items.isEmpty())
        assertNull(emptyCart.restaurantId)
        assertEquals(0L, emptyCart.totalToman)
        assertTrue(cart.add(customer, kebab) is CartResult.Updated)
    }

    @Test
    fun rejectsInvalidQuantitiesAndMissingItemsWithoutChangingCart() {
        val before = (cart.add(customer, pizza) as CartResult.Updated).cart

        assertRejected(CartRejection.INVALID_QUANTITY, cart.add(customer, salad, 0))
        assertRejected(CartRejection.INVALID_QUANTITY, cart.add(customer, salad, -1))
        assertRejected(CartRejection.INVALID_QUANTITY, cart.increase(customer, pizza.foodId, 0))
        assertRejected(CartRejection.INVALID_QUANTITY, cart.decrease(customer, pizza.foodId, -1))
        assertRejected(CartRejection.INVALID_QUANTITY, cart.decrease(customer, pizza.foodId, 2))
        assertRejected(CartRejection.ITEM_NOT_FOUND, cart.increase(customer, salad.foodId))
        assertRejected(CartRejection.ITEM_NOT_FOUND, cart.decrease(customer, salad.foodId))
        assertRejected(CartRejection.ITEM_NOT_FOUND, cart.remove(customer, salad.foodId))
        assertSame(before, cart.get(customer))
    }

    @Test
    fun rejectsUnavailableFoodAndNegativePrices() {
        assertRejected(CartRejection.FOOD_UNAVAILABLE, cart.add(customer, pizza.copy(isAvailable = false)))
        assertRejected(CartRejection.INVALID_PRICE, cart.add(customer, pizza.copy(priceToman = -1L)))
        assertTrue(cart.get(customer).items.isEmpty())
    }

    @Test
    fun requiresConfirmationToReplaceTheCartWithAnotherRestaurantsFood() {
        val before = (cart.add(customer, pizza) as CartResult.Updated).cart

        val request = cart.add(customer, kebab, quantity = 2) as CartResult.SwitchRequired
        assertEquals("restaurant-a", request.confirmation.fromRestaurantId)
        assertEquals("restaurant-b", request.confirmation.toRestaurantId)
        assertSame(before, cart.get(customer))

        val switched = cart.add(
            customer, kebab, quantity = 2, confirmedSwitch = request.confirmation,
        ) as CartResult.Updated
        assertEquals(listOf(kebab.foodId), switched.cart.items.map { it.foodId })
        assertEquals("restaurant-b", switched.cart.restaurantId)
        assertEquals(160_006L, switched.cart.totalToman)
        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(customer, kebab, quantity = 2, confirmedSwitch = request.confirmation),
        )
        assertSame(switched.cart, cart.get(customer))
    }

    @Test
    fun confirmationIsBoundToTheAccountTargetQuantityAndCartContents() {
        val before = (cart.add(customer, pizza) as CartResult.Updated).cart
        cart.add(otherCustomer, pizza)
        val request = cart.add(customer, kebab) as CartResult.SwitchRequired
        val confirmation = request.confirmation

        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(otherCustomer, kebab, confirmedSwitch = confirmation),
        )
        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(customer, kebab.copy(foodId = "rice"), confirmedSwitch = confirmation),
        )
        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(customer, kebab, quantity = 2, confirmedSwitch = confirmation),
        )
        assertRejected(
            CartRejection.FOOD_UNAVAILABLE,
            cart.add(customer, kebab.copy(isAvailable = false), confirmedSwitch = confirmation),
        )
        assertSame(before, cart.get(customer))

        val changed = (cart.increase(customer, pizza.foodId) as CartResult.Updated).cart
        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(customer, kebab, confirmedSwitch = confirmation),
        )
        assertSame(changed, cart.get(customer))
        assertEquals(120_001L, cart.get(otherCustomer).totalToman)
    }

    @Test
    fun confirmedSwitchUsesTheLatestSuppliedPrice() {
        cart.add(customer, pizza)
        val request = cart.add(customer, kebab) as CartResult.SwitchRequired

        val switched = cart.add(
            customer, kebab.copy(priceToman = 95_000L), confirmedSwitch = request.confirmation,
        ) as CartResult.Updated

        assertEquals(95_000L, switched.cart.totalToman)
        assertEquals(listOf(CartPriceChange("kebab", 80_003L, 95_000L)), switched.priceChanges)
    }

    @Test
    fun cannotReplayAConfirmationAfterRebuildingTheOriginalCart() {
        cart.add(customer, pizza)
        val request = cart.add(customer, kebab) as CartResult.SwitchRequired
        cart.add(customer, kebab, confirmedSwitch = request.confirmation)
        cart.remove(customer, kebab.foodId)
        val rebuilt = (cart.add(customer, pizza) as CartResult.Updated).cart

        assertRejected(
            CartRejection.STALE_SWITCH_CONFIRMATION,
            cart.add(customer, kebab, confirmedSwitch = request.confirmation),
        )
        assertSame(rebuilt, cart.get(customer))
    }

    @Test
    fun keepsOriginalCartIfConfirmedReplacementWouldOverflow() {
        val before = (cart.add(customer, pizza) as CartResult.Updated).cart
        val request = cart.add(customer, kebab, quantity = 2) as CartResult.SwitchRequired

        assertRejected(
            CartRejection.ARITHMETIC_OVERFLOW,
            cart.add(
                customer, kebab.copy(priceToman = Long.MAX_VALUE), quantity = 2,
                confirmedSwitch = request.confirmation,
            ),
        )
        assertSame(before, cart.get(customer))
    }

    @Test
    fun isolatesMutationsAndRefreshesByCustomer() {
        cart.add(customer, pizza, 2)
        assertTrue(cart.get(otherCustomer).items.isEmpty())
        val otherCart = (cart.add(otherCustomer, pizza) as CartResult.Updated).cart

        val refreshed = cart.refreshFoods(customer, listOf(pizza.copy(priceToman = 500L))) as CartResult.Updated
        assertEquals(1_000L, refreshed.cart.totalToman)
        cart.remove(customer, pizza.foodId)

        assertEquals(0L, cart.get(customer).totalToman)
        assertSame(otherCart, cart.get(otherCustomer))
        assertEquals(120_001L, otherCart.totalToman)
    }

    @Test
    fun refreshReportsPriceChangesAndKeepsUnavailableItemsOutOfTheTotal() {
        cart.add(customer, pizza, 2)
        cart.add(customer, salad, 2)

        val refreshed = cart.refreshFoods(customer, listOf(
            pizza.copy(priceToman = 130_003L),
            salad.copy(isAvailable = false),
        )) as CartResult.Updated

        assertEquals(listOf(CartPriceChange("pizza", 120_001L, 130_003L)), refreshed.priceChanges)
        assertFalse(refreshed.cart.items.single { it.foodId == "salad" }.isAvailable)
        assertEquals(260_006L, refreshed.cart.totalToman)
        assertRejected(CartRejection.FOOD_UNAVAILABLE, cart.increase(customer, salad.foodId))
        assertRejected(CartRejection.FOOD_UNAVAILABLE, cart.add(customer, salad.copy(isAvailable = false)))

        val reduced = cart.decrease(customer, salad.foodId) as CartResult.Updated
        assertEquals(1, reduced.cart.items.single { it.foodId == "salad" }.quantity)
        val restored = cart.refreshFoods(customer, listOf(salad)) as CartResult.Updated
        assertTrue(restored.cart.items.single { it.foodId == "salad" }.isAvailable)
        assertEquals(290_008L, restored.cart.totalToman)
        assertTrue(restored.priceChanges.isEmpty())
    }

    @Test
    fun partialRefreshIgnoresUnrelatedFoodAndRejectsInvalidUpdatesAtomically() {
        val before = (cart.add(customer, pizza) as CartResult.Updated).cart
        val partial = cart.refreshFoods(customer, listOf(
            salad.copy(isAvailable = false),
            pizza.copy(restaurantId = kebab.restaurantId, isAvailable = false),
        )) as CartResult.Updated
        assertEquals(before.items, partial.cart.items)

        cart.add(customer, salad)
        val beforeInvalidRefresh = cart.get(customer)
        assertRejected(CartRejection.INVALID_PRICE, cart.refreshFoods(customer, listOf(
            pizza.copy(priceToman = 1L),
            salad.copy(priceToman = -1L),
        )))
        assertSame(beforeInvalidRefresh, cart.get(customer))
    }

    @Test
    fun addingTheSameFoodUsesItsUpdatedPriceForAllUnits() {
        cart.add(customer, pizza)

        val updated = cart.add(customer, pizza.copy(priceToman = 130_003L)) as CartResult.Updated

        assertEquals(listOf(CartPriceChange("pizza", 120_001L, 130_003L)), updated.priceChanges)
        assertEquals(260_006L, updated.cart.totalToman)
    }

    @Test
    fun preventsQuantityOverflowForBothAddAndIncrease() {
        val freePizza = pizza.copy(priceToman = 0L)
        val before = (cart.add(customer, freePizza, Int.MAX_VALUE) as CartResult.Updated).cart

        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.add(customer, freePizza))
        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.increase(customer, freePizza.foodId))
        assertEquals(Int.MAX_VALUE, before.items.single().quantity)
        assertSame(before, cart.get(customer))
    }

    @Test
    fun preventsLineAndTotalOverflowWithoutRejectingTheExactLongLimit() {
        val expensivePizza = pizza.copy(priceToman = Long.MAX_VALUE)
        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.add(customer, expensivePizza, 2))
        assertTrue(cart.get(customer).items.isEmpty())

        val before = (cart.add(customer, expensivePizza) as CartResult.Updated).cart
        assertEquals(Long.MAX_VALUE, before.totalToman)
        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.increase(customer, pizza.foodId))
        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.add(customer, salad))
        assertSame(before, cart.get(customer))
    }

    @Test
    fun refreshKeepsCurrentPricesWhenTotalOverflowsAndReductionCanRecoverTheTotal() {
        cart.add(customer, pizza, 3)

        val latestMenu = listOf(pizza.copy(priceToman = Long.MAX_VALUE))
        val refreshed = cart.refreshFoods(customer, latestMenu) as CartResult.Updated
        assertEquals(Long.MAX_VALUE, refreshed.cart.items.single().unitPriceToman)
        assertNull(refreshed.cart.totalToman)
        assertRejected(CartRejection.ARITHMETIC_OVERFLOW, cart.increase(customer, pizza.foodId))

        val reduced = cart.decrease(customer, pizza.foodId) as CartResult.Updated
        assertNull(reduced.cart.totalToman)
        val recovered = cart.decrease(customer, pizza.foodId) as CartResult.Updated
        assertEquals(Long.MAX_VALUE, recovered.cart.totalToman)
    }

    private fun assertRejected(reason: CartRejection, result: CartResult) {
        assertEquals(CartResult.Rejected(reason), result)
    }

    private class FakeCartRepository : CartRepository {
        private val carts = mutableMapOf<CustomerId, Cart>()

        @Synchronized
        override fun get(customerId: CustomerId): Cart = carts[customerId] ?: Cart.empty()

        @Synchronized
        override fun update(customerId: CustomerId, change: (Cart) -> CartResult): CartResult {
            val result = change(get(customerId))
            if (result is CartResult.Updated) carts[customerId] = result.cart
            return result
        }
    }
}
