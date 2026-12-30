package app.homeflix.tv.feature.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import java.net.URI
import java.net.URISyntaxException

internal class MediaHeaders(
    baseUrl: String,
    private val headers: Map<String, String>,
) {
    private val server = URI(baseUrl)

    @androidx.annotation.OptIn(UnstableApi::class)
    fun factory(): ResolvingDataSource.Factory =
        ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { request ->
            request.withRequestHeaders(forRequest(request.uri.toString(), request.httpRequestHeaders))
        }

    fun forRequest(
        url: String,
        extra: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val combined = headers + extra
        return if (sameOrigin(url)) combined else combined.filterKeys { !it.equals("Authorization", ignoreCase = true) }
    }

    private fun sameOrigin(url: String): Boolean =
        try {
            val target = URI(url)
            server.host != null &&
                server.scheme.equals(target.scheme, ignoreCase = true) &&
                server.host.equals(target.host, ignoreCase = true) &&
                server.effectivePort() == target.effectivePort()
        } catch (_: URISyntaxException) {
            false
        }

    private fun URI.effectivePort(): Int = if (port >= 0) port else toURL().defaultPort
}
