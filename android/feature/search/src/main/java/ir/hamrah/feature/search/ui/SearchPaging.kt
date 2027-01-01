package ir.hamrah.feature.search.ui

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchFailure
import ir.hamrah.feature.search.domain.SearchRepository
import ir.hamrah.feature.search.domain.SearchRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

private const val PAGE_SIZE = 20
internal const val SEARCH_DEBOUNCE_MS = 300L

internal class SearchPagingSource(
    private val repository: SearchRepository,
    private val request: SearchRequest,
) : PagingSource<Int, SearchResult>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, SearchResult> {
        val page = params.key ?: 1
        return try {
            val result = repository.search(request, page, PAGE_SIZE)
            currentCoroutineContext().ensureActive()
            LoadResult.Page(result.items, prevKey = null, nextKey = if (result.hasNext) page + 1 else null)
        } catch (failure: SearchFailure) {
            LoadResult.Error(failure)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, SearchResult>): Int? = null
}

internal data class SearchFeed(val request: SearchRequest, val pages: Flow<PagingData<SearchResult>>)

internal fun searchFeed(repository: SearchRepository, request: SearchRequest): SearchFeed = SearchFeed(request, flow {
    delay(SEARCH_DEBOUNCE_MS)
    emitAll(Pager(PagingConfig(pageSize = PAGE_SIZE, initialLoadSize = PAGE_SIZE, enablePlaceholders = false)) {
        SearchPagingSource(repository, request)
    }.flow)
})
