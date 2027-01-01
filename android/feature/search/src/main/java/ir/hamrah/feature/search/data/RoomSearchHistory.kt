package ir.hamrah.feature.search.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ir.hamrah.feature.search.SearchKind
import ir.hamrah.feature.search.domain.SearchHistory
import ir.hamrah.feature.search.domain.SearchHistoryFailure
import ir.hamrah.feature.search.domain.SearchRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Entity(
    tableName = "search_history",
    primaryKeys = ["customerId", "query", "kind"],
    indices = [Index(value = ["customerId", "usedAt"])],
)
internal data class SearchHistoryRow(val customerId: String, val query: String, val kind: String, val usedAt: Long)

@Dao
internal interface SearchHistoryDao {
    @Query("SELECT * FROM search_history WHERE customerId = :customerId ORDER BY usedAt DESC, query, kind")
    fun recent(customerId: String): Flow<List<SearchHistoryRow>>

    @Upsert
    suspend fun upsert(row: SearchHistoryRow)

    @Query("SELECT MAX(usedAt) FROM search_history WHERE customerId = :customerId")
    suspend fun lastUsedAt(customerId: String): Long?

    @Query(
        """
        DELETE FROM search_history WHERE customerId = :customerId AND rowid NOT IN (
            SELECT rowid FROM search_history WHERE customerId = :customerId
            ORDER BY usedAt DESC, query, kind LIMIT 20
        )
        """,
    )
    suspend fun trim(customerId: String)
}

@Database(entities = [SearchHistoryRow::class], version = 1, exportSchema = true)
internal abstract class SearchHistoryDatabase : RoomDatabase() {
    abstract fun history(): SearchHistoryDao
}

internal class RoomSearchHistory @Inject constructor(private val database: SearchHistoryDatabase) : SearchHistory {
    override fun recent(customerId: String): Flow<List<SearchRequest>> = database.history().recent(customerId)
        .map { rows -> rows.map { SearchRequest(it.query, SearchKind.valueOf(it.kind)) } }
        .catch { failure ->
            if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
            throw SearchHistoryFailure(failure)
        }

    override suspend fun record(customerId: String, request: SearchRequest) {
        try {
            database.withTransaction {
                val dao = database.history()
                val usedAt = maxOf(System.currentTimeMillis(), (dao.lastUsedAt(customerId) ?: 0L) + 1)
                dao.upsert(SearchHistoryRow(customerId, request.query, request.kind.name, usedAt))
                dao.trim(customerId)
            }
        } catch (failure: SQLiteException) {
            throw SearchHistoryFailure(failure)
        } catch (failure: IllegalStateException) {
            if (failure is CancellationException) throw failure
            throw SearchHistoryFailure(failure)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SearchHistoryModule {
    @Binds
    fun history(implementation: RoomSearchHistory): SearchHistory

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): SearchHistoryDatabase =
            Room.databaseBuilder(context, SearchHistoryDatabase::class.java, "hamrah-search-history.db").build()
    }
}
