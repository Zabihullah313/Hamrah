package ir.hamrah.feature.restaurant.data

import ir.hamrah.core.network.Envelope
import ir.hamrah.feature.restaurant.domain.Food
import ir.hamrah.feature.restaurant.domain.Restaurant
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

internal interface RestaurantApi {
    @GET("restaurants/me")
    suspend fun owner(): Response<Envelope<RestaurantDto>>

    @PATCH("restaurants/me")
    suspend fun updateOwner(@Body fields: Map<String, @JvmSuppressWildcards Any>): Response<Envelope<RestaurantDto>>

    @GET("restaurants/{id}/menu")
    suspend fun menu(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<Envelope<MenuPageDto>>

    @POST("restaurants/me/foods")
    suspend fun addFood(
        @Header("If-Match") version: String,
        @Body fields: Map<String, @JvmSuppressWildcards Any>,
    ): Response<Envelope<FoodDto>>

    @PATCH("restaurants/me/foods/{id}")
    suspend fun editFood(
        @Path("id") id: String,
        @Header("If-Match") version: String,
        @Body fields: Map<String, @JvmSuppressWildcards Any>,
    ): Response<Envelope<FoodDto>>

    @DELETE("restaurants/me/foods/{id}")
    suspend fun deleteFood(
        @Path("id") id: String,
        @Header("If-Match") version: String,
    ): Response<Envelope<DeletedFoodDto>>
}

internal data class RestaurantDto(val id: String, val name: String, val isOpen: Boolean, val menuVersion: Long) {
    fun toDomain(): Restaurant {
        if (id.isBlank() || name.isBlank() || menuVersion !in 0..MAX_API_INTEGER) {
            throw RestaurantFailure(RestaurantProblem.REQUEST_FAILED)
        }
        return Restaurant(id, name, isOpen, menuVersion)
    }
}

internal data class FoodDto(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
) {
    fun toDomain(): Food {
        if (id.isBlank() || restaurantId.isBlank() || name.isBlank() || priceToman !in 0..MAX_API_INTEGER) {
            throw RestaurantFailure(RestaurantProblem.REQUEST_FAILED)
        }
        return Food(id, restaurantId, name, priceToman, isAvailable)
    }
}

internal const val MAX_API_INTEGER = 9_007_199_254_740_991L

internal data class MenuPageDto(val items: List<FoodDto>, val page: Int, val size: Int, val hasNext: Boolean)

internal data class DeletedFoodDto(val deletedId: String)
