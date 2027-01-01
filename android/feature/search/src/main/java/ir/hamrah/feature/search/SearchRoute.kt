package ir.hamrah.feature.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hamrah.core.session.Role
import ir.hamrah.core.session.Session
import ir.hamrah.feature.search.ui.SearchFeed
import ir.hamrah.feature.search.ui.SearchScreen
import ir.hamrah.feature.search.ui.SearchUiState
import ir.hamrah.feature.search.ui.SearchViewModel

@Composable
fun SearchRoute() = SearchRoute(session = null)

/** The navigator passes the active verified session and routes a result to the appropriate menu. */
@Composable
fun SearchRoute(session: Session?, onOpenResult: ((SearchResult) -> Unit)? = null) {
    val customerId = session?.takeIf { it.role == Role.CUSTOMER }?.userId?.takeIf(String::isNotBlank)
    val model: SearchViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model, customerId) {
        model.enter(customerId)
        onDispose(model::leave)
    }
    val visible = state.takeIf { it.customerId == customerId } ?: SearchUiState(customerId)
    val open = onOpenResult?.let { callback ->
        { result: SearchResult, feed: SearchFeed ->
            if (model.selectResult(feed)) callback(result)
        }
    }
    SearchScreen(visible, { event ->
        if (customerId != null && model.state.value.customerId == customerId) model.onEvent(event)
    }, open)
}
