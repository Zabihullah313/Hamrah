package ir.hamrah.feature.food.data

import java.util.Optional
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class BrowseHttpContractTest {
    @Test
    fun restaurantListAndMenuUsePagedGetAndDecodeMenuVersionAndIntegerPrice() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("GET", request.method())
            assertEquals("2", request.url().queryParameter("page"))
            assertEquals("20", request.url().queryParameter("size"))
            val (items, version) = when (request.url().encodedPath()) {
                "/api/v1/restaurants" ->
                    """[{"id":"r","name":"Kitchen","isOpen":true,"menuVersion":5}]""" to "null"
                "/api/v1/restaurants/r/menu" ->
                    """[{"id":"f","restaurantId":"r","name":"Soup","priceToman":9007199254740991,"isAvailable":false}]""" to "5"
                else -> error("Unexpected restaurant path")
            }
            val json = """{"data":{"items":$items,"page":2,"size":20,"hasNext":false},"error":null,
                "meta":{"requestId":"fixture","serverTime":"2026-12-30T10:01:00Z","version":$version}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(ResponseBody.create(null, json)).build()
        }.build()
        val repository = NetworkBrowseRepository(Optional.of(Retrofit.Builder()
            .baseUrl("https://catalog.invalid/api/v1/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()))
        assertEquals(5L, repository.restaurants(2, 20).items.single().menuVersion)
        val menu = repository.menu("r", 2, 20)
        assertEquals(5L, menu.version)
        assertEquals(9_007_199_254_740_991L, menu.items.single().priceToman)
        assertFalse(menu.items.single().isAvailable)
    }
}
