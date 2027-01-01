package ir.hamrah.feature.restaurant.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import ir.hamrah.core.designsystem.Space
import ir.hamrah.feature.restaurant.R
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import ir.hamrah.feature.restaurant.domain.RestaurantProblem.*
import ir.hamrah.feature.restaurant.ui.RestaurantEvent.*

@Composable
internal fun RestaurantScreen(state: RestaurantUiState, onEvent: (RestaurantEvent) -> Unit) {
    key(state.menu) {
        val items = state.menu?.collectAsLazyPagingItems()
        RestaurantList(state, items, onEvent)
    }
    state.editor?.let { RestaurantDialog(it, state.busy, state.problem, onEvent) }
}

@Composable
private fun RestaurantList(
    state: RestaurantUiState,
    foods: LazyPagingItems<Food>?,
    onEvent: (RestaurantEvent) -> Unit,
) {
    val owner = state.restaurant
    val pagingStates = foods?.loadState
    val pagingError = (pagingStates?.refresh as? LoadState.Error) ?: (pagingStates?.append as? LoadState.Error)
    val failure = pagingError?.error as? RestaurantFailure
    val canEditMenu = !state.busy && foods != null && pagingError == null
    LaunchedEffect(owner?.menuVersion, state.busy, failure) {
        if (owner != null && !state.busy && failure != null) {
            when {
                failure.problem == UNAUTHORIZED || failure.problem == FORBIDDEN ->
                    onEvent(MenuAccessLost(owner.menuVersion, failure.problem))
                failure.problem == MENU_CHANGED && failure.version != null && failure.version > owner.menuVersion ->
                    onEvent(NewMenuVersion(owner.menuVersion, failure.version))
            }
        }
    }

    LazyColumn(
        modifier = Modifier.safeDrawingPadding(),
        contentPadding = PaddingValues(Space.page),
        verticalArrangement = Arrangement.spacedBy(Space.gap),
    ) {
        item {
            Text(stringResource(R.string.restaurant_title), style = MaterialTheme.typography.headlineMedium)
        }
        if (state.busy) item { RestaurantProgress() }
        if (state.problem != null && state.editor == null) {
            item {
                ShowProblem(state.problem)
                if (state.accountId != null && (owner == null || state.menu == null)) {
                    OutlinedButton(onClick = { onEvent(Refresh) }, enabled = !state.busy) {
                        Text(stringResource(R.string.restaurant_retry))
                    }
                }
            }
        }
        if (owner != null) {
            item {
                Text(owner.name, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(if (owner.isOpen) R.string.restaurant_open else R.string.restaurant_closed))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                    OutlinedButton(onClick = { onEvent(EditProfile) }, enabled = !state.busy) {
                        Text(stringResource(R.string.restaurant_edit_profile))
                    }
                    TextButton(onClick = { onEvent(Refresh) }, enabled = !state.busy) {
                        Text(stringResource(R.string.restaurant_refresh))
                    }
                }
            }
            item {
                Text(stringResource(R.string.restaurant_menu), style = MaterialTheme.typography.titleLarge)
                Button(onClick = { onEvent(AddFood) }, enabled = canEditMenu) {
                    Text(stringResource(R.string.restaurant_add_food))
                }
            }
            if (foods != null) {
                if (pagingStates?.refresh is LoadState.Loading) {
                    item { RestaurantProgress() }
                } else if (foods.itemCount == 0 && pagingError == null) {
                    item { Text(stringResource(R.string.restaurant_empty_menu)) }
                }
                items(foods.itemCount, key = foods.itemKey { it.id }) { index ->
                    val food = foods[index] ?: return@items
                    FoodRow(
                        food, enabled = canEditMenu,
                        onEdit = { onEvent(EditFood(food, owner.menuVersion)) },
                        onDelete = { onEvent(DeleteFood(food, owner.menuVersion)) },
                        onToggle = { onEvent(SetAvailability(food, owner.menuVersion)) },
                    )
                }
                if (pagingStates?.append is LoadState.Loading) item { RestaurantProgress() }
                if (pagingError != null) {
                    item {
                        ShowProblem(failure?.problem ?: REQUEST_FAILED)
                        OutlinedButton(onClick = { foods.retry() }, enabled = !state.busy) {
                            Text(stringResource(R.string.restaurant_retry))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodRow(food: Food, enabled: Boolean, onEdit: () -> Unit, onDelete: () -> Unit, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Space.gap),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            Text(food.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.restaurant_price_value, food.priceToman))
            StatusSwitch(R.string.restaurant_available, food.isAvailable, enabled) { onToggle() }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.restaurant_edit)) }
                TextButton(onClick = onDelete, enabled = enabled) { Text(stringResource(R.string.restaurant_delete)) }
            }
        }
    }
}

@Composable
private fun RestaurantDialog(
    editor: RestaurantEditor,
    busy: Boolean,
    problem: RestaurantProblem?,
    onEvent: (RestaurantEvent) -> Unit,
) {
    val title = when (editor) {
        is RestaurantEditor.Profile -> R.string.restaurant_edit_profile
        is RestaurantEditor.MenuItem ->
            if (editor.original == null) R.string.restaurant_add_food else R.string.restaurant_edit_food
        is RestaurantEditor.Delete -> R.string.restaurant_delete_food
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onEvent(DismissEditor) },
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.gap),
            ) {
                when (editor) {
                    is RestaurantEditor.Profile -> {
                        NameField(editor.name, R.string.restaurant_name, !busy, problem, onEvent)
                        StatusSwitch(R.string.restaurant_open, editor.isOpen, !busy) { onEvent(ChangeSwitch(it)) }
                    }
                    is RestaurantEditor.MenuItem -> {
                        NameField(editor.name, R.string.restaurant_food_name, !busy, problem, onEvent)
                        OutlinedTextField(
                            value = editor.price,
                            onValueChange = { onEvent(ChangePrice(it)) },
                            label = { Text(stringResource(R.string.restaurant_price)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            enabled = !busy,
                            isError = problem == INVALID_PRICE,
                        )
                        StatusSwitch(R.string.restaurant_available, editor.isAvailable, !busy) { onEvent(ChangeSwitch(it)) }
                    }
                    is RestaurantEditor.Delete ->
                        Text(stringResource(R.string.restaurant_confirm_delete, editor.food.name))
                }
                if (busy) RestaurantProgress()
                problem?.let { ShowProblem(it) }
            }
        },
        confirmButton = {
            Button(onClick = { onEvent(Submit) }, enabled = !busy && problem in editableProblems) {
                val action = if (editor is RestaurantEditor.Delete) R.string.restaurant_delete else R.string.restaurant_save
                Text(stringResource(action))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(DismissEditor) }, enabled = !busy) {
                Text(stringResource(R.string.restaurant_cancel))
            }
        },
    )
}

private val editableProblems = setOf(null, INVALID_NAME, INVALID_PRICE, INVALID_INPUT)

@Composable
private fun NameField(
    name: String,
    @StringRes label: Int,
    enabled: Boolean,
    problem: RestaurantProblem?,
    onEvent: (RestaurantEvent) -> Unit,
) {
    OutlinedTextField(
        value = name,
        onValueChange = { onEvent(ChangeName(it)) },
        label = { Text(stringResource(label)) },
        enabled = enabled,
        singleLine = true,
        isError = problem == INVALID_NAME,
    )
}

@Composable
private fun StatusSwitch(@StringRes label: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(Space.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun RestaurantProgress() {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(stringResource(R.string.restaurant_loading))
}

@Composable
private fun ShowProblem(problem: RestaurantProblem) {
    val message = when (problem) {
        INVALID_NAME -> R.string.restaurant_error_name
        INVALID_PRICE -> R.string.restaurant_error_price
        INVALID_INPUT -> R.string.restaurant_error_input
        MENU_CHANGED -> R.string.restaurant_error_version
        OFFLINE -> R.string.restaurant_error_offline
        UNAUTHORIZED -> R.string.restaurant_error_sign_in
        FORBIDDEN -> R.string.restaurant_error_forbidden
        NOT_FOUND -> R.string.restaurant_error_not_found
        INTEGRATION_UNAVAILABLE -> R.string.restaurant_error_not_connected
        REQUEST_FAILED -> R.string.restaurant_error_request
    }
    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
}
