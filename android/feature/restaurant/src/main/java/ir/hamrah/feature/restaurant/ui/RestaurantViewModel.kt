package ir.hamrah.feature.restaurant.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.ManageRestaurant
import ir.hamrah.feature.restaurant.domain.Restaurant
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import ir.hamrah.feature.restaurant.domain.RestaurantProblem.*
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class RestaurantUiState(
    val accountId: String? = null,
    val restaurant: Restaurant? = null,
    val menu: Flow<PagingData<Food>>? = null,
    val busy: Boolean = false,
    val problem: RestaurantProblem? = null,
    val editor: RestaurantEditor? = null,
)

internal sealed interface RestaurantEditor {
    data class Profile(val name: String, val isOpen: Boolean) : RestaurantEditor
    data class MenuItem(
        val original: Food?,
        val name: String = original?.name.orEmpty(),
        val price: String = original?.priceToman?.toString().orEmpty(),
        val isAvailable: Boolean = original?.isAvailable ?: true,
    ) : RestaurantEditor
    data class Delete(val food: Food) : RestaurantEditor
}

internal sealed interface RestaurantEvent {
    data object Refresh : RestaurantEvent
    data object EditProfile : RestaurantEvent
    data object AddFood : RestaurantEvent
    data class EditFood(val food: Food, val version: Long) : RestaurantEvent
    data class DeleteFood(val food: Food, val version: Long) : RestaurantEvent
    data class SetAvailability(val food: Food, val version: Long) : RestaurantEvent
    data class ChangeName(val value: String) : RestaurantEvent
    data class ChangePrice(val value: String) : RestaurantEvent
    data class ChangeSwitch(val checked: Boolean) : RestaurantEvent
    data object Submit : RestaurantEvent
    data object DismissEditor : RestaurantEvent
    data class NewMenuVersion(val displayedVersion: Long, val latestVersion: Long) : RestaurantEvent
    data class MenuAccessLost(val displayedVersion: Long, val problem: RestaurantProblem) : RestaurantEvent
}

@HiltViewModel
internal class RestaurantViewModel @Inject constructor(private val manage: ManageRestaurant) : ViewModel() {
    private val mutableState = MutableStateFlow(RestaurantUiState())
    val state = mutableState.asStateFlow()
    private var minimumVersion = 0L
    private var operation: Job? = null
    private var reconnectPending = false

    fun enter(accountId: String?) {
        if (mutableState.value.accountId == accountId) return
        leave()
        if (accountId == null) return
        mutableState.value = RestaurantUiState(accountId = accountId)
        onEvent(RestaurantEvent.Refresh)
    }

    fun leave() {
        operation?.cancel()
        operation = null
        minimumVersion = 0
        reconnectPending = false
        mutableState.value = RestaurantUiState()
    }

    fun onConnectivityRestored() {
        if (mutableState.value.accountId == null) return
        if (mutableState.value.busy) reconnectPending = true else onEvent(RestaurantEvent.Refresh)
    }

    fun onEvent(event: RestaurantEvent) {
        val state = mutableState.value
        if (state.accountId == null || state.busy) return
        val owner = state.restaurant
        when (event) {
            RestaurantEvent.Refresh -> work { reload() }
            RestaurantEvent.EditProfile -> if (owner != null) {
                openEditor(RestaurantEditor.Profile(owner.name, owner.isOpen))
            }
            RestaurantEvent.AddFood -> if (owner != null && state.menu != null) {
                openEditor(RestaurantEditor.MenuItem(null))
            }
            is RestaurantEvent.EditFood -> if (acceptMenuAction(owner, event.version) && owner?.id == event.food.restaurantId) {
                openEditor(RestaurantEditor.MenuItem(event.food))
            }
            is RestaurantEvent.DeleteFood -> if (acceptMenuAction(owner, event.version) && owner?.id == event.food.restaurantId) {
                openEditor(RestaurantEditor.Delete(event.food))
            }
            is RestaurantEvent.SetAvailability -> if (
                owner != null && owner.id == event.food.restaurantId && acceptMenuAction(owner, event.version)
            ) {
                work(refreshOnConflict = true) {
                    val version = manage.setAvailability(owner, event.food, !event.food.isAvailable)
                    currentCoroutineContext().ensureActive()
                    publish(owner.copy(menuVersion = version))
                }
            }
            is RestaurantEvent.ChangeName -> when (val editor = state.editor) {
                is RestaurantEditor.Profile -> openEditor(editor.copy(name = event.value))
                is RestaurantEditor.MenuItem -> openEditor(editor.copy(name = event.value))
                else -> Unit
            }
            is RestaurantEvent.ChangePrice -> if (state.editor is RestaurantEditor.MenuItem) {
                openEditor(state.editor.copy(price = event.value))
            }
            is RestaurantEvent.ChangeSwitch -> when (val editor = state.editor) {
                is RestaurantEditor.Profile -> openEditor(editor.copy(isOpen = event.checked))
                is RestaurantEditor.MenuItem -> openEditor(editor.copy(isAvailable = event.checked))
                else -> Unit
            }
            RestaurantEvent.Submit -> if (owner != null && state.editor != null) submit(owner, state.editor)
            RestaurantEvent.DismissEditor -> mutableState.value = state.copy(editor = null, problem = null)
            is RestaurantEvent.NewMenuVersion -> if (acceptMenuAction(owner, event.displayedVersion)) {
                work { refreshChangedMenu(event.latestVersion) }
            }
            is RestaurantEvent.MenuAccessLost -> if (acceptMenuAction(owner, event.displayedVersion)) {
                mutableState.value = RestaurantUiState(accountId = state.accountId, problem = event.problem)
            }
        }
    }

    private fun acceptMenuAction(owner: Restaurant?, version: Long): Boolean =
        mutableState.value.menu != null && owner?.menuVersion == version

    private fun openEditor(editor: RestaurantEditor) {
        mutableState.value = mutableState.value.copy(editor = editor, problem = null)
    }

    private fun submit(owner: Restaurant, editor: RestaurantEditor) = work(refreshOnConflict = true) {
        val updated = when (editor) {
            is RestaurantEditor.Profile -> manage.updateRestaurant(owner, editor.name, editor.isOpen)
            is RestaurantEditor.MenuItem -> owner.copy(
                menuVersion = manage.saveFood(owner, editor.original, editor.name, editor.price, editor.isAvailable),
            )
            is RestaurantEditor.Delete -> owner.copy(menuVersion = manage.deleteFood(owner, editor.food))
        }
        currentCoroutineContext().ensureActive()
        publish(updated)
        mutableState.value = mutableState.value.copy(editor = null)
    }

    private suspend fun reload(message: RestaurantProblem? = null) {
        val previous = mutableState.value.restaurant
        val owner = manage.loadRestaurant(previous, minimumVersion)
        currentCoroutineContext().ensureActive()
        publish(owner, reloadPages = true)
        mutableState.value = mutableState.value.copy(problem = message)
    }

    private suspend fun refreshChangedMenu(latestVersion: Long?) {
        minimumVersion = maxOf(minimumVersion, latestVersion ?: 0L)
        // An editor initialized from the old menu cannot be applied to the reloaded version.
        mutableState.value = mutableState.value.copy(menu = null, editor = null)
        reload(message = MENU_CHANGED)
    }

    private fun publish(owner: Restaurant, reloadPages: Boolean = false) {
        val state = mutableState.value
        minimumVersion = maxOf(minimumVersion, owner.menuVersion)
        val sameMenu = state.restaurant?.id == owner.id && state.restaurant.menuVersion == owner.menuVersion
        val menu = if (sameMenu && !reloadPages && state.menu != null) {
            state.menu
        } else {
            // A new flow is collected for each version. Paging data from an old flow is never reused.
            Pager(PagingConfig(pageSize = MENU_PAGE_SIZE, initialLoadSize = MENU_PAGE_SIZE, enablePlaceholders = false)) {
                RestaurantMenuPagingSource(manage, owner)
            }.flow
        }
        mutableState.value = state.copy(
            restaurant = owner,
            menu = menu,
            editor = if (sameMenu && (state.editor !is RestaurantEditor.Profile || state.restaurant == owner)) {
                state.editor
            } else {
                null
            },
        )
    }

    private fun work(refreshOnConflict: Boolean = false, action: suspend () -> Unit) {
        mutableState.value = mutableState.value.copy(busy = true, problem = null)
        operation = viewModelScope.launch {
            try {
                action()
            } catch (failure: RestaurantFailure) {
                coroutineContext.ensureActive()
                if (refreshOnConflict && failure.problem == MENU_CHANGED) {
                    try {
                        refreshChangedMenu(failure.version)
                    } catch (refreshFailure: RestaurantFailure) {
                        coroutineContext.ensureActive()
                        showFailure(refreshFailure)
                    }
                } else {
                    showFailure(failure)
                }
            } finally {
                if (coroutineContext[Job]?.isActive == true) {
                    mutableState.value = mutableState.value.copy(busy = false)
                    if (reconnectPending) {
                        reconnectPending = false
                        onEvent(RestaurantEvent.Refresh)
                    }
                }
            }
        }
    }

    private fun showFailure(failure: RestaurantFailure) {
        mutableState.value = when (failure.problem) {
            UNAUTHORIZED, FORBIDDEN -> RestaurantUiState(accountId = mutableState.value.accountId, problem = failure.problem)
            else -> mutableState.value.copy(problem = failure.problem)
        }
    }
}
