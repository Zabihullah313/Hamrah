package ir.hamrah.feature.cart.domain

import java.util.Collections
import java.util.UUID

@JvmInline
value class CustomerId(val value: String) {
    init {
        require(value.isNotBlank())
    }
}

/** Current menu data supplied to the cart by the caller. */
data class CartFood(
    val foodId: String,
    val restaurantId: String,
    val priceToman: Long,
    val isAvailable: Boolean,
    val name: String? = null,
    val menuVersion: Long? = null,
)

data class CartItem(
    val foodId: String,
    val quantity: Int,
    val unitPriceToman: Long,
    val isAvailable: Boolean,
    val name: String? = null,
) {
    val lineTotalToman: Long?
        get() = try {
            Math.multiplyExact(unitPriceToman, quantity.toLong())
        } catch (_: ArithmeticException) {
            null
        }
}

class Cart internal constructor(
    restaurantId: String?,
    items: List<CartItem>,
    internal val revision: UUID = UUID.randomUUID(),
    val menuVersion: Long? = null,
) {
    val items: List<CartItem> = Collections.unmodifiableList(items.toList())
    val restaurantId: String? = restaurantId.takeUnless { this.items.isEmpty() }

    /** Subtotal of available items in tomans. Null means the current prices exceed Long range. */
    val totalToman: Long? = availableTotal(this.items)

    companion object {
        fun empty(): Cart = Cart(null, emptyList())

        private fun availableTotal(items: List<CartItem>): Long? = try {
            var total = 0L
            for (item in items) {
                if (item.isAvailable) {
                    val subtotal = Math.multiplyExact(item.unitPriceToman, item.quantity.toLong())
                    total = Math.addExact(total, subtotal)
                }
            }
            total
        } catch (_: ArithmeticException) {
            null
        }
    }
}

data class CartPriceChange(val foodId: String, val previousPriceToman: Long, val newPriceToman: Long)

class RestaurantSwitchConfirmation internal constructor(
    private val customerId: CustomerId,
    originalCart: Cart,
    private val food: CartFood,
    private val quantity: Int,
) {
    private val originalRevision = originalCart.revision
    val fromRestaurantId: String = requireNotNull(originalCart.restaurantId)
    val toRestaurantId: String = food.restaurantId
    internal val quotedPriceToman: Long = food.priceToman

    internal fun matches(customerId: CustomerId, cart: Cart, food: CartFood, quantity: Int): Boolean =
        this.customerId == customerId &&
            originalRevision == cart.revision &&
            toRestaurantId == food.restaurantId &&
            this.food.foodId == food.foodId &&
            this.quantity == quantity
}

sealed interface CartResult {
    data class Updated(
        val cart: Cart,
        val priceChanges: List<CartPriceChange> = emptyList(),
    ) : CartResult

    data class SwitchRequired(val confirmation: RestaurantSwitchConfirmation) : CartResult

    data class Rejected(val reason: CartRejection) : CartResult
}

enum class CartRejection {
    INVALID_QUANTITY,
    INVALID_PRICE,
    FOOD_UNAVAILABLE,
    ITEM_NOT_FOUND,
    ARITHMETIC_OVERFLOW,
    STALE_SWITCH_CONFIRMATION,
    STALE_MENU,
}
