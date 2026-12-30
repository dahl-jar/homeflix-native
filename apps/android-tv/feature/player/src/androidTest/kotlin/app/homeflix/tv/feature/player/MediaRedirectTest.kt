package app.homeflix.tv.feature.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

private const val WAIT_SECONDS = 10L

@androidx.annotation.OptIn(UnstableApi::class)
class MediaRedirectTest {
    @Test
    fun shouldDropTokenWhenTheServerRedirectsToAnotherHost() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { other ->
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                val target = "http://127.0.0.1:${other.localPort}/video"
                val first = answer(server, "HTTP/1.1 302 Found\r\nLocation: $target\r\nContent-Length: 0\r\n\r\n")
                val second = answer(other, "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n")
                val base = "http://127.0.0.1:${server.localPort}"

                val source = MediaHeaders(base, mapOf("Authorization" to "fixture")).factory().createDataSource()
                source.open(DataSpec(Uri.parse("$base/video")))
                source.close()

                assertEquals("fixture", first.get(WAIT_SECONDS, TimeUnit.SECONDS))
                assertEquals(null, second.get(WAIT_SECONDS, TimeUnit.SECONDS))
            }
        }
    }

    private fun answer(
        socket: ServerSocket,
        response: String,
    ): CompletableFuture<String?> =
        CompletableFuture.supplyAsync {
            socket.accept().use { connection ->
                val lines = connection.getInputStream().bufferedReader()
                val headers = generateSequence(lines::readLine).takeWhile(String::isNotEmpty).toList()
                connection.getOutputStream().write(response.toByteArray())
                headers.firstOrNull { it.startsWith("Authorization:") }?.substringAfter(": ")
            }
        }
}
