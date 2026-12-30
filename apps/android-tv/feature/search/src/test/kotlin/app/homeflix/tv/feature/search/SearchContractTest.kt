package app.homeflix.tv.feature.search

import app.homeflix.tv.core.catalog.MediaItem
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class SearchContractTest {
    @Test
    fun `should prefix local term`() {
        assertEquals("local:dune", SearchContract.searchTerm("dune", localOnly = true))
        assertEquals("dune", SearchContract.searchTerm("dune", localOnly = false))
    }

    @Test
    fun `should rank popular ids`() {
        val payload =
            (1..14)
                .reversed()
                .joinToString(prefix = "[", postfix = "]") { rank -> """{"ItemId":"item-$rank","Rank":$rank}""" }

        val ids = SearchContract.popularIds(Json, payload)

        assertEquals(12, ids.size)
        assertEquals("item-1", ids.first())
        assertEquals("item-12", ids.last())
    }

    @Test
    fun `should keep rank order`() {
        val items = listOf(mediaItem("b"), mediaItem("a")).associateBy(MediaItem::id)

        val ranked = SearchContract.rankPopular(listOf("a", "missing", "b"), items)

        assertEquals(listOf("a", "b"), ranked.map(MediaItem::id))
    }

    @Test
    fun `should mark library ids`() {
        val library = listOf(mediaItem("a"), mediaItem("b"))
        val merged = listOf(mediaItem("a"), mediaItem("x"), mediaItem("b"), mediaItem("y"))

        val results = SearchContract.merge(library, merged)

        assertEquals(listOf("a", "x", "b", "y"), results.items.map(MediaItem::id))
        assertEquals(setOf("a", "b"), results.libraryIds)
        assertFalse(results.isInLibrary(mediaItem("x")))
    }

    @Test
    fun `should fall back to library items`() {
        val results = SearchContract.merge(listOf(mediaItem("a")), merged = null)

        assertEquals(listOf("a"), results.items.map(MediaItem::id))
    }

    @Test
    fun `should group by type`() {
        val results = SearchContract.merge(emptyList(), listOf(mediaItem("m"), mediaItem("s", type = "Series")))

        assertEquals(listOf("m"), results.movies.map(MediaItem::id))
        assertEquals(listOf("s"), results.series.map(MediaItem::id))
    }
}

internal fun mediaItem(
    id: String,
    name: String = id,
    type: String = "Movie",
): MediaItem =
    MediaItem(
        id = id,
        name = name,
        type = type,
        seriesId = null,
        year = null,
        overview = null,
        genres = emptyList(),
        primaryImageUrl = null,
        backdropImageUrl = null,
        playedPercentage = null,
    )
