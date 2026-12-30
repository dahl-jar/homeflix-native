package app.homeflix.tv.feature.search.requests

import app.homeflix.tv.core.catalog.CatalogContract
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.catalog.RecommendationLoader
import app.homeflix.tv.core.network.JsonApiClient
import app.homeflix.tv.core.network.lightItem
import kotlinx.serialization.json.Json

private const val SEARCH_ITEM_TYPES = "Movie,Series"

class SearchApi(
    private val baseUrl: String,
    private val client: JsonApiClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : SearchGateway {
    override suspend fun search(
        userId: String,
        request: SearchRequest,
    ): List<MediaItem> =
        CatalogContract.items(
            json = json,
            baseUrl = baseUrl,
            payload =
                client.get(
                    path = "/Items",
                    query =
                        mapOf(
                            "userId" to userId,
                            "searchTerm" to SearchContract.searchTerm(request.term, request.localOnly),
                            "recursive" to "true",
                            "includeItemTypes" to SEARCH_ITEM_TYPES,
                            "startIndex" to "0",
                            "limit" to request.limit.toString(),
                        ),
                ),
        )

    override suspend fun fetchPopular(userId: String): List<MediaItem> =
        RecommendationLoader(json, baseUrl, client::get).load(
            userId = userId,
            decode = { SearchContract.popularIds(json, it) },
            rankedIds = { it },
            rank = SearchContract::rankPopular,
        )

    override suspend fun resolveItemId(
        userId: String,
        itemId: String,
    ): String =
        CatalogContract
            .item(
                json = json,
                baseUrl = baseUrl,
                payload = client.lightItem(userId, itemId),
            ).id
}
