package ir.hamrah.feature.search.data

import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.SearchResult
import ir.hamrah.feature.search.domain.SearchRequest
import java.util.Optional
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class SearchHttpContractTest {
    @Test
    fun bothSearchTypesEncodeTheQueryAndDecodeTheirOwnDto() = runBlocking {
        val term = "کباب & soup"
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("GET", request.method())
            assertEquals("/api/v1/search", request.url().encodedPath())
            assertEquals(term, request.url().queryParameter("q"))
            assertEquals("3", request.url().queryParameter("page"))
            assertEquals("20", request.url().queryParameter("size"))
            val items = when (request.url().queryParameter("type")) {
                "food" -> """[{"id":"f","restaurantId":"r","name":"Soup","priceToman":42000,"isAvailable":true}]"""
                "restaurant" -> """[{"id":"r","name":"Kitchen","isOpen":false,"menuVersion":5}]"""
                else -> error("Unexpected search type")
            }
            val json = """{"data":{"items":$items,"page":3,"size":20,"hasNext":false},"error":null,
                "meta":{"requestId":"fixture","serverTime":"2026-12-30T10:01:00Z","version":null}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(ResponseBody.create(null, json)).build()
        }.build()
        val repository = NetworkSearchRepository(Optional.of(Retrofit.Builder()
            .baseUrl("https://catalog.invalid/api/v1/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()))
        assertEquals(
            SearchResult.Food("f", "Soup", "r", 42_000, true),
            repository.search(SearchRequest(term, SearchKind.FOOD), 3, 20).items.single(),
        )
        assertEquals(
            SearchResult.Restaurant("r", "Kitchen", false, 5),
            repository.search(SearchRequest(term, SearchKind.RESTAURANT), 3, 20).items.single(),
        )
    }
}
