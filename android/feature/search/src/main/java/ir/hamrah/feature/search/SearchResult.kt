package ir.hamrah.feature.search

enum class SearchKind { RESTAURANT, FOOD }

sealed interface SearchResult {
    val id: String
    val name: String

    data class Restaurant(
        override val id: String,
        override val name: String,
        val isOpen: Boolean,
        val menuVersion: Long,
    ) : SearchResult

    data class Food(
        override val id: String,
        override val name: String,
        val restaurantId: String,
        val priceToman: Long,
        val isAvailable: Boolean,
    ) : SearchResult
}
