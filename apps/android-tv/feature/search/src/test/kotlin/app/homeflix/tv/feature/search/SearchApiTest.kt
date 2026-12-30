package app.homeflix.tv.feature.search

import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.network.JsonApiClient
import app.homeflix.tv.core.network.RecordingJsonApiClient
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.IOException

class SearchApiTest {
    @ParameterizedTest
    @EnumSource(FailedRequest::class)
    fun `should preserve request failure`(request: FailedRequest) =
        runBlocking {
            val failure = IOException("request failed")
            val client =
                SuspendedJsonApiClient(SearchRecordingClient()) { path ->
                    if (path == request.path) throw failure
                }
            val api = SearchApi(baseUrl = "http://server", client = client)

            val actual =
                runCatching {
                    when (request) {
                        FailedRequest.SEARCH -> api.search("user-one", SearchRequest("dune", localOnly = false))
                        FailedRequest.POPULAR, FailedRequest.POPULAR_ITEMS -> api.fetchPopular("user-one")
                        FailedRequest.RESOLVE -> api.resolveItemId("user-one", "ext-1")
                    }
                }.exceptionOrNull()

            assertSame(failure, actual)
        }

    @Test
    fun `should query merged search`() =
        runBlocking {
            val client = SearchRecordingClient()
            val api = SearchApi(baseUrl = "http://server", client = SuspendedJsonApiClient(client))

            val items = api.search("user-one", SearchRequest(term = "dune", localOnly = false))

            val recorded = client.requests.single()
            assertEquals("/Items", recorded.path)
            assertEquals(
                mapOf(
                    "userId" to "user-one",
                    "searchTerm" to "dune",
                    "recursive" to "true",
                    "includeItemTypes" to "Movie,Series",
                    "startIndex" to "0",
                    "limit" to "100",
                ),
                recorded.query,
            )
            assertEquals(listOf("dune-1"), items.map(MediaItem::id))
        }

    @Test
    fun `should query local search`() =
        runBlocking {
            val client = SearchRecordingClient()
            val api = SearchApi(baseUrl = "http://server", client = SuspendedJsonApiClient(client))

            api.search("user-one", SearchRequest(term = "dune", localOnly = true))

            assertEquals("local:dune", client.requests.single().query["searchTerm"])
        }

    @Test
    fun `should resolve canonical id`() =
        runBlocking {
            val client = SearchRecordingClient()
            val api = SearchApi(baseUrl = "http://server", client = SuspendedJsonApiClient(client))

            val resolved = api.resolveItemId("user-one", "ext-1")

            val recorded = client.requests.single()
            assertEquals("canonical-1", resolved)
            assertEquals("/Users/user-one/Items/ext-1", recorded.path)
            assertEquals(
                mapOf(
                    "includeMediaSources" to "false",
                    "includeMediaStreams" to "false",
                    "waitForSeriesTree" to "false",
                ),
                recorded.query,
            )
        }

    @Test
    fun `should fetch popular by rank`() =
        runBlocking {
            val client = SearchRecordingClient()
            val api = SearchApi(baseUrl = "http://server", client = SuspendedJsonApiClient(client))

            val popular = api.fetchPopular("user-one")

            assertEquals("/HomeFlix/Recommendations", client.requests.first().path)
            assertEquals("rec-1,rec-2", client.requests.last().query["ids"])
            assertEquals(listOf("rec-1", "rec-2"), popular.map(MediaItem::id))
        }

    @Test
    fun `should skip item lookup without recommendations`() =
        runBlocking {
            val client = SearchRecordingClient(recommendations = "[]")
            val api = SearchApi(baseUrl = "http://server", client = SuspendedJsonApiClient(client))

            val popular = api.fetchPopular("user-one")

            assertEquals(emptyList<MediaItem>(), popular)
            assertEquals("/HomeFlix/Recommendations", client.requests.single().path)
        }

    enum class FailedRequest(
        val path: String,
    ) {
        SEARCH("/Items"),
        POPULAR("/HomeFlix/Recommendations"),
        POPULAR_ITEMS("/Items"),
        RESOLVE("/Users/user-one/Items/ext-1"),
    }
}

private class SearchRecordingClient(
    private val recommendations: String = """[{"ItemId":"rec-2","Rank":2},{"ItemId":"rec-1","Rank":1}]""",
) : RecordingJsonApiClient() {
    override fun respond(
        path: String,
        query: Map<String, String>,
    ): String =
        when {
            path == "/HomeFlix/Recommendations" -> recommendations
            path.startsWith("/Users/") -> """{"Id":"canonical-1","Name":"Dune"}"""
            "ids" in query -> """{"Items":[{"Id":"rec-2","Name":"Two"},{"Id":"rec-1","Name":"One"}]}"""
            else -> """{"Items":[{"Id":"dune-1","Name":"Dune","MediaSources":[]}],"TotalRecordCount":1}"""
        }
}

private class SuspendedJsonApiClient(
    private val delegate: JsonApiClient,
    private val beforeResponse: (String) -> Unit = {},
) : JsonApiClient by delegate {
    override suspend fun get(path: String): String = get(path, emptyMap())

    override suspend fun get(
        path: String,
        query: Map<String, String>,
    ): String {
        yield()
        beforeResponse(path)
        return delegate.get(path, query)
    }
}
