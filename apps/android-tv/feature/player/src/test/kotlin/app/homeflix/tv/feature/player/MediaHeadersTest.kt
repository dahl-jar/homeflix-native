package app.homeflix.tv.feature.player

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.URI

class MediaHeadersTest {
    @Test
    fun `should restrict authorization to server requests`() {
        val origin = server()
        val other = server()
        try {
            val base = "http://localhost:${origin.address.port}"
            val segment = "http://localhost:${other.address.port}/part.ts"
            origin.createContext("/redirect") {
                it.responseHeaders.add("Location", segment)
                it.sendResponseHeaders(302, -1)
                it.close()
            }
            val headers = MediaHeaders(base, mapOf("Authorization" to "fixture"))

            assertEquals("fixture", fetch(headers, "$base/main.m3u8"))
            assertEquals("absent", fetch(headers, segment))
            assertEquals("absent", fetch(headers, "$base/redirect"))
        } finally {
            origin.stop(0)
            other.stop(0)
        }
    }

    @Test
    fun `should match scheme host and effective port`() {
        val headers = MediaHeaders("https://example.test", mapOf("authorization" to "fixture"))

        assertEquals("fixture", headers.forRequest("https://EXAMPLE.test:443/a")["authorization"])
        assertEquals(emptyMap<String, String>(), headers.forRequest("http://example.test:443/a"))
        assertEquals(emptyMap<String, String>(), headers.forRequest("https://other.test/a"))
    }

    private fun server(): HttpServer =
        HttpServer.create(InetSocketAddress("localhost", 0), 0).apply {
            createContext("/") {
                val body = (it.requestHeaders.getFirst("Authorization") ?: "absent").toByteArray()
                it.sendResponseHeaders(200, body.size.toLong())
                it.responseBody.use { stream -> stream.write(body) }
            }
            start()
        }

    private fun fetch(
        headers: MediaHeaders,
        url: String,
    ): String {
        val connection = URI(url).toURL().openConnection()
        headers.forRequest(url).forEach(connection::setRequestProperty)
        return connection.getInputStream().bufferedReader().use { it.readText() }
    }
}
