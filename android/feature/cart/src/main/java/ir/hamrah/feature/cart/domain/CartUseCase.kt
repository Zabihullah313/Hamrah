package ir.hamrah.feature.cart.domain

import ir.hamrah.feature.cart.domain.CartRejection.ARITHMETIC_OVERFLOW
import ir.hamrah.feature.cart.domain.CartRejection.FOOD_UNAVAILABLE
import ir.hamrah.feature.cart.domain.CartRejection.INVALID_PRICE
import ir.hamrah.feature.cart.domain.CartRejection.INVALID_QUANTITY
import ir.hamrah.feature.cart.domain.CartRejection.ITEM_NOT_FOUND
import ir.hamrah.feature.cart.domain.CartRejection.STALE_MENU
import ir.hamrah.feature.cart.domain.CartRejection.STALE_SWITCH_CONFIRMATION
import ir.hamrah.feature.cart.domain.CartResult.Rejected
import ir.hamrah.feature.cart.domain.CartResult.SwitchRequired
import ir.hamrah.feature.cart.domain.CartResult.Updated

class CartUseCase(private val repository: CartRepository) {
    fun get(customerId: CustomerId): Cart = repository.get(customerId)

    /** To confirm a switch, resubmit the requested item and quantity with its current menu data. */
    fun add(
        customerId: CustomerId,
        food: CartFood,
        quantity: Int = 1,
        confirmedSwitch: RestaurantSwitchConfirmation? = null,
    ): CartResult {
        if (quantity <= 0) return Rejected(INVALID_QUANTITY)
        if (!food.isAvailable) return Rejected(FOOD_UNAVAILABLE)
        if (food.priceToman < 0L) return Rejected(INVALID_PRICE)
        if (food.menuVersion != null && food.menuVersion < 0) return Rejected(STALE_MENU)

        return repository.update(customerId) { current ->
            val switching = current.restaurantId != null && current.restaurantId != food.restaurantId
            if (confirmedSwitch != null && !confirmedSwitch.matches(customerId, current, food, quantity)) {
                return@update Rejected(STALE_SWITCH_CONFIRMATION)
            }
            if (switching && confirmedSwitch == null) {
                return@update SwitchRequired(RestaurantSwitchConfirmation(customerId, current, food, quantity))
            }

            val cart = if (switching) Cart.empty() else current
            if (food.menuVersion != null && food.menuVersion < (cart.menuVersion ?: 0)) {
                return@update Rejected(STALE_MENU)
            }
            val existing = cart.items.find { it.foodId == food.foodId }
            val newQuantity = (existing?.quantity ?: 0).toLong() + quantity
            if (newQuantity > Int.MAX_VALUE) return@update Rejected(ARITHMETIC_OVERFLOW)

            val item = CartItem(food.foodId, newQuantity.toInt(), food.priceToman, food.isAvailable, food.name ?: existing?.name)
            val updated = Cart(food.restaurantId, replaceItem(cart, item), menuVersion = food.menuVersion ?: cart.menuVersion)
            if (updated.totalToman == null) return@update Rejected(ARITHMETIC_OVERFLOW)

            val previousPrice = existing?.unitPriceToman ?: confirmedSwitch?.quotedPriceToman
            val priceChanges = if (previousPrice != null && previousPrice != food.priceToman) {
                listOf(CartPriceChange(food.foodId, previousPrice, food.priceToman))
            } else {
                emptyList()
            }
            Updated(updated, priceChanges)
        }
    }

    fun increase(customerId: CustomerId, foodId: String, quantity: Int = 1): CartResult {
        if (quantity <= 0) return Rejected(INVALID_QUANTITY)
        return repository.update(customerId) { cart ->
            val item = cart.items.find { it.foodId == foodId } ?: return@update Rejected(ITEM_NOT_FOUND)
            if (!item.isAvailable) return@update Rejected(FOOD_UNAVAILABLE)

            val newQuantity = item.quantity.toLong() + quantity
            if (newQuantity > Int.MAX_VALUE) return@update Rejected(ARITHMETIC_OVERFLOW)

            val updated = Cart(
                cart.restaurantId, replaceItem(cart, item.copy(quantity = newQuantity.toInt())), menuVersion = cart.menuVersion,
            )
            if (updated.totalToman == null) Rejected(ARITHMETIC_OVERFLOW) else Updated(updated)
        }
    }

    fun decrease(customerId: CustomerId, foodId: String, quantity: Int = 1): CartResult {
        if (quantity <= 0) return Rejected(INVALID_QUANTITY)
        return repository.update(customerId) { cart ->
            val item = cart.items.find { it.foodId == foodId } ?: return@update Rejected(ITEM_NOT_FOUND)
            if (quantity > item.quantity) return@update Rejected(INVALID_QUANTITY)

            val remaining = item.quantity - quantity
            val items = if (remaining == 0) {
                cart.items.filterNot { it.foodId == foodId }
            } else {
                replaceItem(cart, item.copy(quantity = remaining))
            }
            Updated(Cart(cart.restaurantId, items, menuVersion = cart.menuVersion.takeIf { items.isNotEmpty() }))
        }
    }

    fun remove(customerId: CustomerId, foodId: String): CartResult = repository.update(customerId) { cart ->
        val remaining = cart.items.filterNot { it.foodId == foodId }
        if (remaining.size == cart.items.size) return@update Rejected(ITEM_NOT_FOUND)
        Updated(Cart(cart.restaurantId, remaining, menuVersion = cart.menuVersion.takeIf { remaining.isNotEmpty() }))
    }

    /**
     * Applies supplied food snapshots after the caller has resolved menu versions. Pass deleted
     * foods as unavailable; items absent from a partial menu are left unchanged.
     */
    fun refreshFoods(customerId: CustomerId, foods: List<CartFood>): CartResult =
        repository.update(customerId) { cart ->
            applyMenu(cart, foods, emptySet(), cart.menuVersion)
        }

    /** Omitted foods are unavailable only when they were checked in a complete lookup. */
    internal fun refreshMenu(
        customerId: CustomerId,
        restaurantId: String,
        version: Long,
        checkedFoodIds: Set<String>,
        foods: List<CartFood>,
    ): CartResult = repository.update(customerId) { cart ->
        if (cart.restaurantId != restaurantId) return@update Updated(cart)
        if (version < (cart.menuVersion ?: 0)) return@update Rejected(STALE_MENU)
        applyMenu(cart, foods, checkedFoodIds, version)
    }

    private fun applyMenu(cart: Cart, foods: List<CartFood>, checkedFoodIds: Set<String>, version: Long?): CartResult {
        val menu = foods.filter { it.restaurantId == cart.restaurantId }.associateBy { it.foodId }
        val priceChanges = mutableListOf<CartPriceChange>()
        val items = cart.items.map { item ->
            val food = menu[item.foodId]
            if (food == null) {
                if (item.foodId in checkedFoodIds) item.copy(isAvailable = false) else item
            } else {
                if (food.priceToman < 0L) return Rejected(INVALID_PRICE)
                if (food.priceToman != item.unitPriceToman) {
                    priceChanges.add(CartPriceChange(item.foodId, item.unitPriceToman, food.priceToman))
                }
                item.copy(unitPriceToman = food.priceToman, isAvailable = food.isAvailable, name = food.name ?: item.name)
            }
        }
        if (items == cart.items && version == cart.menuVersion) return Updated(cart)
        // Keep current menu values even if their total cannot be represented.
        return Updated(Cart(cart.restaurantId, items, menuVersion = version), priceChanges)
    }

    private fun replaceItem(cart: Cart, item: CartItem): List<CartItem> {
        val items = cart.items.toMutableList()
        val index = items.indexOfFirst { it.foodId == item.foodId }
        if (index == -1) items.add(item) else items[index] = item
        return items
    }
}
