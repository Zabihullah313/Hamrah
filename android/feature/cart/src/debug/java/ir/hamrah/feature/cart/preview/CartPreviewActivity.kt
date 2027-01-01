package ir.hamrah.feature.cart.preview

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import ir.hamrah.core.designsystem.HamrahTheme
import ir.hamrah.core.designsystem.Space
import ir.hamrah.feature.cart.CartAddRequest
import ir.hamrah.feature.cart.R
import ir.hamrah.feature.cart.data.CartDatabase
import ir.hamrah.feature.cart.data.RoomCartRepository
import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartMenu
import ir.hamrah.feature.cart.domain.CartMenuFailure
import ir.hamrah.feature.cart.domain.CartMenuProblem
import ir.hamrah.feature.cart.domain.CartMenuSnapshot
import ir.hamrah.feature.cart.domain.CartUseCase
import ir.hamrah.feature.cart.domain.CustomerId
import ir.hamrah.feature.cart.ui.CartEvent
import ir.hamrah.feature.cart.ui.CartScreen
import ir.hamrah.feature.cart.ui.CartUiState
import ir.hamrah.feature.cart.ui.CartViewModel
import kotlinx.coroutines.Dispatchers

/** Explicitly launched debug preview; uses a different database and no real session. */
class CartPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val menu = PreviewMenu(applicationContext)
        setContent {
            val model: CartViewModel = viewModel {
                val database = Room.databaseBuilder(
                    applicationContext, CartDatabase::class.java, "hamrah-cart-preview.db",
                ).build()
                CartViewModel(CartUseCase(RoomCartRepository(database)), menu, Dispatchers.IO)
            }
            HamrahTheme { Surface { PreviewCart(model, menu) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewCart(model: CartViewModel, menu: PreviewMenu) {
    var secondAccount by rememberSaveable { mutableStateOf(false) }
    val customer = CustomerId(if (secondAccount) "preview-customer-b" else "preview-customer-a")
    val state by model.state.collectAsStateWithLifecycle()
    val visible = state.takeIf { it.customerId == customer } ?: CartUiState(customerId = customer, busy = true)
    DisposableEffect(customer, model) {
        model.enter(customer)
        onDispose(model::leave)
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        FlowRow(
            modifier = Modifier.padding(horizontal = Space.page),
            horizontalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            FilterChip(!secondAccount, { secondAccount = false }, { Text(stringResource(R.string.cart_preview_account_a)) })
            FilterChip(secondAccount, { secondAccount = true }, { Text(stringResource(R.string.cart_preview_account_b)) })
            OutlinedButton(enabled = !visible.busy, onClick = {
                model.offer(CartAddRequest(customer.value, "preview-restaurant-a", "preview-pizza"))
            }) { Text(stringResource(R.string.cart_preview_add_pizza)) }
            OutlinedButton(enabled = !visible.busy, onClick = {
                model.offer(CartAddRequest(customer.value, "preview-restaurant-b", "preview-kebab"))
            }) { Text(stringResource(R.string.cart_preview_add_kebab)) }
            TextButton(enabled = !visible.busy, onClick = {
                menu.togglePrice()
                model.onEvent(CartEvent.Retry)
            }) { Text(stringResource(R.string.cart_preview_reprice)) }
            TextButton(enabled = !visible.busy, onClick = {
                menu.toggleAvailability()
                model.onEvent(CartEvent.Retry)
            }) { Text(stringResource(R.string.cart_preview_availability)) }
            TextButton(enabled = !visible.busy, onClick = {
                menu.toggleOffline()
                model.onEvent(CartEvent.Retry)
            }) { Text(stringResource(R.string.cart_preview_connection)) }
        }
        CartScreen(visible, model::onEvent, modifier = Modifier.weight(1f))
    }
}

private class PreviewMenu(private val context: Context) : CartMenu {
    private val preferences = context.getSharedPreferences("hamrah-cart-preview-menu", Context.MODE_PRIVATE)
    private val version get() = preferences.getLong("version", 1)

    fun togglePrice() = editMenu { putBoolean("higherPrice", !preferences.getBoolean("higherPrice", false)) }
    fun toggleAvailability() = editMenu { putBoolean("unavailable", !preferences.getBoolean("unavailable", false)) }
    fun toggleOffline() {
        preferences.edit().putBoolean("offline", !preferences.getBoolean("offline", false)).apply()
    }

    override suspend fun lookup(restaurantId: String, foodIds: Set<String>, minimumVersion: Long): CartMenuSnapshot {
        if (preferences.getBoolean("offline", false)) throw CartMenuFailure(CartMenuProblem.OFFLINE)
        val foods = listOf(
            CartFood(
                "preview-pizza", "preview-restaurant-a",
                if (preferences.getBoolean("higherPrice", false)) 140_000 else 120_000,
                !preferences.getBoolean("unavailable", false),
                context.getString(R.string.cart_preview_pizza), version,
            ),
            CartFood(
                "preview-kebab", "preview-restaurant-b", 160_000, true,
                context.getString(R.string.cart_preview_kebab), version,
            ),
        )
        return CartMenuSnapshot(version, foods.filter { it.restaurantId == restaurantId && it.foodId in foodIds })
    }

    private fun editMenu(change: SharedPreferences.Editor.() -> Unit) {
        preferences.edit().apply(change).putLong("version", version + 1).apply()
    }
}
