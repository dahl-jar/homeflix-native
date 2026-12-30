package app.homeflix.tv.core.catalog

import kotlinx.serialization.json.Json

class RecommendationLoader(
    private val json: Json,
    private val baseUrl: String,
    private val get: suspend (String, Map<String, String>) -> String,
) {
    suspend fun <T> load(
        userId: String,
        decode: (String) -> List<T>,
        rankedIds: (List<T>) -> List<String>,
        rank: (List<T>, Map<String, MediaItem>) -> List<MediaItem>,
    ): List<MediaItem> {
        val recommendations = decode(get("/HomeFlix/Recommendations", emptyMap()))
        val ids = rankedIds(recommendations)
        if (ids.isEmpty()) return emptyList()
        val items =
            CatalogContract.items(
                json = json,
                baseUrl = baseUrl,
                payload =
                    get(
                        "/Items",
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
        val resolved = items.associateBy(MediaItem::id)
        return rank(recommendations, resolved)
    }
}
