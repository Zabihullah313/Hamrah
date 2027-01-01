package ir.hamrah.feature.cart.data

import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartMenuFailure
import ir.hamrah.feature.cart.domain.CartMenuProblem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class CartMenuLookupTest {
    private val pizza = CartFood("pizza", "restaurant", 30_001, true)
    private val kebab = CartFood("kebab", "restaurant", 42_001, true)

    @Test
    fun pagedLookupOnlyMarksAnIdMissingAfterCheckingTheFinalPage() = runBlocking {
        val requested = mutableListOf<Int>()
        val snapshot = lookupMenu(setOf("pizza", "deleted"), 7) { page ->
            requested += page
            if (page == 1) CartMenuPage(7, listOf(pizza), true) else CartMenuPage(7, listOf(kebab), false)
        }
        assertEquals(listOf(1, 2), requested)
        assertEquals(listOf(pizza), snapshot.foods)
        assertEquals(7L, snapshot.version)
    }

    @Test
    fun menuLookupDoesNotReturnPartialDataFromDifferentVersions() = runBlocking {
        try {
            lookupMenu(setOf("pizza", "kebab"), 7) { page ->
                if (page == 1) CartMenuPage(7, listOf(pizza), true) else CartMenuPage(8, listOf(kebab), false)
            }
            fail("Expected the mixed menu to be rejected")
        } catch (failure: CartMenuFailure) {
            assertEquals(CartMenuProblem.VERSION_CHANGED, failure.problem)
        }
    }
}
