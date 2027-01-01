package ir.hamrah.feature.search.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import ir.hamrah.core.designsystem.Space
import ir.hamrah.feature.search.R
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchFailure
import ir.hamrah.feature.search.domain.SearchProblem

@Composable
internal fun SearchScreen(
    state: SearchUiState,
    onEvent: (SearchEvent) -> Unit,
    onOpenResult: ((SearchResult, SearchFeed) -> Unit)?,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.padding(Space.page), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            Text(stringResource(R.string.search_title), style = MaterialTheme.typography.headlineMedium)
            if (state.customerId == null) {
                Text(stringResource(R.string.search_sign_in))
            } else {
                val focus = LocalFocusManager.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = state.query,
                        onValueChange = { onEvent(SearchEvent.QueryChanged(it)) },
                        label = { Text(stringResource(R.string.search_query)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            onEvent(SearchEvent.Submit)
                            focus.clearFocus()
                        }),
                    )
                    TextButton(enabled = state.feed != null, onClick = {
                        onEvent(SearchEvent.Submit)
                        focus.clearFocus()
                    }) { Text(stringResource(R.string.search_submit)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                    SearchKind.entries.forEach { kind ->
                        FilterChip(
                            selected = state.kind == kind,
                            onClick = { onEvent(SearchEvent.KindChanged(kind)) },
                            label = { Text(stringResource(kind.label())) },
                        )
                    }
                }
            }
        }
        if (state.customerId != null) {
            // Keep the input composed; replace only the result collector when the query or type changes.
            key(state.feed) {
                val feed = state.feed
                val results = feed?.pages?.collectAsLazyPagingItems()
                SearchResults(state, results, onEvent, onOpenResult)
            }
        }
    }
}

@Composable
private fun SearchResults(
    state: SearchUiState,
    results: LazyPagingItems<SearchResult>?,
    onEvent: (SearchEvent) -> Unit,
    onOpenResult: ((SearchResult, SearchFeed) -> Unit)?,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = Space.page),
        verticalArrangement = Arrangement.spacedBy(Space.gap),
    ) {
        val feed = state.feed
        if (feed != null && results != null) {
            val refresh = results.loadState.refresh
            val append = results.loadState.append
            val failure = (refresh as? LoadState.Error) ?: (append as? LoadState.Error)
            items(results.itemCount, key = results.itemKey { it.id }) { index ->
                results[index]?.let { result ->
                    val open = onOpenResult?.let { callback -> { callback(result, feed) } }
                    SearchResultCard(result, open)
                }
            }
            when {
                failure != null -> item {
                    val problem = (failure.error as? SearchFailure)?.problem ?: SearchProblem.REQUEST_FAILED
                    Text(stringResource(problem.message()), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = results::retry) { Text(stringResource(R.string.search_retry)) }
                }
                refresh is LoadState.Loading || append is LoadState.Loading -> item {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.search_loading))
                }
                results.itemCount == 0 -> item { Text(stringResource(R.string.search_no_results)) }
            }
            if (failure != null) history(state, onEvent)
        } else {
            history(state, onEvent)
        }
    }
}

private fun LazyListScope.history(state: SearchUiState, onEvent: (SearchEvent) -> Unit) {
    item { Text(stringResource(R.string.search_recent), style = MaterialTheme.typography.titleLarge) }
    if (state.historyProblem) {
        item {
            Text(stringResource(R.string.search_history_failed), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { onEvent(SearchEvent.RetryHistory) }) {
                Text(stringResource(R.string.search_retry))
            }
        }
    } else if (state.history.isEmpty()) {
        item { Text(stringResource(R.string.search_history_empty)) }
    }
    items(state.history, key = { "history:${it.kind}:${it.query}" }) { request ->
        Card(
            onClick = { onEvent(SearchEvent.UseHistory(request)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(Space.gap)) {
                Text(request.query, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(request.kind.label()), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SearchResultCard(result: SearchResult, onOpen: (() -> Unit)?) {
    val modifier = Modifier.fillMaxWidth()
    Card(if (onOpen == null) modifier else modifier.clickable(onClick = onOpen)) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            Text(result.name, style = MaterialTheme.typography.titleMedium)
            when (result) {
                is SearchResult.Food -> {
                    Text(stringResource(R.string.search_price_value, result.priceToman))
                    Text(stringResource(if (result.isAvailable) R.string.search_available else R.string.search_unavailable))
                }
                is SearchResult.Restaurant ->
                    Text(stringResource(if (result.isOpen) R.string.search_open else R.string.search_closed))
            }
        }
    }
}

private fun SearchKind.label(): Int = when (this) {
    SearchKind.FOOD -> R.string.search_food
    SearchKind.RESTAURANT -> R.string.search_restaurants
}

private fun SearchProblem.message(): Int = when (this) {
    SearchProblem.OFFLINE -> R.string.search_offline
    SearchProblem.SIGN_IN -> R.string.search_sign_in
    SearchProblem.UNAVAILABLE -> R.string.search_service_unavailable
    SearchProblem.REQUEST_FAILED -> R.string.search_request_failed
}
