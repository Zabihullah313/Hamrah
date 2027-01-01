package ir.hamrah.feature.cart.data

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

class CartMenuHttpContractTest {
    @Test
    fun cartUsesTheReadOnlyMenuContractAndReturnsOnlyCheckedFoods() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("GET", request.method())
            assertEquals("/api/v1/restaurants/r/menu", request.url().encodedPath())
            assertEquals("1", request.url().queryParameter("page"))
            assertEquals("50", request.url().queryParameter("size"))
            val json = """{"data":{"items":[
                {"id":"f","restaurantId":"r","name":"Soup","priceToman":42000,"isAvailable":false},
                {"id":"g","restaurantId":"r","name":"Tea","priceToman":30000,"isAvailable":true}
                ],"page":1,"size":50,"hasNext":false},"error":null,
                "meta":{"requestId":"fixture","serverTime":"2026-12-30T10:01:00Z","version":5}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(ResponseBody.create(null, json)).build()
        }.build()
        val menu = NetworkCartMenu(Optional.of(Retrofit.Builder()
            .baseUrl("https://catalog.invalid/api/v1/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()))
        val page = menu.lookup("r", setOf("f"), 4)
        assertEquals(5L, page.version)
        assertEquals("Soup", page.foods.single().name)
        assertEquals(42_000L, page.foods.single().priceToman)
        assertFalse(page.foods.single().isAvailable)
    }
}
