package ir.hamrah.feature.cart.domain

interface CartRepository {
    /** Returns this customer's cart, or an empty cart when there is no stored cart. */
    fun get(customerId: CustomerId): Cart

    /**
     * Reads and updates this customer's cart atomically. Only [CartResult.Updated] is saved;
     * confirmation requests and rejections leave storage unchanged.
     * Preserve the snapshot's revision when reloading it from storage.
     */
    fun update(customerId: CustomerId, change: (Cart) -> CartResult): CartResult
}
