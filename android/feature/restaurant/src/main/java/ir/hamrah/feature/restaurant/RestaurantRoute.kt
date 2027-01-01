package ir.hamrah.feature.restaurant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hamrah.core.session.Role
import ir.hamrah.core.session.Session
import ir.hamrah.feature.restaurant.data.restaurantConnectivity
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import ir.hamrah.feature.restaurant.ui.RestaurantScreen
import ir.hamrah.feature.restaurant.ui.RestaurantUiState
import ir.hamrah.feature.restaurant.ui.RestaurantViewModel

@Composable
fun RestaurantRoute() = RestaurantRoute(session = null)

/** The host supplies the verified session and updates it on logout or account changes. */
@Composable
fun RestaurantRoute(session: Session?) {
    val accountId = session?.takeIf { it.role == Role.RESTAURANT }?.userId?.takeIf(String::isNotBlank)
    // The @AndroidEntryPoint host supplies Hilt's default ViewModel factory.
    val model: RestaurantViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model, accountId) {
        model.enter(accountId)
        onDispose(model::leave)
    }
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context, model, accountId) {
        if (accountId != null) {
            var wasOnline: Boolean? = null
            restaurantConnectivity(context).collect { online ->
                if (online && wasOnline == false) model.onConnectivityRestored()
                wasOnline = online
            }
        }
    }
    val visible = when {
        accountId == null -> RestaurantUiState(problem = RestaurantProblem.UNAUTHORIZED)
        state.accountId != accountId -> RestaurantUiState(accountId = accountId, busy = true)
        else -> state
    }
    RestaurantScreen(visible) { event ->
        if (accountId != null && model.state.value.accountId == accountId) model.onEvent(event)
    }
}
