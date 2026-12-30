package app.homeflix.tv.feature.home

import app.homeflix.tv.core.catalog.CatalogContract
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.catalog.RecommendationLoader
import app.homeflix.tv.core.network.JsonApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json

class HomeApi(
    private val baseUrl: String,
    private val client: JsonApiClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : HomeGateway {
    override suspend fun fetchHome(userId: String): HomeContent =
        coroutineScope {
            val missing = mutableSetOf<String>()
            val featuredRequest = async { optional(missing, HomePolicy.FEATURED_ID) { fetchFeatured(userId) } }
            val resumeRequest = async { optional(missing, HomePolicy.CONTINUE_RAIL_ID) { fetchResume(userId) } }
            val views = fetchViews(userId)
            val recentRequests =
                views.map { view ->
                    async { optional(missing, view.id) { fetchRecent(userId, view) } }
                }

            val rails =
                buildList {
                    val resume = resumeRequest.await().orEmpty()
                    if (resume.isNotEmpty()) {
                        add(
                            HomeRail(
                                id = HomePolicy.CONTINUE_RAIL_ID,
                                title = "Continue watching",
                                items = resume,
                            ),
                        )
                    }
                    addAll(recentRequests.awaitAll().filterNotNull())
                }

            HomeContent(
                featured = featuredRequest.await().orEmpty(),
                rails = HomePolicy.nonEmptyRails(rails),
                missing = missing,
            )
        }

    private suspend fun fetchFeatured(userId: String): List<MediaItem> =
        RecommendationLoader(json, baseUrl, client::get).load(
            userId = userId,
            decode = { HomeContract.recommendations(json, it) },
            rankedIds = { entries ->
                entries.sortedBy(HomeRecommendation::rank).take(FEATURED_LIMIT).map(HomeRecommendation::itemId)
            },
            rank = HomePolicy::rankFeatured,
        )

    private suspend fun fetchResume(userId: String): List<MediaItem> =
        CatalogContract.items(
            json = json,
            baseUrl = baseUrl,
            payload =
                client.get(
                    path = "/UserItems/Resume",
                    query =
                        mapOf(
                            "userId" to userId,
                            "limit" to RESUME_LIMIT.toString(),
                            "mediaTypes" to "Video",
                            "fields" to "Overview",
                        ),
                ),
        )

    private suspend fun fetchViews(userId: String): List<LibrarySummary> =
        CatalogContract.views(
            json,
            client.get(
                path = "/UserViews",
                query = mapOf("userId" to userId),
            ),
        )

    private suspend fun fetchRecent(
        userId: String,
        view: LibrarySummary,
    ): HomeRail {
        val items =
            if (view.collectionType == MOVIES_COLLECTION) {
                CatalogContract.recentItems(
                    json = json,
                    baseUrl = baseUrl,
                    payload =
                        client.get(
                            path = "/Items",
                            query =
                                mapOf(
                                    "userId" to userId,
                                    "parentId" to view.id,
                                    "recursive" to "true",
                                    "includeItemTypes" to "Movie",
                                    "sortBy" to "DateCreated",
                                    "sortOrder" to "Descending",
                                    "limit" to MOVIE_LIMIT.toString(),
                                    "fields" to "Path",
                                ),
                        ),
                )
            } else {
                CatalogContract.latestItems(
                    json = json,
                    baseUrl = baseUrl,
                    payload =
                        client.get(
                            path = "/Users/$userId/Items/Latest",
                            query =
                                mapOf(
                                    "parentId" to view.id,
                                    "limit" to LATEST_LIMIT.toString(),
                                    "groupItems" to "true",
                                    "fields" to "Path",
                                ),
                        ),
                )
            }

        return HomeRail(
            id = view.id,
            title = "Recently added in ${view.name}",
            items = items,
        )
    }

    private suspend fun <T> optional(
        missing: MutableSet<String>,
        id: String,
        block: suspend () -> T,
    ): T? =
        try {
            block()
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            missing += id
            null
        }

    private companion object {
        const val FEATURED_LIMIT = 8
        const val RESUME_LIMIT = 12
        const val MOVIE_LIMIT = 16
        const val LATEST_LIMIT = 24
        const val MOVIES_COLLECTION = "movies"
    }
}
