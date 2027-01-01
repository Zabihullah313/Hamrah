package ir.hamrah.feature.cart.data

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ir.hamrah.core.network.Envelope
import ir.hamrah.feature.cart.domain.CartFood
import ir.hamrah.feature.cart.domain.CartMenu
import ir.hamrah.feature.cart.domain.CartMenuFailure
import ir.hamrah.feature.cart.domain.CartMenuProblem.*
import ir.hamrah.feature.cart.domain.CartMenuSnapshot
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

/** Authenticated Retrofit with the shared /api/v1/ base URL and envelope converter. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CartTransport

@Module
@InstallIn(SingletonComponent::class)
internal interface CartMenuModule {
    @BindsOptionalOf
    @CartTransport
    fun authenticatedTransport(): Retrofit

    @Binds
    fun menu(implementation: NetworkCartMenu): CartMenu
}

internal class NetworkCartMenu @Inject constructor(@CartTransport client: Optional<Retrofit>) : CartMenu {
    private val api by lazy { client.orElse(null)?.create(CartMenuApi::class.java) }

    override suspend fun lookup(restaurantId: String, foodIds: Set<String>, minimumVersion: Long): CartMenuSnapshot =
        withContext(Dispatchers.IO) {
            try {
                val service = api ?: throw CartMenuFailure(UNAVAILABLE)
                lookupMenu(foodIds, minimumVersion) { page -> service.menu(restaurantId, page, PAGE_SIZE).read(page, restaurantId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                throw CartMenuFailure(OFFLINE)
            } catch (_: RuntimeException) {
                throw CartMenuFailure(REQUEST_FAILED)
            }
        }
}

internal data class CartMenuPage(val version: Long, val foods: List<CartFood>, val hasNext: Boolean)

internal suspend fun lookupMenu(
    foodIds: Set<String>,
    minimumVersion: Long,
    load: suspend (Int) -> CartMenuPage,
): CartMenuSnapshot {
    val remaining = foodIds.toMutableSet()
    val foods = mutableListOf<CartFood>()
    var page = 1
    var version = minimumVersion
    while (true) {
        val result = load(page)
        if (result.version < version || (page != 1 && result.version != version)) throw CartMenuFailure(VERSION_CHANGED)
        version = result.version
        foods += result.foods.filter { remaining.remove(it.foodId) }
        if (remaining.isEmpty() || !result.hasNext) return CartMenuSnapshot(version, foods)
        if (page == Int.MAX_VALUE) throw CartMenuFailure(REQUEST_FAILED)
        page++
    }
}

private const val PAGE_SIZE = 50
private const val SAFE_INTEGER = 9_007_199_254_740_991L

private interface CartMenuApi {
    @GET("restaurants/{id}/menu")
    suspend fun menu(
        @Path("id") restaurantId: String,
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<Envelope<CartMenuDto>>
}

private data class CartMenuDto(val items: List<CartFoodDto>, val page: Int, val size: Int, val hasNext: Boolean)
private data class CartFoodDto(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
)

private fun Response<Envelope<CartMenuDto>>.read(page: Int, restaurantId: String): CartMenuPage {
    if (!isSuccessful) {
        errorBody()?.close()
        throw CartMenuFailure(when (code()) {
            401, 403 -> SIGN_IN
            501 -> UNAVAILABLE
            else -> REQUEST_FAILED
        })
    }
    val envelope = body() ?: throw CartMenuFailure(REQUEST_FAILED)
    val dto = envelope.data ?: throw CartMenuFailure(REQUEST_FAILED)
    val version = envelope.meta.version?.takeIf { it in 0..SAFE_INTEGER } ?: throw CartMenuFailure(REQUEST_FAILED)
    if (envelope.error != null || dto.page != page || dto.size != PAGE_SIZE ||
        dto.items.size > PAGE_SIZE || (dto.hasNext && dto.items.isEmpty())
    ) throw CartMenuFailure(REQUEST_FAILED)
    val foods = dto.items.map {
        if (it.restaurantId != restaurantId || it.id.isBlank() || it.name.isBlank() || it.priceToman !in 0..SAFE_INTEGER) {
            throw CartMenuFailure(REQUEST_FAILED)
        }
        CartFood(it.id, it.restaurantId, it.priceToman, it.isAvailable, it.name, version)
    }
    return CartMenuPage(version, foods, dto.hasNext)
}
