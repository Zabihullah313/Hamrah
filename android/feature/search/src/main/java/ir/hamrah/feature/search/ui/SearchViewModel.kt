package ir.hamrah.feature.search.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.domain.SearchHistory
import ir.hamrah.feature.search.domain.SearchHistoryFailure
import ir.hamrah.feature.search.domain.SearchRepository
import ir.hamrah.feature.search.domain.SearchRequest
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class SearchUiState(
    val customerId: String? = null,
    val query: String = "",
    val kind: SearchKind = SearchKind.FOOD,
    val feed: SearchFeed? = null,
    val history: List<SearchRequest> = emptyList(),
    val historyProblem: Boolean = false,
)

internal sealed interface SearchEvent {
    data class QueryChanged(val query: String) : SearchEvent
    data class KindChanged(val kind: SearchKind) : SearchEvent
    data class UseHistory(val request: SearchRequest) : SearchEvent
    data object Submit : SearchEvent
    data object RetryHistory : SearchEvent
}

@HiltViewModel
internal class SearchViewModel @Inject constructor(
    private val repository: SearchRepository,
    private val history: SearchHistory,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchUiState())
    val state = mutableState.asStateFlow()
    private var accountScope: CoroutineScope? = null
    private var historyJob: Job? = null

    fun enter(customerId: String?) {
        leave()
        if (customerId == null) return
        mutableState.value = SearchUiState(customerId = customerId)
        val context = viewModelScope.coroutineContext
        accountScope = CoroutineScope(context + SupervisorJob(context[Job]))
        observeHistory(customerId)
    }

    fun leave() {
        accountScope?.cancel()
        accountScope = null
        mutableState.value = SearchUiState()
    }

    fun onEvent(event: SearchEvent) {
        val current = mutableState.value
        val account = current.customerId ?: return
        when (event) {
            is SearchEvent.QueryChanged -> changeInput(event.query, current.kind)
            is SearchEvent.KindChanged -> changeInput(current.query, event.kind)
            is SearchEvent.UseHistory -> if (event.request in current.history) {
                changeInput(event.request.query, event.request.kind)
                record(account, event.request)
            }
            SearchEvent.Submit -> current.feed?.let { record(account, it.request) }
            SearchEvent.RetryHistory -> observeHistory(account)
        }
    }

    fun selectResult(feed: SearchFeed): Boolean {
        val current = mutableState.value
        val account = current.customerId ?: return false
        if (current.feed !== feed) return false
        record(account, feed.request)
        return true
    }

    private fun changeInput(query: String, kind: SearchKind) {
        val current = mutableState.value
        val request = SearchRequest.fromInput(query, kind)
        val feed = if (request == current.feed?.request) current.feed else request?.let { searchFeed(repository, it) }
        mutableState.value = current.copy(query = query, kind = kind, feed = feed)
    }

    private fun observeHistory(customerId: String) {
        historyJob?.cancel()
        historyJob = accountScope?.launch {
            try {
                history.recent(customerId).collect { entries ->
                    ensureActive()
                    mutableState.update { it.copy(history = entries, historyProblem = false) }
                }
            } catch (_: SearchHistoryFailure) {
                ensureActive()
                mutableState.update { it.copy(historyProblem = true) }
            }
        }
    }

    private fun record(customerId: String, request: SearchRequest) {
        accountScope?.launch {
            try {
                history.record(customerId, request)
            } catch (_: SearchHistoryFailure) {
                ensureActive()
                mutableState.update { it.copy(historyProblem = true) }
            }
        }
    }
}
