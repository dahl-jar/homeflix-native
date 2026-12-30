package app.homeflix.tv.feature.search.requests

import app.homeflix.tv.core.catalog.MediaItem

interface SearchGateway {
    suspend fun search(
        userId: String,
        request: SearchRequest,
    ): List<MediaItem>

    suspend fun fetchPopular(userId: String): List<MediaItem>

    suspend fun resolveItemId(
        userId: String,
        itemId: String,
    ): String
}
