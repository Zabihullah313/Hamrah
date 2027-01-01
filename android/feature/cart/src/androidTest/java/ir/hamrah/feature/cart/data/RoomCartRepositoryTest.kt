package ir.hamrah.feature.cart.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartResult
import ir.hamrah.feature.cart.domain.CartUseCase
import ir.hamrah.feature.cart.domain.CustomerId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCartRepositoryTest {
    private val customer = CustomerId("first-customer")
    private val other = CustomerId("second-customer")
    private val pizza = CartFood("pizza", "restaurant-a", 123_001, true, "Pizza", 7)
    private val salad = CartFood("salad", "restaurant-a", 25_001, true, "Salad", 7)
    private val kebab = CartFood("kebab", "restaurant-b", 80_001, true, "Kebab", 3)

    @Test
    fun reopensCartsWithQuantitiesPricesNamesAvailabilityAndSeparateAccounts() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "cart-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, CartDatabase::class.java, databaseName).build()
        try {
            val saved = open().useCart { cart ->
                cart.add(customer, pizza, 2)
                cart.add(customer, salad)
                cart.add(other, kebab)
                cart.refreshMenu(customer, "restaurant-a", 8, setOf("pizza", "salad"), listOf(pizza.copy(priceToman = 124_002)))
                cart.get(customer)
            }
            open().useCart { cart ->
                val restored = cart.get(customer)
                assertEquals(saved.revision, restored.revision)
                assertEquals(saved.items, restored.items)
                assertEquals(8L, restored.menuVersion)
                assertEquals("Pizza", restored.items.first().name)
                assertEquals(2, restored.items.first().quantity)
                assertFalse(restored.items.last().isAvailable)
                assertEquals(248_004L, restored.totalToman)
                assertEquals("Kebab", cart.get(other).items.single().name)
                cart.remove(customer, pizza.foodId)
                cart.remove(customer, salad.foodId)
                assertTrue(cart.get(customer).items.isEmpty())
                assertEquals(80_001L, cart.get(other).totalToman)
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
        Unit
    }

    @Test
    fun confirmationAndConcurrentEditsUseTheStoredRevisionAndAtomicTransactions() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Room.inMemoryDatabaseBuilder(context, CartDatabase::class.java).build().useCart { cart ->
            cart.add(customer, pizza)
            val switch = cart.add(customer, kebab) as CartResult.SwitchRequired
            assertEquals("restaurant-a", cart.get(customer).restaurantId)
            val confirmed = cart.add(customer, kebab, confirmedSwitch = switch.confirmation) as CartResult.Updated
            assertEquals("restaurant-b", confirmed.cart.restaurantId)

            val changes = (1..15).map { async { cart.increase(customer, kebab.foodId) } }.awaitAll()
            assertTrue(changes.all { it is CartResult.Updated })
            assertEquals(16, cart.get(customer).items.single().quantity)
        }
    }

    private inline fun <T> CartDatabase.useCart(test: (CartUseCase) -> T): T = try {
        test(CartUseCase(RoomCartRepository(this)))
    } finally {
        close()
    }
}
