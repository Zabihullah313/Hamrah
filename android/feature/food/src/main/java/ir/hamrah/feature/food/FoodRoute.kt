package ir.hamrah.feature.food

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hamrah.core.session.Role
import ir.hamrah.core.session.Session
import ir.hamrah.feature.food.data.validatedConnectivity
import ir.hamrah.feature.food.ui.FoodEvent
import ir.hamrah.feature.food.ui.FoodScreen
import ir.hamrah.feature.food.ui.FoodUiState
import ir.hamrah.feature.food.ui.FoodViewModel
import ir.hamrah.feature.food.ui.VersionedFood

@Composable
fun FoodRoute() = FoodRoute(session = null)

/** The navigator passes the current verified session and updates it on account changes. */
@Composable
fun FoodRoute(
    session: Session?,
    destination: FoodDestination? = null,
    onAddToCart: ((FoodCartSelection) -> Unit)? = null,
) {
    val customerId = session?.takeIf { it.role == Role.CUSTOMER }?.userId?.takeIf(String::isNotBlank)
    val model: FoodViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model, customerId, destination) {
        model.enter(customerId, destination)
        onDispose(model::leave)
    }
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context, model, customerId) {
        if (customerId != null) {
            var onlineBefore: Boolean? = null
            validatedConnectivity(context).collect { online ->
                if (online && onlineBefore == false) model.onEvent(FoodEvent.ConnectivityRestored)
                onlineBefore = online
            }
        }
    }
    val visible = state.takeIf { it.customerId == customerId } ?: FoodUiState(customerId)
    BackHandler(enabled = visible.destination != null) { model.onEvent(FoodEvent.BackToRestaurants) }
    val add = onAddToCart?.let { callback ->
        { food: VersionedFood ->
            visible.menu?.let { model.cartSelection(food, it) }
                ?.takeIf { it.customerId == customerId }
                ?.let(callback)
            Unit
        }
    }
    FoodScreen(visible, { event ->
        if (customerId != null && model.state.value.customerId == customerId) model.onEvent(event)
    }, add)
}
