package app.homeflix.tv.feature.search

import app.homeflix.tv.core.catalog.CatalogContract
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.network.JsonApiClient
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

    override suspend fun fetchPopular(userId: String): List<MediaItem> {
        val ids = SearchContract.popularIds(json, client.get("/HomeFlix/Recommendations"))
        if (ids.isEmpty()) return emptyList()
        val items =
            CatalogContract.items(
                json = json,
                baseUrl = baseUrl,
                payload =
                    client.get(
                        path = "/Items",
                        query =
                            mapOf(
                                "userId" to userId,
                                "ids" to ids.joinToString(","),
                                "enableImages" to "true",
                                "enableUserData" to "true",
                                "enableTotalRecordCount" to "false",
                                "fields" to "Overview",
                            ),
                    ),
            )
        return SearchContract.rankPopular(ids, items.associateBy(MediaItem::id))
    }

    override suspend fun resolveItemId(
        userId: String,
        itemId: String,
    ): String =
        CatalogContract
            .item(
                json = json,
                baseUrl = baseUrl,
                payload =
                    client.get(
                        path = "/Users/$userId/Items/$itemId",
                        query =
                            mapOf(
                                "includeMediaSources" to "false",
                                "includeMediaStreams" to "false",
                                "waitForSeriesTree" to "false",
                            ),
                    ),
            ).id
}
