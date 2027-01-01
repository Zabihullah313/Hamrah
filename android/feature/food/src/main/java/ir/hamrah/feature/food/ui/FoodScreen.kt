package ir.hamrah.feature.food.ui

import androidx.annotation.StringRes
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import ir.hamrah.core.designsystem.Space
import ir.hamrah.feature.food.R
import ir.hamrah.feature.food.domain.BrowseFailure
import ir.hamrah.feature.food.domain.BrowseProblem

@Composable
internal fun FoodScreen(
    state: FoodUiState,
    onEvent: (FoodEvent) -> Unit,
    onAdd: ((VersionedFood) -> Unit)?,
) {
    val destination = state.destination
    val menu = state.menu
    when {
        state.customerId == null -> Column(
            Modifier.safeDrawingPadding().padding(Space.page),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Text(stringResource(R.string.food_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.food_sign_in))
        }
        destination != null && menu != null -> key(menu) {
            val items = menu.collectAsLazyPagingItems()
            val error = items.failure()
            LaunchedEffect(menu, error) {
                if (error?.problem == BrowseProblem.MENU_CHANGED) onEvent(FoodEvent.NewMenuVersion(menu))
            }
            LazyColumn(
                Modifier.fillMaxSize().safeDrawingPadding(),
                contentPadding = PaddingValues(Space.page),
                verticalArrangement = Arrangement.spacedBy(Space.gap),
            ) {
                item {
                    TextButton(onClick = { onEvent(FoodEvent.BackToRestaurants) }) {
                        Text(stringResource(R.string.food_back_to_restaurants))
                    }
                    val details = destination.details?.takeIf { it.id == destination.restaurantId }
                    Text(details?.name ?: stringResource(R.string.food_menu), style = MaterialTheme.typography.headlineMedium)
                    if (details != null) {
                        RestaurantStatus(details.isOpen)
                        Text(stringResource(R.string.food_menu), style = MaterialTheme.typography.titleLarge)
                    }
                }
                items(items.itemCount, key = items.itemKey { it.food.id }) { index ->
                    val item = items[index] ?: return@items
                    MenuCard(item, onAdd.takeIf { error == null })
                }
                pagingStatus(items, R.string.food_empty_menu)
            }
        }
        else -> key(state.restaurants) {
            val restaurants = state.restaurants?.collectAsLazyPagingItems()
            LazyColumn(
                Modifier.fillMaxSize().safeDrawingPadding(),
                contentPadding = PaddingValues(Space.page),
                verticalArrangement = Arrangement.spacedBy(Space.gap),
            ) {
                item {
                    Text(stringResource(R.string.food_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.food_browse_hint))
                }
                if (restaurants != null) {
                    items(restaurants.itemCount, key = restaurants.itemKey { it.id }) { index ->
                        val restaurant = restaurants[index] ?: return@items
                        Card(
                            onClick = { onEvent(FoodEvent.OpenRestaurant(restaurant)) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
                                Text(restaurant.name, style = MaterialTheme.typography.titleLarge)
                                RestaurantStatus(restaurant.isOpen)
                            }
                        }
                    }
                    pagingStatus(restaurants, R.string.food_empty_restaurants)
                } else {
                    item { Loading() }
                }
            }
        }
    }
}

@Composable
private fun RestaurantStatus(open: Boolean) {
    Text(
        stringResource(if (open) R.string.food_open else R.string.food_closed),
        color = if (open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MenuCard(item: VersionedFood, onAdd: ((VersionedFood) -> Unit)?) {
    val food = item.food
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            Text(food.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.food_price_value, food.priceToman), style = MaterialTheme.typography.bodyLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(if (food.isAvailable) R.string.food_available else R.string.food_unavailable),
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { onAdd?.invoke(item) }, enabled = food.isAvailable && onAdd != null) {
                    Text(stringResource(R.string.food_add_to_cart))
                }
            }
        }
    }
}

private fun <T : Any> LazyListScope.pagingStatus(items: LazyPagingItems<T>, @StringRes empty: Int) {
    val refresh = items.loadState.refresh
    val append = items.loadState.append
    val error = (refresh as? LoadState.Error) ?: (append as? LoadState.Error)
    when {
        error != null -> item {
            val problem = (error.error as? BrowseFailure)?.problem ?: BrowseProblem.REQUEST_FAILED
            Text(stringResource(problem.message()), color = MaterialTheme.colorScheme.error)
            if (problem != BrowseProblem.MENU_CHANGED) {
                OutlinedButton(onClick = items::retry) { Text(stringResource(R.string.food_retry)) }
            }
        }
        refresh is LoadState.Loading || append is LoadState.Loading -> item { Loading() }
        items.itemCount == 0 -> item { Text(stringResource(empty)) }
    }
}

@Composable
private fun Loading() {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(stringResource(R.string.food_loading))
}

private fun LazyPagingItems<VersionedFood>.failure(): BrowseFailure? {
    val load = (loadState.refresh as? LoadState.Error) ?: (loadState.append as? LoadState.Error)
    return load?.error as? BrowseFailure
}

@StringRes
private fun BrowseProblem.message(): Int = when (this) {
    BrowseProblem.OFFLINE -> R.string.food_offline
    BrowseProblem.SIGN_IN -> R.string.food_sign_in
    BrowseProblem.NOT_FOUND -> R.string.food_not_found
    BrowseProblem.UNAVAILABLE -> R.string.food_service_unavailable
    BrowseProblem.STALE_MENU -> R.string.food_stale_menu
    BrowseProblem.MENU_CHANGED -> R.string.food_menu_changed
    BrowseProblem.REQUEST_FAILED -> R.string.food_request_failed
}
