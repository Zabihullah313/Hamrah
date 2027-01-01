package ir.hamrah.feature.cart.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ir.hamrah.feature.cart.domain.Cart
import ir.hamrah.feature.cart.domain.CartItem
import ir.hamrah.feature.cart.domain.CartRepository
import ir.hamrah.feature.cart.domain.CartResult
import ir.hamrah.feature.cart.domain.CartStorageFailure
import ir.hamrah.feature.cart.domain.CartUseCase
import ir.hamrah.feature.cart.domain.CustomerId
import java.util.UUID
import java.util.concurrent.Callable
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Entity(tableName = "carts", primaryKeys = ["customerId"])
internal data class StoredCart(
    val customerId: String,
    val restaurantId: String,
    val revision: String,
    val menuVersion: Long?,
)

@Entity(
    tableName = "cart_items",
    primaryKeys = ["customerId", "foodId"],
    foreignKeys = [ForeignKey(
        entity = StoredCart::class,
        parentColumns = ["customerId"],
        childColumns = ["customerId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class StoredCartItem(
    val customerId: String,
    val foodId: String,
    val name: String?,
    val unitPriceToman: Long,
    val quantity: Int,
    val isAvailable: Boolean,
    val position: Int,
)

@Dao
internal interface CartDao {
    @Query("SELECT * FROM carts WHERE customerId = :customerId")
    fun cart(customerId: String): StoredCart?

    @Query("SELECT * FROM cart_items WHERE customerId = :customerId ORDER BY position, foodId")
    fun items(customerId: String): List<StoredCartItem>

    @Upsert
    fun save(cart: StoredCart)

    @Insert
    fun insertItems(items: List<StoredCartItem>)

    @Query("DELETE FROM cart_items WHERE customerId = :customerId")
    fun deleteItems(customerId: String)

    @Query("DELETE FROM carts WHERE customerId = :customerId")
    fun deleteCart(customerId: String)
}

@Database(entities = [StoredCart::class, StoredCartItem::class], version = 1, exportSchema = true)
internal abstract class CartDatabase : RoomDatabase() {
    abstract fun carts(): CartDao
}

/** Synchronous repository; its callers run it on a background dispatcher. */
internal class RoomCartRepository @Inject constructor(private val database: CartDatabase) : CartRepository {
    private val dao = database.carts()

    override fun get(customerId: CustomerId): Cart = transaction { read(customerId.value) }

    override fun update(customerId: CustomerId, change: (Cart) -> CartResult): CartResult = transaction {
        val current = read(customerId.value)
        val result = change(current)
        if (result is CartResult.Updated && result.cart !== current) save(customerId.value, result.cart)
        result
    }

    private fun read(customerId: String): Cart {
        val header = dao.cart(customerId) ?: return Cart.empty()
        val items = dao.items(customerId).map {
            check(it.quantity > 0 && it.unitPriceToman >= 0)
            CartItem(it.foodId, it.quantity, it.unitPriceToman, it.isAvailable, it.name)
        }
        check(header.restaurantId.isNotBlank() && items.isNotEmpty() && (header.menuVersion ?: 0) >= 0)
        return Cart(header.restaurantId, items, UUID.fromString(header.revision), header.menuVersion)
    }

    private fun save(customerId: String, cart: Cart) {
        if (cart.items.isEmpty()) {
            dao.deleteCart(customerId)
            return
        }
        dao.save(StoredCart(customerId, checkNotNull(cart.restaurantId), cart.revision.toString(), cart.menuVersion))
        dao.deleteItems(customerId)
        dao.insertItems(cart.items.mapIndexed { position, item ->
            StoredCartItem(
                customerId, item.foodId, item.name, item.unitPriceToman, item.quantity, item.isAvailable, position,
            )
        })
    }

    private fun <T> transaction(work: () -> T): T = try {
        database.runInTransaction(Callable(work))
    } catch (failure: SQLiteException) {
        throw CartStorageFailure(failure)
    } catch (failure: IllegalStateException) {
        if (failure is CancellationException) throw failure
        throw CartStorageFailure(failure)
    } catch (failure: IllegalArgumentException) {
        throw CartStorageFailure(failure)
    }
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class CartStorageDispatcher

@Module
@InstallIn(SingletonComponent::class)
internal interface CartStorageModule {
    @Binds
    fun repository(implementation: RoomCartRepository): CartRepository

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): CartDatabase =
            Room.databaseBuilder(context, CartDatabase::class.java, "hamrah-cart.db").build()

        @Provides
        fun useCase(repository: CartRepository): CartUseCase = CartUseCase(repository)

        @Provides
        @CartStorageDispatcher
        fun storageDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}
