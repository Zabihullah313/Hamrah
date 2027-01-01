package ir.hamrah.feature.restaurant.data

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ir.hamrah.core.network.ApiError
import ir.hamrah.core.network.Envelope
import ir.hamrah.core.network.Meta
import ir.hamrah.feature.restaurant.domain.FoodChange
import ir.hamrah.feature.restaurant.domain.MenuPage
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem.*
import ir.hamrah.feature.restaurant.domain.RestaurantRepository
import java.io.IOException
import java.util.Optional
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit

/** Bind the shared authenticated Retrofit client, using the /api/v1/ base URL and its JSON converter. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RestaurantTransport

@Module
@InstallIn(SingletonComponent::class)
internal interface RestaurantDataModule {
    @BindsOptionalOf
    @RestaurantTransport
    fun authenticatedTransport(): Retrofit

    @Binds
    fun repository(implementation: NetworkRestaurantRepository): RestaurantRepository
}

internal class NetworkRestaurantRepository @Inject constructor(
    @RestaurantTransport client: Optional<Retrofit>,
) : RestaurantRepository {
    private val api by lazy { client.orElse(null)?.create(RestaurantApi::class.java) }
    private val errorConverter by lazy {
        client.orElse(null)?.responseBodyConverter<ErrorReply>(ErrorReply::class.java, emptyArray())
    }

    override suspend fun getRestaurant() = request { owner().dataOrThrow().toDomain() }

    override suspend fun updateRestaurant(name: String?, isOpen: Boolean?) = request {
        val fields = buildMap {
            name?.let { put("name", it) }
            isOpen?.let { put("isOpen", it) }
        }
        updateOwner(fields).dataOrThrow().toDomain()
    }

    override suspend fun getMenuPage(restaurantId: String, page: Int, size: Int) = request {
        val response = menu(restaurantId, page, size).envelopeOrThrow()
        val data = response.dataOrThrow()
        if (data.page != page || data.size != size || data.items.size > size ||
            (data.items.isEmpty() && data.hasNext)
        ) throw RestaurantFailure(REQUEST_FAILED)
        MenuPage(data.items.map(FoodDto::toDomain), response.versionOrThrow(), data.hasNext)
    }

    override suspend fun changeFood(version: Long, change: FoodChange): Long = request {
        val ifMatch = "\"$version\""
        val response = when (change) {
            is FoodChange.Create -> addFood(
                ifMatch,
                mapOf("name" to change.name, "priceToman" to change.priceToman, "isAvailable" to change.isAvailable),
            ).envelopeOrThrow().also { it.dataOrThrow().toDomain() }
            is FoodChange.Edit -> {
                val fields = buildMap {
                    change.name?.let { put("name", it) }
                    change.priceToman?.let { put("priceToman", it) }
                    change.isAvailable?.let { put("isAvailable", it) }
                }
                editFood(change.id, ifMatch, fields).envelopeOrThrow().also {
                    if (it.dataOrThrow().toDomain().id != change.id) throw RestaurantFailure(REQUEST_FAILED)
                }
            }
            is FoodChange.Delete -> deleteFood(change.id, ifMatch).envelopeOrThrow().also {
                if (it.dataOrThrow().deletedId != change.id) throw RestaurantFailure(REQUEST_FAILED)
            }
        }
        response.versionOrThrow()
    }

    private suspend fun <T> request(block: suspend RestaurantApi.() -> T): T = withContext(Dispatchers.IO) {
        try {
            val service = api ?: throw RestaurantFailure(INTEGRATION_UNAVAILABLE)
            service.block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            throw RestaurantFailure(OFFLINE)
        } catch (_: RuntimeException) {
            throw RestaurantFailure(REQUEST_FAILED)
        }
    }

    private fun <T> Response<Envelope<T>>.dataOrThrow(): T = envelopeOrThrow().dataOrThrow()

    private fun <T> Response<Envelope<T>>.envelopeOrThrow(): Envelope<T> {
        if (isSuccessful) return body() ?: throw RestaurantFailure(REQUEST_FAILED)
        val version = errorBody()?.use { if (code() == 409) conflictVersion(it) else null }
        val problem = when (code()) {
            400 -> INVALID_INPUT
            401 -> UNAUTHORIZED
            403 -> FORBIDDEN
            404 -> NOT_FOUND
            409 -> MENU_CHANGED
            501 -> INTEGRATION_UNAVAILABLE
            else -> REQUEST_FAILED
        }
        throw RestaurantFailure(problem, version)
    }

    private fun conflictVersion(body: ResponseBody): Long? = try {
        val error = errorConverter?.convert(body)
        error?.takeIf { it.error?.code == "MENU_VERSION_CONFLICT" }?.meta?.version?.takeIf { it in 0..MAX_API_INTEGER }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    private fun <T> Envelope<T>.dataOrThrow(): T =
        data?.takeIf { error == null } ?: throw RestaurantFailure(REQUEST_FAILED)

    private fun Envelope<*>.versionOrThrow(): Long =
        meta.version?.takeIf { it in 0..MAX_API_INTEGER } ?: throw RestaurantFailure(REQUEST_FAILED)
}

private data class ErrorReply(val error: ApiError?, val meta: Meta?)
