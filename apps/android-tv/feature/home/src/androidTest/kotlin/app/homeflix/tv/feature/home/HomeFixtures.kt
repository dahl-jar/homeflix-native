package app.homeflix.tv.feature.home

import app.homeflix.tv.core.catalog.MediaItem
import kotlinx.coroutines.awaitCancellation

internal class PendingHomeGateway : HomeGateway {
    override suspend fun fetchHome(userId: String): HomeContent = awaitCancellation()
}

internal class FakeHomeGateway(
    private val content: HomeContent = HomeContent(emptyList(), emptyList()),
    private val failure: Throwable? = null,
) : HomeGateway {
    override suspend fun fetchHome(userId: String): HomeContent {
        failure?.let { throw it }
        return content
    }
}

internal fun viewer(): HomeViewer =
    HomeViewer(
        id = "user-one",
        name = "Darrow",
        avatarUrl = null,
    )

internal fun homeContent(): HomeContent =
    HomeContent(
        featured =
            listOf(
                mediaItem(id = "featured-one", name = "Featured One"),
                mediaItem(id = "featured-two", name = "Featured Two"),
            ),
        rails =
            listOf(
                HomeRail(
                    id = "continue",
                    title = "Continue watching",
                    items = continueItems(),
                ),
                posterRail(id = "movies", itemId = "movie-one"),
                posterRail(id = "shows", itemId = "series-one"),
            ),
    )

private fun posterRail(
    id: String,
    itemId: String,
): HomeRail =
    HomeRail(
        id = id,
        title = "Recently Added",
        items = listOf(mediaItem(id = itemId, name = itemId)),
    )

private fun continueItems(): List<MediaItem> {
    val ordinals = listOf("One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight")
    return ordinals.mapIndexed { index, ordinal ->
        mediaItem(
            id = "episode-${ordinal.lowercase()}",
            name = "Episode $ordinal",
            type = "Episode",
            playedPercentage = if (index == 0) 45f else null,
        )
    }
}

private fun mediaItem(
    id: String,
    name: String,
    type: String = "Movie",
    playedPercentage: Float? = null,
): MediaItem =
    MediaItem(
        id = id,
        name = name,
        type = type,
        seriesId = if (type == "Episode") "series-one" else null,
        year = 2026,
        overview = FAKE_OVERVIEW,
        genres = listOf("Drama", "Adventure"),
        primaryImageUrl = null,
        backdropImageUrl = null,
        playedPercentage = playedPercentage,
    )

private const val FAKE_OVERVIEW =
    "A private-library title follows two friends across a dangerous world as they search for answers " +
        "and face rivals who test their loyalty."
