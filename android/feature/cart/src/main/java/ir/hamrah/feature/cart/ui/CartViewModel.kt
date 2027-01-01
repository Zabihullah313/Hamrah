package ir.hamrah.feature.cart.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.hamrah.feature.cart.CartAddRequest
import ir.hamrah.feature.cart.data.CartStorageDispatcher
import ir.hamrah.feature.cart.domain.Cart
import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartMenu
import ir.hamrah.feature.cart.domain.CartMenuFailure
import ir.hamrah.feature.cart.domain.CartMenuProblem
import ir.hamrah.feature.cart.domain.CartMenuSnapshot
import ir.hamrah.feature.cart.domain.CartPriceChange
import ir.hamrah.feature.cart.domain.CartRejection
import ir.hamrah.feature.cart.domain.CartResult
import ir.hamrah.feature.cart.domain.CartStorageFailure
import ir.hamrah.feature.cart.domain.CartUseCase
import ir.hamrah.feature.cart.domain.CustomerId
import ir.hamrah.feature.cart.domain.RestaurantSwitchConfirmation
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CartNotice(val name: String?, val change: CartPriceChange)

internal data class PendingRestaurantSwitch(
    val request: CartAddRequest,
    val food: CartFood,
    val confirmation: RestaurantSwitchConfirmation,
)

internal data class CartUiState(
    val customerId: CustomerId? = null,
    val cart: Cart? = null,
    val busy: Boolean = false,
    val menuProblem: CartMenuProblem? = null,
    val storageProblem: Boolean = false,
    val rejection: CartRejection? = null,
    val notices: List<CartNotice> = emptyList(),
    val pendingSwitch: PendingRestaurantSwitch? = null,
)

internal sealed interface CartEvent {
    data class Add(val request: CartAddRequest) : CartEvent
    data class Increase(val foodId: String) : CartEvent
    data class Decrease(val foodId: String) : CartEvent
    data class Remove(val foodId: String) : CartEvent
    data object ConfirmSwitch : CartEvent
    data object CancelSwitch : CartEvent
    data object DismissNotices : CartEvent
    data object Retry : CartEvent
    data object ConnectivityRestored : CartEvent
}

@HiltViewModel
internal class CartViewModel @Inject constructor(
    private val useCase: CartUseCase,
    private val menu: CartMenu,
    @CartStorageDispatcher private val storage: CoroutineDispatcher,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CartUiState())
    val state = mutableState.asStateFlow()
    private var sessionJob: Job? = null
    private var events: Channel<CartEvent>? = null
    private val acceptedAdds = mutableSetOf<UUID>()

    fun enter(customerId: CustomerId?) {
        leave()
        if (customerId == null) return
        mutableState.value = CartUiState(customerId = customerId, busy = true)
        val queue = Channel<CartEvent>(Channel.UNLIMITED)
        events = queue
        sessionJob = viewModelScope.launch {
            runOperation { reload(customerId) }
            for (event in queue) handle(customerId, event)
        }
    }

    fun leave() {
        events?.cancel()
        events = null
        sessionJob?.cancel()
        sessionJob = null
        acceptedAdds.clear()
        mutableState.value = CartUiState()
    }

    /** Acknowledged when enqueued. A retry only reads/revalidates; it never replays an add. */
    fun offer(request: CartAddRequest): Boolean {
        if (request.customerId != mutableState.value.customerId?.value) return false
        if (request.requestId in acceptedAdds) return true
        if (events?.trySend(CartEvent.Add(request))?.isSuccess != true) return false
        acceptedAdds.add(request.requestId)
        return true
    }

    fun onEvent(event: CartEvent) {
        if (event !is CartEvent.Add) events?.trySend(event)
    }

    private suspend fun handle(customerId: CustomerId, event: CartEvent) {
        val state = mutableState.value
        when (event) {
            CartEvent.CancelSwitch -> mutableState.value = state.copy(pendingSwitch = null)
            CartEvent.DismissNotices -> mutableState.value = state.copy(notices = emptyList())
            CartEvent.Retry -> runOperation { reload(customerId) }
            CartEvent.ConnectivityRestored -> if (state.pendingSwitch == null) runOperation { reload(customerId) }
            is CartEvent.Add -> runOperation { add(customerId, event.request) }
            CartEvent.ConfirmSwitch -> state.pendingSwitch?.let { pending ->
                runOperation { add(customerId, pending.request, pending) }
            }
            is CartEvent.Increase -> runOperation {
                val cart = currentCart(customerId)
                refresh(customerId, cart)
                apply(withContext(storage) { useCase.increase(customerId, event.foodId) })
            }
            is CartEvent.Decrease -> runOperation {
                apply(withContext(storage) { useCase.decrease(customerId, event.foodId) })
            }
            is CartEvent.Remove -> runOperation {
                apply(withContext(storage) { useCase.remove(customerId, event.foodId) })
            }
        }
    }

    private suspend fun reload(customerId: CustomerId) {
        val cart = withContext(storage) { useCase.get(customerId) }
        setCart(cart)
        refresh(customerId, cart)
    }

    private suspend fun currentCart(customerId: CustomerId): Cart =
        mutableState.value.cart ?: withContext(storage) { useCase.get(customerId) }

    private suspend fun refresh(customerId: CustomerId, cart: Cart) {
        val restaurantId = cart.restaurantId
        if (restaurantId == null) {
            mutableState.value = mutableState.value.copy(menuProblem = null)
            return
        }
        val ids = cart.items.map { it.foodId }.toSet()
        readAndApplyMenu(customerId, restaurantId, ids, cart.menuVersion ?: 0, updateCart = true)
    }

    private suspend fun add(customerId: CustomerId, request: CartAddRequest, pending: PendingRestaurantSwitch? = null) {
        if (pending == null) mutableState.value = mutableState.value.copy(pendingSwitch = null)
        if (request.foodId.isBlank() || request.restaurantId.isBlank() || (request.minimumMenuVersion ?: 0) < 0) {
            mutableState.value = mutableState.value.copy(rejection = CartRejection.ITEM_NOT_FOUND)
            return
        }
        val cart = currentCart(customerId)
        val forCurrentRestaurant = cart.restaurantId == request.restaurantId
        val foodIds = if (forCurrentRestaurant) cart.items.map { it.foodId }.toSet() + request.foodId else setOf(request.foodId)
        val minimumVersion = maxOf(
            request.minimumMenuVersion ?: 0,
            cart.menuVersion.takeIf { forCurrentRestaurant } ?: 0,
            pending?.food?.menuVersion ?: 0,
        )
        val snapshot = readAndApplyMenu(customerId, request.restaurantId, foodIds, minimumVersion, forCurrentRestaurant)
        val food = snapshot.foods.find { it.foodId == request.foodId && it.restaurantId == request.restaurantId }
        if (food == null || !food.isAvailable) {
            mutableState.value = mutableState.value.copy(rejection = CartRejection.FOOD_UNAVAILABLE, pendingSwitch = null)
            return
        }
        val latestFood = food.copy(menuVersion = snapshot.version)
        val result = withContext(storage) {
            useCase.add(customerId, latestFood, confirmedSwitch = pending?.confirmation)
        }
        if (result is CartResult.SwitchRequired) {
            mutableState.value = mutableState.value.copy(
                pendingSwitch = PendingRestaurantSwitch(request, latestFood, result.confirmation),
            )
        } else {
            apply(result)
            mutableState.value = mutableState.value.copy(pendingSwitch = null)
            val quote = request.quotedPriceToman
            if (result is CartResult.Updated && quote != null && quote != food.priceToman &&
                cart.items.none { it.foodId == food.foodId } && result.priceChanges.none { it.foodId == food.foodId }
            ) {
                addNotices(listOf(CartPriceChange(food.foodId, quote, food.priceToman)))
            }
        }
    }

    private suspend fun readAndApplyMenu(
        customerId: CustomerId,
        restaurantId: String,
        foodIds: Set<String>,
        minimumVersion: Long,
        updateCart: Boolean,
    ): CartMenuSnapshot {
        val snapshot = menu.lookup(restaurantId, foodIds, minimumVersion)
        currentCoroutineContext().ensureActive()
        if (snapshot.version < minimumVersion) throw CartMenuFailure(CartMenuProblem.VERSION_CHANGED)
        if (updateCart) {
            val result = withContext(storage) {
                useCase.refreshMenu(customerId, restaurantId, snapshot.version, foodIds, snapshot.foods)
            }
            if (result is CartResult.Rejected) {
                val problem = if (result.reason == CartRejection.STALE_MENU) {
                    CartMenuProblem.VERSION_CHANGED
                } else {
                    CartMenuProblem.REQUEST_FAILED
                }
                throw CartMenuFailure(problem)
            }
            apply(result)
        }
        mutableState.value = mutableState.value.copy(menuProblem = null)
        return snapshot
    }

    private fun apply(result: CartResult) {
        when (result) {
            is CartResult.Updated -> {
                setCart(result.cart)
                addNotices(result.priceChanges)
            }
            is CartResult.Rejected -> mutableState.value = mutableState.value.copy(rejection = result.reason)
            is CartResult.SwitchRequired -> error("Only an add may require switching restaurants")
        }
    }

    private fun setCart(cart: Cart) {
        mutableState.value = mutableState.value.copy(cart = cart)
    }

    private fun addNotices(changes: List<CartPriceChange>) {
        if (changes.isEmpty()) return
        val state = mutableState.value
        val names = state.cart?.items.orEmpty().associate { it.foodId to it.name }
        mutableState.value = state.copy(notices = state.notices + changes.map { CartNotice(names[it.foodId], it) })
    }

    private suspend fun runOperation(action: suspend () -> Unit) {
        mutableState.value = mutableState.value.copy(busy = true, rejection = null, storageProblem = false)
        try {
            action()
        } catch (_: CartStorageFailure) {
            currentCoroutineContext().ensureActive()
            mutableState.value = mutableState.value.copy(storageProblem = true)
        } catch (failure: CartMenuFailure) {
            currentCoroutineContext().ensureActive()
            mutableState.value = mutableState.value.copy(menuProblem = failure.problem)
        } finally {
            currentCoroutineContext().ensureActive()
            mutableState.value = mutableState.value.copy(busy = false)
        }
    }
}
