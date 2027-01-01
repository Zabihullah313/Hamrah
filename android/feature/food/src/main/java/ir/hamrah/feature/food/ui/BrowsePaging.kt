package ir.hamrah.feature.food.ui

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import ir.hamrah.feature.food.domain.BrowseFailure
import ir.hamrah.feature.food.domain.BrowseFood
import ir.hamrah.feature.food.domain.MenuFood
import ir.hamrah.feature.food.domain.MenuVersions
import ir.hamrah.feature.food.domain.Page
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val PAGE_SIZE = 20
internal val browsePagingConfig = PagingConfig(pageSize = PAGE_SIZE, initialLoadSize = PAGE_SIZE, enablePlaceholders = false)

internal data class VersionedFood(val food: MenuFood, val version: Long)

internal class BrowsePagingSource<T : Any>(private val fetch: suspend (Int, Int) -> Page<T>) : PagingSource<Int, T>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val page = params.key ?: 1
        return try {
            val result = fetch(page, PAGE_SIZE)
            LoadResult.Page(result.items, prevKey = null, nextKey = if (result.hasNext) page + 1 else null)
        } catch (failure: BrowseFailure) {
            LoadResult.Error(failure)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null
}

internal fun menuPagingSource(browse: BrowseFood, id: String, versions: MenuVersions): BrowsePagingSource<VersionedFood> {
    var pinnedVersion: Long? = null
    return BrowsePagingSource { page, size ->
        val result = browse.menu(id, page, size)
        currentCoroutineContext().ensureActive()
        versions.accept(id, result.version, pinnedVersion)
        pinnedVersion = result.version
        Page(result.items.map { VersionedFood(it, result.version) }, result.hasNext)
    }
}
