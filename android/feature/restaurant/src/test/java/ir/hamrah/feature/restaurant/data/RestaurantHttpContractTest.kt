package ir.hamrah.feature.restaurant.data

import com.google.gson.JsonParser
import ir.hamrah.feature.restaurant.domain.FoodChange
import ir.hamrah.feature.restaurant.domain.RestaurantFailure
import ir.hamrah.feature.restaurant.domain.RestaurantProblem
import java.util.Optional
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class RestaurantHttpContractTest {
    private val restaurant = """{"id":"restaurant-a","name":"Kitchen","isOpen":true,"menuVersion":7}"""
    private val food = """{"id":"food-a","restaurantId":"restaurant-a","name":"Soup","priceToman":42000,"isAvailable":false}"""

    @Test
    fun profileAndFoodRequestsUseContractPathsBodiesAndQuotedVersion() = runBlocking {
        val requests = mutableListOf<String>()
        val repository = repository { request ->
            val methodAndPath = "${request.method()} ${request.url().encodedPath()}"
            requests += methodAndPath
            assertNull(request.header("X-User-Id"))
            assertNull(request.header("X-Role"))
            val body = request.body()?.let { Buffer().apply { it.writeTo(this) }.readUtf8() }
            val version = request.header("If-Match")
            when (methodAndPath) {
                "GET /api/v1/restaurants/me" -> 200 to envelope(restaurant, 7)
                "PATCH /api/v1/restaurants/me" -> {
                    assertEquals(JsonParser.parseString("""{"isOpen":true}"""), JsonParser.parseString(body))
                    assertNull(version)
                    200 to envelope(restaurant, 7)
                }
                "GET /api/v1/restaurants/restaurant-a/menu" -> {
                    assertEquals("2", request.url().queryParameter("page"))
                    assertEquals("20", request.url().queryParameter("size"))
                    200 to envelope("""{"items":[$food],"page":2,"size":20,"hasNext":false}""", 7)
                }
                "POST /api/v1/restaurants/me/foods" -> {
                    assertEquals("\"7\"", version)
                    assertEquals(
                        JsonParser.parseString("""{"name":"Soup","priceToman":42000,"isAvailable":false}"""),
                        JsonParser.parseString(body),
                    )
                    201 to envelope(food, 8)
                }
                "PATCH /api/v1/restaurants/me/foods/food-a" -> {
                    assertEquals("\"8\"", version)
                    assertEquals(JsonParser.parseString("""{"isAvailable":false}"""), JsonParser.parseString(body))
                    200 to envelope(food, 9)
                }
                "DELETE /api/v1/restaurants/me/foods/food-a" -> {
                    assertEquals("\"9\"", version)
                    assertNull(body)
                    200 to envelope("""{"deletedId":"food-a"}""", 10)
                }
                else -> error("Unexpected $methodAndPath")
            }
        }
        assertEquals(7L, repository.getRestaurant().menuVersion)
        assertEquals(true, repository.updateRestaurant(null, true).isOpen)
        assertEquals(42_000L, repository.getMenuPage("restaurant-a", 2, 20).items.single().priceToman)
        assertEquals(8L, repository.changeFood(7, FoodChange.Create("Soup", 42_000, false)))
        assertEquals(9L, repository.changeFood(8, FoodChange.Edit("food-a", isAvailable = false)))
        assertEquals(10L, repository.changeFood(9, FoodChange.Delete("food-a")))
        assertEquals(6, requests.size)
    }

    @Test
    fun conflictReadsTheServerVersionFromTheErrorEnvelope() = runBlocking {
        val repository = repository {
            409 to """{"data":null,"error":{"code":"MENU_VERSION_CONFLICT","retryable":false},"meta":{
                "requestId":"fixture","serverTime":"2026-12-30T10:01:00Z","version":8}}"""
        }
        val failure = runCatching { repository.changeFood(7, FoodChange.Delete("food-a")) }.exceptionOrNull() as RestaurantFailure
        assertEquals(RestaurantProblem.MENU_CHANGED, failure.problem)
        assertEquals(8L, failure.version)
    }

    private fun repository(reply: (okhttp3.Request) -> Pair<Int, String>): NetworkRestaurantRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val (status, json) = reply(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(status).message("fixture").body(ResponseBody.create(null, json)).build()
        }.build()
        return NetworkRestaurantRepository(Optional.of(Retrofit.Builder()
            .baseUrl("https://catalog.invalid/api/v1/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()))
    }

    private fun envelope(data: String, version: Long) =
        """{"data":$data,"error":null,"meta":{"requestId":"fixture","serverTime":"2026-12-30T10:01:00Z","version":$version}}"""
}
