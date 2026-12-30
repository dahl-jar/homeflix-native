package app.homeflix.tv.core.network

interface JsonApiClient {
    suspend fun get(path: String): String

    suspend fun get(
        path: String,
        query: Map<String, String>,
    ): String =
        if (query.isEmpty()) {
            get(path)
        } else {
            error("Query parameters are not supported by this client")
        }

    suspend fun post(
        path: String,
        body: String,
    ): String
}

suspend fun JsonApiClient.lightItem(
    userId: String,
    itemId: String,
): String =
    get(
        path = "/Users/$userId/Items/$itemId",
        query =
            mapOf(
                "includeMediaSources" to "false",
                "includeMediaStreams" to "false",
                "waitForSeriesTree" to "false",
            ),
    )
