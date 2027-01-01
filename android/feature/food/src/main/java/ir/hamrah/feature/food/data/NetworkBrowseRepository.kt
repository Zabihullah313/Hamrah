package ir.hamrah.feature.food.data

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ir.hamrah.core.network.Envelope
import ir.hamrah.feature.food.FoodRestaurant
import ir.hamrah.feature.food.domain.BrowseFailure
import ir.hamrah.feature.food.domain.BrowseProblem.*
import ir.hamrah.feature.food.domain.BrowseRepository
import ir.hamrah.feature.food.domain.MenuFood
import ir.hamrah.feature.food.domain.MenuPage
import ir.hamrah.feature.food.domain.Page
import java.io.IOException
import java.util.Optional
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** The shared authorized Retrofit client with the /api/v1/ base URL and envelope converter. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class FoodTransport

@Module
@InstallIn(SingletonComponent::class)
internal interface FoodNetworkModule {
    @BindsOptionalOf
    @FoodTransport
    fun authenticatedTransport(): Retrofit

    @Binds
    fun repository(implementation: NetworkBrowseRepository): BrowseRepository
}

internal class NetworkBrowseRepository @Inject constructor(
    @FoodTransport transport: Optional<Retrofit>,
) : BrowseRepository {
    private val api by lazy { transport.orElse(null)?.create(BrowseApi::class.java) }

    override suspend fun restaurants(page: Int, size: Int): Page<FoodRestaurant> = request {
        val dto = restaurants(page, size).envelope().page(page, size)
        Page(dto.items.map { it.toDomain() }, dto.hasNext)
    }

    override suspend fun menu(restaurantId: String, page: Int, size: Int): MenuPage = request {
        val envelope = menu(restaurantId, page, size).envelope()
        val dto = envelope.page(page, size)
        val version = envelope.meta.version?.takeIf { it in 0..SAFE_INTEGER } ?: throw BrowseFailure(REQUEST_FAILED)
        MenuPage(dto.items.map { it.toDomain() }, version, dto.hasNext)
    }

    private suspend fun <T> request(block: suspend BrowseApi.() -> T): T = withContext(Dispatchers.IO) {
        try {
            (api ?: throw BrowseFailure(UNAVAILABLE)).block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            throw BrowseFailure(OFFLINE)
        } catch (_: RuntimeException) {
            throw BrowseFailure(REQUEST_FAILED)
        }
    }
}

private interface BrowseApi {
    @GET("restaurants")
    suspend fun restaurants(@Query("page") page: Int, @Query("size") size: Int): Response<Envelope<PageDto<RestaurantDto>>>

    @GET("restaurants/{id}/menu")
    suspend fun menu(
        @Path("id") restaurantId: String,
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<Envelope<PageDto<MenuFoodDto>>>
}

private const val SAFE_INTEGER = 9_007_199_254_740_991L

private data class PageDto<T>(val items: List<T>, val page: Int, val size: Int, val hasNext: Boolean)
private data class RestaurantDto(val id: String, val name: String, val isOpen: Boolean, val menuVersion: Long) {
    fun toDomain(): FoodRestaurant {
        if (id.isBlank() || name.isBlank() || menuVersion !in 0..SAFE_INTEGER) throw BrowseFailure(REQUEST_FAILED)
        return FoodRestaurant(id, name, isOpen, menuVersion)
    }
}

private data class MenuFoodDto(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
) {
    fun toDomain(): MenuFood {
        if (id.isBlank() || name.isBlank() || restaurantId.isBlank() || priceToman !in 0..SAFE_INTEGER) {
            throw BrowseFailure(REQUEST_FAILED)
        }
        return MenuFood(id, restaurantId, name, priceToman, isAvailable)
    }
}

private fun <T> Envelope<PageDto<T>>.page(page: Int, size: Int): PageDto<T> {
    val dto = data ?: throw BrowseFailure(REQUEST_FAILED)
    if (error != null || dto.page != page || dto.size != size ||
        dto.items.size > size || (dto.hasNext && dto.items.isEmpty())
    ) throw BrowseFailure(REQUEST_FAILED)
    return dto
}

private fun <T> Response<Envelope<T>>.envelope(): Envelope<T> {
    if (isSuccessful) return body() ?: throw BrowseFailure(REQUEST_FAILED)
    errorBody()?.close()
    throw BrowseFailure(when (code()) {
        401, 403 -> SIGN_IN
        404 -> NOT_FOUND
        501 -> UNAVAILABLE
        else -> REQUEST_FAILED
    })
}
