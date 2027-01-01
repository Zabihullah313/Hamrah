package ir.hamrah.feature.search.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.domain.SearchRequest
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSearchHistoryTest {
    @Test
    fun historyPersistsWithoutNetworkingAndIsIsolatedAcrossCustomers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "history-test-${UUID.randomUUID()}.db"
        val food = SearchRequest("سوپ", SearchKind.FOOD)
        val restaurant = SearchRequest("سوپ", SearchKind.RESTAURANT)
        val other = SearchRequest("pizza", SearchKind.FOOD)
        try {
            Room.databaseBuilder(context, SearchHistoryDatabase::class.java, databaseName).build().useHistory { history ->
                history.record("customer-a", food)
                history.record("customer-a", restaurant)
                history.record("customer-b", other)
                history.record("customer-a", food)
            }
            Room.databaseBuilder(context, SearchHistoryDatabase::class.java, databaseName).build().useHistory { history ->
                assertEquals(listOf(food, restaurant), history.recent("customer-a").first())
                assertEquals(listOf(other), history.recent("customer-b").first())
                assertTrue(history.recent("unknown-customer").first().isEmpty())
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
        Unit
    }

    @Test
    fun pruningRecentSearchesCannotRemoveAnotherCustomersHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Room.inMemoryDatabaseBuilder(context, SearchHistoryDatabase::class.java).build().useHistory { history ->
            val saved = SearchRequest("other-account", SearchKind.RESTAURANT)
            history.record("customer-b", saved)
            val requests = (1..25).map { SearchRequest("food-$it", SearchKind.FOOD) }
            requests.forEach { history.record("customer-a", it) }

            assertEquals(requests.takeLast(20).reversed(), history.recent("customer-a").first())
            assertEquals(listOf(saved), history.recent("customer-b").first())
        }
    }

    private inline fun SearchHistoryDatabase.useHistory(test: (RoomSearchHistory) -> Unit) {
        try {
            test(RoomSearchHistory(this))
        } finally {
            close()
        }
    }
}
