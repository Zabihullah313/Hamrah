package ir.hamrah.feature.cart.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ir.hamrah.core.designsystem.Space
import ir.hamrah.feature.cart.R
import ir.hamrah.feature.cart.domain.CartItem
import ir.hamrah.feature.cart.domain.CartMenuProblem
import ir.hamrah.feature.cart.domain.CartRejection

@Composable
internal fun CartScreen(
    state: CartUiState,
    onEvent: (CartEvent) -> Unit,
    onBrowse: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(Space.page),
        verticalArrangement = Arrangement.spacedBy(Space.gap),
    ) {
        item { Text(stringResource(R.string.cart_title), style = MaterialTheme.typography.headlineMedium) }
        if (state.customerId == null) {
            item { Text(stringResource(R.string.cart_sign_in)) }
            return@LazyColumn
        }
        if (state.busy) item {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.cart_checking))
        }
        if (state.storageProblem || state.menuProblem != null || state.rejection != null) item {
            CartProblems(state)
            if (state.storageProblem || state.menuProblem != null) {
                OutlinedButton(enabled = !state.busy, onClick = { onEvent(CartEvent.Retry) }) {
                    Text(stringResource(R.string.cart_retry))
                }
            }
        }
        if (state.notices.isNotEmpty()) item { PriceNotices(state.notices) { onEvent(CartEvent.DismissNotices) } }
        val cart = state.cart
        if (cart != null) {
            if (cart.items.isEmpty()) {
                item {
                    Text(stringResource(R.string.cart_empty), style = MaterialTheme.typography.titleLarge)
                    if (onBrowse != null) Button(onClick = onBrowse) { Text(stringResource(R.string.cart_browse)) }
                }
            } else {
                items(cart.items, key = { it.foodId }) { line ->
                    CartLine(line, enabled = !state.busy && state.pendingSwitch == null, onEvent)
                }
                item {
                    val amount = cart.totalToman
                    Text(
                        if (amount == null) stringResource(R.string.cart_total_overflow) else stringResource(R.string.cart_total, amount),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (cart.items.any { !it.isAvailable }) Text(stringResource(R.string.cart_excludes_unavailable))
                }
            }
        }
    }
    state.pendingSwitch?.let { pending ->
        AlertDialog(
            onDismissRequest = { if (!state.busy) onEvent(CartEvent.CancelSwitch) },
            title = { Text(stringResource(R.string.cart_switch_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.gap)) {
                    Text(stringResource(
                        R.string.cart_switch_message,
                        itemName(pending.food.name),
                        pending.food.priceToman,
                    ))
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    CartProblems(state)
                }
            },
            confirmButton = {
                Button(enabled = !state.busy, onClick = { onEvent(CartEvent.ConfirmSwitch) }) {
                    Text(stringResource(R.string.cart_switch_confirm))
                }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { onEvent(CartEvent.CancelSwitch) }) {
                    Text(stringResource(R.string.cart_keep_cart))
                }
            },
        )
    }
}

@Composable
private fun CartLine(item: CartItem, enabled: Boolean, onEvent: (CartEvent) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            Text(itemName(item.name), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.cart_unit_price, item.unitPriceToman))
            val lineTotal = item.lineTotalToman
            Text(if (lineTotal == null) stringResource(R.string.cart_line_overflow) else stringResource(R.string.cart_line_total, lineTotal))
            if (!item.isAvailable) {
                Text(stringResource(R.string.cart_unavailable), color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(enabled = enabled, onClick = { onEvent(CartEvent.Decrease(item.foodId)) }) {
                    Text(stringResource(R.string.cart_decrease))
                }
                Text(stringResource(R.string.cart_quantity, item.quantity), modifier = Modifier.weight(1f))
                OutlinedButton(enabled = enabled && item.isAvailable, onClick = { onEvent(CartEvent.Increase(item.foodId)) }) {
                    Text(stringResource(R.string.cart_increase))
                }
            }
            TextButton(enabled = enabled, onClick = { onEvent(CartEvent.Remove(item.foodId)) }) {
                Text(stringResource(R.string.cart_remove))
            }
        }
    }
}

@Composable
private fun PriceNotices(notices: List<CartNotice>, onDismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.gap), verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            Text(stringResource(R.string.cart_prices_changed), style = MaterialTheme.typography.titleMedium)
            notices.forEach { notice ->
                Text(stringResource(
                    R.string.cart_price_change,
                    itemName(notice.name),
                    notice.change.previousPriceToman,
                    notice.change.newPriceToman,
                ))
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cart_dismiss)) }
        }
    }
}

@Composable
private fun CartProblems(state: CartUiState) {
    if (state.storageProblem) Problem(R.string.cart_storage_failed)
    state.menuProblem?.let { Problem(it.message()) }
    state.rejection?.let { Problem(it.message()) }
}

@Composable
private fun Problem(@StringRes message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun itemName(name: String?) = name ?: stringResource(R.string.cart_unnamed_food)

@StringRes
private fun CartMenuProblem.message(): Int = when (this) {
    CartMenuProblem.OFFLINE -> R.string.cart_offline
    CartMenuProblem.SIGN_IN -> R.string.cart_menu_sign_in
    CartMenuProblem.UNAVAILABLE -> R.string.cart_menu_unavailable
    CartMenuProblem.VERSION_CHANGED -> R.string.cart_menu_changed
    CartMenuProblem.REQUEST_FAILED -> R.string.cart_menu_failed
}

@StringRes
private fun CartRejection.message(): Int = when (this) {
    CartRejection.FOOD_UNAVAILABLE -> R.string.cart_cannot_add_unavailable
    CartRejection.INVALID_QUANTITY, CartRejection.INVALID_PRICE -> R.string.cart_invalid
    CartRejection.ITEM_NOT_FOUND -> R.string.cart_item_not_found
    CartRejection.ARITHMETIC_OVERFLOW -> R.string.cart_total_overflow
    CartRejection.STALE_SWITCH_CONFIRMATION -> R.string.cart_switch_expired
    CartRejection.STALE_MENU -> R.string.cart_menu_changed
}
