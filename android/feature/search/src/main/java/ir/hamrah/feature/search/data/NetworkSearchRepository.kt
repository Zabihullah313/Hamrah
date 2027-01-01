package ir.hamrah.feature.search.data

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ir.hamrah.core.network.Envelope
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchFailure
import ir.hamrah.feature.search.domain.SearchPage
import ir.hamrah.feature.search.domain.SearchProblem.*
import ir.hamrah.feature.search.domain.SearchRepository
import ir.hamrah.feature.search.domain.SearchRequest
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
import retrofit2.http.Query

/** The shared authorized Retrofit client with the /api/v1/ base URL and envelope converter. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SearchTransport

@Module
@InstallIn(SingletonComponent::class)
internal interface SearchNetworkModule {
    @BindsOptionalOf
    @SearchTransport
    fun authenticatedTransport(): Retrofit

    @Binds
    fun repository(implementation: NetworkSearchRepository): SearchRepository
}

internal class NetworkSearchRepository @Inject constructor(
    @SearchTransport transport: Optional<Retrofit>,
) : SearchRepository {
    private val api by lazy { transport.orElse(null)?.create(SearchApi::class.java) }

    override suspend fun search(request: SearchRequest, page: Int, size: Int): SearchPage = withContext(Dispatchers.IO) {
        try {
            val service = api ?: throw SearchFailure(UNAVAILABLE)
            when (request.kind) {
                SearchKind.FOOD -> service.foods(request.query, page, size).decode(page, size) { it.toDomain() }
                SearchKind.RESTAURANT -> service.restaurants(request.query, page, size).decode(page, size) { it.toDomain() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            throw SearchFailure(OFFLINE)
        } catch (_: RuntimeException) {
            throw SearchFailure(REQUEST_FAILED)
        }
    }
}

private interface SearchApi {
    @GET("search?type=food")
    suspend fun foods(
        @Query("q") query: String, @Query("page") page: Int, @Query("size") size: Int,
    ): Response<Envelope<SearchPageDto<SearchFoodDto>>>

    @GET("search?type=restaurant")
    suspend fun restaurants(
        @Query("q") query: String, @Query("page") page: Int, @Query("size") size: Int,
    ): Response<Envelope<SearchPageDto<SearchRestaurantDto>>>
}

private const val SAFE_INTEGER = 9_007_199_254_740_991L
private data class SearchPageDto<T>(val items: List<T>, val page: Int, val size: Int, val hasNext: Boolean)

private data class SearchFoodDto(
    val id: String,
    val restaurantId: String,
    val name: String,
    val priceToman: Long,
    val isAvailable: Boolean,
) {
    fun toDomain(): SearchResult {
        if (id.isBlank() || restaurantId.isBlank() || name.isBlank() || priceToman !in 0..SAFE_INTEGER) {
            throw SearchFailure(REQUEST_FAILED)
        }
        return SearchResult.Food(id, name, restaurantId, priceToman, isAvailable)
    }
}

private data class SearchRestaurantDto(val id: String, val name: String, val isOpen: Boolean, val menuVersion: Long) {
    fun toDomain(): SearchResult {
        if (id.isBlank() || name.isBlank() || menuVersion !in 0..SAFE_INTEGER) throw SearchFailure(REQUEST_FAILED)
        return SearchResult.Restaurant(id, name, isOpen, menuVersion)
    }
}

private fun <T> Response<Envelope<SearchPageDto<T>>>.decode(
    page: Int,
    size: Int,
    map: (T) -> SearchResult,
): SearchPage {
    if (!isSuccessful) {
        errorBody()?.close()
        throw SearchFailure(when (code()) {
            401, 403 -> SIGN_IN
            501 -> UNAVAILABLE
            else -> REQUEST_FAILED
        })
    }
    val envelope = body() ?: throw SearchFailure(REQUEST_FAILED)
    val dto = envelope.data ?: throw SearchFailure(REQUEST_FAILED)
    if (envelope.error != null || dto.page != page || dto.size != size ||
        dto.items.size > size || (dto.hasNext && dto.items.isEmpty())
    ) throw SearchFailure(REQUEST_FAILED)
    return SearchPage(dto.items.map(map), dto.hasNext)
}
