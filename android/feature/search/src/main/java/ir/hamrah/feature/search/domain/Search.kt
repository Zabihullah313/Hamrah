package ir.hamrah.feature.search.domain

import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import kotlinx.coroutines.flow.Flow

internal data class SearchRequest(val query: String, val kind: SearchKind) {
    companion object {
        fun fromInput(query: String, kind: SearchKind): SearchRequest? =
            query.trim().takeIf(String::isNotEmpty)?.let { SearchRequest(it, kind) }
    }
}

internal data class SearchPage(val items: List<SearchResult>, val hasNext: Boolean)

internal enum class SearchProblem { OFFLINE, SIGN_IN, UNAVAILABLE, REQUEST_FAILED }
internal class SearchFailure(val problem: SearchProblem) : Exception()
internal class SearchHistoryFailure(cause: Throwable) : Exception(cause)

internal interface SearchRepository {
    suspend fun search(request: SearchRequest, page: Int, size: Int): SearchPage
}

internal interface SearchHistory {
    fun recent(customerId: String): Flow<List<SearchRequest>>
    suspend fun record(customerId: String, request: SearchRequest)
}
