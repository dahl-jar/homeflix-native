package app.homeflix.tv.feature.search.requests

import app.homeflix.tv.core.catalog.MediaItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object SearchContract {
    private const val LOCAL_PREFIX = "local:"
    private const val POPULAR_LIMIT = 12

    fun searchTerm(
        term: String,
        localOnly: Boolean,
    ): String = if (localOnly) "$LOCAL_PREFIX$term" else term

    fun popularIds(
        json: Json,
        payload: String,
    ): List<String> =
        json
            .decodeFromString<List<RecommendationDto>>(payload)
            .sortedBy(RecommendationDto::rank)
            .distinctBy(RecommendationDto::itemId)
            .take(POPULAR_LIMIT)
            .map(RecommendationDto::itemId)

    fun rankPopular(
        ids: List<String>,
        items: Map<String, MediaItem>,
    ): List<MediaItem> = ids.mapNotNull(items::get)

    fun merge(
        library: List<MediaItem>,
        merged: List<MediaItem>?,
    ): SearchResults =
        SearchResults(
            items = merged ?: library,
            libraryIds = library.mapTo(HashSet(), MediaItem::id),
        )

    @Serializable
    private data class RecommendationDto(
        @SerialName("ItemId") val itemId: String,
        @SerialName("Rank") val rank: Int,
    )
}
