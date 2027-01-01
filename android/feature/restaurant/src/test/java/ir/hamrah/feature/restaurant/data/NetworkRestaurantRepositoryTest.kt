package ir.hamrah.feature.restaurant.data

import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import java.util.Optional
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class NetworkRestaurantRepositoryTest {
    @Test
    fun missingAuthenticatedTransportReportsUnavailableInsteadOfReturningSampleData() = runBlocking {
        val repository = NetworkRestaurantRepository(Optional.empty())

        try {
            repository.getRestaurant()
            fail("Expected the restaurant service to be unavailable")
        } catch (failure: RestaurantFailure) {
            assertEquals(RestaurantProblem.INTEGRATION_UNAVAILABLE, failure.problem)
        }
    }
}
