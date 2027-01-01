package ir.hamrah.feature.cart

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hamrah.core.session.Role
import ir.hamrah.core.session.Session
import ir.hamrah.feature.cart.data.cartConnectivity
import ir.hamrah.feature.cart.domain.CustomerId
import ir.hamrah.feature.cart.ui.CartEvent
import ir.hamrah.feature.cart.ui.CartScreen
import ir.hamrah.feature.cart.ui.CartUiState
import ir.hamrah.feature.cart.ui.CartViewModel

@Composable
fun CartRoute() = CartRoute(session = null)

/** The navigation host supplies its current verified session and clears consumed add requests. */
@Composable
fun CartRoute(
    session: Session?,
    addRequest: CartAddRequest? = null,
    onAddConsumed: (CartAddRequest) -> Unit = {},
    onBrowse: (() -> Unit)? = null,
) {
    val customer = session?.takeIf { it.role == Role.CUSTOMER }?.userId
        ?.takeIf(String::isNotBlank)?.let(::CustomerId)
    val model: CartViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model, customer) {
        model.enter(customer)
        onDispose(model::leave)
    }
    LaunchedEffect(model, customer, addRequest) {
        if (addRequest != null && addRequest.customerId == customer?.value && model.offer(addRequest)) {
            onAddConsumed(addRequest)
        }
    }
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context, model, customer) {
        if (customer != null) {
            var wasOnline: Boolean? = null
            cartConnectivity(context).collect { online ->
                if (online && wasOnline == false) model.onEvent(CartEvent.ConnectivityRestored)
                wasOnline = online
            }
        }
    }
    val visible = state.takeIf { it.customerId == customer } ?: CartUiState(customerId = customer, busy = true)
    CartScreen(visible, { event ->
        if (customer != null && model.state.value.customerId == customer) model.onEvent(event)
    }, onBrowse)
}
