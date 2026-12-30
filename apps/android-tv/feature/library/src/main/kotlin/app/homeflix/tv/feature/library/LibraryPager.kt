package app.homeflix.tv.feature.library

import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.catalog.MediaPage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LibraryPager(
    val pageSize: Int = PAGE_SIZE,
) {
    private val requests = Mutex()
    private val loaded = mutableListOf<MediaItem>()
    private val seenIds = HashSet<String>()
    private var fetched = 0

    var total: Int = 0
        private set

    val items: List<MediaItem>
        get() = loaded.toList()

    fun nextStartIndex(): Int = fetched

    internal suspend fun loadNext(fetch: suspend (Int) -> MediaPage) =
        requests.withLock {
            val initialSize = loaded.size
            do {
                applyPage(fetch(fetched))
            } while (loaded.size == initialSize && fetched < total)
        }

    internal suspend fun refresh(fetch: suspend (Int) -> MediaPage) =
        requests.withLock {
            val pages = mutableListOf<MediaPage>()
            var offset = 0
            do {
                val page = fetch(offset)
                pages += page
                offset += page.items.size
            } while (page.items.isNotEmpty() && offset < minOf(fetched, page.totalRecordCount))
            loaded.clear()
            seenIds.clear()
            fetched = 0
            pages.forEach(::applyPage)
        }

    fun applyPage(page: MediaPage) {
        fetched += page.items.size
        loaded += page.items.filter { item -> seenIds.add(item.id) }
        total = if (page.items.isEmpty()) fetched else page.totalRecordCount
    }

    fun shouldLoadMore(lastVisibleIndex: Int): Boolean {
        val nearLoadedEnd = lastVisibleIndex >= loaded.size - LOAD_MORE_THRESHOLD
        return fetched < total && nearLoadedEnd
    }

    companion object {
        const val PAGE_SIZE = 100
        private const val LOAD_MORE_THRESHOLD = 20
    }
}
