package ir.hamrah.feature.search.ui

import androidx.paging.PagingSource
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchPage
import ir.hamrah.feature.search.domain.SearchRepository
import ir.hamrah.feature.search.domain.SearchRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchPagingTest {
    @Test
    fun foodAndRestaurantRequestsUseSeparatePagedQueries() = runBlocking {
        val calls = mutableListOf<Triple<SearchRequest, Int, Int>>()
        val repository = object : SearchRepository {
            override suspend fun search(request: SearchRequest, page: Int, size: Int): SearchPage {
                calls += Triple(request, page, size)
                return SearchPage(emptyList<SearchResult>(), hasNext = page == 1)
            }
        }
        val food = SearchRequest("pizza", SearchKind.FOOD)
        val restaurant = SearchRequest("kitchen", SearchKind.RESTAURANT)
        val source = SearchPagingSource(repository, food)
        val first = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
        val last = source.load(PagingSource.LoadParams.Append(first.nextKey!!, 20, false)) as PagingSource.LoadResult.Page
        val other = SearchPagingSource(repository, restaurant).load(
            PagingSource.LoadParams.Refresh(null, 20, false),
        ) as PagingSource.LoadResult.Page

        assertNull(last.nextKey)
        assertEquals(emptyList<SearchResult>(), other.data)
        assertEquals(listOf(Triple(food, 1, 20), Triple(food, 2, 20), Triple(restaurant, 1, 20)), calls)
    }
}
