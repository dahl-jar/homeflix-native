package app.homeflix.tv.feature.search.requests

const val SEARCH_RESULT_LIMIT = 100

data class SearchRequest(
    val term: String,
    val localOnly: Boolean,
    val limit: Int = SEARCH_RESULT_LIMIT,
)
