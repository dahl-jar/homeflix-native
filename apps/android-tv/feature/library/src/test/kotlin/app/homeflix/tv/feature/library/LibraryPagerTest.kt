package app.homeflix.tv.feature.library

import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.catalog.MediaPage
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryPagerTest {
    @Test
    fun `should advance start index`() {
        val pager = LibraryPager()

        pager.applyPage(MediaPage(items = mediaItems(3), totalRecordCount = 10))

        assertEquals(3, pager.nextStartIndex())
        assertEquals(10, pager.total)
    }

    @Test
    fun `should load more near end`() {
        val pager = LibraryPager()
        pager.applyPage(MediaPage(items = mediaItems(100), totalRecordCount = 300))

        assertTrue(pager.shouldLoadMore(lastVisibleIndex = 80))
        assertFalse(pager.shouldLoadMore(lastVisibleIndex = 79))
    }

    @Test
    fun `should stop at total`() {
        val pager = LibraryPager()
        pager.applyPage(MediaPage(items = mediaItems(10), totalRecordCount = 10))

        assertFalse(pager.shouldLoadMore(lastVisibleIndex = 9))
    }

    @Test
    fun `should drop repeated ids`() {
        val pager = LibraryPager()
        pager.applyPage(MediaPage(items = mediaItems(3), totalRecordCount = 5))

        pager.applyPage(MediaPage(items = mediaItems(2, from = 2), totalRecordCount = 5))

        assertEquals(5, pager.nextStartIndex())
        assertEquals(listOf("item-0", "item-1", "item-2", "item-3"), pager.items.map(MediaItem::id))
    }

    @Test
    fun `should skip pages containing only known titles`() =
        runBlocking {
            val pager = LibraryPager(1)
            pager.applyPage(MediaPage(mediaItems(1), 4))
            val offsets = mutableListOf<Int>()

            pager.loadNext { offset ->
                offsets += offset
                MediaPage(mediaItems(1, from = if (offset == 1) 0 else offset), 4)
            }

            assertEquals(listOf(1, 2), offsets)
            assertEquals(listOf("item-0", "item-2"), pager.items.map(MediaItem::id))
        }

    @Test
    fun `should replace the loaded titles on refresh`() =
        runBlocking {
            val pager = LibraryPager(2)
            pager.applyPage(MediaPage(mediaItems(4), 6))
            val offsets = mutableListOf<Int>()

            pager.refresh { offset ->
                offsets += offset
                MediaPage(mediaItems(2, from = offset + 1), 5)
            }

            assertEquals(listOf(0, 2), offsets)
            assertEquals(listOf("item-1", "item-2", "item-3", "item-4"), pager.items.map(MediaItem::id))
            assertEquals(4, pager.nextStartIndex())
            assertEquals(5, pager.total)
        }

    @Test
    fun `should keep the loaded titles when a refresh fails`() {
        val pager = LibraryPager(2)
        pager.applyPage(MediaPage(mediaItems(4), 6))

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                pager.refresh { offset -> if (offset == 0) MediaPage(mediaItems(2), 6) else error("offline") }
            }
        }

        assertEquals(4, pager.items.size)
    }

    @Test
    fun `should stop on empty page`() {
        val pager = LibraryPager()
        pager.applyPage(MediaPage(items = mediaItems(3), totalRecordCount = 10))

        pager.applyPage(MediaPage(items = emptyList(), totalRecordCount = 10))

        assertFalse(pager.shouldLoadMore(lastVisibleIndex = 2))
    }
}

private fun mediaItems(
    count: Int,
    from: Int = 0,
): List<MediaItem> =
    List(count) { offset ->
        val index = from + offset
        MediaItem(
            id = "item-$index",
            name = "Item $index",
            type = "Movie",
            seriesId = null,
            year = null,
            overview = null,
            genres = emptyList(),
            primaryImageUrl = null,
            backdropImageUrl = null,
            playedPercentage = null,
        )
    }
