package ir.hamrah.feature.cart.domain

internal data class CartMenuSnapshot(val version: Long, val foods: List<CartFood>)

internal interface CartMenu {
    /**
     * Looks up exactly these IDs at a single menu version. An omitted ID was checked and is absent.
     * No partial result is returned when a page fails or menu versions disagree.
     */
    suspend fun lookup(restaurantId: String, foodIds: Set<String>, minimumVersion: Long): CartMenuSnapshot
}

internal enum class CartMenuProblem { OFFLINE, SIGN_IN, UNAVAILABLE, VERSION_CHANGED, REQUEST_FAILED }
internal class CartMenuFailure(val problem: CartMenuProblem) : Exception()
internal class CartStorageFailure(cause: Throwable) : Exception(cause)
