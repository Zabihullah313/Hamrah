package ir.hamrah.feature.search.ui

import androidx.paging.LoadState
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchFailure
import ir.hamrah.feature.search.domain.SearchHistory
import ir.hamrah.feature.search.domain.SearchPage
import ir.hamrah.feature.search.domain.SearchProblem
import ir.hamrah.feature.search.domain.SearchRepository
import ir.hamrah.feature.search.domain.SearchRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @Test
    fun rapidQueryChangesDebounceAndCancelAnInFlightSearch() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingRepository()
        val model = SearchViewModel(repository, MemoryHistory())
        var visible = ResultsPresenter()
        val collector = backgroundScope.launch {
            model.state.map { it.feed }.distinctUntilChanged().collectLatest { feed ->
                val presenter = ResultsPresenter()
                visible = presenter
                feed?.pages?.collectLatest(presenter::collectFrom)
            }
        }
        try {
            model.enter("customer-a")
            model.onEvent(SearchEvent.QueryChanged("pi"))
            advanceTimeBy(100)
            model.onEvent(SearchEvent.QueryChanged("pizza"))
            val pizzaFeed = checkNotNull(model.state.value.feed)
            advanceTimeBy(SEARCH_DEBOUNCE_MS)
            runCurrent()
            assertEquals(listOf("pizza"), repository.started)

            model.onEvent(SearchEvent.QueryChanged("kebab"))
            assertFalse(model.selectResult(pizzaFeed))
            assertEquals("kebab", model.state.value.feed?.request?.query)
            advanceTimeBy(SEARCH_DEBOUNCE_MS)
            runCurrent()

            assertTrue(repository.pizzaCancelled)
            assertEquals(listOf("pizza", "kebab"), repository.started)
            assertEquals(listOf("kebab"), visible.snapshot().items.map { it.name })
        } finally {
            collector.cancel()
            model.leave()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun anEmptyPageDoesNotPublishResultsFromAPreviousQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingRepository()
        val feed = searchFeed(repository, SearchRequest("no match", SearchKind.RESTAURANT))
        val presenter = ResultsPresenter()
        val collection = backgroundScope.launch { feed.pages.collectLatest(presenter::collectFrom) }
        try {
            advanceTimeBy(SEARCH_DEBOUNCE_MS)
            runCurrent()
            assertTrue(presenter.loadStateFlow.value?.refresh is LoadState.NotLoading)
            assertTrue(presenter.snapshot().items.isEmpty())
            assertEquals(listOf("no match"), repository.started)
        } finally {
            collection.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedNetworkSearchDoesNotPreventSavingOrReadingAccountHistory() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val history = MemoryHistory()
        val model = SearchViewModel(RecordingRepository(), history)
        try {
            model.enter("customer-a")
            model.onEvent(SearchEvent.QueryChanged("soup"))
            model.onEvent(SearchEvent.Submit)
            val offlineFeed = checkNotNull(model.state.value.feed)
            val presenter = ResultsPresenter()
            val collection = backgroundScope.launch { offlineFeed.pages.collectLatest(presenter::collectFrom) }
            advanceTimeBy(SEARCH_DEBOUNCE_MS)
            runCurrent()
            val error = presenter.loadStateFlow.value?.refresh as LoadState.Error
            assertEquals(SearchProblem.OFFLINE, (error.error as SearchFailure).problem)
            collection.cancel()
            assertEquals(listOf(SearchRequest("soup", SearchKind.FOOD)), model.state.value.history)

            model.enter("customer-b")
            runCurrent()
            assertFalse(model.selectResult(offlineFeed))
            model.onEvent(SearchEvent.UseHistory(SearchRequest("soup", SearchKind.FOOD)))
            runCurrent()
            assertTrue(model.state.value.history.isEmpty())
            assertNull(model.state.value.feed)
            model.onEvent(SearchEvent.QueryChanged("restaurant b"))
            model.onEvent(SearchEvent.KindChanged(SearchKind.RESTAURANT))
            model.onEvent(SearchEvent.Submit)
            runCurrent()
            assertEquals(listOf(SearchRequest("restaurant b", SearchKind.RESTAURANT)), model.state.value.history)

            model.enter("customer-a")
            runCurrent()
            assertEquals(listOf(SearchRequest("soup", SearchKind.FOOD)), model.state.value.history)
        } finally {
            model.leave()
            Dispatchers.resetMain()
        }
    }

    private class ResultsPresenter : PagingDataPresenter<SearchResult>() {
        override suspend fun presentPagingDataEvent(event: PagingDataEvent<SearchResult>) = Unit
    }

    private class RecordingRepository : SearchRepository {
        val started = mutableListOf<String>()
        var pizzaCancelled = false

        override suspend fun search(request: SearchRequest, page: Int, size: Int): SearchPage {
            started.add(request.query)
            return when (request.query) {
                "pizza" -> try {
                    awaitCancellation()
                } finally {
                    pizzaCancelled = true
                }
                "kebab" -> SearchPage(listOf(SearchResult.Food("food-b", "kebab", "restaurant", 45_000, true)), false)
                "soup" -> throw SearchFailure(SearchProblem.OFFLINE)
                else -> SearchPage(emptyList(), false)
            }
        }
    }

    private class MemoryHistory : SearchHistory {
        private val byCustomer = mutableMapOf<String, MutableStateFlow<List<SearchRequest>>>()

        override fun recent(customerId: String) =
            byCustomer.getOrPut(customerId) { MutableStateFlow(emptyList()) }

        override suspend fun record(customerId: String, request: SearchRequest) {
            val stored = recent(customerId)
            stored.value = listOf(request) + stored.value.filterNot { it == request }
        }
    }
}
